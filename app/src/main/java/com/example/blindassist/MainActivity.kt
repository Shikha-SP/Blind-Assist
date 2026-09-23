package com.example.blindassist

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.example.blindassist.audio.AssistantAction
import com.example.blindassist.audio.AssistantReply
import com.example.blindassist.audio.ConversationContext
import com.example.blindassist.audio.Earcons
import com.example.blindassist.audio.GeminiManager
import com.example.blindassist.audio.MenuOption
import com.example.blindassist.audio.NavigationHelper
import com.example.blindassist.audio.TtsManager
import com.example.blindassist.audio.VoiceRecognizer
import com.example.blindassist.location.LocationHelper
import com.example.blindassist.location.LocationMode
import com.example.blindassist.routing.LatLon
import com.example.blindassist.routing.NavigationState
import com.example.blindassist.routing.RoutingManager
import com.example.blindassist.ui.screens.CameraScreen
import com.example.blindassist.ui.screens.HomeScreen
import com.example.blindassist.ui.screens.NavigationScreen
import com.example.blindassist.ui.screens.PlaceholderScreen
import com.example.blindassist.ui.theme.BlindAssistTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max

/**
 * Tracks what the app is currently waiting for from the user.
 *
 * NONE                → normal menu mode
 * DESTINATION         → asked "where do you want to go?" and waiting for a place name
 * CONFIRM_DESTINATION → asked "do you want to go to X, yes or no?"
 * QUESTION            → in Ask mode, waiting for the user's question
 */
private enum class AwaitingInput { NONE, DESTINATION, CONFIRM_DESTINATION, QUESTION;

    /** Name the router understands. */
    val wireName: String
        get() = when (this) {
            NONE -> "nothing"
            DESTINATION -> "destination"
            CONFIRM_DESTINATION -> "confirm_destination"
            QUESTION -> "question"
        }
}

private const val TAG = "Netra"

/** How long the user has to hold before the microphone opens. */
private const val LONG_PRESS_MS = 800L

/** Pause between the end of an announcement and the microphone opening. */
private const val MIC_SETTLE_MS = 300L

/** Time for the "mic open" beep to finish before the recognizer starts. */
private const val EARCON_GAP_MS = 250L

/**
 * Safety net for a recognizer that never calls back. Without it a single silent
 * failure leaves isListening stuck true and every later press is ignored, which
 * looks exactly like the app having gone deaf.
 */
private const val LISTEN_WATCHDOG_MS = 15_000L

/**
 * How long to wait before reassuring the user that the request is still running.
 * Gemini usually answers in about four seconds but can take far longer when the
 * service is busy, and silence gives a blind user no way to tell the difference
 * between thinking and broken.
 */
private const val THINKING_FILLER_MS = 2500L

/**
 * Bare commands answered locally, with no network round trip at all.
 *
 * Matched against the whole utterance rather than as substrings, so a phrase
 * carrying a destination ("navigate to Thamel") still goes to Gemini instead of
 * being reduced to a bare NAVIGATE that throws the place name away.
 */
private val LOCAL_COMMANDS: Map<String, MenuOption> = buildMap {
    listOf("navigate", "navigation", "directions", "give me directions")
        .forEach { put(normalize(it), MenuOption.NAVIGATE) }
    listOf("what is around me", "whats around me", "what's around me", "around me",
        "look around", "surroundings")
        .forEach { put(normalize(it), MenuOption.WHATS_AROUND_ME) }
    listOf("settings", "setting", "open settings", "preferences")
        .forEach { put(normalize(it), MenuOption.SETTINGS) }
    listOf("repeat", "repeat that", "say it again", "options", "repeat options",
        "read the options", "say the options")
        .forEach { put(normalize(it), MenuOption.REPEAT) }
}

/** Normalizes speech for [LOCAL_COMMANDS] lookup: lowercase, letters and spaces only. */
private fun normalize(raw: String): String =
    raw.lowercase().replace(Regex("[^a-z ]"), " ").replace(Regex("\\s+"), " ").trim()

/** Do not recompute a route more often than this, however lost the user looks. */
private const val REROUTE_COOLDOWN_MS = 20_000L

/**
 * Single-word replies handled without a round trip to Gemini, so the most common
 * answer in the whole app is instant and still works on a flaky connection.
 * Longer sentences ("no, take me to Thamel instead") always go to the model.
 */
private val YES_WORDS = setOf(
    "yes", "yeah", "yep", "yup", "ya", "ok", "okay", "sure", "correct", "right",
    "confirm", "confirmed", "start", "go", "proceed", "please", "affirmative"
)
private val NO_WORDS = setOf(
    "no", "nope", "nah", "not", "wrong", "cancel", "incorrect", "negative", "nevermind"
)

class MainActivity : ComponentActivity() {

    private lateinit var ttsManager: TtsManager
    private val earcons = Earcons()
    private lateinit var geminiManager: GeminiManager
    private var voiceRecognizer: VoiceRecognizer? = null

    private val aiScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        org.osmdroid.config.Configuration.getInstance().userAgentValue = "Netra/1.0 ($packageName)"

        ttsManager = TtsManager(this)
        geminiManager = GeminiManager(BuildConfig.GEMINI_API_KEY)

        setContent {
            BlindAssistTheme(darkTheme = true, dynamicColor = false) {

                // ── UI state ────────────────────────────────────────────────
                var currentScreen by remember { mutableStateOf<MenuOption?>(null) }
                var isListening by remember { mutableStateOf(false) }
                /** True when the open microphone was started by a press, not by a prompt. */
                var listeningFromPress by remember { mutableStateOf(false) }
                /** Most recent transcription, echoed back when it cannot be understood. */
                var lastHeard by remember { mutableStateOf("") }
                /** Cancels the listening watchdog once a result or error arrives. */
                val listenWatchdog = remember { mutableStateOf<Job?>(null) }
                var isThinking by remember { mutableStateOf(false) }
                var awaitingInput by remember { mutableStateOf(AwaitingInput.NONE) }
                var pendingDestination by remember { mutableStateOf<String?>(null) }
                var statusMessage by remember { mutableStateOf<String?>(null) }
                var lastAnswer by remember { mutableStateOf<String?>(null) }
                /** Consecutive times the mic came back with nothing usable. */
                var failedAttempts by remember { mutableIntStateOf(0) }
                val context = LocalContext.current

                // ── Navigation state ────────────────────────────────────────
                var navState by remember { mutableStateOf(NavigationState()) }
                var currentLocation by remember { mutableStateOf<Location?>(null) }
                val locationHelper = remember { LocationHelper(context) }
                val announcedKeys = remember { mutableSetOf<String>() }
                val hasBeenNearSteps = remember { mutableSetOf<Int>() }
                var lastRerouteAt by remember { mutableLongStateOf(0L) }
                /** Human-readable area name, refreshed as the user moves. */
                var nearbyPlaceName by remember { mutableStateOf<String?>(null) }
                var addressFixedAt by remember { mutableStateOf<Location?>(null) }

                fun announceOnce(key: String, block: () -> Unit) {
                    if (announcedKeys.add(key)) block()
                }

                // ── Speaking + listening ────────────────────────────────────

                fun startListening(fromPress: Boolean) {
                    val micGranted = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!micGranted) return

                    if (isListening) {
                        // A prompt already opened the mic, but the user pressed anyway
                        // out of habit. Hand the session over to them and start it
                        // again, so their words are captured from the beginning and
                        // releasing the finger ends the turn as they expect.
                        if (fromPress && !listeningFromPress) {
                            listeningFromPress = true
                            triggerHapticFeedback()
                            voiceRecognizer?.restart()
                        }
                        return
                    }

                    ttsManager.stop()
                    triggerHapticFeedback()
                    listeningFromPress = fromPress
                    isListening = true

                    listenWatchdog.value?.cancel()
                    listenWatchdog.value = aiScope.launch {
                        delay(LISTEN_WATCHDOG_MS)
                        if (isListening) {
                            Log.w(TAG, "Recognizer never returned; releasing the microphone")
                            isListening = false
                            voiceRecognizer?.cancel()
                            // say() is declared further down; speak directly.
                            ttsManager.speak(
                                "I stopped listening. Press and hold anywhere to talk to me.",
                                flush = true
                            )
                        }
                    }

                    if (fromPress) {
                        // The press itself is the cue, and the user is already
                        // speaking. Any delay here clips the first syllable, so the
                        // recognizer starts immediately and the beep is skipped.
                        voiceRecognizer?.startListening()
                    } else {
                        // Nothing told the user it is their turn, so beep first and
                        // let the tone finish before the microphone opens.
                        earcons.micOpen()
                        aiScope.launch {
                            delay(EARCON_GAP_MS)
                            if (isListening) voiceRecognizer?.startListening()
                        }
                    }
                }

                /**
                 * Says something and then opens the microphone, so the user never has
                 * to guess whether it is their turn. Every prompt flushes the queue,
                 * which also discards any earlier pending auto-listen callback — that
                 * is what stops a stale announcement from re-opening the mic later.
                 */
                fun speakThenListen(text: String) {
                    statusMessage = text
                    ttsManager.speak(text, flush = true) {
                        aiScope.launch {
                            delay(MIC_SETTLE_MS)
                            startListening(fromPress = false)
                        }
                    }
                }

                /** Asks a question and records what state the answer should be read in. */
                fun ask(text: String, next: AwaitingInput) {
                    awaitingInput = next
                    speakThenListen(text)
                }

                /** Says something that needs no reply. */
                fun say(text: String, andThen: (() -> Unit)? = null) {
                    statusMessage = text
                    ttsManager.speak(text, flush = true, onComplete = andThen)
                }

                // ── Navigation lifecycle ────────────────────────────────────

                /**
                 * Keeps a rough address for the position. Gemini gets this instead of
                 * raw coordinates, which is what lets it resolve a vague destination
                 * like "the nearest pharmacy" to the right city. Only refreshed after
                 * a real move, since geocoding is not free.
                 */
                fun refreshNearbyPlace(loc: Location) {
                    val last = addressFixedAt
                    val movedFar = last == null || RoutingManager.distanceBetween(
                        last.latitude, last.longitude, loc.latitude, loc.longitude
                    ) > 500f
                    if (!movedFar) return
                    addressFixedAt = loc
                    locationHelper.getReadableAddress(loc) { address ->
                        nearbyPlaceName = address
                    }
                }

                fun startIdleLocationTracking() {
                    if (!LocationHelper.hasLocationPermission(context)) return
                    locationHelper.startLocationUpdates(LocationMode.IDLE) { loc ->
                        currentLocation = loc
                        refreshNearbyPlace(loc)
                    }
                }

                fun stopNavigation() {
                    navState = NavigationState()
                    announcedKeys.clear()
                    hasBeenNearSteps.clear()
                    lastRerouteAt = 0L
                    // Drop back to cheap tracking rather than switching the GPS off
                    // entirely, so the next route does not start from a cold fix.
                    startIdleLocationTracking()
                }

                fun goHome(announce: String? = "Returning to the main menu.") {
                    stopNavigation()
                    currentScreen = null
                    awaitingInput = AwaitingInput.NONE
                    pendingDestination = null
                    statusMessage = null
                    geminiManager.resetConversation()
                    announce?.let { say(it) }
                }

                fun updateNavigationStep(loc: Location) {
                    val nav = navState
                    if (!nav.isActive || nav.routeResult == null || nav.isRerouting) return

                    val steps = nav.routeResult.steps
                    val stepIdx = nav.currentStepIndex
                    if (stepIdx >= steps.size) return

                    val step = steps[stepIdx]
                    val distToStep = RoutingManager.distanceBetween(
                        loc.latitude, loc.longitude, step.lat, step.lon
                    )

                    navState = nav.copy(distanceToNextTurn = distToStep)

                    // A city fix can easily be 30 m out. Scaling the thresholds with the
                    // reported accuracy is what stops GPS jitter from either skipping
                    // turns or shouting "you missed the turn" at someone standing still.
                    val accuracy = if (loc.hasAccuracy()) loc.accuracy.coerceIn(5f, 60f) else 20f
                    if (accuracy >= 60f) return  // too vague to act on

                    val advanceThreshold = max(15f, accuracy)
                    val nearThreshold = advanceThreshold * 2f
                    val arriveThreshold = max(20f, accuracy * 1.5f)
                    val missedThreshold = max(40f, accuracy * 3f)

                    // ARRIVAL
                    if (stepIdx == steps.lastIndex && distToStep < arriveThreshold) {
                        ttsManager.speak("You have arrived at ${nav.destinationName}.", flush = true)
                        navState = navState.copy(isActive = false, isArrived = true)
                        startIdleLocationTracking()
                        return
                    }

                    if (distToStep < nearThreshold) hasBeenNearSteps.add(stepIdx)

                    // STEP ADVANCE
                    if (distToStep < advanceThreshold && stepIdx < steps.lastIndex) {
                        announceOnce("step_${stepIdx}_now") {
                            ttsManager.speak("${step.instruction} now.", flush = false)
                        }
                        navState = navState.copy(currentStepIndex = stepIdx + 1)
                        announcedKeys.removeAll { key ->
                            key.startsWith("step_${stepIdx}_") ||
                                    key.startsWith("missed_${stepIdx}") ||
                                    key.startsWith("reroute_${stepIdx}")
                        }
                        hasBeenNearSteps.remove(stepIdx)
                        return
                    }

                    // COUNTDOWN
                    when {
                        distToStep < 50f -> announceOnce("step_${stepIdx}_50m") {
                            ttsManager.speak("${step.instruction} in 50 meters.", flush = false)
                        }

                        distToStep < 200f -> announceOnce("step_${stepIdx}_200m") {
                            ttsManager.speak(
                                "In 200 meters, ${step.instruction.replaceFirstChar { it.lowercaseChar() }}.",
                                flush = false
                            )
                        }
                    }

                    // MISSED TURN / OFF ROUTE
                    if (stepIdx !in hasBeenNearSteps || distToStep <= nearThreshold) return

                    val now = System.currentTimeMillis()
                    if (distToStep > missedThreshold && now - lastRerouteAt > REROUTE_COOLDOWN_MS) {
                        announceOnce("reroute_$stepIdx") {
                            val dest = navState.destinationLatLon ?: return@announceOnce
                            lastRerouteAt = now
                            ttsManager.speak("Recalculating your route.", flush = true)
                            navState = navState.copy(isRerouting = true)
                            aiScope.launch {
                                val newRoute = RoutingManager.fetchRoute(
                                    LatLon(loc.latitude, loc.longitude), dest
                                )
                                if (newRoute != null) {
                                    announcedKeys.clear()
                                    hasBeenNearSteps.clear()
                                    navState = navState.copy(
                                        routeResult = newRoute,
                                        currentStepIndex = 0,
                                        distanceToNextTurn = newRoute.steps.firstOrNull()
                                            ?.distanceMeters?.toFloat() ?: 0f,
                                        isRerouting = false
                                    )
                                    val first = newRoute.steps.firstOrNull()?.instruction ?: ""
                                    ttsManager.speak("New route found. $first.", flush = false)
                                } else {
                                    navState = navState.copy(isRerouting = false)
                                    ttsManager.speak(
                                        "Couldn't recalculate. Try heading back to the road.",
                                        flush = false
                                    )
                                }
                            }
                        }
                    } else {
                        announceOnce("missed_$stepIdx") {
                            ttsManager.speak("You may have missed the turn. Please go back.", flush = false)
                        }
                    }
                }

                fun launchNavigation(destination: String) {
                    stopNavigation()
                    currentScreen = MenuOption.NAVIGATE
                    awaitingInput = AwaitingInput.NONE
                    pendingDestination = null
                    say("Getting your location and looking up $destination.")

                    aiScope.launch {
                        // Location first: geocoding without a start point cannot be
                        // biased to where the user actually is, and routing needs it anyway.
                        if (!LocationHelper.hasLocationPermission(context)) {
                            ask(
                                "Netra needs location access to navigate. Please allow it in settings, then tell me where to go.",
                                AwaitingInput.DESTINATION
                            )
                            return@launch
                        }
                        if (!LocationHelper.isLocationEnabled(context)) {
                            ask(
                                "Location is switched off on your phone. Please turn it on, then tell me where you want to go.",
                                AwaitingInput.DESTINATION
                            )
                            return@launch
                        }

                        statusMessage = "Finding your position…"
                        val userLoc = locationHelper.awaitFix()
                        if (userLoc == null) {
                            ask(
                                "I couldn't get a GPS signal. Try moving somewhere with a clearer view of the sky, then tell me where you want to go.",
                                AwaitingInput.DESTINATION
                            )
                            return@launch
                        }
                        currentLocation = userLoc

                        statusMessage = "Looking up $destination…"
                        val here = LatLon(userLoc.latitude, userLoc.longitude)
                        val place = RoutingManager.geocodePlace(destination, near = here)
                        if (place == null) {
                            ask(
                                "Sorry, I couldn't find $destination. Where would you like to go?",
                                AwaitingInput.DESTINATION
                            )
                            return@launch
                        }

                        statusMessage = "Building your route…"
                        val destLatLon = LatLon(place.lat, place.lon)
                        val route = RoutingManager.fetchRoute(here, destLatLon)
                        if (route == null || route.steps.isEmpty()) {
                            ask(
                                "Sorry, I couldn't work out a walking route there. Check your internet, or tell me somewhere else.",
                                AwaitingInput.DESTINATION
                            )
                            return@launch
                        }

                        announcedKeys.clear()
                        hasBeenNearSteps.clear()
                        lastRerouteAt = 0L
                        statusMessage = null
                        navState = NavigationState(
                            isActive = true,
                            destinationName = place.displayName,
                            routeResult = route,
                            destinationLatLon = destLatLon,
                            currentStepIndex = 0,
                            distanceToNextTurn = route.steps.firstOrNull()
                                ?.distanceMeters?.toFloat() ?: 0f
                        )

                        locationHelper.startLocationUpdates(LocationMode.NAVIGATING) { loc ->
                            currentLocation = loc
                            updateNavigationStep(loc)
                        }

                        val distText = NavigationHelper.formatDistance(route.totalMeters)
                        val timeText = NavigationHelper.formatDuration(route.totalSeconds)
                        val firstStep = route.steps.firstOrNull()?.instruction ?: ""
                        val summary = "Navigating to ${place.displayName}. " +
                                "Distance is $distText, about $timeText. $firstStep."
                        ttsManager.speak(summary, flush = true)
                        geminiManager.noteAssistantSaid(summary)
                    }
                }

                // ── Permissions ──────────────────────────────────────────────
                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { permissions ->
                    val micGranted = permissions[Manifest.permission.RECORD_AUDIO] == true
                    val locationGranted =
                        permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true

                    // Location was declared in the manifest but never actually requested,
                    // so every fix came back null and navigation could not start.
                    if (locationGranted) startIdleLocationTracking()

                    when {
                        !micGranted -> say("Without microphone access I can't hear you. Please allow it in settings.")
                        !locationGranted -> say("Without location access I can't give you directions.")
                    }
                }

                /** Asks for everything the app uses. Run once, after the greeting. */
                fun requestAllPermissions() {
                    val needed = REQUIRED_PERMISSIONS.filter {
                        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                    }
                    if (needed.isEmpty()) {
                        startIdleLocationTracking()
                        return
                    }
                    ttsManager.speak(
                        "Netra needs microphone, camera and location access. Please allow them.",
                        flush = true
                    ) { permissionLauncher.launch(needed.toTypedArray()) }
                }

                /**
                 * Listening only needs the microphone. Gating it on camera and
                 * location too meant a single permanently denied permission made the
                 * app re-prompt on every long press and never open the mic at all.
                 */
                fun ensureMicPermission(onGranted: () -> Unit) {
                    val granted = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        onGranted()
                    } else {
                        ttsManager.speak(
                            "Netra needs microphone access to hear you. Please allow it.",
                            flush = true
                        ) { permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO)) }
                    }
                }

                // ── Handling what the user said ─────────────────────────────

                fun conversationContext() = ConversationContext(
                    screen = when (currentScreen) {
                        MenuOption.NAVIGATE -> "navigation"
                        MenuOption.WHATS_AROUND_ME -> "around_me"
                        MenuOption.SETTINGS -> "settings"
                        else -> "home"
                    },
                    awaiting = awaitingInput.wireName,
                    pendingDestination = pendingDestination,
                    navigatingTo = navState.destinationName.takeIf { navState.isActive },
                    nearbyPlace = nearbyPlaceName
                )

                fun answerQuestion(question: String) {
                    // Staying put matters mid-route: asking "how far is it" should not
                    // tear down the turn-by-turn screen the user is relying on.
                    if (!navState.isActive) currentScreen = MenuOption.ASK_BLIND_ASSIST
                    awaitingInput = AwaitingInput.NONE
                    isThinking = true
                    statusMessage = "Thinking…"

                    // Give the assistant the route facts, otherwise a perfectly
                    // reasonable mid-walk question like "how much further?" gets a
                    // generic non-answer.
                    val nav = navState
                    val prompt = if (nav.isActive) {
                        "[The user is walking to ${nav.destinationName}. " +
                                "Remaining: ${NavigationHelper.formatDistance(nav.remainingMeters)}. " +
                                "Next instruction: ${nav.currentStep?.instruction ?: "unknown"}, " +
                                "${NavigationHelper.formatDistance(nav.distanceToNextTurn.toDouble())} away.]\n\n$question"
                    } else {
                        question
                    }

                    aiScope.launch {
                        val filler = launch {
                            delay(THINKING_FILLER_MS)
                            ttsManager.speak("Still working on that.", flush = false)
                        }
                        val answer = geminiManager.ask(prompt)
                        filler.cancel()
                        isThinking = false
                        lastAnswer = answer
                        say(answer)
                    }
                }

                fun applyReply(reply: AssistantReply) {
                    Log.d(TAG, "applyReply: $reply (awaiting=$awaitingInput)")
                    if (reply.action != AssistantAction.UNKNOWN) failedAttempts = 0
                    when (reply.action) {
                        AssistantAction.NAVIGATE -> {
                            currentScreen = MenuOption.NAVIGATE
                            val dest = reply.destination
                            if (dest.isNullOrBlank()) {
                                ask(
                                    "Where do you want to go? Say the place name after the beep.",
                                    AwaitingInput.DESTINATION
                                )
                            } else {
                                pendingDestination = dest
                                ask(
                                    "Do you want to go to $dest? Say yes or no.",
                                    AwaitingInput.CONFIRM_DESTINATION
                                )
                            }
                        }

                        AssistantAction.CONFIRM_YES -> {
                            val dest = pendingDestination
                            if (dest.isNullOrBlank()) {
                                ask("Where do you want to go?", AwaitingInput.DESTINATION)
                            } else {
                                launchNavigation(dest)
                            }
                        }

                        AssistantAction.CONFIRM_NO -> {
                            pendingDestination = null
                            ask(
                                "Okay. Where would you like to go instead?",
                                AwaitingInput.DESTINATION
                            )
                        }

                        AssistantAction.STOP_NAVIGATION -> {
                            stopNavigation()
                            ask(
                                "Navigation stopped. Where would you like to go? Or say main menu.",
                                AwaitingInput.DESTINATION
                            )
                        }

                        AssistantAction.HOME -> goHome(reply.speak ?: "Returning to the main menu.")

                        AssistantAction.WHATS_AROUND_ME -> {
                            currentScreen = MenuOption.WHATS_AROUND_ME
                            awaitingInput = AwaitingInput.NONE
                            say("The camera is on. I can't describe obstacles yet, but that is coming soon. Say main menu to go back.")
                        }

                        AssistantAction.ASK -> {
                            val question = reply.question
                            if (question.isNullOrBlank()) {
                                currentScreen = MenuOption.ASK_BLIND_ASSIST
                                ask("What would you like to know?", AwaitingInput.QUESTION)
                            } else {
                                answerQuestion(question)
                            }
                        }

                        AssistantAction.SETTINGS -> {
                            currentScreen = MenuOption.SETTINGS
                            awaitingInput = AwaitingInput.NONE
                            say("Opening settings.")
                        }

                        AssistantAction.REPEAT -> {
                            awaitingInput = AwaitingInput.NONE
                            ttsManager.speakGreetingAndMenu(isRepeat = true)
                        }

                        AssistantAction.UNKNOWN -> {
                            // Saying the transcription back is the only way a blind
                            // user can tell "the mic never heard me" apart from
                            // "it heard me and did not understand".
                            val message = if (lastHeard.isNotBlank()) {
                                "I heard, $lastHeard. But I'm not sure what you meant."
                            } else {
                                reply.speak ?: "I didn't hear anything."
                            }

                            // The assistant itself failed (offline, overloaded, bad key).
                            // Re-opening the mic would just fail again a second later, so
                            // state the real reason and wait for the user to retry.
                            if (reply.isFailure) {
                                val why = reply.speak ?: "The assistant is unavailable."
                                say("$why Press and hold anywhere to try again.")
                                // Speaking a status code at a blind user is useless, but
                                // showing it makes the failure reportable at a glance.
                                reply.detail?.let {
                                    Log.e(TAG, "Assistant failure: $it")
                                    statusMessage = it
                                    lastAnswer = it
                                }
                                return
                            }

                            earcons.failure()
                            failedAttempts++
                            // Re-opening the mic after every failure loops forever when
                            // the microphone or the speech service is genuinely broken,
                            // trapping the user in an announcement they cannot escape.
                            if (failedAttempts >= MAX_FAILED_ATTEMPTS) {
                                failedAttempts = 0
                                say("$message I am having trouble hearing you. Press and hold anywhere when you are ready to try again.")
                                return
                            }
                            // Stay in whatever the app was waiting for, so the
                            // destination loop keeps looping instead of dropping out.
                            when (awaitingInput) {
                                AwaitingInput.DESTINATION ->
                                    ask(
                                        "$message Where do you want to go? Say the place name after the beep, " +
                                                "or press and hold anywhere and speak.",
                                        AwaitingInput.DESTINATION
                                    )

                                AwaitingInput.CONFIRM_DESTINATION -> {
                                    val dest = pendingDestination
                                    if (dest == null) {
                                        ask("$message Where do you want to go?", AwaitingInput.DESTINATION)
                                    } else {
                                        ask(
                                            "$message Please say yes to go to $dest, or no to pick somewhere else.",
                                            AwaitingInput.CONFIRM_DESTINATION
                                        )
                                    }
                                }

                                AwaitingInput.QUESTION ->
                                    ask("$message What would you like to know?", AwaitingInput.QUESTION)

                                AwaitingInput.NONE ->
                                    say("$message Press and hold anywhere to try again.")
                            }
                        }
                    }
                }

                /** Maps a menu tap to the same path a spoken command takes. */
                fun selectOption(option: MenuOption) {
                    when (option) {
                        MenuOption.NAVIGATE -> applyReply(AssistantReply(AssistantAction.NAVIGATE))
                        MenuOption.WHATS_AROUND_ME -> applyReply(AssistantReply(AssistantAction.WHATS_AROUND_ME))
                        MenuOption.ASK_BLIND_ASSIST -> {
                            currentScreen = MenuOption.ASK_BLIND_ASSIST
                            ask("What would you like to know?", AwaitingInput.QUESTION)
                        }

                        MenuOption.SETTINGS -> applyReply(AssistantReply(AssistantAction.SETTINGS))
                        MenuOption.REPEAT -> applyReply(AssistantReply(AssistantAction.REPEAT))
                        MenuOption.HOME -> goHome()
                        MenuOption.UNKNOWN -> {}
                    }
                }

                fun onSpeech(rawText: String) {
                    val text = rawText.trim()
                    lastHeard = text
                    if (text.isBlank()) {
                        applyReply(AssistantReply(AssistantAction.UNKNOWN, speak = "I didn't hear anything."))
                        return
                    }

                    // Offline-safe escape hatch: "main menu" must work even when
                    // Gemini is unreachable, and must beat the yes/no shortcut below.
                    if (VoiceRecognizer.parseCommand(text) == MenuOption.HOME) {
                        goHome()
                        return
                    }

                    // Bare menu commands never need the network. This keeps the app
                    // usable when Gemini is slow or unreachable.
                    if (awaitingInput == AwaitingInput.NONE) {
                        LOCAL_COMMANDS[normalize(text)]?.let { option ->
                            selectOption(option)
                            return
                        }
                    }

                    if (awaitingInput == AwaitingInput.CONFIRM_DESTINATION) {
                        quickYesNo(text)?.let { yes ->
                            applyReply(
                                AssistantReply(
                                    if (yes) AssistantAction.CONFIRM_YES else AssistantAction.CONFIRM_NO
                                )
                            )
                            return
                        }
                    }

                    // A question the user is already being asked goes straight to the
                    // assistant — no routing needed, and it keeps the chat history.
                    if (awaitingInput == AwaitingInput.QUESTION) {
                        answerQuestion(text)
                        return
                    }

                    Log.d(TAG, "onSpeech: heard='$text' awaiting=$awaitingInput screen=$currentScreen")
                    isThinking = true
                    statusMessage = "Thinking…"
                    aiScope.launch {
                        val filler = launch {
                            delay(THINKING_FILLER_MS)
                            ttsManager.speak("One moment.", flush = false)
                        }
                        val reply = geminiManager.interpret(text, conversationContext())
                        filler.cancel()
                        isThinking = false
                        applyReply(reply)
                    }
                }

                val onPressStart: () -> Unit = {
                    ensureMicPermission { startListening(fromPress = true) }
                }

                val onPressEnd: () -> Unit = {
                    // Only a press-and-hold session ends on release. A prompt that
                    // opened the mic by itself must survive an incidental tap,
                    // otherwise habitually pressing cuts off the answer being given.
                    if (isListening && listeningFromPress) {
                        earcons.micClosed()
                        voiceRecognizer?.stopListening()
                    }
                }

                // ── Wiring ──────────────────────────────────────────────────

                DisposableEffect(Unit) {
                    voiceRecognizer = VoiceRecognizer(
                        context = context,
                        onResult = { _, rawText, _ ->
                            listenWatchdog.value?.cancel()
                            isListening = false
                            onSpeech(rawText)
                        },
                        onError = { errCode, _ ->
                            listenWatchdog.value?.cancel()
                            isListening = false
                            lastHeard = ""
                            earcons.failure()
                            val message = when (errCode) {
                                "no_match", "timeout" -> "I didn't catch that."
                                "no_permission" -> "I need microphone access to hear you."
                                "network_error" -> "I couldn't reach the speech service. Check your internet."
                                // Worth naming precisely: the usual cause is a phone
                                // with no Google speech services, and no amount of
                                // retrying will fix it.
                                "unavailable" -> "Speech recognition isn't available on this phone. " +
                                        "Please install or enable Google speech services, then restart Netra."
                                "busy" -> "The microphone was busy. Try once more."
                                else -> "Something went wrong with the microphone."
                            }
                            // Re-ask rather than dropping the user out of the flow.
                            applyReply(AssistantReply(AssistantAction.UNKNOWN, speak = message))
                        }
                    )
                    onDispose {
                        voiceRecognizer?.destroy()
                        voiceRecognizer = null
                    }
                }

                DisposableEffect(Unit) {
                    if (LocationHelper.hasLocationPermission(context)) {
                        locationHelper.getLastLocation { loc -> if (loc != null) currentLocation = loc }
                        startIdleLocationTracking()
                    }
                    onDispose { locationHelper.stopLocationUpdates() }
                }

                DisposableEffect(Unit) {
                    ttsManager.onReadyCallback = {
                        ttsManager.speakGreetingAndMenu { requestAllPermissions() }
                    }
                    onDispose { ttsManager.onReadyCallback = null }
                }

                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                coroutineScope {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false)
                                        val longPressJob = launch {
                                            delay(LONG_PRESS_MS)
                                            onPressStart()
                                        }
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            if (event.changes.all { !it.pressed }) {
                                                longPressJob.cancel()
                                                onPressEnd()
                                                break
                                            }
                                        }
                                    }
                                }
                            }
                    ) {
                        when (currentScreen) {
                            null -> HomeScreen(
                                isListening = isListening,
                                onOptionSelected = ::selectOption,
                                onPressStart = onPressStart,
                                onPressEnd = onPressEnd,
                                modifier = Modifier.padding(innerPadding)
                            )

                            MenuOption.NAVIGATE -> NavigationScreen(
                                navState = navState,
                                onStop = { goHome("Navigation stopped. Main menu.") },
                                isListening = isListening,
                                isThinking = isThinking,
                                statusMessage = statusMessage.takeIf { !navState.isActive },
                                modifier = Modifier.padding(innerPadding)
                            )

                            MenuOption.WHATS_AROUND_ME -> CameraScreen(
                                onBack = { goHome("Main menu.") },
                                isListening = isListening,
                                isThinking = isThinking,
                                statusMessage = statusMessage,
                                modifier = Modifier.padding(innerPadding)
                            )

                            MenuOption.ASK_BLIND_ASSIST -> PlaceholderScreen(
                                title = "Ask Netra",
                                message = lastAnswer
                                    ?: "Press and hold anywhere, then ask your question.",
                                onBack = { goHome("Main menu.") },
                                isListening = isListening,
                                modifier = Modifier.padding(innerPadding)
                            )

                            MenuOption.SETTINGS -> PlaceholderScreen(
                                title = "Settings",
                                message = "Settings will be available here.",
                                onBack = { goHome("Main menu.") },
                                isListening = isListening,
                                modifier = Modifier.padding(innerPadding)
                            )

                            else -> {
                                currentScreen = null
                            }
                        }
                    }
                }
            }
        }
    }

    private fun triggerHapticFeedback() {
        try {
            val vibrator = getSystemService(android.os.Vibrator::class.java)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                vibrator?.vibrate(
                    android.os.VibrationEffect.createOneShot(
                        50,
                        android.os.VibrationEffect.DEFAULT_AMPLITUDE
                    )
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(50)
            }
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        aiScope.cancel()
        earcons.release()
        ttsManager.shutdown()
        voiceRecognizer?.destroy()
    }

    private companion object {
        /** Give up on auto-listening after this many unintelligible turns in a row. */
        const val MAX_FAILED_ATTEMPTS = 3

        val REQUIRED_PERMISSIONS = arrayOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CAMERA,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
    }
}

/**
 * Recognizes a short, unambiguous yes or no. Returns null for anything longer,
 * so "no, take me to Baneshwor instead" reaches Gemini and is understood as a
 * new destination rather than a bare rejection.
 */
private fun quickYesNo(raw: String): Boolean? {
    val words = raw.lowercase().split(Regex("[^a-z]+")).filter { it.isNotBlank() }
    if (words.isEmpty() || words.size > 2) return null
    if (words.any { it in NO_WORDS }) return false
    if (words.any { it in YES_WORDS }) return true
    return null
}
