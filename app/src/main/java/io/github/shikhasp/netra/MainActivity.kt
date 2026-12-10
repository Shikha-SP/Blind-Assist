package io.github.shikhasp.netra

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import io.github.shikhasp.netra.feature.assistant.AnswerScreen
import io.github.shikhasp.netra.feature.camera.CameraScreen
import io.github.shikhasp.netra.feature.emergency.EmergencyScreen
import io.github.shikhasp.netra.feature.emergency.PickPhoneContact
import io.github.shikhasp.netra.feature.explore.ExploreScreen
import io.github.shikhasp.netra.feature.home.AudioOnlyHome
import io.github.shikhasp.netra.feature.home.HomeScreen
import io.github.shikhasp.netra.feature.home.MenuOption
import io.github.shikhasp.netra.feature.money.MoneyScreen
import io.github.shikhasp.netra.feature.navigation.NavigationScreen
import io.github.shikhasp.netra.feature.onboarding.OnboardingScreen
import io.github.shikhasp.netra.feature.onboarding.OnboardingStep
import io.github.shikhasp.netra.feature.places.SavedPlacesScreen
import io.github.shikhasp.netra.feature.plus.KhaltiCheckout
import io.github.shikhasp.netra.feature.plus.PlusScreen
import io.github.shikhasp.netra.feature.plus.statusLine
import io.github.shikhasp.netra.feature.settings.PermissionItem
import io.github.shikhasp.netra.feature.settings.SettingsScreen
import io.github.shikhasp.netra.ui.components.NetraBottomBar
import io.github.shikhasp.netra.ui.components.TopLevel
import io.github.shikhasp.netra.ui.holdToTalk
import io.github.shikhasp.netra.ui.rememberScreenReaderEnabled
import io.github.shikhasp.netra.ui.theme.NetraTheme

/**
 * Thin shell. All behaviour lives in [NetraController]; this wires it to the
 * Android lifecycle, permissions and Compose.
 */
class MainActivity : ComponentActivity() {

    private val netraViewModel: NetraViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleAssist(intent)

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

                val contactPicker = rememberLauncherForActivityResult(PickPhoneContact()) { uri ->
                    uri?.let(netra::setEmergencyContact)
                }

                val khaltiCheckout = rememberLauncherForActivityResult(KhaltiCheckout.Pay()) { returnUrl ->
                    netra.onKhaltiReturned(returnUrl)
                }

                DisposableEffect(netra) {
                    netra.onRequestPermissions = { permissionLauncher.launch(it) }
                    netra.onPickContact = { contactPicker.launch(Unit) }
                    netra.onPayWithKhalti = { khaltiCheckout.launch(it) }
                    netra.start()
                    val debugHook = if (BuildConfig.DEBUG) registerDebugSpeech(netra) else null
                    onDispose {
                        debugHook?.let { unregisterReceiver(it) }
                        netra.onRequestPermissions = null
                        netra.onPickContact = null
                        netra.onPayWithKhalti = null
                        netra.stop()
                    }
                }

                NetraApp(netra = netra, screenReaderOn = screenReaderOn)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleAssist(intent)
    }

    /** Opened by the phone's assist gesture, with Netra as the assistant: listen straight away. */
    private fun handleAssist(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_ASSIST, false) == true) netraViewModel.controller.onAssistRequested()
    }

    override fun onStart() {
        super.onStart()
        netraViewModel.controller.onForegroundChanged(true)
    }

    override fun onStop() {
        // A route keeps going in the background (see NavigationService), but
        // prompts must stop opening a microphone Android won't allow.
        netraViewModel.controller.onForegroundChanged(false)
        super.onStop()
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

    companion object {
        private const val DEBUG_SAY_ACTION = "io.github.shikhasp.netra.DEBUG_SAY"

        /** Set when the phone's assist gesture opened Netra (see feature/assist). */
        const val EXTRA_ASSIST = "io.github.shikhasp.netra.ASSIST"
    }
}

/**
 * First-run setup or the app itself, under the press-and-hold gesture layer.
 *
 * The gesture is installed only when TalkBack is off. With touch exploration on
 * the system consumes touches before they reach the app, so the gesture would
 * never fire; those users get the Talk to Netra button on every screen instead.
 * During setup it only works on the welcome page, where holding skips setup.
 */
@Composable
private fun NetraApp(netra: NetraController, screenReaderOn: Boolean) {
    val scope = rememberCoroutineScope()
    val onboarding = netra.onboardingStep
    Box(
        modifier = Modifier
            .fillMaxSize()
            .holdToTalk(
                // Not on Money: the hand holding the phone up to a note rests
                // on the screen, and Netra would start listening instead of
                // saying the note. The Talk to Netra button still works there.
                enabled = !screenReaderOn && netra.currentScreen != MenuOption.MONEY &&
                    (onboarding == null || onboarding == OnboardingStep.WELCOME),
                scope = scope,
                onHoldStart = netra::onPressStart,
                onHoldEnd = netra::onPressEnd
            )
    ) {
        if (onboarding != null) {
            Onboarding(netra = netra, step = onboarding, screenReaderOn = screenReaderOn)
        } else {
            MainScreens(netra = netra, screenReaderOn = screenReaderOn)
        }
    }
}

/** Screen switch and bottom bar. */
@Composable
private fun MainScreens(netra: NetraController, screenReaderOn: Boolean) {
    val settings = netra.settings
    val screen = netra.currentScreen
    val audioOnly = settings.audioOnly && screen == null
    val topLevel = when (screen) {
        null -> TopLevel.Home
        MenuOption.EXPLORE, MenuOption.SAVED_PLACES -> TopLevel.Explore
        MenuOption.SETTINGS, MenuOption.PLUS -> TopLevel.Settings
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
        Box(modifier = Modifier.fillMaxSize()) {
            val padding = Modifier.padding(innerPadding)
            // With Audio off, messages get a speaker button to hear them on request.
            val readAloud: ((String) -> Unit)? = if (settings.useAudio) null else netra::speakAloud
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
                        modifier = padding,
                        onReadAloud = readAloud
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
                    modifier = padding,
                    onReadAloud = readAloud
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
                    modifier = padding,
                    onReadAloud = readAloud
                )

                MenuOption.ASK_NETRA -> AnswerScreen(
                    conversation = netra.conversation,
                    isThinking = netra.isThinking,
                    isListening = netra.isListening,
                    partialText = netra.partialText,
                    screenReaderOn = screenReaderOn,
                    pendingDestination = netra.pendingDestination.takeIf { netra.isConfirming },
                    onConfirm = netra::confirm,
                    onToggleListening = netra::toggleListening,
                    onListen = netra::speakAloud,
                    onAsk = netra::askTyped,
                    onNewConversation = netra::newConversation,
                    onBack = { netra.goHome() },
                    modifier = padding
                )

                MenuOption.EMERGENCY -> {
                    val state = netra.emergencyState
                    if (state == null) {
                        LaunchedEffect(Unit) { netra.goHome(announce = null) }
                    } else {
                        EmergencyScreen(
                            state = state,
                            contact = netra.emergencyContact,
                            onCancel = netra::cancelEmergency,
                            onSendNow = netra::sendEmergencyNow,
                            onCall = netra::callEmergencyContact,
                            onRetry = netra::sendEmergencyNow,
                            onDone = { netra.goHome() },
                            modifier = padding
                        )
                    }
                }

                MenuOption.EXPLORE -> ExploreScreen(
                    emergencyContactName = netra.emergencyContact?.name,
                    onEmergency = { netra.selectOption(MenuOption.EMERGENCY) },
                    message = netra.statusMessage,
                    onWhereAmI = netra::whereAmI,
                    onSavedPlaces = { netra.selectOption(MenuOption.SAVED_PLACES) },
                    onLandmarksNearby = netra::landmarksNearby,
                    onMoney = { netra.selectOption(MenuOption.MONEY) },
                    onComingSoon = netra::comingSoon,
                    modifier = padding,
                    onReadAloud = readAloud
                )

                MenuOption.MONEY -> MoneyScreen(
                    showPicture = settings.showCameraPicture && settings.useVisual,
                    hasCameraPermission = remember(permissionsVersion) { netra.hasPermission(Manifest.permission.CAMERA) },
                    modelInstalled = netra.moneyModelInstalled,
                    analyzer = netra.moneyReader,
                    lightOn = netra.moneyLight,
                    lastNote = netra.lastNote,
                    statusMessage = netra.statusMessage,
                    isListening = netra.isListening,
                    isThinking = netra.isThinking,
                    partialText = netra.partialText,
                    screenReaderOn = screenReaderOn,
                    onToggleListening = netra::toggleListening,
                    onToggleLight = netra::toggleMoneyLight,
                    onRepeat = netra::repeatLast,
                    onAllowCamera = { netra.requestPermission(Manifest.permission.CAMERA) },
                    onCameraReady = netra::onMoneyCamera,
                    onBack = netra::leaveMoney,
                    modifier = padding,
                    onReadAloud = readAloud
                )

                MenuOption.SAVED_PLACES -> SavedPlacesScreen(
                    places = netra.savedPlaceList,
                    distanceTo = netra::distanceToSavedPlace,
                    onSaveHere = netra::startSavingPlace,
                    onSaveHereNamed = netra::savePlaceNamed,
                    onGo = netra::goToSavedPlace,
                    onDelete = netra::removeSavedPlace,
                    message = netra.statusMessage,
                    modifier = padding,
                    onReadAloud = readAloud
                )

                MenuOption.PLUS -> PlusScreen(
                    status = remember(netra.plusVersion, netra.useOnlineAi) { netra.plusStatus() },
                    message = netra.statusMessage,
                    onGetPlus = netra::getPlusTapped,
                    onCancelPlus = netra::cancelPlusTapped,
                    onBack = { netra.selectOption(MenuOption.SETTINGS) },
                    modifier = padding,
                    onReadAloud = readAloud,
                    paysWithKhalti = netra.paysWithKhalti,
                    paying = netra.khaltiBusy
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
                    useOnlineAi = netra.useOnlineAi,
                    onlineAiAvailable = netra.onlineAiAvailable,
                    onUseOnlineAiChange = netra::applyOnlineAi,
                    onForgetLearnedPlaces = netra::forgetLearnedPlaces,
                    savedPlaces = netra.savedPlaceList,
                    onDeleteSavedPlace = netra::removeSavedPlace,
                    landmarkCallouts = netra.landmarkCallouts,
                    onLandmarkCalloutsChange = netra::applyLandmarkCallouts,
                    reduceNoise = netra.reduceNoise,
                    onReduceNoiseChange = netra::applyReduceNoise,
                    ownerVoiceOn = netra.ownerVoiceOn,
                    ownerVoiceSetUp = netra.ownerVoiceSetUp,
                    voiceSetupRunning = netra.voiceSetupRunning,
                    voiceCheckBlocked = netra.voiceCheckBlocked,
                    onOwnerVoiceChange = netra::applyOwnerVoice,
                    onSetUpOwnerVoice = netra::startVoiceSetup,
                    onForgetOwnerVoice = netra::forgetOwnerVoice,
                    answerLength = netra.answerLength,
                    onAnswerLengthChange = netra::applyAnswerLength,
                    plusSummary = remember(netra.plusVersion, netra.useOnlineAi) { statusLine(netra.plusStatus()) },
                    onNetraPlus = { netra.selectOption(MenuOption.PLUS) },
                    isPhoneAssistant = remember(permissionsVersion) { netra.isPhoneAssistant() },
                    onChooseAssistant = netra::openAssistantSettings,
                    emergencyContact = netra.emergencyContact,
                    onPickEmergencyContact = netra::pickEmergencyContact,
                    onRemoveEmergencyContact = netra::removeEmergencyContact,
                    permissions = remember(permissionsVersion) { permissionItems(netra) },
                    onOpenAppSettings = netra::openAppSettings,
                    onRunSetup = netra::restartOnboarding,
                    page = netra.settingsPage,
                    onOpenPage = netra::openSettingsPage,
                    onBack = netra::onBackPressed,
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
        item("Location", "Needed for directions and Where am I.", Manifest.permission.ACCESS_FINE_LOCATION).let { location ->
            // Allowed as "approximate" only, it can be hundreds of metres out.
            if (location.granted && !netra.hasPreciseLocation()) {
                location.copy(purpose = "Only approximate location is allowed. Allow precise location for directions.", granted = false)
            } else {
                location
            }
        },
        item("Camera", "Needed for What's Around Me.", Manifest.permission.CAMERA),
        item("Text messages", "Needed to text your location in an emergency.", Manifest.permission.SEND_SMS),
        item("Phone calls", "Lets Netra make a call when you ask.", Manifest.permission.CALL_PHONE),
        item("Contacts", "Lets you call anyone by saying their name.", Manifest.permission.READ_CONTACTS)
    ) + if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        listOf(item("Notifications", "Shows directions on the lock screen during a route.", Manifest.permission.POST_NOTIFICATIONS))
    } else {
        emptyList()
    }
}

@Composable
private fun Onboarding(netra: NetraController, step: OnboardingStep, screenReaderOn: Boolean) {
    // Back goes to the previous step; on the welcome page it leaves the app as usual.
    BackHandler(enabled = step != OnboardingStep.WELCOME) { netra.previousOnboardingStep() }
    val micAllowed = remember(netra.permissionsVersion) { netra.hasPermission(Manifest.permission.RECORD_AUDIO) }

    OnboardingScreen(
        step = step,
        steps = netra.onboardingSteps,
        settings = netra.settings,
        speechRate = netra.speechRate,
        voiceName = netra.voiceName,
        micAllowed = micAllowed,
        screenReaderOn = screenReaderOn,
        onNext = netra::nextOnboardingStep,
        onBack = netra::previousOnboardingStep,
        onSkipSetup = { netra.finishOnboarding() },
        onRecommended = { netra.showOnboardingStep(OnboardingStep.PERMISSIONS) },
        onChange = { netra.showOnboardingStep(OnboardingStep.INTERACTION) },
        onFinish = { netra.finishOnboarding() },
        onAllowMic = { netra.requestPermission(Manifest.permission.RECORD_AUDIO) },
        onSpeechRateChange = netra::applySpeechRate,
        onSpeechRateDone = netra::previewSpeechRate,
        onNextVoice = netra::nextVoice,
        onPlaySample = netra::playVoiceSample,
        modifier = Modifier
            .fillMaxSize()
            .background(NetraTheme.colors.background)
            .systemBarsPadding()
    )
}
