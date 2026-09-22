package com.example.blindassist

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.example.blindassist.audio.MenuOption
import com.example.blindassist.audio.TtsManager
import com.example.blindassist.audio.VoiceRecognizer
import com.example.blindassist.ui.screens.HomeScreen
import com.example.blindassist.ui.screens.PlaceholderScreen
import com.example.blindassist.ui.theme.BlindAssistTheme

class MainActivity : ComponentActivity() {

    private lateinit var ttsManager: TtsManager
    private var voiceRecognizer: VoiceRecognizer? = null

    // State callback references for hardware button handling
    private var triggerVoiceInputLambda: (() -> Unit)? = null
    private var cancelVoiceInputLambda: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        ttsManager = TtsManager(this)

        setContent {
            BlindAssistTheme(darkTheme = true, dynamicColor = false) {
                var currentScreen by remember { mutableStateOf<MenuOption?>(null) }
                var isListening by remember { mutableStateOf(false) }
                val context = LocalContext.current

                // Launcher for microphone permission
                val micPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { isGranted ->
                    if (isGranted) {
                        ttsManager.speak("Microphone access enabled.", flush = true) {
                            startVoiceListening(
                                onListeningStateChange = { isListening = it },
                                onNavigate = { currentScreen = it }
                            )
                        }
                    } else {
                        ttsManager.speak(
                            "Microphone access was not granted. You can still use the buttons on the screen or press Volume Up.",
                            flush = true
                        )
                    }
                }

                // Voice Trigger Helper
                val requestVoiceInput = {
                    val hasPermission = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED

                    if (hasPermission) {
                        startVoiceListening(
                            onListeningStateChange = { isListening = it },
                            onNavigate = { currentScreen = it }
                        )
                    } else {
                        ttsManager.speak(
                            "Blind Assist needs microphone access to understand your voice commands. Please allow microphone access.",
                            flush = true
                        ) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                }

                // Store lambdas for hardware volume button events
                triggerVoiceInputLambda = requestVoiceInput
                cancelVoiceInputLambda = {
                    ttsManager.stop()
                    voiceRecognizer?.stopListening()
                    isListening = false
                }

                // Initialize VoiceRecognizer
                DisposableEffect(Unit) {
                    voiceRecognizer = VoiceRecognizer(
                        context = context,
                        onResult = { option, _ ->
                            isListening = false
                            handleOptionSelection(
                                option = option,
                                onNavigate = { currentScreen = it },
                                onRequestListening = requestVoiceInput
                            )
                        },
                        onError = { _ ->
                            isListening = false
                            ttsManager.speak(
                                "I didn't understand that. Please say 1, 2, 3, 4, or repeat.",
                                flush = true
                            )
                        }
                    )

                    onDispose {
                        voiceRecognizer?.destroy()
                    }
                }

                // Announce welcome message & menu on initial launch, then auto-listen
                LaunchedEffect(Unit) {
                    ttsManager.speakGreetingAndMenu {
                        val hasPermission = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasPermission) {
                            startVoiceListening(
                                onListeningStateChange = { isListening = it },
                                onNavigate = { currentScreen = it }
                            )
                        }
                    }
                }

                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    when (val screen = currentScreen) {
                        null -> {
                            HomeScreen(
                                isListening = isListening,
                                onOptionSelected = { option ->
                                    handleOptionSelection(
                                        option = option,
                                        onNavigate = { currentScreen = it },
                                        onRequestListening = requestVoiceInput
                                    )
                                },
                                onVoiceInputRequested = requestVoiceInput,
                                modifier = Modifier.padding(innerPadding)
                            )
                        }

                        MenuOption.NAVIGATE -> {
                            PlaceholderScreen(
                                title = "Navigate",
                                message = "Navigation will be available here.",
                                onBack = {
                                    currentScreen = null
                                    ttsManager.speak("Main menu.", flush = true)
                                },
                                modifier = Modifier.padding(innerPadding)
                            )
                        }

                        MenuOption.WHATS_AROUND_ME -> {
                            PlaceholderScreen(
                                title = "What's Around Me?",
                                message = "Environmental assistance will be available here.",
                                onBack = {
                                    currentScreen = null
                                    ttsManager.speak("Main menu.", flush = true)
                                },
                                modifier = Modifier.padding(innerPadding)
                            )
                        }

                        MenuOption.ASK_BLIND_ASSIST -> {
                            PlaceholderScreen(
                                title = "Ask Blind Assist",
                                message = "Voice assistant will be available here.",
                                onBack = {
                                    currentScreen = null
                                    ttsManager.speak("Main menu.", flush = true)
                                },
                                modifier = Modifier.padding(innerPadding)
                            )
                        }

                        MenuOption.SETTINGS -> {
                            PlaceholderScreen(
                                title = "Settings",
                                message = "Settings will be available here.",
                                onBack = {
                                    currentScreen = null
                                    ttsManager.speak("Main menu.", flush = true)
                                },
                                modifier = Modifier.padding(innerPadding)
                            )
                        }

                        MenuOption.REPEAT, MenuOption.UNKNOWN -> {
                            currentScreen = null
                        }
                    }
                }
            }
        }
    }

    // Hardware Volume Button Control for Hands-Free Accessibility
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> {
                triggerVoiceInputLambda?.invoke()
                true
            }
            KeyEvent.KEYCODE_VOLUME_DOWN -> {
                cancelVoiceInputLambda?.invoke()
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    private fun startVoiceListening(
        onListeningStateChange: (Boolean) -> Unit,
        onNavigate: (MenuOption) -> Unit
    ) {
        ttsManager.speak("Listening.", flush = true) {
            onListeningStateChange(true)
            voiceRecognizer?.startListening()
        }
    }

    private fun handleOptionSelection(
        option: MenuOption,
        onNavigate: (MenuOption) -> Unit,
        onRequestListening: () -> Unit
    ) {
        when (option) {
            MenuOption.NAVIGATE -> {
                ttsManager.speak("Navigation selected.", flush = true)
                onNavigate(MenuOption.NAVIGATE)
            }

            MenuOption.WHATS_AROUND_ME -> {
                ttsManager.speak("What's Around Me selected.", flush = true)
                onNavigate(MenuOption.WHATS_AROUND_ME)
            }

            MenuOption.ASK_BLIND_ASSIST -> {
                ttsManager.speak("Ask Blind Assist selected.", flush = true)
                onNavigate(MenuOption.ASK_BLIND_ASSIST)
            }

            MenuOption.SETTINGS -> {
                ttsManager.speak("Settings selected.", flush = true)
                onNavigate(MenuOption.SETTINGS)
            }

            MenuOption.REPEAT -> {
                onNavigate(MenuOption.UNKNOWN)
                ttsManager.speakGreetingAndMenu {
                    onRequestListening()
                }
            }

            MenuOption.UNKNOWN -> {
                ttsManager.speak(
                    "I didn't understand that. Please say 1, 2, 3, 4, or repeat.",
                    flush = true
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        ttsManager.shutdown()
        voiceRecognizer?.destroy()
    }
}