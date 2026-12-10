package io.github.shikhasp.netra

import android.Manifest
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.ContactsContract
import android.provider.Settings
import android.telephony.SmsManager
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import io.github.shikhasp.netra.core.device.PhoneAnswers
import io.github.shikhasp.netra.core.device.PhoneQuestion
import io.github.shikhasp.netra.core.device.PhoneStatus
import io.github.shikhasp.netra.core.feedback.Earcons
import io.github.shikhasp.netra.core.feedback.Haptics
import io.github.shikhasp.netra.core.geo.Geo
import io.github.shikhasp.netra.core.geo.LatLon
import io.github.shikhasp.netra.core.location.HeadingProvider
import io.github.shikhasp.netra.core.location.LocationHelper
import io.github.shikhasp.netra.core.location.LocationMode
import io.github.shikhasp.netra.core.settings.NetraSettings
import io.github.shikhasp.netra.core.settings.Prefs
import io.github.shikhasp.netra.core.speech.MicRecorder
import io.github.shikhasp.netra.core.speech.SpokenUnits
import io.github.shikhasp.netra.core.speech.TtsManager
import io.github.shikhasp.netra.core.speech.VoiceRecognizer
import io.github.shikhasp.netra.feature.assistant.AnswerLength
import io.github.shikhasp.netra.feature.assistant.ChatTurn
import io.github.shikhasp.netra.feature.assistant.CommandProcessor
import io.github.shikhasp.netra.feature.assistant.FunctionGemmaManager
import io.github.shikhasp.netra.feature.assistant.GeminiAssistant
import io.github.shikhasp.netra.feature.calls.CallCommand
import io.github.shikhasp.netra.feature.calls.CallMatch
import io.github.shikhasp.netra.feature.calls.CallRequest
import io.github.shikhasp.netra.feature.calls.ContactMatcher
import io.github.shikhasp.netra.feature.calls.LearnedCalls
import io.github.shikhasp.netra.feature.calls.PhoneContact
import io.github.shikhasp.netra.feature.calls.PhoneContacts
import io.github.shikhasp.netra.feature.camera.FrameAnalyzer
import io.github.shikhasp.netra.feature.emergency.EmergencyContact
import io.github.shikhasp.netra.feature.emergency.EmergencyMessage
import io.github.shikhasp.netra.feature.emergency.EmergencyState
import io.github.shikhasp.netra.feature.home.MenuOption
import io.github.shikhasp.netra.feature.money.CurrencyClassifier
import io.github.shikhasp.netra.feature.money.FrameSaver
import io.github.shikhasp.netra.feature.money.MoneyReader
import io.github.shikhasp.netra.feature.money.NoteVoter
import io.github.shikhasp.netra.feature.money.Rupees
import io.github.shikhasp.netra.feature.navigation.Fix
import io.github.shikhasp.netra.feature.navigation.Gazetteer
import io.github.shikhasp.netra.feature.navigation.GeocodedPlace
import io.github.shikhasp.netra.feature.navigation.LearnedPlaces
import io.github.shikhasp.netra.feature.navigation.NavEvent
import io.github.shikhasp.netra.feature.navigation.NavigationEngine
import io.github.shikhasp.netra.feature.navigation.NavigationService
import io.github.shikhasp.netra.feature.navigation.NavigationState
import io.github.shikhasp.netra.feature.navigation.PlaceHint
import io.github.shikhasp.netra.feature.navigation.PlaceResolution
import io.github.shikhasp.netra.feature.navigation.PlaceResolver
import io.github.shikhasp.netra.feature.navigation.RoutingManager
import io.github.shikhasp.netra.feature.nearby.NearbyAnswer
import io.github.shikhasp.netra.feature.nearby.NearbyCategories
import io.github.shikhasp.netra.feature.nearby.NearbyPlace
import io.github.shikhasp.netra.feature.nearby.NearbySearch
import io.github.shikhasp.netra.feature.onboarding.OnboardingStep
import io.github.shikhasp.netra.feature.ownervoice.OwnerCheck
import io.github.shikhasp.netra.feature.ownervoice.OwnerVoice
import io.github.shikhasp.netra.feature.ownervoice.VoicePrint
import io.github.shikhasp.netra.feature.places.SavedPlace
import io.github.shikhasp.netra.feature.places.SavedPlaces
import io.github.shikhasp.netra.feature.plus.Khalti
import io.github.shikhasp.netra.feature.plus.KhaltiClient
import io.github.shikhasp.netra.feature.plus.NetraPlus
import io.github.shikhasp.netra.feature.plus.PlusDifferences
import io.github.shikhasp.netra.feature.plus.PlusStatus
import io.github.shikhasp.netra.feature.plus.statusLine
import io.github.shikhasp.netra.feature.settings.SettingsPage
import io.github.shikhasp.netra.feature.voice.Awaiting
import io.github.shikhasp.netra.feature.voice.EchoFilter
import io.github.shikhasp.netra.feature.voice.IntentRouter
import io.github.shikhasp.netra.feature.voice.RoutedIntent
import io.github.shikhasp.netra.feature.voice.RouterContext
import io.github.shikhasp.netra.feature.voice.VoiceIntent
import io.github.shikhasp.netra.feature.weather.WeatherReport
import io.github.shikhasp.netra.feature.weather.WeatherService
import io.github.shikhasp.netra.feature.weather.WeatherTime
import io.github.shikhasp.netra.feature.whereami.Landmark
import io.github.shikhasp.netra.feature.whereami.LandmarkCallouts
import io.github.shikhasp.netra.feature.whereami.NearbyLandmarks
import io.github.shikhasp.netra.feature.whereami.NominatimReverse
import io.github.shikhasp.netra.feature.whereami.Surroundings
import io.github.shikhasp.netra.feature.whereami.SurroundingsSearch
import io.github.shikhasp.netra.feature.whereami.WhereAmIAnswer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "Netra"

/**
 * Everything Netra does, in one place.
 *
 * This used to live inside the `setContent` lambda in MainActivity. Beyond
 * being untestable, every state read happened in the root composition scope, so
 * a single GPS fix — one or two a second while walking — invalidated the entire
 * tree including the camera preview. Holding the state here lets each screen
 * read only what it renders.
 */
class NetraController(
    context: Context,
    private val scope: CoroutineScope,
) {

    /**
     * True when TalkBack is driving the screen.
     *
     * Set from Compose, because users toggle TalkBack mid-session. It changes
     * what the spoken prompts tell people to do: under TalkBack the
     * press-and-hold gesture never reaches the app, so telling them to press
     * and hold would be sending them to a control that cannot work.
     */
    var screenReaderOn: Boolean = false

    private val app = context.applicationContext

    val prefs = Prefs(app)

    /** Theme, text size, feedback and the other choices made in Settings. */
    val settings = NetraSettings(prefs)
    val tts = TtsManager(app) { !settings.useAudio }
    private val earcons = Earcons { settings.soundCues }
    val haptics = Haptics(app) { settings.vibration }
    private val llm = FunctionGemmaManager(app)
    private val gemini = GeminiAssistant()
    private val phoneContacts = PhoneContacts(context)

    /** Starred contacts, for the recognizer to listen for. */
    private var contactHints: List<String> = emptyList()

    /** People Netra has asked "did you mean …?" about, best guess first. */
    private var pendingCalls: List<PhoneContact> = emptyList()

    /** How the name was heard for [pendingCalls], to learn from the answer. */
    private var pendingCallHeard: List<List<String>> = emptyList()

    private val learnedCalls by lazy { LearnedCalls(load = { prefs.learnedCalls }, save = { prefs.learnedCalls = it }) }
    private val commands = CommandProcessor(llm, prefs, gemini)
    private val plus = NetraPlus(load = { prefs.netraPlus }, save = { prefs.netraPlus = it })

    /** Which Settings page is open; null is the list of pages. */
    var settingsPage by mutableStateOf<SettingsPage?>(null)
        private set

    fun openSettingsPage(page: SettingsPage) {
        settingsPage = page
        say("${page.title}.", show = false)
    }

    /** Bumped when Netra Plus changes, so its screen redraws. */
    var plusVersion by mutableStateOf(0)
        private set

    /** Waiting for a yes or no about buying (true) or cancelling (false) Netra Plus. */
    private var pendingPlus: Boolean? = null

    /** Pays for Netra Plus. Without a key, Plus is a free demo. */
    private val khalti = KhaltiClient()

    /** Whether Netra Plus is paid for with Khalti, for the Plus screen. */
    val paysWithKhalti: Boolean get() = khalti.isConfigured

    /** True while a Khalti payment is being started or checked. */
    var khaltiBusy by mutableStateOf(false)
        private set

    /** The payment open on Khalti's page, until it is confirmed. */
    private var khaltiPidx: String? = null

    /** Payments already turned into Plus, so one can't count twice. */
    private val khaltiDone = mutableSetOf<String>()

    /** Opens Khalti's payment page at the given address. Set by MainActivity. */
    var onPayWithKhalti: ((String) -> Unit)? = null

    init {
        gemini.answerLength = AnswerLength.fromKey(prefs.answerLength)
        // Past the day's free online answers, questions are answered offline.
        commands.onlineAllowed = { plus.isPlus(today()) || plus.canAnswerOnline(today()) }
    }

    /** True when a Gemini API key was built in. */
    val onlineAiAvailable: Boolean get() = gemini.isConfigured
    var useOnlineAi by mutableStateOf(prefs.useOnlineAi)
        private set
    private val locationHelper = LocationHelper(app)
    private val heading = HeadingProvider(app)
    private val navEngine = NavigationEngine { prefs.headingGuidance }

    private var recognizer: VoiceRecognizer? = null

    init {
        // TalkBack already reads out a switch or slider as it changes, so a
        // second spoken confirmation would just talk over it.
        settings.onChanged = { message ->
            when {
                // Cut off anything still being said the moment Audio goes off.
                !settings.useAudio -> tts.stop()

                !screenReaderOn -> say(message, show = false)
            }
        }
    }

    // ── Observable state ─────────────────────────────────────────────────────

    /** The screen being shown; null is Home. */
    var currentScreen: MenuOption?
        get() = screenState
        private set(value) {
            // A message belongs to the screen it was said on. Without this,
            // Explore would show whatever was last said on Settings.
            if (value != screenState) statusMessage = null
            screenState = value
        }
    private var screenState by mutableStateOf<MenuOption?>(null)
    var isListening by mutableStateOf(false)
        private set
    var isThinking by mutableStateOf(false)
        private set

    /** Live transcription while the user is still speaking. */
    var partialText by mutableStateOf("")
        private set

    /** Last thing Netra said, mirrored on screen. */
    var statusMessage by mutableStateOf<String?>(null)
        private set

    /** The Ask Netra conversation, oldest first. */
    val conversation = mutableStateListOf<ChatTurn>()

    var lastAnswer by mutableStateOf<String?>(null)
        private set

    /** What the user asked, shown above the answer on the Ask Netra screen. */
    var lastQuestion by mutableStateOf<String?>(null)
        private set

    var navState by mutableStateOf(NavigationState())
        private set

    /** Human-readable place name for the current position. */
    var nearbyPlaceName by mutableStateOf<String?>(null)
        private set

    var permissionsRequested by mutableStateOf(false)
        private set

    /** Bumped whenever a permission may have changed, so screens re-check it. */
    var permissionsVersion by mutableStateOf(0)
        private set

    /** The place Netra is asking the user to confirm ("did you mean …?"). */
    var pendingDestination by mutableStateOf<String?>(null)
        private set

    /** Who to text when the user asks for help, or null if not set. */
    var emergencyContact by mutableStateOf(savedEmergencyContact())
        private set

    /** The "I need help" flow, while it is running. */
    var emergencyState by mutableStateOf<EmergencyState?>(null)
        private set

    /**
     * False while Netra is off screen (locked, or another app in front).
     * Guidance carries on, but the microphone can't be used, so prompts
     * don't open it.
     */
    var isInForeground = true
        private set

    fun onForegroundChanged(visible: Boolean) {
        isInForeground = visible
    }

    /** Tells Gemini who "call ..." can mean, so it never claims Netra can't call. */
    private fun shareContactWithGemini() {
        gemini.emergencyContactName = emergencyContact?.name
    }

    private var assistRequested = false

    /**
     * The phone's assist gesture (holding the power button) with Netra as the
     * digital assistant app: listen straight away.
     */
    fun onAssistRequested() {
        if (!started) {
            // Not running yet: greet() answers with "Yes?" instead of the welcome.
            assistRequested = true
            return
        }
        if (onboardingStep != null || isListening) return
        say("Yes?", show = false) { if (hasMic()) startListening(fromPress = false) }
    }

    /** True when Netra is the phone's digital assistant app (Android 10 and later). */
    fun isPhoneAssistant(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
        app.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true

    /**
     * Android's page for choosing the digital assistant app. Apps can't make
     * themselves the assistant; the user picks Netra (or Gemini again) there.
     */
    fun openAssistantSettings() {
        val explain = if (isPhoneAssistant()) {
            "To go back to Gemini, choose it as the digital assistant app on the next screen."
        } else {
            "On the next screen, choose Netra as the digital assistant app. Then hold the power button to talk to Netra. " +
                "You can switch back to Gemini there any time."
        }
        say(explain) {
            val intents = listOf(
                Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
                Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
                Intent(Settings.ACTION_SETTINGS)
            )
            val opened = intents.any { intent ->
                try {
                    app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    true
                } catch (e: ActivityNotFoundException) {
                    false
                }
            }
            if (!opened) say("I couldn't open Android settings on this phone.")
        }
    }

    /** Opens the contact picker; set by the activity. */
    var onPickContact: (() -> Unit)? = null

    /** The first-run setup step being shown, or null once setup is done. */
    var onboardingStep by mutableStateOf(if (settings.onboardingDone) null else OnboardingStep.WELCOME)
        private set

    /** True while Netra is waiting for a yes or no about [pendingDestination]. */
    val isConfirming: Boolean get() = awaiting == Awaiting.CONFIRM_DESTINATION

    // Settings are mirrored into Compose state so the settings screen updates
    // when they are changed by voice, not just by tapping a switch.
    var speechRate by mutableStateOf(prefs.speechRate)
        private set
    var useLlmFallback by mutableStateOf(prefs.useLlmFallback)
        private set
    var headingGuidance by mutableStateOf(prefs.headingGuidance)
        private set
    var landmarkCallouts by mutableStateOf(prefs.landmarkCallouts)
        private set
    var reduceNoise by mutableStateOf(prefs.reduceNoise)
        private set

    private val ownerVoice = OwnerVoice(app, prefs)

    /** "Only answer my voice" is on and a voice is set up. */
    var ownerVoiceOn by mutableStateOf(ownerVoice.isChecking)
        private set

    /** The owner has recorded their voice. */
    var ownerVoiceSetUp by mutableStateOf(ownerVoice.isSetUp)
        private set

    /** True while Netra is recording the owner's setup sentences; talking is paused. */
    var voiceSetupRunning by mutableStateOf(false)
        private set
    private var voiceSetupJob: Job? = null

    /** Turns in a row that didn't sound like the owner. */
    private var strangerTurns = 0

    /** Set when this phone's speech recognizer won't share its audio, so voices can't be checked. */
    var voiceCheckBlocked by mutableStateOf(false)
        private set
    var answerLength by mutableStateOf(AnswerLength.fromKey(prefs.answerLength))
        private set

    /** The voice in use, as shown on the settings screen. */
    var voiceName by mutableStateOf(tts.voiceName)
        private set

    /** Set while the phone's voice settings are open, so the voice reloads on return. */
    private var reloadVoiceOnResume = false

    /** Steps to the next installed voice and says a line in it. */
    fun nextVoice() {
        val label = tts.nextVoice()
        if (label == null) {
            say("This is the only English voice on your phone. More voices, in Settings, can add others.")
            return
        }
        voiceName = label
        // Said in the new voice, so the user hears what they picked.
        say("This is $label.")
    }

    /** Opens Android's text-to-speech settings, to install voices or change the engine. */
    fun openVoiceSettings() {
        say("Opening your phone's voice settings. Come back to Netra when you're done.") {
            reloadVoiceOnResume = true
            try {
                app.startActivity(Intent(TTS_SETTINGS_ACTION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: ActivityNotFoundException) {
                reloadVoiceOnResume = false
                say("I couldn't open the voice settings on this phone.")
            }
        }
    }

    /** Called when the app comes back to the foreground. */
    fun onResumed() {
        // The user may have changed a permission in Android settings.
        permissionsVersion++
        refreshContactHints()
        if (!reloadVoiceOnResume) return
        reloadVoiceOnResume = false
        tts.reload()
        tts.whenReady {
            voiceName = tts.voiceName
            say("This is how I sound now.")
        }
    }

    fun applySpeechRate(value: Float) {
        tts.speechRate = value
        speechRate = tts.speechRate
    }

    /** Called when the speed slider is let go, so the user hears the new speed. */
    fun previewSpeechRate() {
        // TalkBack reads the slider's new value itself.
        if (!screenReaderOn) say("This is how fast I'll speak.")
    }

    fun applyOnlineAi(value: Boolean) {
        prefs.useOnlineAi = value
        useOnlineAi = value
        say(
            if (value) {
                "Online answers on. When you're connected, I'll use Google Gemini for questions."
            } else {
                "Online answers off. Everything stays on your phone."
            },
            show = false
        )
    }

    fun applyLlmFallback(value: Boolean) {
        prefs.useLlmFallback = value
        useLlmFallback = value
        say(
            if (value) {
                "The language model is on. Unusual phrasing will work, but replies take longer."
            } else {
                "The language model is off. Replies are instant, but I'll only understand plain commands."
            }
        )
    }

    fun applyLandmarkCallouts(value: Boolean) {
        prefs.landmarkCallouts = value
        landmarkCallouts = value
        say(if (value) "I'll mention places as you pass them." else "I won't mention places as you pass them.")
    }

    fun applyAnswerLength(value: AnswerLength) {
        prefs.answerLength = value.name
        answerLength = value
        gemini.answerLength = value
        say(
            when (value) {
                AnswerLength.SHORT -> "Short answers. I'll keep them to a sentence or two."
                AnswerLength.NORMAL -> "Normal answers."
                AnswerLength.DETAILED -> "Detailed answers. I'll explain a bit more."
            }
        )
    }

    fun applyReduceNoise(value: Boolean) {
        prefs.reduceNoise = value
        reduceNoise = value
        say(
            if (value) {
                "Background noise reduction on. I'll clean up traffic and wind before listening."
            } else {
                "Background noise reduction off."
            }
        )
    }

    // ── Owner voice ─────────────────────────────────────────────────────────

    /** From Settings: switch "Only answer my voice", setting it up first if needed. */
    fun applyOwnerVoice(value: Boolean) {
        if (!value) {
            prefs.ownerVoiceCheck = false
            ownerVoiceOn = false
            say("Okay. I'll answer anyone who speaks. Your voice is still saved if you want it back.")
            return
        }
        if (!ownerVoice.isSetUp) {
            startVoiceSetup()
            return
        }
        prefs.ownerVoiceCheck = true
        ownerVoiceOn = true
        say("Okay. I'll only follow your voice.")
    }

    /** Answers "do you ignore other people's voices?". */
    private fun ownerVoiceStatus(): String = when {
        ownerVoiceOn && voiceCheckBlocked ->
            "I'd like to, but this phone's speech recognition won't let me hear your voice myself, " +
                "so for now I answer anyone."

        ownerVoiceOn ->
            "Yes. I know your voice, and I ignore other people talking near the phone. " +
                "If someone else gives me a command, I'll say it didn't sound like you. " +
                "Asking for emergency help always works, whoever says it. To turn this off, say answer everyone."

        ownerVoiceSetUp -> "Not right now. I know your voice, but I'm answering everyone. Say only answer my voice to turn the check on."

        else -> "Not yet. I answer anyone who speaks. Say learn my voice, and after that I'll only follow you."
    }

    /** Forgets the owner's voice altogether. */
    fun forgetOwnerVoice() {
        ownerVoice.forget()
        ownerVoiceOn = false
        ownerVoiceSetUp = false
        say("I've forgotten your voice. I'll answer anyone who speaks.")
    }

    /**
     * Records three sentences and keeps them as the owner's voice. Each one
     * is read out, then a beep, then Netra listens until the user pauses.
     */
    fun startVoiceSetup() {
        if (voiceSetupRunning) return
        if (!hasMic()) {
            say("I need microphone access to learn your voice. Please allow it.") {
                onRequestPermissions?.invoke(arrayOf(Manifest.permission.RECORD_AUDIO))
            }
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            say("Checking your voice needs Android 13 or newer, so it won't work on this phone.")
            return
        }
        if (!ownerVoice.isAvailable) {
            say("The voice model isn't in this copy of Netra, so I can't learn your voice yet.")
            return
        }
        cancelListening()
        voiceSetupRunning = true
        voiceSetupJob = scope.launch {
            try {
                runVoiceSetup()
            } finally {
                voiceSetupRunning = false
            }
        }
    }

    private suspend fun runVoiceSetup() {
        sayAndWait(
            "I'll learn your voice, so that I only follow you and not other people nearby. " +
                "I'll read out three sentences. After each beep, say the sentence back to me in your normal voice."
        )
        val embeddings = mutableListOf<FloatArray>()
        for ((index, sentence) in SETUP_SENTENCES.withIndex()) {
            var embedding: FloatArray? = null
            var tries = 0
            while (embedding == null && tries < SETUP_TRIES) {
                tries++
                sayAndWait(if (tries == 1) "Sentence ${index + 1}. $sentence" else "Once more. $sentence")
                delay(MIC_SETTLE_MS)
                earcons.micOpen()
                haptics.micOpen()
                val audio = MicRecorder.recordSentence()
                earcons.micClosed()
                embedding = audio?.let { withContext(Dispatchers.Default) { ownerVoice.setupEmbedding(it) } }
                if (embedding == null && tries < SETUP_TRIES) sayAndWait("I didn't hear enough of that.")
            }
            if (embedding == null) {
                say("I couldn't hear you clearly enough. Try again somewhere quieter. Your old setting hasn't changed.")
                return
            }
            embeddings += embedding
        }
        val print = VoicePrint(embeddings)
        val consistency = print.consistency()
        Log.d(TAG, "Voice setup: consistency ${"%.2f".format(consistency)}")
        if (consistency < OwnerCheck.MIN_CONSISTENCY) {
            say(
                "Those recordings didn't sound alike, maybe because of noise or someone else talking. " +
                    "Try again somewhere quieter. Your old setting hasn't changed."
            )
            return
        }
        ownerVoice.save(print)
        ownerVoiceSetUp = true
        ownerVoiceOn = true
        strangerTurns = 0
        haptics.confirm()
        say(
            "Done. I know your voice now, and I'll only follow you. " +
                "If someone else talks to me, I'll ignore them. " +
                "To change this, say answer everyone, or go to Settings, Ask Netra."
        )
    }

    /** Says [text] and returns once it has been spoken, or after a while if speech never reports back. */
    private suspend fun sayAndWait(text: String) {
        withTimeoutOrNull(SAY_TIMEOUT_MS) {
            suspendCancellableCoroutine { done ->
                say(text) { if (done.isActive) done.resume(Unit) }
            }
        }
    }

    /** Lets the turn through if it was the owner; otherwise says so and drops it. */
    private fun checkSpeaker(audio: ShortArray, candidates: List<String>, deliberate: Boolean) {
        scope.launch {
            val verdict = withContext(Dispatchers.Default) { ownerVoice.check(audio) }
            if (verdict != OwnerCheck.Verdict.STRANGER) {
                strangerTurns = 0
                releaseHeldSpeech()
                onSpeech(candidates, deliberate)
                return@launch
            }
            strangerTurns++
            Log.d(TAG, "Not the owner's voice, ignoring: $candidates")
            releaseHeldSpeech()
            haptics.error()
            say(
                if (strangerTurns < STRANGER_HINT_AFTER) {
                    "That didn't sound like your voice, so I ignored it. If it was you, say it again."
                } else {
                    "That didn't sound like you either. If I keep missing your voice, " +
                        "say learn my voice to record it again, or answer everyone to turn this off."
                }
            )
        }
    }

    fun applyHeadingGuidance(value: Boolean) {
        prefs.headingGuidance = value
        headingGuidance = value
        say(if (value) "Compass guidance on." else "Compass guidance off.")
    }

    // ── Internal state ───────────────────────────────────────────────────────

    private var awaiting by mutableStateOf(Awaiting.NOTHING)
    private var listeningFromPress = false
    private var listenWatchdog: Job? = null
    private var currentLocation: Location? = null
    private var addressFixedAt: Location? = null
    private var failedAttempts = 0
    private var thinkingFiller: Job? = null

    /** A place found but not yet confirmed ("did you mean …?"), and the fallbacks. */
    private var pendingPlace: GeocodedPlace? = null
    private var otherPlaces: List<GeocodedPlace> = emptyList()

    /** Every alternative the recognizer offered for the utterance being handled. */
    private var lastCandidates: List<String> = emptyList()

    /** How this user's pronunciation of places was heard, once they confirmed it. */
    private val learnedPlaces = LearnedPlaces(load = { prefs.learnedPlaces }, save = { prefs.learnedPlaces = it })
    private val savedPlaces = SavedPlaces(load = { prefs.savedPlaces }, save = { prefs.savedPlaces = it })

    /** The saved places, for the Settings list. */
    var savedPlaceList by mutableStateOf(savedPlaces.all)
        private set

    /** Reads notes on the Money screen; null until the note model has loaded. */
    var moneyReader by mutableStateOf<FrameAnalyzer?>(null)
        private set

    /** Whether currency.tflite has been added to the app at all. */
    val moneyModelInstalled: Boolean by lazy { CurrencyClassifier.isInstalled(app) }

    /** The note the Money screen read last, shown there in large type. */
    var lastNote by mutableStateOf<String?>(null)
        private set

    /** The camera light, on the Money screen. */
    var moneyLight by mutableStateOf(false)
        private set
    private var moneyHasLight = false
    private var currency: CurrencyClassifier? = null

    /** The last "what's nearby?" list, so "take me to" one of them goes to exactly that one. */
    private var listedLandmarks: List<Landmark> = emptyList()
    private val callouts = LandmarkCallouts()

    /** Every way the recognizer heard the destination currently being looked up. */
    private var placeAlternatives: List<String> = emptyList()

    private val placeResolver = PlaceResolver(
        search = { query, near -> RoutingManager.searchPlaces(query, near) },
        learned = learnedPlaces::find,
        suggest = { alternatives ->
            if (prefs.useOnlineAi && gemini.isConfigured) {
                gemini.suggestPlaces(alternatives, nearbyPlaceName)?.map { PlaceHint(it.name, it.area, it.search) }
            } else {
                null
            }
        }
    )
    private var routeJob: Job? = null

    private var started = false
    private var greeted = false
    private var echoRetries = 0

    /** Speech that arrived while the microphone was open; see [say]. */
    private data class Held(val text: String, val tag: String?, val andThen: (() -> Unit)?)
    private val heldSpeech = mutableListOf<Held>()

    /** Called when the app needs permissions it does not have. */
    var onRequestPermissions: ((Array<String>) -> Unit)? = null

    // ── Lifecycle ────────────────────────────────────────────────────────────

    fun start() {
        started = true
        shareContactWithGemini()
        refreshContactHints()
        recognizer = VoiceRecognizer(
            context = app,
            onResult = { candidates ->
                listenWatchdog?.cancel()
                val deliberate = listeningFromPress
                isListening = false
                partialText = ""
                if (!deliberate && isOwnVoice(candidates)) {
                    // Heard itself: listen again quietly rather than treat
                    // Netra's own words as a command. Once only, so a stuck
                    // loop is impossible.
                    echoRetries++
                    startListening(fromPress = false)
                    return@VoiceRecognizer
                }
                echoRetries = 0
                val audio = recognizer?.lastTurnAudio()
                if (ownerVoice.isChecking && audio != null && candidates.none(IntentRouter::isEmergency)) {
                    checkSpeaker(audio, candidates, deliberate)
                } else {
                    releaseHeldSpeech()
                    onSpeech(candidates, deliberate)
                    if (ownerVoice.isChecking && recognizer?.canUseOwnAudio == false && !voiceCheckBlocked) {
                        voiceCheckBlocked = true
                        say(
                            "By the way, this phone's speech recognition won't let me hear your voice myself, " +
                                "so I can't check who is speaking. I'll answer anyone for now.",
                            flush = false
                        )
                    }
                }
            },
            onError = { code, _ ->
                listenWatchdog?.cancel()
                isListening = false
                partialText = ""
                releaseHeldSpeech()
                onRecognitionError(code)
            },
            onPartial = { text -> partialText = text },
            reduceNoise = { prefs.reduceNoise },
            keepAudio = { ownerVoice.isChecking }
        )

        tts.whenReady {
            voiceName = tts.voiceName
            if (started && !greeted) {
                greeted = true
                greet()
            }
        }

        // After a rotation a route may already be running: leave its GPS alone.
        if (LocationHelper.hasLocationPermission(app) && !navState.isActive) beginIdleTracking()
        if (heading.hasCompass) heading.start()
    }

    fun stop() {
        started = false
        listenWatchdog?.cancel()
        thinkingFiller?.cancel()
        recognizer?.destroy()
        recognizer = null
        isListening = false
        // The activity is going away (rotation, or Android reclaiming memory),
        // but this controller lives on in the ViewModel. A route in progress
        // must keep its GPS, or guidance would silently stop mid-walk.
        if (!navState.isActive) {
            locationHelper.stopLocationUpdates()
            heading.stop()
        }
    }

    /**
     * Welcomes the user, then opens the microphone.
     *
     * If a permission dialog has to appear, the microphone waits for the answer
     * (see [onPermissionsResult]) instead of opening underneath the dialog.
     */
    private fun greet() {
        if (onboardingStep != null) {
            speakOnboardingStep()
            return
        }
        // Opened with the assist gesture: the user wants to talk, not hear the welcome.
        if (assistRequested) {
            assistRequested = false
            say("Yes?", show = false) {
                val dialogShown = requestMissingPermissions()
                if (!dialogShown && hasMic()) startListening(fromPress = false)
            }
            return
        }
        tts.speakGreeting(talkHint()) {
            val dialogShown = requestMissingPermissions()
            if (!dialogShown && hasMic()) startListening(fromPress = false)
        }
    }

    /**
     * Debug builds only: handles [candidates] as if the recognizer had heard
     * them, so flows can be exercised end to end from adb without speaking.
     * See MainActivity for the broadcast that calls this.
     */
    fun simulateSpeech(candidates: List<String>) {
        if (!BuildConfig.DEBUG) return
        onSpeech(candidates, deliberate = true)
    }

    private fun isOwnVoice(candidates: List<String>): Boolean {
        val top = candidates.firstOrNull() ?: return false
        if (echoRetries >= 1 || !EchoFilter.isEcho(top, tts.recentlySpoken)) return false
        Log.w(TAG, "Ignoring what sounds like Netra's own voice: '$top'")
        return true
    }

    fun shutdown() {
        stopPocketGuidance()
        locationHelper.stopLocationUpdates()
        stop()
        tts.shutdown()
        earcons.release()
        llm.shutdown()
        currency?.close()
        voiceSetupJob?.cancel()
        ownerVoice.close()
    }

    /** How to tell the user to start talking, given how they drive the screen. */
    private fun talkHint(): String = if (screenReaderOn) "Use the Talk to Netra button." else "Press and hold anywhere to talk."

    // ── Speaking ─────────────────────────────────────────────────────────────

    /**
     * Says something that needs no reply.
     *
     * Never speaks into an open microphone — the recognizer would transcribe
     * it. Route guidance takes priority over a microphone that opened by
     * itself; anything else waits until the user has finished.
     */
    fun say(
        text: String,
        flush: Boolean = true,
        tag: String? = null,
        /** False for lines that only make sense spoken, like "Bold text on". */
        show: Boolean = true,
        andThen: (() -> Unit)? = null,
    ) {
        // Shown as well as spoken, so someone with Audio off, or in a noisy
        // street, can read what Netra said.
        if (show) statusMessage = text
        if (isListening) {
            if (!listeningFromPress && tag == TtsManager.TAG_NAV) {
                cancelListening()
            } else {
                heldSpeech += Held(text, tag, andThen)
                return
            }
        }
        tts.speak(text, flush = flush, tag = tag, onComplete = andThen)
    }

    private fun releaseHeldSpeech() {
        if (heldSpeech.isEmpty()) return
        val items = heldSpeech.toList()
        heldSpeech.clear()
        items.forEach { tts.speak(it.text, flush = false, tag = it.tag, onComplete = it.andThen) }
    }

    /** Asks a question, then opens the microphone so the user knows it is their turn. */
    private fun ask(text: String, next: Awaiting, show: Boolean = true) {
        awaiting = next
        say(text, flush = true, show = show) {
            scope.launch {
                delay(MIC_SETTLE_MS)
                // Something else may have started talking meanwhile; do not
                // cut it off, and do not listen over it.
                if (!tts.isSpeaking) startListening(fromPress = false)
            }
        }
    }

    // ── Listening ────────────────────────────────────────────────────────────

    private fun hasMic() = ContextCompat.checkSelfPermission(
        app,
        Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    fun onPressStart() {
        // Holding the screen on the welcome page skips setup and goes
        // straight to talking, for people who can't see the buttons.
        if (onboardingStep != null) finishOnboarding(announce = false)
        // Netra is recording the owner's voice; a press would talk over it.
        if (voiceSetupRunning) return
        if (!hasMic()) {
            say("Netra needs microphone access to hear you. Please allow it.") {
                onRequestPermissions?.invoke(arrayOf(Manifest.permission.RECORD_AUDIO))
            }
            return
        }
        startListening(fromPress = true)
    }

    fun onPressEnd() {
        // Only a press-and-hold session ends on release. A prompt that opened the
        // mic by itself must survive an incidental tap, otherwise habitually
        // pressing cuts off the answer being given.
        if (isListening && listeningFromPress) {
            earcons.micClosed()
            recognizer?.stopListening()
        }
    }

    /** The explicit microphone button, used when TalkBack owns the touch screen. */
    fun toggleListening() {
        if (isListening) {
            earcons.micClosed()
            recognizer?.stopListening()
        } else {
            onPressStart()
        }
    }

    /** @param quick open at once, for a yes or no: no pause between the beep and listening. */
    private fun startListening(fromPress: Boolean, quick: Boolean = false) {
        if (!hasMic()) return
        // Android doesn't let a background app use the microphone; trying
        // would only produce an error message in the user's pocket.
        if (!isInForeground && !fromPress) return

        if (isListening) {
            // A prompt already opened the mic, but the user pressed anyway out of
            // habit. Hand the session over so their words are captured from the
            // beginning and releasing the finger ends the turn as they expect.
            if (fromPress && !listeningFromPress) {
                listeningFromPress = true
                haptics.micOpen()
                recognizer?.restart()
            }
            return
        }

        tts.stop()
        haptics.micOpen()
        listeningFromPress = fromPress
        isListening = true
        partialText = ""

        listenWatchdog?.cancel()
        listenWatchdog = scope.launch {
            delay(LISTEN_WATCHDOG_MS)
            if (isListening) {
                Log.w(TAG, "Recognizer never returned; releasing the microphone")
                isListening = false
                recognizer?.cancel()
                say("I stopped listening. ${talkHint()}")
            }
        }

        val hints = recognizerHints()
        if (fromPress) {
            // The press itself is the cue and the user is already speaking; any
            // delay here clips the first syllable.
            recognizer?.startListening(hints)
        } else if (quick) {
            earcons.micOpen()
            recognizer?.startListening(hints)
        } else {
            earcons.micOpen()
            scope.launch {
                delay(EARCON_GAP_MS)
                if (isListening) recognizer?.startListening(hints)
            }
        }
    }

    private fun cancelListening() {
        listenWatchdog?.cancel()
        isListening = false
        partialText = ""
        recognizer?.cancel()
    }

    /**
     * Words to bias recognition towards. Kathmandu place names are what the
     * recognizer gets wrong most, so they are always included; confirmation
     * words are added when the app has just asked a yes/no question.
     */
    private fun recognizerHints(): List<String> {
        // Waiting for "yes" or "call": only those, so nothing else is favoured
        // over the short word the recognizer most often misses.
        if (pendingCalls.isNotEmpty() || (afterHelp() && currentScreen == MenuOption.EMERGENCY)) return REPLY_HINTS
        val confirming = awaiting == Awaiting.CONFIRM_DESTINATION
        val base = if (confirming) listOf("yes", "no") else COMMAND_HINTS
        // The user's own people and places first, so they survive the recognizer's cap.
        val people = listOfNotNull(emergencyContact?.name) + contactHints
        val own = savedPlaceList.map { it.name } + learnedPlaces.names
        return (base + people + own + Gazetteer.recognizerHints).distinct().take(MAX_HINTS)
    }

    private fun onRecognitionError(code: String) {
        haptics.error()
        earcons.failure()
        val message = when (code) {
            "no_match", "timeout" -> "I didn't catch that."

            "no_permission" -> "I need microphone access to hear you."

            "network_error" ->
                "I couldn't reach the speech service, and there's no " +
                    "offline language pack on this phone."

            "unavailable" ->
                "Speech recognition isn't available on this phone. " +
                    "Please install or enable Google speech services, then restart Netra."

            "busy" -> "The microphone was busy. Try once more."

            "audio_error" -> "I couldn't use the microphone. Another app may be using it. Close it and try again."

            "language_unavailable" ->
                "English speech recognition isn't available right now. Check your internet connection, then try again."

            "service_error", "client_error" -> "The speech service stopped. Try once more."

            else -> "Something went wrong with the microphone."
        }
        reprompt(message)
        // The code on screen, so a problem can be reported precisely.
        statusMessage = "${statusMessage ?: message} (speech error: $code)"
    }

    // ── Understanding ────────────────────────────────────────────────────────

    private fun routerContext() = RouterContext(
        awaiting = awaiting,
        isNavigating = navState.isActive,
        pendingDestination = pendingDestination,
        savedPlaces = savedPlaceList.map { it.name.lowercase() }.toSet()
    )

    private fun onSpeech(candidates: List<String>, deliberate: Boolean) {
        if (candidates.isEmpty()) {
            reprompt("I didn't hear anything.")
            return
        }
        Log.d(TAG, "heard: $candidates (awaiting=$awaiting)")
        lastCandidates = candidates

        // "Yes" or "no" to "do you want to get Netra Plus?".
        pendingPlus?.let { buying ->
            pendingPlus = null
            when (candidates.take(3).firstNotNullOfOrNull { IntentRouter.yesOrNo(it) }) {
                true -> {
                    if (buying) buyPlus() else cancelPlus()
                    return
                }

                false -> {
                    say("Okay, nothing has changed.")
                    return
                }

                null -> Unit
            }
        }

        // "Yes" or "no" to "did you mean Biru Thapa?".
        if (pendingCalls.isNotEmpty() && answerPendingCall(candidates)) return
        pendingCalls = emptyList()

        // "Call Biru", or just "call" once a help message has gone out. Handled
        // here, before anything else, so it never waits on Gemini.
        val call = CallRequest.parse(candidates, afterHelp())
        if (call != null) {
            handleCall(call) { route(candidates, deliberate) }
            return
        }
        route(candidates, deliberate)
    }

    private fun route(candidates: List<String>, deliberate: Boolean) {
        scope.launch {
            // Only show the thinking state if the rules could not settle it fast,
            // which is the overwhelming majority of the time.
            thinkingFiller = launch {
                delay(THINKING_FILLER_MS)
                isThinking = true
                statusMessage = "Thinking…"
                waitingCue("One moment.", alreadyWaitedMs = THINKING_FILLER_MS)
            }
            val routed = commands.process(candidates, routerContext())
            thinkingFiller?.cancel()
            isThinking = false
            handleIntent(routed, deliberate)
        }
    }

    /**
     * @param deliberate true when the user pressed to talk, rather than the
     *   microphone having opened itself after a prompt. A mic that opens on its
     *   own hears the room, and testing turned up ambient noise resolving to
     *   confident commands like "navigate" and "settings" with nobody speaking.
     *   Acting on that is harmless for reading the menu and not at all harmless
     *   for setting off on a route, so an overheard destination is confirmed
     *   first while a pressed one goes straight through.
     */
    private fun handleIntent(routed: RoutedIntent, deliberate: Boolean = true) {
        Log.d(TAG, "intent=${routed.intent} dest=${routed.destination} conf=${routed.confidence}")
        // During the help countdown only cancel or send-now count.
        if (emergencyState is EmergencyState.Countdown) {
            val words = IntentRouter.tokenize(routed.transcript).toSet()
            when {
                routed.intent in CANCEL_INTENTS || words.any { it in CANCEL_WORDS } -> cancelEmergency()
                routed.intent == VoiceIntent.CONFIRM_YES || "send" in words -> sendEmergencyNow()
            }
            return
        }
        if (routed.intent != VoiceIntent.UNKNOWN) {
            failedAttempts = 0
            haptics.confirm()
        }

        when (routed.intent) {
            VoiceIntent.NAVIGATE -> {
                val destination = routed.destination
                if (destination.isNullOrBlank()) {
                    currentScreen = MenuOption.NAVIGATE
                    // The screen's heading already asks this.
                    ask("Where do you want to go?", Awaiting.DESTINATION, show = false)
                } else {
                    // Computed before anything changes [awaiting], so every
                    // alternative is read the way the chosen one was.
                    val alternatives = destinationAlternatives(destination)
                    findPlace(
                        spoken = destination,
                        alternatives = alternatives,
                        mustConfirm = !(deliberate || awaiting == Awaiting.DESTINATION)
                    )
                }
            }

            VoiceIntent.CONFIRM_YES -> {
                val place = pendingPlace
                val destination = pendingDestination
                clearPendingPlace()
                when {
                    place != null -> {
                        // Next time it's heard the same way, go straight there.
                        learnedPlaces.remember(placeAlternatives, place)
                        goTo(place)
                    }

                    !destination.isNullOrBlank() -> findPlace(destination, listOf(destination), mustConfirm = false)

                    else -> ask("Where do you want to go?", Awaiting.DESTINATION, show = false)
                }
            }

            VoiceIntent.CONFIRM_NO -> {
                val next = otherPlaces.firstOrNull()
                if (pendingPlace != null && next != null) {
                    // "No" to one branch of a shop: offer the next nearest
                    // before making the user say the name again.
                    offerPlace(next, otherPlaces.drop(1), prefix = "How about")
                } else {
                    clearPendingPlace()
                    stopNavigation()
                    currentScreen = MenuOption.NAVIGATE
                    ask(
                        "Okay. Where do you want to go? Saying a well known place nearby helps.",
                        Awaiting.DESTINATION
                    )
                }
            }

            VoiceIntent.STOP_NAVIGATION -> {
                stopNavigation()
                goHome("Navigation stopped.")
            }

            VoiceIntent.HOME -> goHome()

            VoiceIntent.WHATS_AROUND_ME -> {
                currentScreen = MenuOption.WHATS_AROUND_ME
                awaiting = Awaiting.NOTHING
                say(
                    "The camera is on. I can't describe obstacles yet, that's still " +
                        "being built. Say main menu to go back."
                )
            }

            VoiceIntent.SETTINGS -> {
                currentScreen = MenuOption.SETTINGS
                settingsPage = null
                awaiting = Awaiting.NOTHING
                say("Settings. You can tell me to speak faster or slower.")
            }

            VoiceIntent.REPEAT_MENU -> {
                awaiting = Awaiting.NOTHING
                tts.speakMenu(talkHint = talkHint())
            }

            VoiceIntent.REPEAT_LAST -> {
                val last = tts.lastSpoken
                if (last.isNullOrBlank()) {
                    say("I haven't said anything yet.")
                } else {
                    say(last)
                }
            }

            VoiceIntent.WHERE_AM_I -> answerWhereAmI()

            VoiceIntent.HOW_FAR -> say(navEngine.progressAnswer(navState))

            VoiceIntent.NEXT_TURN -> say(navEngine.nextTurnAnswer(navState))

            VoiceIntent.TIME -> say(commands.spokenTime())

            VoiceIntent.DATE -> say(commands.spokenDate())

            VoiceIntent.SPEAK_FASTER -> changeRate(+RATE_STEP)

            VoiceIntent.SPEAK_SLOWER -> changeRate(-RATE_STEP)

            VoiceIntent.SET_RATE -> {
                val percent = routed.number ?: 100
                applySpeechRate(percent / 100f)
                say("Speaking at ${(tts.speechRate * 100).toInt()} percent.")
            }

            VoiceIntent.CHANGE_VOICE -> nextVoice()

            VoiceIntent.ANSWER_LENGTH -> applyAnswerLength(AnswerLength.fromKey(routed.destination))

            VoiceIntent.ASK -> answerQuestion(routed.question ?: routed.transcript)

            VoiceIntent.EMERGENCY -> startEmergency()

            VoiceIntent.PHONE_STATUS -> tellPhoneStatus(routed.destination.orEmpty(), routed.transcript)

            VoiceIntent.NEW_CONVERSATION -> newConversation()

            VoiceIntent.CALL_CONTACT -> {
                // Gemini puts the name, if any, in destination.
                val command = CallRequest.parse(listOf("call ${routed.destination.orEmpty()}"))
                handleCall(command ?: CallCommand.EmergencyContact) {}
            }

            VoiceIntent.NEARBY_LANDMARKS -> answerNearbyLandmarks()

            VoiceIntent.SAVE_PLACE -> savePlace(routed.destination)

            VoiceIntent.SAVED_PLACES -> {
                if (!navState.isActive) currentScreen = MenuOption.SAVED_PLACES
                listSavedPlaces()
            }

            VoiceIntent.DELETE_SAVED_PLACE -> deleteSavedPlace(routed.destination)

            VoiceIntent.MONEY -> openMoney()

            VoiceIntent.NETRA_PLUS -> offerPlus()

            VoiceIntent.PLUS_STATUS -> say(statusLine(plusStatus()))

            VoiceIntent.PLUS_DIFFERENCE -> {
                currentScreen = MenuOption.PLUS
                say(PlusDifferences.spoken(plusStatus().isPlus))
            }

            VoiceIntent.CANCEL_PLUS -> offerCancelPlus()

            VoiceIntent.OWNER_VOICE_SETUP -> startVoiceSetup()

            VoiceIntent.OWNER_VOICE_ON -> applyOwnerVoice(true)

            VoiceIntent.OWNER_VOICE_OFF -> applyOwnerVoice(false)

            VoiceIntent.OWNER_VOICE_STATUS -> say(ownerVoiceStatus())

            VoiceIntent.WEATHER -> tellWeather(routed.transcript.ifBlank { "What's the weather?" })

            VoiceIntent.FIND_NEARBY -> findNearby(routed.destination.orEmpty(), routed.transcript.ifBlank { routed.destination.orEmpty() })

            VoiceIntent.CHAT -> {
                val reply = routed.reply ?: "Hello!"
                // Gemini answered a question in the same call that worked out
                // what it was. Show it on Ask Netra like any other answer.
                // Small talk ("hello", "thanks") carries no question and stays
                // on the screen the user is on.
                val asked = routed.question
                if (asked != null) {
                    countOnlineAnswer()
                    if (!navState.isActive) currentScreen = MenuOption.ASK_NETRA
                    awaiting = Awaiting.NOTHING
                    lastQuestion = asked
                    lastAnswer = reply
                    startTurn(asked)
                    finishTurn(reply)
                }
                say(reply)
            }

            // On the Ask Netra screen the natural next thing is another
            // question, often a bare word: "apple".
            VoiceIntent.UNKNOWN if currentScreen == MenuOption.ASK_NETRA &&
                routed.transcript.isNotBlank() -> {
                val words = IntentRouter.tokenize(routed.transcript).size
                answerQuestion(if (words <= 3) "what is ${routed.transcript}" else routed.transcript)
            }

            VoiceIntent.UNKNOWN -> {
                haptics.error()
                earcons.failure()
                val heard = routed.transcript.takeIf { it.isNotBlank() }
                reprompt(
                    if (heard != null) {
                        "I heard, $heard. I can give you directions, tell you where you are, or answer a question."
                    } else {
                        "I didn't catch that."
                    }
                )
            }
        }
    }

    /**
     * Re-asks whatever the app was waiting for, rather than dropping the user
     * out of the flow — but gives up after a few tries so a broken microphone
     * cannot trap someone in a loop they cannot escape.
     */
    private fun reprompt(message: String) {
        failedAttempts++
        if (failedAttempts >= MAX_FAILED_ATTEMPTS) {
            failedAttempts = 0
            awaiting = Awaiting.NOTHING
            pendingCalls = emptyList()
            say("$message I'm having trouble hearing you. ${talkHint()}")
            return
        }
        // Just texted the emergency contact: offer the call again rather than
        // drop it and leave the user to find the screen.
        val contact = emergencyContact
        if (afterHelp() && currentScreen == MenuOption.EMERGENCY && contact != null) {
            offerCall("$message Say call, and I'll phone ${contact.name}.")
            return
        }
        // Still waiting for yes or no to "did you mean Mamu?": ask again,
        // rather than drop the call and leave the user to start over.
        if (pendingCalls.isNotEmpty()) {
            confirmCall(pendingCalls, lead = "Sorry, I missed that. Wait for the beep. ")
            return
        }
        when (awaiting) {
            Awaiting.DESTINATION -> ask("$message Where do you want to go?", Awaiting.DESTINATION)

            Awaiting.CONFIRM_DESTINATION -> ask(
                "$message Say yes to go to ${pendingDestination ?: "there"}, or no to pick somewhere else.",
                Awaiting.CONFIRM_DESTINATION
            )

            Awaiting.QUESTION -> ask("$message What would you like to know?", Awaiting.QUESTION)

            Awaiting.PLACE_NAME -> ask("$message What should I call this place?", Awaiting.PLACE_NAME)

            Awaiting.NOTHING -> say("$message ${talkHint()}")
        }
    }

    private fun changeRate(delta: Float) {
        val next = (tts.speechRate + delta).coerceIn(TtsManager.MIN_RATE, TtsManager.MAX_RATE)
        applySpeechRate(next)
        say("Speaking at ${(next * 100).toInt()} percent.")
    }

    private var whereAmIJob: Job? = null

    /**
     * "Where am I?": a fresh, precise GPS fix (not the cheap background one),
     * then the street or corner, the nearest landmarks with distance and
     * direction, the neighbourhood, and how accurate it is.
     */
    private fun answerWhereAmI() {
        if (!preciseLocationReady()) return
        whereAmIJob?.cancel()
        whereAmIJob = scope.launch { describeWhereIAm() }
    }

    /** True if a precise position can be had; otherwise says what's missing and asks for it. */
    private fun preciseLocationReady(): Boolean {
        when {
            !LocationHelper.hasLocationPermission(app) ->
                say("I need location access for that.") {
                    requestPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                }

            // Android lets people allow only "approximate" location, which can
            // be hundreds of metres out: useless for someone who can't look around.
            !LocationHelper.hasPreciseLocationPermission(app) ->
                say(
                    "Netra only has your approximate location, which can be hundreds of metres out. " +
                        "Please allow precise location on the next screen."
                ) { requestPermission(Manifest.permission.ACCESS_FINE_LOCATION) }

            !LocationHelper.isLocationEnabled(app) ->
                say("Location is switched off on your phone. Turn it on in quick settings, then ask again.")

            else -> return true
        }
        return false
    }

    /** A precise fix, saying "getting a precise fix" only if it takes a while. */
    private suspend fun preciseFix(timeoutMs: Long = WHERE_FIX_TIMEOUT_MS): Location? {
        val slow = scope.launch {
            delay(WHERE_SLOW_MS)
            say("Getting a precise fix.")
        }
        return try {
            locationHelper.awaitPreciseFix(PRECISE_ACCURACY_M, timeoutMs)
        } finally {
            slow.cancel()
        }
    }

    // ── Landmarks nearby ─────────────────────────────────────────────────────

    /** "What's nearby?": the closest named places with distance and direction. */
    private fun answerNearbyLandmarks() {
        if (!preciseLocationReady()) return
        awaiting = Awaiting.NOTHING
        whereAmIJob?.cancel()
        whereAmIJob = scope.launch {
            val fix = preciseFix(LANDMARKS_FIX_TIMEOUT_MS) ?: currentLocation
            if (fix == null) {
                say("I can't get your position. Step outside or near a window, then ask again.")
                return@launch
            }
            currentLocation = fix
            val here = LatLon(fix.latitude, fix.longitude)
            val map = surroundingsNear(here) ?: SurroundingsSearch.around(here, SurroundingsSearch.LIST, LANDMARKS_MAP_TIMEOUT_MS)
            val landmarks = (map?.landmarks ?: listOfNotNull(NominatimReverse.lookup(here)?.place)) + savedAsLandmarks()
            if (map == null && landmarks.isEmpty()) {
                say("I couldn't reach the map just now. Try again in a moment.")
                return@launch
            }
            listedLandmarks = NearbyLandmarks.closest(here, landmarks)
            say(NearbyLandmarks.describe(here, heading.heading(), landmarks, SpokenUnits::formatDistance))
        }
    }

    // ── Saved places ─────────────────────────────────────────────────────────

    /** "Save this place as home": saves where the user is standing, precisely. */
    private fun savePlace(rawName: String?) {
        val name = rawName?.let(SavedPlaces::cleanName)
        if (name == null) {
            ask("What should I call this place?", Awaiting.PLACE_NAME)
            return
        }
        awaiting = Awaiting.NOTHING
        if (!preciseLocationReady()) return
        whereAmIJob?.cancel()
        whereAmIJob = scope.launch {
            val fix = preciseFix()
            if (fix == null) {
                say("I can't get your position to save it. Step outside or near a window, then try again.")
                return@launch
            }
            val accuracy = fix.takeIf { it.hasAccuracy() }?.accuracy
            val (place, replaced) = savedPlaces.put(name, LatLon(fix.latitude, fix.longitude), accuracy) ?: return@launch
            savedPlaceList = savedPlaces.all
            val weak = accuracy?.takeIf { it > SAVE_WEAK_FIX_M }?.let {
                " The GPS was weak, about ${SpokenUnits.formatDistance(it.toDouble())} out, so it may be a little off. " +
                    "Save it again outdoors to make it exact."
            }.orEmpty()
            val verb = if (replaced) "Updated" else "Saved"
            say("$verb ${place.name}. Say take me to ${place.name} to come back here.$weak")
        }
    }

    private fun listSavedPlaces() {
        awaiting = Awaiting.NOTHING
        val places = savedPlaceList
        if (places.isEmpty()) {
            say("You haven't saved any places yet. Stand somewhere and say: save this place as home.")
            return
        }
        val here = currentLocation?.let { LatLon(it.latitude, it.longitude) }
        val items = places.map { place ->
            here?.let { "${place.name}, ${SpokenUnits.formatDistance(Geo.distance(it, place.at))} away" } ?: place.name
        }
        val count = if (places.size == 1) "one place" else "${places.size} places"
        say("You've saved $count: ${items.joinToString("; ")}. Say take me to, and a name.")
    }

    private fun deleteSavedPlace(rawName: String?) {
        awaiting = Awaiting.NOTHING
        if (rawName.isNullOrBlank()) {
            say("Which place? Say delete the saved place, and its name.")
            return
        }
        val removed = savedPlaces.remove(rawName)
        savedPlaceList = savedPlaces.all
        say(removed?.let { "Deleted ${it.name}." } ?: "I don't have a saved place called ${SavedPlaces.cleanName(rawName) ?: rawName}.")
    }

    /** The Delete button next to a saved place in Settings or on Saved places. */
    fun removeSavedPlace(place: SavedPlace) {
        deleteSavedPlace(place.name)
    }

    /** "Save where I am" on Saved places: asks for a name by voice. */
    fun startSavingPlace() {
        savePlace(null)
    }

    /** A name typed on Saved places. */
    fun savePlaceNamed(name: String) {
        savePlace(name)
    }

    fun goToSavedPlace(place: SavedPlace) {
        goTo(GeocodedPlace(lat = place.at.lat, lon = place.at.lon, displayName = place.name, name = place.name))
    }

    /** "1.2 kilometers away" for the Saved places list, when the position is known. */
    fun distanceToSavedPlace(place: SavedPlace): String? = currentLocation?.let {
        SpokenUnits.formatDistance(Geo.distance(LatLon(it.latitude, it.longitude), place.at)) + " away"
    }

    /** "Landmarks nearby" on Explore. */
    fun landmarksNearby() {
        answerNearbyLandmarks()
    }

    /** Saved places as landmarks: "Home, a saved place, 40 meters on your left". */
    private fun savedAsLandmarks(): List<Landmark> = savedPlaceList.map { Landmark(it.name, it.at, kind = SAVED_PLACE_KIND) }

    private suspend fun describeWhereIAm() {
        // Only mentioned if the GPS is slow, which it is indoors or just after unlocking.
        val slow = scope.launch {
            delay(WHERE_SLOW_MS)
            say("Getting a precise fix.")
        }
        val fix = locationHelper.awaitPreciseFix(PRECISE_ACCURACY_M, WHERE_FIX_TIMEOUT_MS)
        slow.cancel()
        if (fix == null) {
            say("I can't get your position. Step outside or near a window, then ask again.")
            return
        }
        currentLocation = fix
        val here = LatLon(fix.latitude, fix.longitude)
        val accuracy = fix.takeIf { it.hasAccuracy() }?.accuracy
        // The address lookup is fast and nearly always works; the full map
        // search is slow, so it's usually already fetched (see prefetchSurroundings).
        val address = scope.async { NominatimReverse.lookup(here) }
        val nearby = scope.async {
            surroundingsNear(here) ?: SurroundingsSearch.around(here, SurroundingsSearch.NEAR, WHERE_MAP_TIMEOUT_MS)
        }
        val point = address.await()
        val map = nearby.await()
        if (point == null && map == null) {
            // Offline: the phone's own address lookup is better than nothing.
            locationHelper.getReadableAddress(fix) { found ->
                val note = accuracy?.let { " Accurate to within ${SpokenUnits.formatDistance(it.toDouble())}." }.orEmpty()
                say("You're near $found.$note I couldn't reach the map for street details.")
            }
            return
        }
        val surroundings = (map ?: Surroundings(emptyList(), emptyList(), emptyList())).let { s ->
            s.copy(landmarks = s.landmarks + listOfNotNull(point?.place))
        }
        val answer = WhereAmIAnswer.describe(
            here = here,
            accuracy = accuracy,
            facing = heading.heading(),
            surroundings = surroundings,
            formatDistance = SpokenUnits::formatDistance,
            knownRoad = point?.road,
            knownArea = point?.area,
            saved = savedPlaceList.map { Landmark(it.name, it.at) }
        )
        Log.d(TAG, "where am I (map=${map != null}, address=${point != null}): $answer")
        say(answer)
    }

    // ── Surroundings, fetched ahead ──────────────────────────────────────────

    private class FetchedSurroundings(val center: LatLon, val surroundings: Surroundings, val at: Long)

    @Volatile
    private var fetchedSurroundings: FetchedSurroundings? = null
    private var lastSurroundingsFetch = 0L
    private var surroundingsJob: Job? = null

    /** The fetched-ahead map around [here], if it covers it and is recent. */
    private fun surroundingsNear(here: LatLon): Surroundings? {
        val fetched = fetchedSurroundings ?: return null
        val fresh = SystemClock.elapsedRealtime() - fetched.at < SURROUNDINGS_MAX_AGE_MS
        return fetched.surroundings.takeIf { fresh && Geo.distance(fetched.center, here) <= SURROUNDINGS_REFETCH_M }
    }

    /**
     * Fetches the map around the user in the background as they move, with a
     * wider radius than an answer needs, so "where am I?" can answer at once
     * instead of waiting ten seconds or more on Overpass.
     */
    private fun prefetchSurroundings(location: Location) {
        val here = LatLon(location.latitude, location.longitude)
        val now = SystemClock.elapsedRealtime()
        if (surroundingsNear(here) != null) return
        if (surroundingsJob?.isActive == true || now - lastSurroundingsFetch < SURROUNDINGS_MIN_GAP_MS) return
        lastSurroundingsFetch = now
        surroundingsJob = scope.launch {
            SurroundingsSearch.around(here, SurroundingsSearch.AHEAD, SURROUNDINGS_FETCH_TIMEOUT_MS)?.let {
                fetchedSurroundings = FetchedSurroundings(here, it, SystemClock.elapsedRealtime())
            }
        }
    }

    private fun answerQuestion(question: String) {
        if (question.isBlank()) {
            currentScreen = MenuOption.ASK_NETRA
            ask("What would you like to know?", Awaiting.QUESTION, show = false)
            return
        }
        // Anything the app can answer itself is answered now, rather than after
        // a multi-second wait on a model that would answer it worse.
        commands.localAnswer(question)?.let {
            awaiting = Awaiting.NOTHING
            if (currentScreen == MenuOption.ASK_NETRA) {
                startTurn(question)
                finishTurn(it)
            }
            say(it)
            return
        }

        if (!navState.isActive) currentScreen = MenuOption.ASK_NETRA
        awaiting = Awaiting.NOTHING
        lastQuestion = question
        lastAnswer = null
        startTurn(question)
        isThinking = true
        statusMessage = "Thinking…"

        val nav = navState
        val prompt = if (nav.isActive) {
            "[The user is walking to ${nav.destinationName}. " +
                "Remaining: ${SpokenUnits.formatDistance(nav.remainingMeters)}. " +
                "Next: ${nav.currentStep?.instruction ?: "unknown"}.]\n\n$question"
        } else {
            question
        }

        val online = onlineAnswersOn() && plus.canAnswerOnline(today())
        scope.launch {
            val filler = launch { waitingCue("Still working on that.") }
            // Gemini's answer arrives a sentence at a time: each is spoken and
            // shown as soon as it's complete, instead of after the whole reply.
            var streamed = ""
            val answer = commands.answer(question, prompt) { sentence ->
                withContext(Dispatchers.Main) {
                    filler.cancel()
                    isThinking = false
                    streamed = if (streamed.isEmpty()) sentence else "$streamed $sentence"
                    updateTurn(streamed)
                    say(sentence, flush = false, show = false)
                }
            }
            filler.cancel()
            isThinking = false
            lastAnswer = answer
            finishTurn(answer)
            if (streamed.isEmpty()) {
                // Queued, not flushed, so a "still working on that" in progress
                // finishes instead of being cut off mid-word.
                say(answer, flush = false)
            } else {
                statusMessage = answer
            }
            if (online) countOnlineAnswer()
        }
    }

    private var lastWaitWordsAt = 0L

    /**
     * While the user waits for an answer: a soft pip after a moment, and words
     * only if it's really slow. Gemini usually starts answering within two or
     * three seconds, and "still working on that" said just before the answer
     * only got in its way.
     */
    private suspend fun waitingCue(words: String, alreadyWaitedMs: Long = 0) {
        delay((WAIT_PIP_MS - alreadyWaitedMs).coerceAtLeast(0))
        earcons.thinking()
        delay(WAIT_WORDS_MS - maxOf(WAIT_PIP_MS, alreadyWaitedMs))
        val now = SystemClock.elapsedRealtime()
        // Once per wait: not "one moment" and then "still working on that".
        if (now - lastWaitWordsAt > WAIT_WORDS_GAP_MS) {
            lastWaitWordsAt = now
            tts.speak(words, flush = false)
        }
    }

    // ── Screens ──────────────────────────────────────────────────────────────

    /** Maps a menu tap to the same path a spoken command takes. */
    fun selectOption(option: MenuOption) {
        when (option) {
            MenuOption.NAVIGATE -> handleIntent(RoutedIntent(VoiceIntent.NAVIGATE, confidence = 1f))

            MenuOption.WHATS_AROUND_ME -> handleIntent(RoutedIntent(VoiceIntent.WHATS_AROUND_ME, confidence = 1f))

            MenuOption.ASK_NETRA -> {
                currentScreen = MenuOption.ASK_NETRA
                ask("What would you like to know?", Awaiting.QUESTION, show = false)
            }

            MenuOption.SETTINGS -> handleIntent(RoutedIntent(VoiceIntent.SETTINGS, confidence = 1f))

            MenuOption.EMERGENCY -> startEmergency()

            MenuOption.EXPLORE -> {
                currentScreen = MenuOption.EXPLORE
                awaiting = Awaiting.NOTHING
                say("Explore. More things Netra can do.", show = false)
            }

            MenuOption.SAVED_PLACES -> {
                currentScreen = MenuOption.SAVED_PLACES
                listSavedPlaces()
            }

            MenuOption.MONEY -> handleIntent(RoutedIntent(VoiceIntent.MONEY, confidence = 1f))

            MenuOption.PLUS -> {
                currentScreen = MenuOption.PLUS
                awaiting = Awaiting.NOTHING
                say("Netra Plus. ${statusLine(plusStatus())}", show = false)
            }

            MenuOption.REPEAT -> handleIntent(RoutedIntent(VoiceIntent.REPEAT_MENU, confidence = 1f))

            MenuOption.HOME -> goHome()

            MenuOption.UNKNOWN -> Unit
        }
    }

    fun goHome(announce: String? = "Main menu.") {
        emergencyJob?.cancel()
        emergencyState = null
        routeJob?.cancel()
        stopNavigation()
        currentScreen = null
        awaiting = Awaiting.NOTHING
        clearPendingPlace()
        statusMessage = null
        llm.resetConversation()
        // Spoken only: a "Main menu." banner on the main menu tells nobody anything.
        announce?.let { say(it, show = false) }
    }

    private var backPressedAt = 0L

    /**
     * Android's back gesture. It is easy to make by accident from the screen
     * edge, so while a route is running the first one only warns.
     */
    fun onBackPressed() {
        if (emergencyState is EmergencyState.Countdown) {
            cancelEmergency()
            return
        }
        if (currentScreen == MenuOption.SAVED_PLACES) {
            selectOption(MenuOption.EXPLORE)
            return
        }
        if (currentScreen == MenuOption.MONEY) {
            leaveMoney()
            return
        }
        if (currentScreen == MenuOption.PLUS) {
            selectOption(MenuOption.SETTINGS)
            return
        }
        if (currentScreen == MenuOption.SETTINGS && settingsPage != null) {
            settingsPage = null
            return
        }
        val routeRunning = currentScreen == MenuOption.NAVIGATE && navState.isActive && !navState.isArrived
        if (!routeRunning) {
            goHome()
            return
        }
        val now = SystemClock.uptimeMillis()
        if (now - backPressedAt > BACK_CONFIRM_MS) {
            backPressedAt = now
            haptics.error()
            say("Navigation is still running. Go back again to end it.")
            return
        }
        goHome("Navigation stopped. Main menu.")
    }

    // ── Ask Netra ────────────────────────────────────────────────────────────

    private var nextTurnId = 0L

    /** The question still being answered, if any. */
    private var openTurnId: Long? = null

    /** Adds a question to the conversation; its answer comes later in [finishTurn]. */
    private fun startTurn(question: String) {
        val id = nextTurnId++
        conversation += ChatTurn(id, question, answer = null)
        openTurnId = id
        while (conversation.size > MAX_TURNS) conversation.removeAt(0)
    }

    /** Shows the answer so far while it is still streaming in. */
    private fun updateTurn(partial: String) {
        val index = conversation.indexOfLast { it.id == openTurnId }
        if (index >= 0) conversation[index] = conversation[index].copy(answer = partial)
    }

    /** The final answer to the open question, or a new turn if none is open. */
    private fun finishTurn(answer: String, question: String? = null) {
        val index = conversation.indexOfLast { it.id == openTurnId }
        if (index >= 0) {
            conversation[index] = conversation[index].copy(answer = answer)
        } else {
            conversation += ChatTurn(nextTurnId++, question.orEmpty(), answer)
        }
        openTurnId = null
    }

    /** An answer worked out on the phone: on the Ask screen it joins the conversation. */
    private fun answerHere(asked: String, reply: String) {
        if (currentScreen == MenuOption.ASK_NETRA) {
            startTurn(asked)
            finishTurn(reply)
        }
        say(reply)
    }

    private fun tellPhoneStatus(which: String, asked: String) {
        val status = PhoneStatus(app)
        val reply = when (PhoneQuestion.entries.firstOrNull { it.name == which }) {
            PhoneQuestion.BATTERY -> status.battery(askedHowLong = PhoneAnswers.asksHowLong(IntentRouter.tokenize(asked)))

            PhoneQuestion.INTERNET -> status.internet()

            PhoneQuestion.LOCATION -> status.location(
                enabled = LocationHelper.isLocationEnabled(app),
                allowed = LocationHelper.hasLocationPermission(app)
            )

            null -> "I can tell you about your battery, internet connection or location."
        }
        answerHere(asked, reply)
    }

    /** "Will it rain today?": Open-Meteo for where the user is, or Kathmandu if unknown. */
    private fun tellWeather(asked: String) {
        if (!navState.isActive) currentScreen = MenuOption.ASK_NETRA
        awaiting = Awaiting.NOTHING
        startTurn(asked)
        isThinking = true
        scope.launch {
            val here = currentLocation ?: if (LocationHelper.hasLocationPermission(app)) {
                locationHelper.awaitFix(timeoutMs = WEATHER_FIX_TIMEOUT_MS)
            } else {
                null
            }
            val point = here?.let { LatLon(it.latitude, it.longitude) } ?: KATHMANDU
            val weather = WeatherService.fetch(point)
            if (weather == null) {
                isThinking = false
                val reply = "I couldn't get the weather right now. Check your internet connection and try again."
                finishTurn(reply)
                say(reply)
                return@launch
            }
            // "Later", "tonight", "tomorrow morning": the forecast for then,
            // not just the conditions now.
            val place = if (here == null) "Kathmandu" else null
            val hourNow = weather.currentHour ?: Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val window = WeatherTime.parse(asked, hourNow)
            val report = WeatherReport.describe(weather, place, window)

            // "Any tips for today's weather?", "what should I wear?": the real
            // forecast goes to Gemini, which turns it into advice. The figures
            // are given to it, so it doesn't make up a forecast of its own.
            if (WeatherReport.wantsAdvice(asked) && prefs.useOnlineAi && gemini.isConfigured) {
                val today = if (window != null) " " + WeatherReport.describe(weather, place) else ""
                val situation = "Real weather for where the user is, from Open-Meteo. Use only these figures: " +
                    "$report$today Give practical tips for someone blind or with low vision who is out on foot."
                val advice = askGeminiAloud(asked, situation)
                if (advice != null) {
                    finishTurn(advice)
                    return@launch
                }
            }
            isThinking = false
            finishTurn(report)
            say(report)
        }
    }

    /**
     * Asks Gemini, speaking and showing each sentence as it arrives. Returns
     * the whole answer, already spoken, or null if Gemini couldn't answer.
     */
    private suspend fun askGeminiAloud(question: String, situation: String?): String? {
        var streamed = ""
        val answer = gemini.answer(question, situation) { sentence ->
            withContext(Dispatchers.Main) {
                isThinking = false
                streamed = if (streamed.isEmpty()) sentence else "$streamed $sentence"
                updateTurn(streamed)
                say(sentence, flush = false, show = false)
            }
        } ?: return null
        isThinking = false
        if (streamed.isEmpty()) say(answer, flush = false)
        return answer
    }

    /** Clears the conversation on screen and what Gemini remembers of it. */
    fun newConversation() {
        conversation.clear()
        openTurnId = null
        gemini.reset()
        llm.resetConversation()
        if (!navState.isActive) currentScreen = MenuOption.ASK_NETRA
        // Straight into listening, as after "Ask Netra" on Home.
        ask("New conversation. What would you like to know?", Awaiting.QUESTION, show = false)
    }

    /**
     * A question typed rather than spoken. Commands work too ("take me to
     * Thamel"), so it goes through the same understanding as speech.
     */
    fun askTyped(text: String) {
        val typed = text.trim()
        if (typed.isEmpty()) return
        // Typed text is exact: no other recognizer guesses to consider.
        lastCandidates = listOf(typed)
        pendingCalls = emptyList()
        val call = CallRequest.parse(lastCandidates, afterHelp())
        if (call != null) {
            handleCall(call) { understandTyped(typed) }
            return
        }
        understandTyped(typed)
    }

    private fun understandTyped(typed: String) {
        scope.launch {
            val routed = commands.process(listOf(typed), routerContext().copy(awaiting = Awaiting.NOTHING))
            when (routed.intent) {
                VoiceIntent.UNKNOWN -> answerQuestion(typed)
                VoiceIntent.ASK -> answerQuestion(routed.question ?: typed)
                else -> handleIntent(routed.copy(transcript = typed))
            }
        }
    }

    /**
     * "Is there a pharmacy near me?": the nearest few from OpenStreetMap, how
     * far and which way, and an offer to go to the nearest.
     */
    private fun findNearby(categoryWords: String, asked: String) {
        val category = NearbyCategories.byKey(categoryWords) ?: NearbyCategories.match(categoryWords)
        if (!navState.isActive) currentScreen = MenuOption.ASK_NETRA
        startTurn(asked)
        if (category == null) {
            val reply = "I can look for pharmacies, ATMs, banks, hospitals, places to eat, toilets, bus stops and more. " +
                "Try saying: is there a pharmacy near me?"
            finishTurn(reply)
            say(reply)
            return
        }
        if (!LocationHelper.hasLocationPermission(app)) {
            val reply = "I need location access to find places near you."
            finishTurn(reply)
            say(reply) { requestPermission(Manifest.permission.ACCESS_FINE_LOCATION) }
            return
        }
        awaiting = Awaiting.NOTHING
        isThinking = true
        say("Looking for the nearest ${category.singular}.", show = false)
        scope.launch {
            val here = currentLocation ?: locationHelper.awaitFix(timeoutMs = NEARBY_FIX_TIMEOUT_MS)
            if (here == null) {
                isThinking = false
                val reply = "I couldn't get your position. Try again somewhere with a clearer view of the sky."
                finishTurn(reply)
                say(reply)
                return@launch
            }
            currentLocation = here
            val origin = LatLon(here.latitude, here.longitude)
            var radius = NEARBY_RADIUS_M
            var hits = NearbySearch.find(category, origin, radius)
            if (hits != null && hits.isEmpty()) {
                radius = NEARBY_WIDER_RADIUS_M
                hits = NearbySearch.find(category, origin, radius)
            }
            isThinking = false
            if (hits == null) {
                val reply = "I couldn't reach the map service. Check your internet connection and try again."
                finishTurn(reply)
                say(reply)
                return@launch
            }
            val facing = heading.heading()
            val places = hits.map { hit ->
                val point = LatLon(hit.lat, hit.lon)
                val direction = facing?.let { Geo.relativeDirection(Geo.bearingDelta(it, Geo.bearing(origin, point))) }
                NearbyPlace(hit.name, hit.lat, hit.lon, Geo.distance(origin, point), direction)
            }.sortedBy { it.meters }
            // Named places first among the closest few: "a pharmacy with no
            // name" is hard to walk to or to check on arrival.
            val ranked = (places.take(NEARBY_CONSIDERED).sortedBy { if (it.name == null) 1 else 0 } + places.drop(NEARBY_CONSIDERED))
            val reply = NearbyAnswer.describe(category, ranked, SpokenUnits::formatDistance, radius)
            finishTurn(reply)
            val first = ranked.firstOrNull()
            if (first == null) {
                say(reply)
                return@launch
            }
            val toPlace = { p: NearbyPlace ->
                val name = p.name ?: "the ${category.singular}"
                GeocodedPlace(lat = p.lat, lon = p.lon, displayName = name, name = name)
            }
            pendingPlace = toPlace(first)
            otherPlaces = ranked.drop(1).take(NEARBY_OFFERED - 1).map(toPlace)
            pendingDestination = pendingPlace?.displayName
            placeAlternatives = emptyList()
            ask(reply, Awaiting.CONFIRM_DESTINATION)
        }
    }

    // ── Pocket guidance ──────────────────────────────────────────────────────

    /** What the notification last showed, so it is only updated when it changes. */
    private var lastNotice: String? = null
    private var lastNoticeAt = 0L

    /** Keeps the route going with the screen off; see [NavigationService]. */
    private fun startPocketGuidance(place: GeocodedPlace) {
        NavigationService.onEndRequested = { goHome("Navigation stopped. Main menu.") }
        lastNotice = notice()
        lastNoticeAt = SystemClock.elapsedRealtime()
        NavigationService.start(app, "Walking to ${place.displayName}", lastNotice.orEmpty())
    }

    private fun updatePocketGuidance() {
        if (!navState.isActive) return
        val text = notice()
        val now = SystemClock.elapsedRealtime()
        if (text == lastNotice || now - lastNoticeAt < NOTICE_INTERVAL_MS) return
        lastNotice = text
        lastNoticeAt = now
        NavigationService.update(app, "Walking to ${navState.destinationName}", text)
    }

    private fun stopPocketGuidance() {
        if (lastNotice == null) return
        lastNotice = null
        NavigationService.onEndRequested = null
        NavigationService.stop(app)
    }

    /** "Turn left onto Naxal Marg in 40 meters", for the notification. */
    private fun notice(): String {
        val state = navState
        val step = state.currentStep ?: return "Keep going"
        // Rounded so the text doesn't change with every metre walked.
        val metres = (state.distanceToNextTurn / NOTICE_ROUNDING_M).roundToInt() * NOTICE_ROUNDING_M
        return "${step.instruction} in ${SpokenUnits.formatDistance(metres.toDouble())}"
    }

    // ── Emergency help ───────────────────────────────────────────────────────

    private var emergencyJob: Job? = null

    private fun savedEmergencyContact(): EmergencyContact? {
        val number = prefs.emergencyNumber?.takeIf { it.isNotBlank() } ?: return null
        return EmergencyContact(prefs.emergencyName?.takeIf { it.isNotBlank() } ?: number, number)
    }

    /** From Settings: choose a contact from the phone's contacts. */
    fun pickEmergencyContact() {
        val picker = onPickContact
        if (picker == null) {
            say("I couldn't open your contacts.")
            return
        }
        picker()
    }

    /** The contact picker's result. Only the picked number is readable, not the address book. */
    fun setEmergencyContact(uri: Uri) {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val contact = try {
            app.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val number = cursor.getString(1)?.takeIf { it.isNotBlank() } ?: return@use null
                EmergencyContact(cursor.getString(0)?.takeIf { it.isNotBlank() } ?: number, number)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Couldn't read the picked contact", e)
            null
        }
        if (contact == null) {
            say("I couldn't read that contact's number. Please try another one.")
            return
        }
        prefs.emergencyName = contact.name
        prefs.emergencyNumber = contact.number
        emergencyContact = contact
        shareContactWithGemini()
        say("${contact.name} is your emergency contact. Say I need help at any time, and I'll text them where you are.")
        // Asked now, while it's obvious why, rather than in an emergency.
        requestPermissions(arrayOf(Manifest.permission.SEND_SMS, Manifest.permission.CALL_PHONE))
    }

    fun removeEmergencyContact() {
        prefs.emergencyName = null
        prefs.emergencyNumber = null
        emergencyContact = null
        shareContactWithGemini()
        say("Emergency contact removed.", show = false)
    }

    /** "I need help": count down, then text the contact the user's location. */
    fun startEmergency() {
        val contact = emergencyContact
        if (contact == null) {
            say("You haven't chosen an emergency contact yet. You can add one in Settings, under Emergency.")
            return
        }
        if (emergencyState is EmergencyState.Countdown || emergencyState == EmergencyState.Sending) return
        stopNavigationQuietly()
        currentScreen = MenuOption.EMERGENCY
        awaiting = Awaiting.NOTHING
        haptics.error()
        emergencyJob?.cancel()
        emergencyJob = scope.launch {
            // The countdown doubles as time for the GPS to get a precise fix.
            val fix = async {
                locationHelper.awaitPreciseFix(PRECISE_ACCURACY_M, EMERGENCY_COUNTDOWN_S * 1_000L + EMERGENCY_FIX_EXTRA_MS)
            }
            emergencyState = EmergencyState.Countdown(EMERGENCY_COUNTDOWN_S)
            say("Sending your location to ${contact.name} in $EMERGENCY_COUNTDOWN_S seconds. Say cancel to stop.") {
                if (hasMic() && emergencyState is EmergencyState.Countdown) startListening(fromPress = false)
            }
            for (left in EMERGENCY_COUNTDOWN_S downTo 1) {
                emergencyState = EmergencyState.Countdown(left)
                haptics.micOpen()
                delay(1_000)
            }
            sendEmergency(contact, fix.await())
        }
    }

    fun sendEmergencyNow() {
        val contact = emergencyContact ?: return
        emergencyJob?.cancel()
        emergencyJob = scope.launch { sendEmergency(contact) }
    }

    fun cancelEmergency() {
        emergencyJob?.cancel()
        emergencyState = null
        if (isListening && !listeningFromPress) cancelListening()
        goHome("Cancelled. Nothing was sent.")
    }

    /** "Call" after a help message, "call my emergency contact", and the Call button. */
    fun callEmergencyContact() {
        val contact = emergencyContact
        if (contact == null) {
            say("You haven't chosen an emergency contact yet. You can add one in Settings, under Emergency.")
            return
        }
        placeCall(PhoneContact(contact.name, contact.number))
    }

    // ── Calling people by name ───────────────────────────────────────────────

    /**
     * "Call Biru": works out who was meant with the trained name model
     * (feature/calls) and calls them, or asks first when it isn't sure.
     * [otherwise] runs when a name after "phone", "ring" or "dial" matches no
     * one, because "ring road" and "phone battery" aren't calls.
     */
    private fun handleCall(command: CallCommand, otherwise: () -> Unit) {
        if (command !is CallCommand.Named) {
            val contact = emergencyContact
            when {
                // "Say call to phone them" just after a help text: no questions.
                afterHelp() || contact == null -> callEmergencyContact()

                else -> confirmCall(listOf(PhoneContact(contact.name, contact.number)), prefix = "Do you want to call your emergency contact,")
            }
            return
        }
        scope.launch {
            val canRead = phoneContacts.hasPermission()
            val saved = withContext(Dispatchers.IO) { phoneContacts.load() }
            // The emergency contact can be called by name even without access to
            // the rest, and replaces their own phonebook entry: the same person
            // saved with a second number must not become "Mamu or Mamu?".
            val emergency = emergencyContact?.let { PhoneContact(it.name, it.number) }
            val contacts = if (emergency == null) {
                saved
            } else {
                listOf(emergency) + saved.filterNot { it.name.equals(emergency.name, ignoreCase = true) }
            }
            val learned = learnedCalls.find(command.alternatives, contacts)
            val ranked = withContext(Dispatchers.Default) { ContactMatcher.rank(command.alternatives, contacts) }
            // Someone the user has confirmed before for this exact sound comes first.
            val match = learned?.let { CallMatch.Call(it) } ?: ContactMatcher.decide(ranked)
            Log.d(
                TAG,
                "call: heard ${command.alternatives} -> $match" + (if (learned != null) " (learned)" else "") +
                    " top: " + ranked.take(3).joinToString { "${it.contact.name}=${"%.3f".format(it.score)}${if (it.exact) "*" else ""}" }
            )
            pendingCallHeard = command.alternatives
            // Every call by name is checked first ("Did you mean Mamu? Say yes or
            // no"). Calling the wrong person is frightening and can't be undone;
            // one "yes" is a small price.
            when {
                match is CallMatch.Call -> confirmCall(listOf(match.contact))

                match is CallMatch.Ask -> confirmCall(match.choices)

                command.verb != "call" -> otherwise()

                !canRead -> say(
                    "To call people by name, Netra needs to see your contacts. They never leave this phone. " +
                        "Please allow it on the next screen, then ask again."
                ) { requestPermission(Manifest.permission.READ_CONTACTS) }

                command.spoken.split(' ').any { it in EMERGENCY_SERVICES } -> say(
                    "I can only call people in your contacts. In Nepal, police is 100 and an ambulance is 102."
                )

                else -> say("I couldn't find ${command.spoken} in your contacts.")
            }
        }
    }

    /**
     * "Do you want to call Biru Thapa?", then listens for yes or no straight
     * away. People answer a yes-or-no question at once; with the usual pause
     * before the microphone opens, a quick "yes" was said into a closed mic.
     * The question ends with the name, not "yes or no", so if the microphone
     * catches the end of it, that's never taken as an answer.
     */
    private fun confirmCall(
        choices: List<PhoneContact>,
        prefix: String = "Do you want to call",
        lead: String = "",
        ending: String = "?",
    ) {
        pendingCalls = choices
        say("$lead$prefix ${spokenName(choices.first(), choices)}$ending") {
            scope.launch {
                delay(REPLY_SETTLE_MS)
                if (!tts.isSpeaking && pendingCalls.isNotEmpty()) startListening(fromPress = false, quick = true)
            }
        }
    }

    /** The name, plus the end of the number when two choices have the same name. */
    private fun spokenName(contact: PhoneContact, among: List<PhoneContact>): String {
        if (among.count { it.name.equals(contact.name, ignoreCase = true) } < 2) return contact.name
        val ending = contact.number.filter { it.isDigit() }.takeLast(3).toList().joinToString(" ")
        return "${contact.name}, the number ending $ending"
    }

    /** True if [candidates] answered "did you mean …?"; anything else is a new request. */
    private fun answerPendingCall(candidates: List<String>): Boolean {
        val asked = pendingCalls.first()
        val reply = CallRequest.confirmReply(candidates, name = asked.name)
        Log.d(TAG, "call reply: $candidates -> $reply (asked about ${asked.name})")
        return when {
            reply == true -> {
                val contact = pendingCalls.first()
                // Next time it's heard the same way, call them straight away.
                learnedCalls.remember(pendingCallHeard, contact)
                placeCall(contact)
                true
            }

            // Just the name, or the end of the question heard back: ask plainly.
            reply == null && CallRequest.isOnlyName(candidates, asked.name) -> {
                confirmCall(pendingCalls, prefix = "Say yes to call", ending = ", or no.")
                true
            }

            reply == false -> {
                val rest = pendingCalls.drop(1)
                if (rest.isEmpty()) {
                    pendingCalls = emptyList()
                    say("Okay, I won't call anyone.")
                } else {
                    confirmCall(rest, prefix = "Then do you want to call")
                }
                true
            }

            else -> false
        }
    }

    /** Starred contacts' names, so the recognizer listens for them. */
    private fun refreshContactHints() {
        scope.launch {
            contactHints = withContext(Dispatchers.IO) { phoneContacts.favouriteNames() }.take(MAX_CONTACT_HINTS)
        }
    }

    /** Phones [contact]: straight away with permission, otherwise via the dialler. */
    private fun placeCall(contact: PhoneContact) {
        pendingCalls = emptyList()
        failedAttempts = 0
        if (isListening && !listeningFromPress) cancelListening()
        val canCall = hasPermission(Manifest.permission.CALL_PHONE)
        val intent = Intent(if (canCall) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.fromParts("tel", contact.number, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Said before the phone app takes over the screen and the audio.
        val lead = if (canCall) {
            "Calling ${contact.name}."
        } else {
            // Without the call permission Android only opens the dialler.
            "The dialler is open with ${contact.name}'s number. The call button is at the bottom of the screen, in the middle."
        }
        say(lead) {
            try {
                app.startActivity(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't start the call", e)
                say("I couldn't start the call.")
            }
        }
    }

    /** Says [text] and listens, so the user can answer "call" without touching the screen. */
    private fun offerCall(text: String) {
        say(text) {
            if (hasMic() && emergencyState != null) {
                scope.launch {
                    delay(MIC_SETTLE_MS)
                    if (!tts.isSpeaking) startListening(fromPress = false)
                }
            }
        }
    }

    /** Just after a help message, when "yes" or "call them" means the emergency contact. */
    private fun afterHelp() = emergencyState is EmergencyState.Sent || emergencyState is EmergencyState.Failed

    private suspend fun sendEmergency(contact: EmergencyContact, preciseFix: Location? = null) {
        emergencyState = EmergencyState.Sending
        if (isListening && !listeningFromPress) cancelListening()
        // Whichever fix is more accurate: the one taken during the countdown,
        // or the last one from walking a route.
        val known = listOfNotNull(preciseFix, currentLocation)
            .minByOrNull { if (it.hasAccuracy()) it.accuracy else Float.MAX_VALUE }
        val here = known ?: if (LocationHelper.hasLocationPermission(app)) {
            locationHelper.awaitFix(timeoutMs = EMERGENCY_FIX_TIMEOUT_MS)
        } else {
            null
        }
        val text = EmergencyMessage.build(
            lat = here?.latitude,
            lon = here?.longitude,
            accuracyMeters = here?.takeIf { it.hasAccuracy() }?.accuracy,
            nearby = nearbyPlaceName
        )
        val sent = hasPermission(Manifest.permission.SEND_SMS) && sendSms(contact.number, text)
        if (sent) {
            emergencyState = EmergencyState.Sent(viaMessagesApp = false, withLocation = here != null)
            haptics.arrived()
            val what = if (here != null) " your location" else ""
            offerCall("I've texted ${contact.name}$what. Say call, and I'll phone ${contact.name} for you.")
            return
        }
        // No SMS permission, or no SIM: hand the text to the messages app.
        val compose = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", contact.number, null))
            .putExtra("sms_body", text)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            app.startActivity(compose)
            emergencyState = EmergencyState.Sent(viaMessagesApp = true, withLocation = here != null)
            say("Your messages app is open with the text ready for ${contact.name}. Press send.")
        } catch (e: ActivityNotFoundException) {
            emergencyState = EmergencyState.Failed("This phone can't send text messages. Try calling ${contact.name} instead.")
            offerCall("I couldn't send a text. Say call, and I'll phone ${contact.name} for you.")
        }
    }

    private fun sendSms(number: String, text: String): Boolean = try {
        val sms: SmsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            app.getSystemService(SmsManager::class.java)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        }
        sms.sendMultipartTextMessage(number, null, sms.divideMessage(text), null, null)
        true
    } catch (e: Exception) {
        Log.w(TAG, "SMS failed", e)
        false
    }

    /** Ends a route without announcing it, when something more urgent takes over. */
    private fun stopNavigationQuietly() {
        routeJob?.cancel()
        if (navState.isActive) stopNavigation()
    }

    // ── First-run setup ──────────────────────────────────────────────────────

    /** The setup steps that apply, given what the user has chosen so far. */
    val onboardingSteps: List<OnboardingStep>
        get() = buildList {
            add(OnboardingStep.INTERACTION)
            if (settings.useVisual) add(OnboardingStep.VISUAL)
            if (settings.useAudio) add(OnboardingStep.AUDIO)
            add(OnboardingStep.PERMISSIONS)
        }

    private val onboardingOrder: List<OnboardingStep>
        get() = listOf(OnboardingStep.WELCOME) + onboardingSteps + OnboardingStep.READY

    fun nextOnboardingStep() {
        val order = onboardingOrder
        val next = order.getOrNull(order.indexOf(onboardingStep) + 1)
        if (next == null) finishOnboarding() else showOnboardingStep(next)
    }

    fun previousOnboardingStep() {
        val order = onboardingOrder
        order.getOrNull(order.indexOf(onboardingStep) - 1)?.let { showOnboardingStep(it) }
    }

    fun showOnboardingStep(step: OnboardingStep) {
        onboardingStep = step
        speakOnboardingStep()
    }

    /** Ends setup. [announce] is false when the user skipped by holding the screen. */
    fun finishOnboarding(announce: Boolean = true) {
        if (onboardingStep == null) return
        onboardingStep = null
        settings.updateOnboardingDone(true)
        prefs.hasHeardMenu = true
        currentScreen = null
        if (!announce) return
        say(
            "You're all set. You can say navigate, what's around me, or ask me anything. ${talkHint()}",
            show = false
        ) {
            val dialogShown = requestMissingPermissions()
            if (!dialogShown && hasMic()) startListening(fromPress = false)
        }
    }

    /** From Settings: go through setup again. */
    fun restartOnboarding() {
        goHome(announce = null)
        settings.updateOnboardingDone(false)
        showOnboardingStep(OnboardingStep.WELCOME)
    }

    /** From Settings: forget every pronunciation Netra has learned. */
    fun forgetLearnedPlaces() {
        learnedPlaces.forgetAll()
        say("Done. I've forgotten the places I learned.", show = false)
    }

    /** Says a sentence in the current voice and speed. */
    fun playVoiceSample() {
        say("This is how I sound. I'll read your directions like this: turn left in 40 metres.", show = false)
    }

    /**
     * Reads out what each setup step is for. Not under TalkBack, which reads
     * the screen itself, and the two would talk over each other.
     */
    private fun speakOnboardingStep() {
        if (screenReaderOn) return
        val text = when (onboardingStep ?: return) {
            OnboardingStep.WELCOME ->
                "Welcome to Netra. I describe what's around you, answer your questions and guide you on foot. " +
                    "To set me up, tap Get started at the bottom of the screen. " +
                    "Or, to skip setup, hold anywhere on the screen and start talking."

            OnboardingStep.INTERACTION ->
                "How would you like to use Netra? Visual means large text and clear screens. " +
                    "Audio means I speak everything out loud. You can choose one or both."

            OnboardingStep.VISUAL ->
                "Make the screen easy to see. Choose a text size and colours until the preview is comfortable."

            OnboardingStep.AUDIO ->
                "How should I sound? You can try another voice, and change how fast I speak."

            OnboardingStep.PERMISSIONS ->
                if (hasMic()) {
                    "The microphone is already allowed. Camera and location are asked for when you first need them."
                } else {
                    "I need the microphone so you can talk to me. I only listen when you hold the screen " +
                        "or press Talk. Tap Allow microphone at the bottom of the screen."
                }

            OnboardingStep.READY ->
                "You're ready. ${talkHint()} Say repeat to hear the last thing again. Tap Go to Home to start."
        }
        say(text, show = false)
    }

    // ── Netra Plus ───────────────────────────────────────────────────────────

    /** Today, as days since 1970 in local time; see [NetraPlus]. */
    private fun today(): Long {
        val now = System.currentTimeMillis()
        return (now + TimeZone.getDefault().getOffset(now)) / DAY_MS
    }

    private fun spokenDay(day: Long): String = SimpleDateFormat("d MMMM", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }
        .format(Date(day * DAY_MS))

    private fun onlineAnswersOn(): Boolean = prefs.useOnlineAi && gemini.isConfigured

    fun plusStatus(): PlusStatus {
        val today = today()
        return PlusStatus(
            isPlus = plus.isPlus(today),
            until = plus.plusUntil?.let(::spokenDay),
            cancelled = plus.cancelled,
            remainingToday = plus.remaining(today),
            usedToday = plus.usedOn(today).coerceAtMost(plus.dailyFree),
            dailyFree = plus.dailyFree,
            onlineAvailable = onlineAnswersOn()
        )
    }

    /**
     * Counts an answer that came from Gemini. When it was the day's last free
     * one Netra says so, once, and never in the middle of a route.
     */
    private fun countOnlineAnswer() {
        if (!onlineAnswersOn()) return
        val lastFree = plus.recordOnlineAnswer(today())
        plusVersion++
        if (lastFree && !navState.isActive) {
            say(
                "That was your last Gemini answer for today. Until tomorrow I'll give simpler answers, " +
                    "from Wikipedia and the phone. " +
                    "Say Netra Plus if you'd like unlimited online answers.",
                flush = false
            )
        }
    }

    /** "What is Netra Plus?": explains it, and asks before anything is bought. */
    private fun offerPlus() {
        currentScreen = MenuOption.PLUS
        val status = plusStatus()
        if (status.isPlus) {
            say(statusLine(status))
            return
        }
        // A payment was left open: if it went through after all, that's the answer.
        if (khaltiPidx != null && khalti.isConfigured) {
            recheckKhalti { askToBuyPlus() }
            return
        }
        askToBuyPlus()
    }

    private fun askToBuyPlus() {
        pendingPlus = true
        val paying = when {
            !khalti.isConfigured -> "This is a demo, so no money is taken."
            khalti.isSandbox -> "You'd pay with Khalti, in its test mode, so no real money is taken."
            else -> "You'd pay with Khalti."
        }
        ask(
            "Netra Plus gives you unlimited online answers, for ${NetraPlus.PRICE}. Everything else in Netra " +
                "stays free. $paying Do you want to get it?",
            Awaiting.NOTHING
        )
    }

    private fun offerCancelPlus() {
        val status = plusStatus()
        when {
            !status.isPlus -> say("You don't have Netra Plus, so there's nothing to cancel.")

            status.cancelled -> say("Netra Plus is already cancelled. It stays on until ${status.until}.")

            else -> {
                pendingPlus = false
                ask("Do you want to cancel Netra Plus? It stays on until ${status.until}.", Awaiting.NOTHING)
            }
        }
    }

    private fun buyPlus() {
        if (khalti.isConfigured) {
            payWithKhalti()
            return
        }
        turnOnPlus()
    }

    private fun turnOnPlus(receipt: String = "") {
        plus.subscribe(today())
        plusVersion++
        haptics.arrived()
        say("${receipt}Netra Plus is on until ${plusStatus().until}. Thank you!")
    }

    /**
     * Starts a Khalti payment and opens Khalti's page. Its page is read by
     * the screen reader like any website, so Netra first says what the page
     * will ask for, and in test mode which test account to use.
     */
    private fun payWithKhalti() {
        if (khaltiBusy) return
        khaltiBusy = true
        currentScreen = MenuOption.PLUS
        say("Opening Khalti.")
        scope.launch {
            val started = khalti.start(
                amountPaisa = Khalti.PLUS_PRICE_PAISA,
                orderId = "netra-plus-${System.currentTimeMillis()}",
                orderName = "Netra Plus, 30 days"
            )
            khaltiBusy = false
            when (started) {
                is KhaltiClient.Result.Failed -> {
                    haptics.error()
                    say(
                        if (started.offline) {
                            "I couldn't reach Khalti. Check your internet connection and try again. Nothing was charged."
                        } else {
                            "Khalti wouldn't start the payment, so nothing was charged. It said: ${started.reason}"
                        }
                    )
                }

                is KhaltiClient.Result.Ok -> {
                    khaltiPidx = started.value.pidx
                    val guide = if (khalti.isSandbox) {
                        " This is Khalti's test mode. For the Khalti ID, enter ${spell(Khalti.TEST_ID)}. " +
                            "For the MPIN, ${spell(Khalti.TEST_MPIN)}. For the code, ${spell(Khalti.TEST_OTP)}."
                    } else {
                        ""
                    }
                    say(
                        "Khalti's payment page is opening. It's Khalti's page, not Netra's: your screen reader " +
                            "will read it. It asks for your Khalti ID, then your MPIN, then a code sent to your phone.$guide " +
                            "When you're done, I'll tell you if it worked."
                    ) { onPayWithKhalti?.invoke(started.value.paymentUrl) }
                }
            }
        }
    }

    /** Checks a payment left open; turns Plus on if it was paid, otherwise forgets it and carries on. */
    private fun recheckKhalti(otherwise: () -> Unit) {
        val pidx = khaltiPidx ?: return otherwise()
        khaltiBusy = true
        scope.launch {
            val checked = khalti.check(pidx)
            khaltiBusy = false
            val paid = (checked as? KhaltiClient.Result.Ok)?.value?.status == Khalti.Status.COMPLETED
            if (paid && pidx !in khaltiDone) {
                khaltiDone += pidx
                khaltiPidx = null
                turnOnPlus(receipt = "Your Khalti payment went through. ")
            } else {
                if (checked is KhaltiClient.Result.Ok) khaltiPidx = null
                otherwise()
            }
        }
    }

    /** Digits one by one, so "9800000001" isn't read as a large number. */
    private fun spell(digits: String): String = digits.toList().joinToString(" ")

    /**
     * Back from Khalti's page. [returnUrl] is where the page went when it
     * finished, or null if the user left it. Either way Khalti is asked
     * directly what happened, since only its answer can be trusted.
     */
    fun onKhaltiReturned(returnUrl: String?) {
        val returned = returnUrl?.let(Khalti::parseReturn)
        val pidx = returned?.pidx ?: khaltiPidx ?: return
        if (pidx in khaltiDone) return
        khaltiBusy = true
        scope.launch {
            val checked = khalti.check(pidx)
            khaltiBusy = false
            if (checked is KhaltiClient.Result.Failed) {
                say(
                    "I couldn't check the payment with Khalti just now. If you paid, say Netra Plus in a moment " +
                        "and I'll check again."
                )
                return@launch
            }
            val result = (checked as KhaltiClient.Result.Ok).value
            Log.d(TAG, "Khalti payment $pidx: ${result.status}, transaction ${result.transactionId}")
            when (result.status) {
                Khalti.Status.COMPLETED -> {
                    khaltiDone += pidx
                    khaltiPidx = null
                    turnOnPlus(receipt = "Payment received by Khalti. ")
                }

                Khalti.Status.PENDING -> if (returnUrl == null) {
                    khaltiPidx = null
                    say("You left Khalti's page before paying, so nothing was charged.")
                } else {
                    say("Khalti is still processing the payment. Say Netra Plus in a minute and I'll check again.")
                }

                Khalti.Status.CANCELED -> {
                    khaltiPidx = null
                    say("The payment was cancelled on Khalti's page. Nothing was charged.")
                }

                Khalti.Status.EXPIRED -> {
                    khaltiPidx = null
                    say("The payment took too long and expired. Nothing was charged. You can try again.")
                }

                else -> say("Khalti says the payment didn't go through. Nothing was charged.")
            }
        }
    }

    private fun cancelPlus() {
        plus.cancel()
        plusVersion++
        say("Netra Plus is cancelled. It stays on until ${plusStatus().until}, and won't renew.")
    }

    /** The Get Netra Plus button: the price is on the button, so the tap is the yes. */
    fun getPlusTapped() = buyPlus()

    fun cancelPlusTapped() = cancelPlus()

    // ── Money ────────────────────────────────────────────────────────────────

    /** Opens the Money screen, and starts reading notes once the model has loaded. */
    private fun openMoney() {
        currentScreen = MenuOption.MONEY
        awaiting = Awaiting.NOTHING
        lastNote = null
        moneyLight = false
        moneyReader = null
        if (!moneyModelInstalled) {
            say("Reading money isn't ready yet. The note model hasn't been added to this copy of Netra.")
            return
        }
        say(
            if (hasPermission(Manifest.permission.CAMERA)) {
                "Money. Hold a note in front of the back camera, about a hand's length away. " +
                    "Either side, any way up. It doesn't all need to be in the picture."
            } else {
                "Money. Netra needs the camera for this. Tap Allow camera."
            }
        )
        scope.launch {
            val classifier = currency ?: withContext(Dispatchers.Default) { CurrencyClassifier.load(app) }
            if (classifier == null) {
                say("Sorry, the note model wouldn't load.")
                return@launch
            }
            currency = classifier
            if (currentScreen != MenuOption.MONEY) return@launch
            // Events arrive on the camera's thread; handle them on the main one.
            // Debug builds keep some of the frames the model sees, so the
            // next round of training can use exactly what the phone sees.
            val saver = if (BuildConfig.DEBUG) FrameSaver.forToday(app) else null
            moneyReader = MoneyReader(classifier, onEvent = { event -> scope.launch { onMoneyEvent(event) } }, saver = saver)
        }
    }

    private fun onMoneyEvent(event: NoteVoter.Event) {
        if (currentScreen != MenuOption.MONEY) return
        when (event) {
            is NoteVoter.Event.Note -> {
                val words = Rupees.spoken(event.label) ?: return
                lastNote = words
                haptics.confirm()
                // Shown in large type already, so not in the banner as well.
                say(if (event.correction) "Sorry, it's $words." else words, show = false)
            }

            NoteVoter.Event.Dark -> when {
                moneyLight -> Unit

                moneyHasLight -> {
                    moneyLight = true
                    say("It's dark, so I've turned on the light.")
                }

                else -> say("It's too dark to read the note. Try somewhere brighter.")
            }

            NoteVoter.Event.Hint -> say(
                "I can't read a note yet. Hold it in front of the back camera, and slowly move it " +
                    "a little closer or further away."
            )
        }
    }

    /** The Light button on the Money screen. */
    fun toggleMoneyLight() {
        if (!moneyHasLight) {
            say("I can't find a light on this phone's camera.")
            return
        }
        moneyLight = !moneyLight
        say(if (moneyLight) "Light on." else "Light off.", show = false)
    }

    /** The Money screen's camera is running; [hasLight] is whether it has a torch. */
    fun onMoneyCamera(hasLight: Boolean) {
        moneyHasLight = hasLight
    }

    /** Back from Money: to the route if one is running, otherwise to Explore. */
    fun leaveMoney() {
        if (navState.isActive) {
            currentScreen = MenuOption.NAVIGATE
            say("Back to your route.", show = false)
        } else {
            selectOption(MenuOption.EXPLORE)
        }
    }

    // ── Buttons ──────────────────────────────────────────────────────────────
    //
    // Everything below can also be said out loud; the buttons exist for people
    // who would rather tap, or are somewhere they can't talk.

    /** Says the last thing Netra said, again. */
    fun repeatLast() {
        // With Audio off the text is already on screen, so tapping Repeat
        // means "read it to me".
        if (!settings.useAudio) {
            tts.lastSpoken?.let { speakAloud(it) }
            return
        }
        handleIntent(RoutedIntent(VoiceIntent.REPEAT_LAST, confidence = 1f))
    }

    /** The speaker buttons: reads [text] out loud, even with Audio off. */
    fun speakAloud(text: String) {
        tts.speak(text, flush = true, force = true)
    }

    fun whereAmI() = answerWhereAmI()

    /** A destination typed into the search box rather than spoken. */
    fun navigateTo(typed: String) {
        val place = typed.trim()
        if (place.isEmpty()) return
        // Typed text has no recognition errors to guard against, so there is
        // no need to confirm it first.
        findPlace(spoken = place, alternatives = listOf(place), mustConfirm = false)
    }

    /** The Yes and No buttons shown while Netra asks "did you mean …?". */
    fun confirm(yes: Boolean) {
        if (!isConfirming) return
        handleIntent(RoutedIntent(if (yes) VoiceIntent.CONFIRM_YES else VoiceIntent.CONFIRM_NO, confidence = 1f))
    }

    /** For features that are designed but not built yet, so a tap is never silent. */
    fun comingSoon(feature: String) {
        say("$feature is coming in a later version of Netra.")
    }

    // ── Navigation ───────────────────────────────────────────────────────────

    private fun beginIdleTracking() {
        if (!LocationHelper.hasLocationPermission(app)) return
        locationHelper.startLocationUpdates(LocationMode.IDLE) { location ->
            currentLocation = location
            heading.onLocation(location)
            refreshNearbyPlace(location)
        }
    }

    /**
     * Keeps a rough address for the current position, refreshed only after a
     * real move since geocoding is not free.
     */
    private fun refreshNearbyPlace(location: Location) {
        prefetchSurroundings(location)
        val last = addressFixedAt
        val movedFar = last == null ||
            RoutingManager.distanceBetween(
                last.latitude,
                last.longitude,
                location.latitude,
                location.longitude
            ) > ADDRESS_REFRESH_M
        if (!movedFar) return
        addressFixedAt = location
        locationHelper.getReadableAddress(location) { address -> nearbyPlaceName = address }
    }

    fun stopNavigation() {
        stopPocketGuidance()
        if (navState.isActive || navState.isArrived) navState = NavigationState()
        navEngine.reset()
        // Drop back to cheap tracking rather than switching the GPS off entirely,
        // so the next route does not start from a cold fix.
        beginIdleTracking()
    }

    /**
     * Destination readings from every recognizer alternative, the chosen one
     * first. The recognizer often has the right place name in its third or
     * fourth guess, and the resolver can use it.
     */
    private fun destinationAlternatives(chosen: String): List<String> {
        val ctx = routerContext()
        val others = lastCandidates.mapNotNull { candidate ->
            IntentRouter.route(candidate, ctx).takeIf { it.intent == VoiceIntent.NAVIGATE }?.destination
        }
        return (listOf(chosen) + others).filter { it.isNotBlank() }.distinct()
    }

    private fun clearPendingPlace() {
        pendingPlace = null
        otherPlaces = emptyList()
        pendingDestination = null
    }

    /**
     * Works out where [spoken] is, then either sets off or — if the name had to
     * be corrected, or was overheard rather than deliberately asked for — asks
     * "did you mean …?" first.
     */
    private fun findPlace(spoken: String, alternatives: List<String>, mustConfirm: Boolean) {
        // The user's own places first: no map knows where "home" is.
        savedPlaces.find(alternatives)?.let { saved ->
            goTo(GeocodedPlace(lat = saved.at.lat, lon = saved.at.lon, displayName = saved.name, name = saved.name))
            return
        }
        // "Take me to Sanima Bank" straight after "what's nearby?" listed it.
        NearbyLandmarks.find(alternatives, listedLandmarks)?.let { landmark ->
            goTo(GeocodedPlace(lat = landmark.at.lat, lon = landmark.at.lon, displayName = landmark.name, name = landmark.name))
            return
        }
        placeAlternatives = alternatives
        stopNavigation()
        clearPendingPlace()
        currentScreen = MenuOption.NAVIGATE
        awaiting = Awaiting.NOTHING
        say("Looking for $spoken.")

        routeJob?.cancel()
        routeJob = scope.launch {
            val here = obtainFix() ?: return@launch
            statusMessage = "Looking up $spoken…"
            val origin = LatLon(here.latitude, here.longitude)
            when (val found = placeResolver.resolve(alternatives, near = origin)) {
                PlaceResolution.Offline -> ask(
                    "I couldn't reach the map service. Check your internet connection, " +
                        "then tell me where you want to go.",
                    Awaiting.DESTINATION
                )

                PlaceResolution.NotFound -> ask(
                    "Sorry, I couldn't find $spoken. Try saying the name again, " +
                        "or a well known place near it.",
                    Awaiting.DESTINATION
                )

                is PlaceResolution.Found ->
                    if (found.needsConfirmation || mustConfirm) {
                        offerPlace(found.place, found.others, note = found.note, spokenAs = found.spoken)
                    } else {
                        startRoute(found.place, here)
                    }
            }
        }
    }

    /** "Did you mean Bhatbhateni, near Naxal?" — and waits for yes or no. */
    private fun offerPlace(
        place: GeocodedPlace,
        others: List<GeocodedPlace>,
        prefix: String = "Did you mean",
        note: String? = null,
        spokenAs: String = place.displayName,
    ) {
        pendingPlace = place
        otherPlaces = others
        pendingDestination = spokenAs
        currentScreen = MenuOption.NAVIGATE
        val lead = note?.let { "$it " }.orEmpty()
        ask("$lead$prefix $spokenAs?", Awaiting.CONFIRM_DESTINATION)
    }

    /** Sets off to an already-found place, after the user confirmed it. */
    private fun goTo(place: GeocodedPlace) {
        stopNavigation()
        currentScreen = MenuOption.NAVIGATE
        awaiting = Awaiting.NOTHING
        say("Okay, finding a walking route.")
        routeJob?.cancel()
        routeJob = scope.launch {
            val here = obtainFix() ?: return@launch
            startRoute(place, here)
        }
    }

    /**
     * A usable GPS fix, or null after telling the user why there is none and
     * asking them to try again.
     */
    private suspend fun obtainFix(): Location? {
        if (!LocationHelper.hasLocationPermission(app)) {
            // Asked now, the first time it's needed, rather than at launch.
            say("Netra needs location access to give directions. Please allow it, then tell me where to go.") {
                requestPermission(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            return null
        }
        if (!LocationHelper.isLocationEnabled(app)) {
            ask(
                "Location is switched off on your phone. Please turn it on, then tell me where you want to go.",
                Awaiting.DESTINATION
            )
            return null
        }
        statusMessage = "Finding your position…"
        val here = locationHelper.awaitFix()
        if (here == null) {
            ask(
                "I couldn't get a GPS signal. Try moving somewhere with a clearer view of the sky, " +
                    "then tell me where you want to go.",
                Awaiting.DESTINATION
            )
            return null
        }
        currentLocation = here
        heading.onLocation(here)
        return here
    }

    private suspend fun startRoute(place: GeocodedPlace, here: Location) {
        statusMessage = "Building your route…"
        val origin = LatLon(here.latitude, here.longitude)
        val target = place.latLon
        val route = RoutingManager.fetchRoute(origin, target)
        if (route == null || route.steps.isEmpty()) {
            ask(
                "Sorry, I couldn't work out a walking route to ${place.displayName}. " +
                    "Check your internet, or tell me somewhere else.",
                Awaiting.DESTINATION
            )
            return
        }

        navEngine.reset()
        statusMessage = null
        navState = NavigationState(
            isActive = true,
            destinationName = place.displayName,
            routeResult = route,
            destinationLatLon = route.destination ?: target,
            currentStepIndex = 0,
            remainingMeters = route.totalMeters
        )

        if (heading.hasCompass) heading.start()
        locationHelper.startLocationUpdates(LocationMode.NAVIGATING) { location ->
            onNavigationFix(location)
        }
        startPocketGuidance(place)

        val departure = navEngine.departureAnnouncement(navState, toFix(here))
        say(departure, flush = true)
        llm.noteAssistantSaid(departure)

        if (heading.needsCalibration) {
            say(
                "My compass needs calibrating. Wave the phone in a figure of eight to fix it.",
                flush = false
            )
        }
    }

    private fun toFix(location: Location) = Fix(
        point = LatLon(location.latitude, location.longitude),
        accuracyM = if (location.hasAccuracy()) location.accuracy else DEFAULT_ACCURACY_M,
        // elapsedRealtime, not wall clock: it never jumps when the network
        // updates the time, so the announcement cooldowns cannot misfire.
        timeMs = SystemClock.elapsedRealtime(),
        heading = heading.heading(),
        speedMps = if (location.hasSpeed()) location.speed else null
    )

    private fun onNavigationFix(location: Location) {
        currentLocation = location
        heading.onLocation(location)

        val update = navEngine.update(navState, toFix(location))
        navState = update.state
        updatePocketGuidance()
        prefetchSurroundings(location)
        calloutLandmark(location)

        for (event in update.events) {
            when (event) {
                is NavEvent.Say -> say(event.text, flush = event.flush, tag = event.tag)

                is NavEvent.TurnBuzz -> haptics.turn(event.leftNotRight)

                NavEvent.OffRouteBuzz -> haptics.offRoute()

                NavEvent.Arrived -> {
                    haptics.arrived()
                    beginIdleTracking()
                    // Directions are done; no need to keep the phone awake.
                    stopPocketGuidance()
                }

                is NavEvent.Reroute -> reroute(event.from)
            }
        }
    }

    /**
     * "Passing Sanima Bank, on your right." Only between turns, never over
     * other speech, and from the map already fetched ahead.
     */
    private fun calloutLandmark(location: Location) {
        if (!landmarkCallouts || !navState.isActive || tts.isSpeaking || isListening) return
        if (navState.distanceToNextTurn < CALLOUT_QUIET_NEAR_TURN_M) return
        val here = LatLon(location.latitude, location.longitude)
        val landmarks = (surroundingsNear(here)?.landmarks ?: return) + savedAsLandmarks()
        callouts.next(here, heading.heading(), landmarks, SystemClock.elapsedRealtime())?.let { say(it, flush = false) }
    }

    private fun reroute(from: LatLon) {
        val destination = navState.destinationLatLon ?: return
        scope.launch {
            val route = RoutingManager.fetchRoute(from, destination)
            if (route != null && route.steps.isNotEmpty()) {
                navEngine.reset()
                navState = navState.copy(
                    routeResult = route,
                    currentStepIndex = 0,
                    remainingMeters = route.totalMeters,
                    isRerouting = false,
                    isOffRoute = false
                )
                val first = route.steps.firstOrNull()?.instruction.orEmpty()
                say("New route found. $first.", flush = false)
            } else {
                navState = navState.copy(isRerouting = false)
                say("I couldn't recalculate. Try heading back to the road.", flush = false)
            }
        }
    }

    // ── Permissions ──────────────────────────────────────────────────────────

    /**
     * At launch, asks for the microphone if it's missing. Returns true when a
     * permission dialog was shown. Camera and location are asked for the first
     * time a feature needs them, when the reason is obvious.
     */
    fun requestMissingPermissions(): Boolean {
        if (permissionsRequested) return false
        val needed = STARTUP_PERMISSIONS.filter {
            ContextCompat.checkSelfPermission(app, it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isEmpty()) {
            beginIdleTracking()
            return false
        }
        permissionsRequested = true
        val launcher = onRequestPermissions ?: return false
        launcher(needed.toTypedArray())
        return true
    }

    /** Precise, not only approximate, location; see [answerWhereAmI]. */
    fun hasPreciseLocation(): Boolean = LocationHelper.hasPreciseLocationPermission(app)

    fun hasPermission(permission: String): Boolean {
        val granted = { p: String -> ContextCompat.checkSelfPermission(app, p) == PackageManager.PERMISSION_GRANTED }
        return if (permission == Manifest.permission.ACCESS_FINE_LOCATION) {
            granted(Manifest.permission.ACCESS_FINE_LOCATION) || granted(Manifest.permission.ACCESS_COARSE_LOCATION)
        } else {
            granted(permission)
        }
    }

    /** Several permissions together, with the same short spoken result. */
    fun requestPermissions(permissions: Array<String>) {
        val launcher = onRequestPermissions ?: return
        singlePermissionRequest = true
        launcher(permissions)
    }

    /** One permission, asked for from Settings. */
    fun requestPermission(permission: String) {
        val launcher = onRequestPermissions ?: return
        singlePermissionRequest = true
        val asked = if (permission == Manifest.permission.ACCESS_FINE_LOCATION) {
            // Notifications go with location: they're how directions show on
            // the lock screen, and asking now means asking once.
            val notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                listOf(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                emptyList()
            }
            (listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION) + notifications)
                .toTypedArray()
        } else {
            arrayOf(permission)
        }
        launcher(asked)
    }

    /**
     * Netra's page in Android settings. Once a permission has been refused
     * twice Android stops showing the dialog, and this is the only way back.
     */
    fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            app.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            say("I couldn't open Android settings on this phone.")
        }
    }

    private var singlePermissionRequest = false

    fun onPermissionsResult(granted: Map<String, Boolean>) {
        permissionsVersion++
        refreshContactHints()
        if (singlePermissionRequest) {
            singlePermissionRequest = false
            val allowed = granted.values.any { it }
            if (allowed && LocationHelper.hasLocationPermission(app)) beginIdleTracking()
            if (onboardingStep == OnboardingStep.PERMISSIONS) {
                showOnboardingStep(OnboardingStep.READY)
                return
            }
            say(if (allowed) "Allowed." else "Not allowed. If no dialog appeared, use Open Android settings.")
            return
        }
        val locationGranted = granted[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            granted[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (locationGranted) beginIdleTracking()

        val message = when {
            !hasMic() ->
                "Without microphone access I can't hear you. You can allow it in Android settings."

            !LocationHelper.hasLocationPermission(app) ->
                "Without location access I can't give you directions."

            else -> null
        }
        // Now that the dialog is gone, the conversation can start: the mic was
        // held back from opening underneath it.
        val listen = {
            scope.launch {
                delay(MIC_SETTLE_MS)
                if (hasMic() && !isListening && !tts.isSpeaking) startListening(fromPress = false)
            }
            Unit
        }
        when {
            message != null && hasMic() -> say(message, andThen = listen)
            message != null -> say(message)
            else -> say("Thank you. How can I help you?", andThen = listen)
        }
    }

    companion object {
        val STARTUP_PERMISSIONS = arrayOf(Manifest.permission.RECORD_AUDIO)

        /** Pause between an announcement ending and the microphone opening. */
        private const val MIC_SETTLE_MS = 300L

        /**
         * Read out for the owner to repeat while Netra learns their voice.
         * Like real commands, with Kathmandu names, and long enough (two to
         * four seconds) for the speaker model.
         */
        private val SETUP_SENTENCES = listOf(
            "Netra, take me to the nearest bus stop on the main road.",
            "What is the weather like in Kathmandu this afternoon?",
            "Please read this note and tell me how much money it is."
        )

        /** Longest any one setup announcement is waited for. */
        private const val SAY_TIMEOUT_MS = 20_000L

        /** Tries per setup sentence before giving up. */
        private const val SETUP_TRIES = 3

        /** After this many turns in a row that weren't the owner, explain how to fix it. */
        private const val STRANGER_HINT_AFTER = 3

        /** Before listening for a yes or no; the question ends with a name, so an echo is harmless. */
        private const val REPLY_SETTLE_MS = 120L

        /** For the weather when the user's position isn't known. */
        private val KATHMANDU = LatLon(27.7172, 85.3240)
        private const val WEATHER_FIX_TIMEOUT_MS = 5_000L

        /** Questions kept on the Ask Netra screen. */
        private const val MAX_TURNS = 30

        /** Searched first for "near me"; widened once if nothing is found. */
        private const val NEARBY_RADIUS_M = 1_500
        private const val NEARBY_WIDER_RADIUS_M = 4_000
        private const val NEARBY_FIX_TIMEOUT_MS = 10_000L

        /** How many of the closest are reordered to put named places first. */
        private const val NEARBY_CONSIDERED = 3

        /** How many are offered, one after another, if the user says no. */
        private const val NEARBY_OFFERED = 3

        /** How often the navigation notification may change. */
        private const val NOTICE_INTERVAL_MS = 4_000L
        private const val NOTICE_ROUNDING_M = 10

        /** Seconds to cancel a help message before it is sent. */
        private const val EMERGENCY_COUNTDOWN_S = 5

        /** How long to wait for a GPS fix before sending without one. */
        private const val EMERGENCY_FIX_TIMEOUT_MS = 8_000L

        /** How long past the countdown to keep waiting for a precise fix. */
        private const val EMERGENCY_FIX_EXTRA_MS = 3_000L

        /** A fix this good is precise enough to name the street and corner. */
        private const val PRECISE_ACCURACY_M = 12f
        private const val WHERE_FIX_TIMEOUT_MS = 10_000L
        private const val WHERE_SLOW_MS = 2_000L
        private const val WHERE_MAP_TIMEOUT_MS = 6_000L
        private const val LANDMARKS_FIX_TIMEOUT_MS = 6_000L
        private const val LANDMARKS_MAP_TIMEOUT_MS = 10_000L

        private const val SAVED_PLACE_KIND = "saved place"

        /** A saved place this far out is worth warning about. */
        private const val SAVE_WEAK_FIX_M = 25f

        /** No landmark chatter this close to a turn: the turn matters more. */
        private const val CALLOUT_QUIET_NEAR_TURN_M = 30f

        /** Fetched ahead with a 200 m radius, so it still covers anywhere within this of its centre. */
        private const val SURROUNDINGS_REFETCH_M = 100.0
        private const val SURROUNDINGS_MAX_AGE_MS = 30 * 60_000L
        private const val SURROUNDINGS_MIN_GAP_MS = 60_000L
        private const val SURROUNDINGS_FETCH_TIMEOUT_MS = 30_000L

        private val CANCEL_INTENTS = setOf(VoiceIntent.HOME, VoiceIntent.STOP_NAVIGATION, VoiceIntent.CONFIRM_NO)
        private val CANCEL_WORDS = setOf("cancel", "stop", "no", "dont", "wait", "abort")

        /** How long a second back gesture has to end a running route. */
        private const val BACK_CONFIRM_MS = 4_000L
        private const val DAY_MS = 86_400_000L

        /** Time for the "mic open" beep to finish before the recognizer starts. */
        private const val EARCON_GAP_MS = 250L

        /**
         * Safety net for a recognizer that never calls back. Without it a single
         * silent failure leaves isListening stuck true and every later press is
         * ignored, which looks exactly like the app having gone deaf.
         */
        private const val LISTEN_WATCHDOG_MS = 15_000L

        /**
         * How long to wait before saying something reassuring. Only reached when
         * the rule router could not place the utterance and the language model
         * is being consulted, which takes seconds on a mid-range phone.
         */
        private const val THINKING_FILLER_MS = 1200L
        private const val WAIT_PIP_MS = 1500L
        private const val WAIT_WORDS_MS = 6000L
        private const val WAIT_WORDS_GAP_MS = 15_000L

        /** Give up on auto-listening after this many unintelligible turns. */
        private const val MAX_FAILED_ATTEMPTS = 3

        /** Commands worth biasing the recognizer towards, besides place names. */
        private val COMMAND_HINTS = listOf(
            "navigate", "take me to", "main menu", "stop navigation", "where am I",
            "what's around me", "ask Netra", "settings", "repeat", "speak slower", "speak faster",
            "change your voice"
        )

        /** Recognizers cap the bias list; beyond this more names stop helping. */
        private const val MAX_HINTS = 100
        private const val MAX_CONTACT_HINTS = 20

        private val REPLY_HINTS = listOf("yes", "no", "call", "cancel")
        private val EMERGENCY_SERVICES = setOf("police", "ambulance", "hospital", "fire")

        private const val RATE_STEP = 0.15f

        /** Android's text-to-speech settings screen (engine, voices, downloads). */
        private const val TTS_SETTINGS_ACTION = "com.android.settings.TTS_SETTINGS"
        private const val ADDRESS_REFRESH_M = 150f
        private const val DEFAULT_ACCURACY_M = 25f
    }
}
