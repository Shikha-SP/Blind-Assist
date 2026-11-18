package io.github.shikhasp.netra

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.core.content.ContextCompat
import io.github.shikhasp.netra.feature.assistant.AnswerScreen
import io.github.shikhasp.netra.feature.camera.CameraScreen
import io.github.shikhasp.netra.feature.home.HomeScreen
import io.github.shikhasp.netra.feature.home.MenuOption
import io.github.shikhasp.netra.feature.navigation.NavigationScreen
import io.github.shikhasp.netra.feature.settings.SettingsScreen
import io.github.shikhasp.netra.ui.rememberScreenReaderEnabled
import io.github.shikhasp.netra.ui.theme.NetraTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Thin shell. All behaviour lives in [NetraController]; this wires it to the
 * Android lifecycle, permissions and Compose.
 */
class MainActivity : ComponentActivity() {

    private val netraViewModel: NetraViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        org.osmdroid.config.Configuration.getInstance().userAgentValue = "Netra/1.0 ($packageName)"

        setContent {
            NetraTheme {
                val screenReaderOn by rememberScreenReaderEnabled()

                // Held by a ViewModel so a rotation or theme change does not
                // reload the 297 MB language model.
                val netra = netraViewModel.controller

                // Users toggle TalkBack mid-session, so this is pushed in on
                // every change rather than captured once.
                LaunchedEffect(screenReaderOn) { netra.screenReaderOn = screenReaderOn }

                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { result -> netra.onPermissionsResult(result) }

                DisposableEffect(netra) {
                    netra.onRequestPermissions = { permissionLauncher.launch(it) }
                    netra.start()
                    val debugHook = if (BuildConfig.DEBUG) registerDebugSpeech(netra) else null
                    onDispose {
                        debugHook?.let { unregisterReceiver(it) }
                        netra.onRequestPermissions = null
                        netra.stop()
                    }
                }

                NetraApp(netra = netra, screenReaderOn = screenReaderOn)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Picks up a voice change made in the phone's text-to-speech settings.
        netraViewModel.controller.onResumed()
    }

    /**
     * Debug builds only. Lets a developer drive the app without speaking:
     *
     *     adb shell am broadcast -a io.github.shikhasp.netra.DEBUG_SAY \
     *         --es text "take me to naxal bhatai"
     *
     * Several recognizer alternatives can be given separated by "|".
     */
    private fun registerDebugSpeech(netra: NetraController): BroadcastReceiver {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val text = intent?.getStringExtra("text") ?: return
                netra.simulateSpeech(text.split("|").map { it.trim() }.filter { it.isNotEmpty() })
            }
        }
        // Exported so the adb shell can reach it; never registered in release.
        ContextCompat.registerReceiver(
            this,
            receiver,
            IntentFilter(DEBUG_SAY_ACTION),
            ContextCompat.RECEIVER_EXPORTED
        )
        return receiver
    }

    private companion object {
        const val DEBUG_SAY_ACTION = "io.github.shikhasp.netra.DEBUG_SAY"
    }
}

/**
 * Screen switch plus the press-and-hold gesture layer.
 *
 * The gesture is installed only when TalkBack is off. With touch exploration on
 * the system consumes touches before they reach the app, so the gesture would
 * never fire; those users get an explicit microphone button on every screen
 * instead.
 */
@Composable
private fun NetraApp(netra: NetraController, screenReaderOn: Boolean) {
    val scope = rememberCoroutineScope()

    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (screenReaderOn) {
                        Modifier
                    } else {
                        Modifier.pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                val longPress = scope.launch {
                                    delay(LONG_PRESS_MS)
                                    netra.onPressStart()
                                }
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.changes.all { !it.pressed }) {
                                        longPress.cancel()
                                        netra.onPressEnd()
                                        break
                                    }
                                }
                            }
                        }
                    }
                )
        ) {
            val padding = Modifier.padding(innerPadding)

            when (netra.currentScreen) {
                null -> HomeScreen(
                    isListening = netra.isListening,
                    isThinking = netra.isThinking,
                    partialText = netra.partialText,
                    screenReaderOn = screenReaderOn,
                    statusMessage = netra.statusMessage,
                    onOptionSelected = netra::selectOption,
                    onToggleListening = netra::toggleListening,
                    modifier = padding
                )

                MenuOption.NAVIGATE -> NavigationScreen(
                    navState = netra.navState,
                    onStop = { netra.goHome("Navigation stopped. Main menu.") },
                    isListening = netra.isListening,
                    isThinking = netra.isThinking,
                    partialText = netra.partialText,
                    screenReaderOn = screenReaderOn,
                    onToggleListening = netra::toggleListening,
                    statusMessage = netra.statusMessage.takeIf { !netra.navState.isActive },
                    modifier = padding
                )

                MenuOption.WHATS_AROUND_ME -> CameraScreen(
                    onBack = { netra.goHome() },
                    isListening = netra.isListening,
                    isThinking = netra.isThinking,
                    partialText = netra.partialText,
                    screenReaderOn = screenReaderOn,
                    onToggleListening = netra::toggleListening,
                    statusMessage = netra.statusMessage,
                    modifier = padding
                )

                MenuOption.ASK_NETRA -> AnswerScreen(
                    title = "Ask Netra",
                    question = netra.lastQuestion,
                    // While an answer is on its way, say so, rather than
                    // leaving the previous question's answer on screen.
                    message = when {
                        netra.isThinking -> "Looking that up…"
                        netra.lastAnswer != null -> netra.lastAnswer!!
                        else -> netra.statusMessage ?: "Ask me anything, like, what is an apple?"
                    },
                    onBack = { netra.goHome() },
                    isListening = netra.isListening,
                    isThinking = netra.isThinking,
                    partialText = netra.partialText,
                    screenReaderOn = screenReaderOn,
                    onToggleListening = netra::toggleListening,
                    modifier = padding
                )

                MenuOption.SETTINGS -> SettingsScreen(
                    speechRate = netra.speechRate,
                    onSpeechRateChange = netra::applySpeechRate,
                    useLlmFallback = netra.useLlmFallback,
                    onUseLlmFallbackChange = netra::applyLlmFallback,
                    headingGuidance = netra.headingGuidance,
                    onHeadingGuidanceChange = netra::applyHeadingGuidance,
                    voiceName = netra.voiceName,
                    onNextVoice = netra::nextVoice,
                    onMoreVoices = netra::openVoiceSettings,
                    onBack = { netra.goHome() },
                    isListening = netra.isListening,
                    isThinking = netra.isThinking,
                    partialText = netra.partialText,
                    screenReaderOn = screenReaderOn,
                    onToggleListening = netra::toggleListening,
                    modifier = padding
                )

                else -> LaunchedEffect(Unit) { netra.goHome(announce = null) }
            }
        }
    }
}

/** How long the user has to hold before the microphone opens. */
private const val LONG_PRESS_MS = 500L
