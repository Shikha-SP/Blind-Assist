package com.example.blindassist

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        ttsManager = TtsManager(this)

        setContent {
            BlindAssistTheme(darkTheme = true, dynamicColor = false) {
                var currentScreen by remember { mutableStateOf<MenuOption?>(null) }
                var isListening by remember { mutableStateOf(false) }
                val context = LocalContext.current

                // Launcher for microphone runtime permission
                val micPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { isGranted ->
                    if (isGranted) {
                        ttsManager.speak("Microphone access enabled.", flush = true) {
                            startVoiceListening(
                                onListeningStateChange = { isListening = it },
                                onOptionSelected = { option -> currentScreen = option }
                            )
                        }
                    } else {
                        ttsManager.speak(
                            "Microphone access was not granted. You can still use the buttons on the screen.",
                            flush = true
                        )
                    }
                }

                // Initialize VoiceRecognizer
                DisposableEffect(Unit) {
                    voiceRecognizer = VoiceRecognizer(
                        context = context,
                        onResult = { option, spokenText ->
                            isListening = false
                            handleOptionSelection(option, onNavigate = { currentScreen = it })
                        },
                        onError = { error ->
                            isListening = false
                            ttsManager.speak(
                                "I didn't understand that. Please say one, two, three, or four.",
                                flush = true
                            )
                        }
                    )

                    onDispose {
                        voiceRecognizer?.destroy()
                    }
                }

                // Announce welcome message & main menu on initial launch
                LaunchedEffect(Unit) {
                    ttsManager.speakGreetingAndMenu()
                }

                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    when (val screen = currentScreen) {
                        null -> {
                            HomeScreen(
                                isListening = isListening,
                                onOptionSelected = { option ->
                                    handleOptionSelection(option, onNavigate = { currentScreen = it })
                                },
                                onVoiceInputRequested = {
                                    triggerVoiceInput(
                                        context = context,
                                        onPermissionNeeded = {
                                            // Speak rationale before launching Android permission request
                                            ttsManager.speak(
                                                "Blind Assist needs microphone access to understand your voice commands. Please allow microphone access.",
                                                flush = true
                                            ) {
                                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            }
                                        },
                                        onPermissionGranted = {
                                            startVoiceListening(
                                                onListeningStateChange = { isListening = it },
                                                onOptionSelected = { option -> currentScreen = option }
                                            )
                                        }
                                    )
                                },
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

                        MenuOption.UNKNOWN -> {
                            currentScreen = null
                        }
                    }
                }
            }
        }
    }

    private fun triggerVoiceInput(
        context: android.content.Context,
        onPermissionNeeded: () -> Unit,
        onPermissionGranted: () -> Unit
    ) {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (hasPermission) {
            onPermissionGranted()
        } else {
            onPermissionNeeded()
        }
    }

    private fun startVoiceListening(
        onListeningStateChange: (Boolean) -> Unit,
        onOptionSelected: (MenuOption) -> Unit
    ) {
        ttsManager.speak("Listening.", flush = true) {
            onListeningStateChange(true)
            voiceRecognizer?.startListening()
        }
    }

    private fun handleOptionSelection(option: MenuOption, onNavigate: (MenuOption) -> Unit) {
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

            MenuOption.UNKNOWN -> {
                ttsManager.speak(
                    "I didn't understand that. Please say one, two, three, or four.",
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