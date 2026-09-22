package com.example.blindassist

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.example.blindassist.audio.GeminiManager
import com.example.blindassist.audio.MenuOption
import com.example.blindassist.audio.NavigationHelper
import com.example.blindassist.audio.TtsManager
import com.example.blindassist.audio.VoiceRecognizer
import com.example.blindassist.ui.screens.HomeScreen
import com.example.blindassist.ui.screens.NavigationScreen
import com.example.blindassist.ui.screens.PlaceholderScreen
import com.example.blindassist.ui.theme.BlindAssistTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Tracks what the app is currently waiting for from the user.
 * NONE       → normal menu mode
 * DESTINATION → we asked "where do you want to go?" and are waiting for a place name
 * QUESTION    → we are in Ask mode and waiting for the user's question
 */
private enum class AwaitingInput { NONE, DESTINATION, QUESTION }

class MainActivity : ComponentActivity() {

    private lateinit var ttsManager: TtsManager
    private lateinit var geminiManager: GeminiManager
    private var voiceRecognizer: VoiceRecognizer? = null

    private val aiScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Initialize osmdroid configuration user agent following OSM tile usage policy
        org.osmdroid.config.Configuration.getInstance().userAgentValue = "Netra/1.0 ($packageName)"

        ttsManager    = TtsManager(this)
        geminiManager = GeminiManager(BuildConfig.GEMINI_API_KEY)

        setContent {
            BlindAssistTheme(darkTheme = true, dynamicColor = false) {

                var currentScreen  by remember { mutableStateOf<MenuOption?>(null) }
                var isListening    by remember { mutableStateOf(false) }
                var awaitingInput  by remember { mutableStateOf(AwaitingInput.NONE) }
                val context = LocalContext.current

                // ── Mic permission launcher ─────────────────────────────────
                val micPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { isGranted ->
                    if (!isGranted) {
                        ttsManager.speak(
                            "Microphone access was not granted. You can still use the on-screen buttons.",
                            flush = true
                        )
                    }
                }

                fun ensureMicPermission(onGranted: () -> Unit) {
                    val granted = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) onGranted()
                    else {
                        ttsManager.speak(
                            "Netra needs microphone access. Please allow it.",
                            flush = true
                        ) { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                    }
                }

                // ── Push-to-talk handlers ───────────────────────────────────
                val onPressStart: () -> Unit = {
                    ensureMicPermission {
                        if (!isListening) {
                            ttsManager.stop()
                            triggerHapticFeedback()
                            isListening = true
                            voiceRecognizer?.startListening()
                        }
                    }
                }

                val onPressEnd: () -> Unit = {
                    if (isListening) voiceRecognizer?.stopListening()
                }

                // ── Launch Maps and reset state ─────────────────────────────
                fun launchNavigation(destination: String) {
                    ttsManager.speak("Navigating to $destination.", flush = true)
                    NavigationHelper.navigateTo(context, destination)
                    awaitingInput = AwaitingInput.NONE
                }

                // ── Core result handler (called from both local match + Gemini) ──
                fun handleParsedResult(
                    option: MenuOption,
                    destination: String?,   // Gemini-extracted place name, may be null
                    question: String?,      // Gemini-extracted clean question, may be null
                    rawText: String         // original speech (used as fallback question)
                ) {
                    awaitingInput = AwaitingInput.NONE
                    when (option) {

                        MenuOption.HOME -> {
                            currentScreen = null
                            ttsManager.speak("Returning to homepage.", flush = true)
                        }

                        MenuOption.NAVIGATE -> {
                            currentScreen = MenuOption.NAVIGATE
                            if (!destination.isNullOrBlank()) {
                                launchNavigation(destination)
                            } else {
                                awaitingInput = AwaitingInput.DESTINATION
                                ttsManager.speak(
                                    "Where do you want to go? Press and hold to say the place.",
                                    flush = true
                                )
                            }
                        }

                        MenuOption.WHATS_AROUND_ME -> {
                            currentScreen = MenuOption.WHATS_AROUND_ME
                            ttsManager.speak(
                                "Looking around you. This feature is coming soon.",
                                flush = true
                            )
                        }

                        MenuOption.ASK_BLIND_ASSIST -> {
                            currentScreen = MenuOption.ASK_BLIND_ASSIST
                            val q = question ?: rawText.takeIf { it.isNotBlank() }
                            if (!q.isNullOrBlank()) {
                                ttsManager.speak("Let me find that out for you.", flush = true)
                                aiScope.launch {
                                    val answer = geminiManager.askQuestion(q)
                                    ttsManager.speak(answer, flush = true)
                                }
                            } else {
                                awaitingInput = AwaitingInput.QUESTION
                                ttsManager.speak(
                                    "What would you like to know? Press and hold to ask.",
                                    flush = true
                                )
                            }
                        }

                        MenuOption.SETTINGS -> {
                            currentScreen = MenuOption.SETTINGS
                            ttsManager.speak("Opening settings.", flush = true)
                        }

                        MenuOption.REPEAT -> {
                            ttsManager.speakGreetingAndMenu(isRepeat = true)
                        }

                        MenuOption.UNKNOWN -> {
                            ttsManager.speak(
                                "I didn't understand that. Press and hold anywhere to try again.",
                                flush = true
                            )
                        }
                    }
                }

                // ── VoiceRecognizer lifecycle ───────────────────────────────
                DisposableEffect(Unit) {
                    voiceRecognizer = VoiceRecognizer(
                        context = context,
                        onResult = { localOption, rawText, _ ->
                            isListening = false

                            // ── Handle follow-up inputs first ───────────────
                            when (awaitingInput) {
                                AwaitingInput.DESTINATION -> {
                                    if (rawText.isNotBlank()) {
                                        awaitingInput = AwaitingInput.NONE
                                        launchNavigation(rawText)
                                    } else {
                                        ttsManager.speak(
                                            "Didn't catch that. Press and hold to say the destination.",
                                            flush = true
                                        )
                                    }
                                    return@VoiceRecognizer
                                }
                                AwaitingInput.QUESTION -> {
                                    if (rawText.isNotBlank()) {
                                        awaitingInput = AwaitingInput.NONE
                                        ttsManager.speak("Let me find that out for you.", flush = true)
                                        aiScope.launch {
                                            val answer = geminiManager.askQuestion(rawText)
                                            ttsManager.speak(answer, flush = true)
                                        }
                                    } else {
                                        ttsManager.speak(
                                            "Didn't catch that. Press and hold to ask your question.",
                                            flush = true
                                        )
                                    }
                                    return@VoiceRecognizer
                                }
                                AwaitingInput.NONE -> { /* fall through to normal menu parsing */ }
                            }

                            // ── Normal menu intent parsing ──────────────────
                            if (localOption != MenuOption.UNKNOWN) {
                                handleParsedResult(localOption, null, null, rawText)
                            } else if (rawText.isNotBlank()) {
                                ttsManager.speak("Let me think about that.", flush = true)
                                aiScope.launch {
                                    val parsed = geminiManager.parseIntent(rawText)
                                    handleParsedResult(
                                        parsed.option,
                                        parsed.destination,
                                        parsed.cleanQuestion,
                                        rawText
                                    )
                                }
                            } else {
                                ttsManager.speak(
                                    "Didn't catch that. Press and hold to try again.",
                                    flush = true
                                )
                            }
                        },
                        onError = { errCode, _ ->
                            isListening = false
                            val msg = if (errCode == "no_match" || errCode == "timeout")
                                "Didn't catch that. Press and hold to try again."
                            else
                                "Something went wrong with the microphone. Press and hold to try again."
                            ttsManager.speak(msg, flush = true)
                        }
                    )
                    onDispose { voiceRecognizer?.destroy() }
                }

                // ── Startup greeting ────────────────────────────────────────
                DisposableEffect(Unit) {
                    ttsManager.onReadyCallback = {
                        ttsManager.speakGreetingAndMenu {
                            val granted = ContextCompat.checkSelfPermission(
                                context, Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!granted) {
                                ttsManager.speak(
                                    "To use voice commands, please allow microphone access.",
                                    flush = true
                                ) { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                            }
                        }
                    }
                    onDispose { ttsManager.onReadyCallback = null }
                }

                // ── Screen routing with global push-to-talk touch listener (1.5s long-press) ──
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                coroutineScope {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        // Wait 1.5 seconds of holding before activating mic listening
                                        val longPressJob = launch {
                                            delay(1500L)
                                            onPressStart()
                                        }
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val allUp = event.changes.all { !it.pressed }
                                            if (allUp) {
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
                                isListening   = isListening,
                                onOptionSelected = { option ->
                                    handleParsedResult(option, null, null, "")
                                },
                                onPressStart  = onPressStart,
                                onPressEnd    = onPressEnd,
                                modifier      = Modifier.padding(innerPadding)
                            )

                            MenuOption.NAVIGATE -> NavigationScreen(
                                onBack  = { currentScreen = null; ttsManager.speak("Main menu.", flush = true) },
                                isListening = isListening,
                                modifier = Modifier.padding(innerPadding)
                            )

                            MenuOption.WHATS_AROUND_ME -> PlaceholderScreen(
                                title   = "What's Around Me?",
                                message = "Environmental assistance will be available here.",
                                onBack  = { currentScreen = null; ttsManager.speak("Main menu.", flush = true) },
                                isListening = isListening,
                                modifier = Modifier.padding(innerPadding)
                            )

                            MenuOption.ASK_BLIND_ASSIST -> PlaceholderScreen(
                                title   = "Ask Netra",
                                message = "Voice assistant will be available here.",
                                onBack  = { currentScreen = null; ttsManager.speak("Main menu.", flush = true) },
                                isListening = isListening,
                                modifier = Modifier.padding(innerPadding)
                            )

                            MenuOption.SETTINGS -> PlaceholderScreen(
                                title   = "Settings",
                                message = "Settings will be available here.",
                                onBack  = { currentScreen = null; ttsManager.speak("Main menu.", flush = true) },
                                isListening = isListening,
                                modifier = Modifier.padding(innerPadding)
                            )

                            else -> { currentScreen = null }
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
                    android.os.VibrationEffect.createOneShot(50, android.os.VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(50)
            }
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        super.onDestroy()
        ttsManager.shutdown()
        voiceRecognizer?.destroy()
    }
}