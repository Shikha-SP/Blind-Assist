package io.github.shikhasp.netra.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.core.settings.NetraSettings
import io.github.shikhasp.netra.core.settings.TextSize
import io.github.shikhasp.netra.core.settings.ThemeChoice
import io.github.shikhasp.netra.core.speech.TtsManager
import io.github.shikhasp.netra.feature.assistant.AnswerLength
import io.github.shikhasp.netra.feature.emergency.EmergencyContact
import io.github.shikhasp.netra.feature.places.SavedPlace
import io.github.shikhasp.netra.ui.components.ActionRow
import io.github.shikhasp.netra.ui.components.ButtonKind
import io.github.shikhasp.netra.ui.components.ChoiceList
import io.github.shikhasp.netra.ui.components.GroupDivider
import io.github.shikhasp.netra.ui.components.NetraButton
import io.github.shikhasp.netra.ui.components.NetraIconButton
import io.github.shikhasp.netra.ui.components.ScreenHeading
import io.github.shikhasp.netra.ui.components.SettingsGroup
import io.github.shikhasp.netra.ui.components.StepperSlider
import io.github.shikhasp.netra.ui.components.ToggleRow
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.theme.DarkColors
import io.github.shikhasp.netra.ui.theme.LightColors
import io.github.shikhasp.netra.ui.theme.NetraTheme
import io.github.shikhasp.netra.ui.theme.YellowOnBlackColors
import java.util.Locale
import kotlin.math.roundToInt

/** One permission as shown in Settings. */
data class PermissionItem(val label: String, val purpose: String, val granted: Boolean, val onAllow: () -> Unit)

/**
 * Settings. Sight varies a lot between people, so every visual and audio
 * choice is here, independent of the others, and can be changed at any time.
 *
 * It is split into a few pages, listed first, so a screen-reader user hears
 * six choices rather than swiping through forty settings to find one.
 */
@Composable
fun SettingsScreen(
    settings: NetraSettings,
    speechRate: Float,
    onSpeechRateChange: (Float) -> Unit,
    onSpeechRateDone: () -> Unit,
    voiceName: String,
    onNextVoice: () -> Unit,
    onMoreVoices: () -> Unit,
    headingGuidance: Boolean,
    onHeadingGuidanceChange: (Boolean) -> Unit,
    useLlmFallback: Boolean,
    onUseLlmFallbackChange: (Boolean) -> Unit,
    useOnlineAi: Boolean,
    onlineAiAvailable: Boolean,
    onUseOnlineAiChange: (Boolean) -> Unit,
    onForgetLearnedPlaces: () -> Unit,
    savedPlaces: List<SavedPlace>,
    onDeleteSavedPlace: (SavedPlace) -> Unit,
    landmarkCallouts: Boolean,
    onLandmarkCalloutsChange: (Boolean) -> Unit,
    reduceNoise: Boolean,
    onReduceNoiseChange: (Boolean) -> Unit,
    /** "Only answer my voice" is on. */
    ownerVoiceOn: Boolean,
    /** The owner's voice has been recorded. */
    ownerVoiceSetUp: Boolean,
    /** Netra is recording the owner's voice right now. */
    voiceSetupRunning: Boolean,
    /** This phone's recognizer won't share its audio, so voices can't be checked. */
    voiceCheckBlocked: Boolean,
    onOwnerVoiceChange: (Boolean) -> Unit,
    onSetUpOwnerVoice: () -> Unit,
    onForgetOwnerVoice: () -> Unit,
    answerLength: AnswerLength,
    onAnswerLengthChange: (AnswerLength) -> Unit,
    /** One line about Netra Plus, like "You have 6 online answers left today." */
    plusSummary: String,
    onNetraPlus: () -> Unit,
    isPhoneAssistant: Boolean,
    onChooseAssistant: () -> Unit,
    emergencyContact: EmergencyContact?,
    onPickEmergencyContact: () -> Unit,
    onRemoveEmergencyContact: () -> Unit,
    permissions: List<PermissionItem>,
    onOpenAppSettings: () -> Unit,
    onRunSetup: () -> Unit,
    /** The page being shown; null is the list of pages. */
    page: SettingsPage?,
    onOpenPage: (SettingsPage) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val d = NetraTheme.dimens
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = d.screenMargin),
        verticalArrangement = Arrangement.spacedBy(d.gap)
    ) {
        Spacer(Modifier.size(12.dp))
        if (page == null) {
            ScreenHeading("Settings", subtitle = "Set Netra up the way that works for you.")
            SettingsGroup("Settings") {
                SettingsPage.entries.forEachIndexed { index, entry ->
                    if (index > 0) GroupDivider()
                    ActionRow(
                        title = entry.title,
                        subtitle = entry.summary,
                        icon = pageIcon(entry),
                        onClick = { onOpenPage(entry) }
                    )
                }
            }
            // Last, so nobody has to go past it to reach the rest of Settings.
            SettingsGroup("Netra Plus") {
                ActionRow(
                    title = "Netra Plus",
                    subtitle = "Unlimited Gemini answers. $plusSummary",
                    icon = NetraIcons.Star,
                    onClick = onNetraPlus
                )
            }
            Spacer(Modifier.size(16.dp))
            return@Column
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            NetraIconButton(icon = NetraIcons.Back, contentDescription = "Back to Settings", onClick = onBack)
            Spacer(Modifier.width(12.dp))
            ScreenHeading(page.title)
        }
        when (page) {
            SettingsPage.SEEING_HEARING -> {
                SettingsGroup("How you use Netra") {
                    ToggleRow(
                        title = "Visual",
                        subtitle = "Text, buttons and the camera picture",
                        icon = NetraIcons.Eye,
                        checked = settings.useVisual,
                        onCheckedChange = settings::updateUseVisual
                    )
                    GroupDivider()
                    ToggleRow(
                        title = "Audio",
                        subtitle = if (settings.useAudio) "Netra speaks everything out loud" else "Off. Netra writes what it would say, with a speaker button to hear it",
                        icon = NetraIcons.Speaker,
                        checked = settings.useAudio,
                        onCheckedChange = settings::updateUseAudio
                    )
                }

                SettingsGroup("Seeing the screen") {
                    Text(
                        "Colours",
                        style = MaterialTheme.typography.labelMedium,
                        color = NetraTheme.colors.textSecondary,
                        modifier = Modifier.padding(start = 16.dp, top = 14.dp)
                    )
                    ChoiceList(
                        options = ThemeChoice.entries,
                        selected = settings.theme,
                        label = { it.label },
                        onSelect = settings::updateTheme,
                        leading = { ThemeSwatch(it) }
                    )
                    GroupDivider()
                    Text(
                        "Text size",
                        style = MaterialTheme.typography.labelMedium,
                        color = NetraTheme.colors.textSecondary,
                        modifier = Modifier.padding(start = 16.dp, top = 14.dp)
                    )
                    ChoiceList(
                        options = TextSize.entries,
                        selected = settings.textSize,
                        label = { "${it.label}, ${it.percent}%" },
                        onSelect = settings::updateTextSize
                    )
                    GroupDivider()
                    ToggleRow(
                        title = "Bold text",
                        subtitle = "Thicker letters, easier to read",
                        checked = settings.boldText,
                        onCheckedChange = settings::updateBoldText
                    )
                    GroupDivider()
                    ToggleRow(
                        title = "Bigger buttons",
                        subtitle = "Larger targets and more space between them",
                        checked = settings.biggerTargets,
                        onCheckedChange = settings::updateBiggerTargets
                    )
                }

                SettingsGroup("Camera") {
                    ToggleRow(
                        title = "Show camera picture",
                        subtitle = "Helps you aim the phone. Turn off to save battery.",
                        icon = NetraIcons.Camera,
                        checked = settings.showCameraPicture,
                        onCheckedChange = settings::updateShowCameraPicture
                    )
                }

                SettingsGroup("Voice and sound") {
                    ActionRow(
                        title = "Voice",
                        subtitle = voiceName,
                        icon = NetraIcons.Speaker,
                        trailing = "Next",
                        onClick = onNextVoice
                    )
                    GroupDivider()
                    ActionRow(
                        title = "More voices",
                        subtitle = "Opens your phone's voice settings",
                        onClick = onMoreVoices
                    )
                    GroupDivider()
                    StepperSlider(
                        title = "Speaking speed",
                        valueText = String.format(Locale.US, "%.1f×", speechRate),
                        value = speechRate,
                        range = TtsManager.MIN_RATE..TtsManager.MAX_RATE,
                        step = RATE_STEP,
                        onValueChange = onSpeechRateChange,
                        onValueChangeFinished = onSpeechRateDone
                    )
                    GroupDivider()
                    ToggleRow(
                        title = "Sound cues",
                        subtitle = "Short beeps when the microphone opens and closes",
                        checked = settings.soundCues,
                        onCheckedChange = settings::updateSoundCues
                    )
                    GroupDivider()
                    ToggleRow(
                        title = "Vibration",
                        subtitle = "Taps for turns, confirmations and warnings",
                        checked = settings.vibration,
                        onCheckedChange = settings::updateVibration
                    )
                }
            }

            SettingsPage.NAVIGATION -> {
                SettingsGroup("Navigation") {
                    ToggleRow(
                        title = "Compass guidance",
                        subtitle = "Tells you which way to face, and warns if you walk the wrong way",
                        icon = NetraIcons.Explore,
                        checked = headingGuidance,
                        onCheckedChange = onHeadingGuidanceChange
                    )
                    GroupDivider()
                    ToggleRow(
                        title = "Mention places you pass",
                        subtitle = "\"Passing Sanima Bank, on your right\" while walking a route",
                        checked = landmarkCallouts,
                        onCheckedChange = onLandmarkCalloutsChange
                    )
                }

                SettingsGroup("Saved places") {
                    if (savedPlaces.isEmpty()) {
                        ActionRow(
                            title = "No saved places yet",
                            subtitle = "Stand somewhere and say \"save this place as home\". Then \"take me home\" walks you back.",
                            onClick = {}
                        )
                    }
                    savedPlaces.forEachIndexed { index, place ->
                        if (index > 0) GroupDivider()
                        ActionRow(
                            title = place.name,
                            subtitle = "Say \"take me to ${place.name}\"" +
                                (place.accuracyM?.let { ". Saved to within ${it.roundToInt()} m" } ?: ""),
                            trailing = "Delete",
                            onClick = { onDeleteSavedPlace(place) }
                        )
                    }
                }
            }

            SettingsPage.ASK -> {
                SettingsGroup("Ask Netra answers") {
                    ChoiceList(
                        options = AnswerLength.entries,
                        selected = answerLength,
                        label = { "${it.label}: ${it.example}" },
                        onSelect = onAnswerLengthChange
                    )
                }

                SettingsGroup("Understanding you") {
                    ToggleRow(
                        title = "Reduce background noise",
                        subtitle = "Cleans up traffic and wind before Netra listens. New, so turn it off if I hear you worse",
                        checked = reduceNoise,
                        onCheckedChange = onReduceNoiseChange
                    )
                    GroupDivider()
                    ToggleRow(
                        title = "Only answer my voice",
                        subtitle = when {
                            voiceSetupRunning -> "Learning your voice now. Follow the spoken instructions"
                            voiceCheckBlocked -> "Not working on this phone: its speech recognition won't share your voice with Netra"
                            ownerVoiceSetUp -> "Netra ignores other people talking near the phone. Your voice stays on this phone"
                            else -> "Netra learns your voice from three sentences, then ignores other people. Needs Android 13 or newer"
                        },
                        checked = ownerVoiceOn,
                        onCheckedChange = onOwnerVoiceChange
                    )
                    if (ownerVoiceSetUp && !voiceSetupRunning) {
                        GroupDivider()
                        ActionRow(
                            title = "Record my voice again",
                            subtitle = "If Netra often says it didn't recognise you",
                            onClick = onSetUpOwnerVoice
                        )
                        GroupDivider()
                        ActionRow(
                            title = "Forget my voice",
                            subtitle = "Deletes your saved voice from this phone",
                            onClick = onForgetOwnerVoice
                        )
                    }
                    GroupDivider()
                    ToggleRow(
                        title = "Online answers",
                        subtitle = if (onlineAiAvailable) {
                            "Uses Google Gemini when you're connected. Only your words are sent, never your voice."
                        } else {
                            "Needs a Gemini API key in the app. See docs/setup.md."
                        },
                        checked = useOnlineAi && onlineAiAvailable,
                        onCheckedChange = onUseOnlineAiChange
                    )
                    GroupDivider()
                    ToggleRow(
                        title = "Offline language model",
                        subtitle = "For unusual phrasing without internet. Needs the model file, and replies take a few seconds",
                        checked = useLlmFallback,
                        onCheckedChange = onUseLlmFallbackChange
                    )
                    GroupDivider()
                    ActionRow(
                        title = "Forget learned places",
                        subtitle = "Netra remembers how it hears the places you confirm, to understand your pronunciation",
                        onClick = onForgetLearnedPlaces
                    )
                }
            }

            SettingsPage.SAFETY -> {
                SettingsGroup("Emergency") {
                    ActionRow(
                        title = "Emergency contact",
                        subtitle = emergencyContact?.let { "${it.name}, ${it.number}" }
                            ?: "Not set. Say \"I need help\" and Netra texts them where you are.",
                        icon = NetraIcons.Alert,
                        trailing = if (emergencyContact == null) "Choose" else "Change",
                        onClick = onPickEmergencyContact
                    )
                    if (emergencyContact != null) {
                        GroupDivider()
                        ActionRow(
                            title = "Remove emergency contact",
                            onClick = onRemoveEmergencyContact
                        )
                    }
                }
            }

            SettingsPage.PHONE -> {
                SettingsGroup("Permissions") {
                    permissions.forEachIndexed { index, item ->
                        if (index > 0) GroupDivider()
                        PermissionRow(item)
                    }
                    GroupDivider()
                    ActionRow(
                        title = "Open Android settings",
                        subtitle = "If a permission can't be allowed from here",
                        onClick = onOpenAppSettings
                    )
                }

                SettingsGroup("Opening Netra") {
                    ActionRow(
                        title = "Netra as your phone's assistant",
                        subtitle = if (isPhoneAssistant) {
                            "On. Hold the power button to talk to Netra. Tap to switch back to Gemini."
                        } else {
                            "Hold the power button to open Netra, listening. Tap to choose it in Android's settings; " +
                                "you can switch back to Gemini any time."
                        },
                        trailing = if (isPhoneAssistant) "Change" else "Set up",
                        onClick = onChooseAssistant
                    )
                }

                SettingsGroup("More") {
                    ActionRow(
                        title = "Run setup again",
                        subtitle = "Go through the first-time questions again",
                        onClick = onRunSetup
                    )
                }
            }
        }
        Spacer(Modifier.size(16.dp))
    }
}

private fun pageIcon(page: SettingsPage) = when (page) {
    SettingsPage.SEEING_HEARING -> NetraIcons.Eye
    SettingsPage.NAVIGATION -> NetraIcons.Navigate
    SettingsPage.ASK -> NetraIcons.Ask
    SettingsPage.SAFETY -> NetraIcons.Alert
    SettingsPage.PHONE -> NetraIcons.Settings
}

/** Speaking speed changes by a tenth at a time. */
private const val RATE_STEP = 0.1f

@Composable
private fun PermissionRow(item: PermissionItem) {
    val c = NetraTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = NetraTheme.dimens.touchPrimary)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) {}
        ) {
            Text(item.label, style = MaterialTheme.typography.titleMedium, color = c.text)
            Text(
                if (item.granted) "Allowed" else "Not allowed. ${item.purpose}",
                style = MaterialTheme.typography.bodyMedium,
                color = if (item.granted) c.primaryText else c.textSecondary
            )
        }
        if (!item.granted) {
            Spacer(Modifier.width(12.dp))
            NetraButton("Allow", item.onAllow, kind = ButtonKind.Tonal, spokenLabel = "Allow ${item.label.lowercase()}")
        }
    }
}

/** A small preview of a theme: "Aa" in its text colour on its background. */
@Composable
private fun ThemeSwatch(theme: ThemeChoice) {
    val colors = when (theme) {
        ThemeChoice.LIGHT -> LightColors
        ThemeChoice.DARK -> DarkColors
        ThemeChoice.YELLOW_ON_BLACK -> YellowOnBlackColors
    }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.background)
            .border(2.dp, NetraTheme.colors.outlineStrong, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text("Aa", style = MaterialTheme.typography.titleMedium, color = colors.text)
    }
}
