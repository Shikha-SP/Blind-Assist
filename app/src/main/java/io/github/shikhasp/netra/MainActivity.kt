package io.github.shikhasp.netra

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.core.content.ContextCompat
import io.github.shikhasp.netra.feature.assistant.AnswerScreen
import io.github.shikhasp.netra.feature.camera.CameraScreen
import io.github.shikhasp.netra.feature.explore.ExploreScreen
import io.github.shikhasp.netra.feature.home.AudioOnlyHome
import io.github.shikhasp.netra.feature.home.HomeScreen
import io.github.shikhasp.netra.feature.home.MenuOption
import io.github.shikhasp.netra.feature.navigation.NavigationScreen
import io.github.shikhasp.netra.feature.settings.PermissionItem
import io.github.shikhasp.netra.feature.settings.SettingsScreen
import io.github.shikhasp.netra.ui.components.NetraBottomBar
import io.github.shikhasp.netra.ui.components.TopLevel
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
            // Held by a ViewModel so a rotation or theme change does not
            // reload the 297 MB language model.
            val netra = netraViewModel.controller

            NetraTheme(settings = netra.settings) {
                val screenReaderOn by rememberScreenReaderEnabled()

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
 * Screen switch, bottom bar, and the press-and-hold gesture layer.
 *
 * The gesture is installed only when TalkBack is off. With touch exploration on
 * the system consumes touches before they reach the app, so the gesture would
 * never fire; those users get the Talk to Netra button on every screen instead.
 */
@Composable
private fun NetraApp(netra: NetraController, screenReaderOn: Boolean) {
    val scope = rememberCoroutineScope()
    val settings = netra.settings
    val screen = netra.currentScreen
    val audioOnly = settings.audioOnly && screen == null
    val topLevel = when (screen) {
        null -> TopLevel.Home
        MenuOption.EXPLORE -> TopLevel.Explore
        MenuOption.SETTINGS -> TopLevel.Settings
        else -> null
    }

    // Android's back gesture goes to Home rather than closing the app.
    BackHandler(enabled = screen != null) { netra.onBackPressed() }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = NetraTheme.colors.background,
        contentColor = NetraTheme.colors.text,
        bottomBar = {
            if (topLevel != null && !audioOnly) {
                NetraBottomBar(
                    current = topLevel,
                    onSelect = {
                        when (it) {
                            TopLevel.Home -> netra.goHome()
                            TopLevel.Explore -> netra.selectOption(MenuOption.EXPLORE)
                            TopLevel.Settings -> netra.selectOption(MenuOption.SETTINGS)
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (screenReaderOn) {
                        Modifier
                    } else {
                        Modifier.pointerInput(Unit) {
                            awaitEachGesture {
                                // The Initial pass sees touches before the buttons
                                // underneath, so a hold can be kept from also
                                // counting as a tap on whatever the finger is on.
                                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                var holding = false
                                val longPress = scope.launch {
                                    delay(LONG_PRESS_MS)
                                    holding = true
                                    netra.onPressStart()
                                }
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (holding) {
                                        event.changes.forEach { it.consume() }
                                    } else if (event.changes.any { (it.position - down.position).getDistance() > viewConfiguration.touchSlop }) {
                                        // A scroll or a slider drag, not a hold.
                                        longPress.cancel()
                                    }
                                    if (event.changes.all { !it.pressed }) {
                                        longPress.cancel()
                                        if (holding) netra.onPressEnd()
                                        break
                                    }
                                }
                            }
                        }
                    }
                )
        ) {
            val padding = Modifier.padding(innerPadding)
            // Re-read whenever a permission may have changed.
            val permissionsVersion = netra.permissionsVersion

            when (screen) {
                null -> if (audioOnly) {
                    AudioOnlyHome(
                        isListening = netra.isListening,
                        isThinking = netra.isThinking,
                        partialText = netra.partialText,
                        onToggleListening = netra::toggleListening,
                        onRepeat = netra::repeatLast,
                        onWhereAmI = netra::whereAmI,
                        onSettings = { netra.selectOption(MenuOption.SETTINGS) },
                        modifier = padding
                    )
                } else {
                    HomeScreen(
                        isListening = netra.isListening,
                        isThinking = netra.isThinking,
                        partialText = netra.partialText,
                        screenReaderOn = screenReaderOn,
                        statusMessage = netra.statusMessage,
                        onOptionSelected = netra::selectOption,
                        onToggleListening = netra::toggleListening,
                        onRepeat = netra::repeatLast,
                        modifier = padding
                    )
                }

                MenuOption.NAVIGATE -> NavigationScreen(
                    navState = netra.navState,
                    caption = netra.statusMessage.takeIf { !settings.useAudio },
                    isConfirming = netra.isConfirming,
                    pendingDestination = netra.pendingDestination,
                    statusMessage = netra.statusMessage,
                    isListening = netra.isListening,
                    isThinking = netra.isThinking,
                    partialText = netra.partialText,
                    screenReaderOn = screenReaderOn,
                    onToggleListening = netra::toggleListening,
                    onTypedDestination = netra::navigateTo,
                    onConfirm = netra::confirm,
                    onRepeat = netra::repeatLast,
                    onWhereAmI = netra::whereAmI,
                    onEnd = {
                        netra.goHome(if (netra.navState.isArrived) "Main menu." else "Navigation stopped. Main menu.")
                    },
                    onBack = { netra.goHome() },
                    modifier = padding
                )

                MenuOption.WHATS_AROUND_ME -> CameraScreen(
                    showPicture = settings.showCameraPicture && settings.useVisual,
                    hasCameraPermission = remember(permissionsVersion) { netra.hasPermission(Manifest.permission.CAMERA) },
                    statusMessage = netra.statusMessage,
                    isListening = netra.isListening,
                    isThinking = netra.isThinking,
                    partialText = netra.partialText,
                    screenReaderOn = screenReaderOn,
                    onToggleListening = netra::toggleListening,
                    onWhereAmI = netra::whereAmI,
                    onRepeat = netra::repeatLast,
                    onAllowCamera = { netra.requestPermission(Manifest.permission.CAMERA) },
                    onBack = { netra.goHome() },
                    modifier = padding
                )

                MenuOption.ASK_NETRA -> AnswerScreen(
                    question = netra.lastQuestion,
                    answer = netra.lastAnswer,
                    isThinking = netra.isThinking,
                    statusMessage = netra.statusMessage,
                    isListening = netra.isListening,
                    partialText = netra.partialText,
                    screenReaderOn = screenReaderOn,
                    onToggleListening = netra::toggleListening,
                    onRepeat = netra::repeatLast,
                    onBack = { netra.goHome() },
                    modifier = padding
                )

                MenuOption.EXPLORE -> ExploreScreen(
                    message = netra.statusMessage,
                    onWhereAmI = netra::whereAmI,
                    onComingSoon = netra::comingSoon,
                    modifier = padding
                )

                MenuOption.SETTINGS -> SettingsScreen(
                    settings = settings,
                    speechRate = netra.speechRate,
                    onSpeechRateChange = netra::applySpeechRate,
                    onSpeechRateDone = netra::previewSpeechRate,
                    voiceName = netra.voiceName,
                    onNextVoice = netra::nextVoice,
                    onMoreVoices = netra::openVoiceSettings,
                    headingGuidance = netra.headingGuidance,
                    onHeadingGuidanceChange = netra::applyHeadingGuidance,
                    useLlmFallback = netra.useLlmFallback,
                    onUseLlmFallbackChange = netra::applyLlmFallback,
                    permissions = remember(permissionsVersion) { permissionItems(netra) },
                    onOpenAppSettings = netra::openAppSettings,
                    modifier = padding
                )

                else -> LaunchedEffect(Unit) { netra.goHome(announce = null) }
            }
        }
    }
}

private fun permissionItems(netra: NetraController): List<PermissionItem> {
    fun item(label: String, purpose: String, permission: String) = PermissionItem(
        label = label,
        purpose = purpose,
        granted = netra.hasPermission(permission),
        onAllow = { netra.requestPermission(permission) }
    )
    return listOf(
        item("Microphone", "Netra can't hear you without it.", Manifest.permission.RECORD_AUDIO),
        item("Location", "Needed for directions and Where am I.", Manifest.permission.ACCESS_FINE_LOCATION),
        item("Camera", "Needed for What's Around Me.", Manifest.permission.CAMERA)
    )
}

/** How long the user has to hold before the microphone opens. */
private const val LONG_PRESS_MS = 500L
