package io.github.shikhasp.netra.feature.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.core.settings.NetraSettings
import io.github.shikhasp.netra.core.settings.TextSize
import io.github.shikhasp.netra.core.settings.ThemeChoice
import io.github.shikhasp.netra.core.speech.TtsManager
import io.github.shikhasp.netra.ui.components.ActionRow
import io.github.shikhasp.netra.ui.components.ButtonKind
import io.github.shikhasp.netra.ui.components.ChoiceList
import io.github.shikhasp.netra.ui.components.GroupDivider
import io.github.shikhasp.netra.ui.components.NetraButton
import io.github.shikhasp.netra.ui.components.NetraIconButton
import io.github.shikhasp.netra.ui.components.SettingsGroup
import io.github.shikhasp.netra.ui.components.StepperSlider
import io.github.shikhasp.netra.ui.components.ToggleRow
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.icons.NetraLogo
import io.github.shikhasp.netra.ui.theme.NetraTheme
import java.util.Locale

/**
 * First-run setup. Every choice here is also in Settings; the point is to
 * ask once, up front, so people with some sight and people with none both
 * start with an app that suits them.
 */
@Composable
fun OnboardingScreen(
    step: OnboardingStep,
    /** The steps that apply, excluding Welcome and Ready. */
    steps: List<OnboardingStep>,
    settings: NetraSettings,
    speechRate: Float,
    voiceName: String,
    micAllowed: Boolean,
    screenReaderOn: Boolean,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onSkipSetup: () -> Unit,
    onRecommended: () -> Unit,
    onChange: () -> Unit,
    onFinish: () -> Unit,
    onAllowMic: () -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onSpeechRateDone: () -> Unit,
    onNextVoice: () -> Unit,
    onPlaySample: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (step) {
        OnboardingStep.WELCOME -> WelcomeStep(screenReaderOn, onNext, onSkipSetup, modifier)

        OnboardingStep.READY -> ReadyStep(settings, speechRate, screenReaderOn, onChange, onFinish, modifier)

        else -> {
            val number = steps.indexOf(step) + 1
            StepScaffold(
                number = number,
                count = steps.size,
                onBack = onBack,
                onSkip = if (step == OnboardingStep.VISUAL || step == OnboardingStep.AUDIO) onNext else null,
                primary = when (step) {
                    OnboardingStep.PERMISSIONS -> if (micAllowed) "Continue" else "Allow microphone"
                    else -> "Continue"
                },
                onPrimary = if (step == OnboardingStep.PERMISSIONS && !micAllowed) onAllowMic else onNext,
                secondary = when (step) {
                    OnboardingStep.INTERACTION -> "Use recommended settings"
                    OnboardingStep.PERMISSIONS -> if (micAllowed) null else "Not now"
                    else -> null
                },
                onSecondary = if (step == OnboardingStep.INTERACTION) onRecommended else onNext,
                modifier = modifier,
            ) {
                when (step) {
                    OnboardingStep.INTERACTION -> InteractionStep(settings)
                    OnboardingStep.VISUAL -> VisualStep(settings)
                    OnboardingStep.AUDIO -> AudioStep(settings, speechRate, voiceName, onSpeechRateChange, onSpeechRateDone, onNextVoice, onPlaySample)
                    else -> PermissionsStep(micAllowed)
                }
            }
        }
    }
}

// ── Frame ────────────────────────────────────────────────────────────────────

@Composable
private fun StepScaffold(
    number: Int,
    count: Int,
    onBack: () -> Unit,
    onSkip: (() -> Unit)?,
    primary: String,
    onPrimary: () -> Unit,
    secondary: String?,
    onSecondary: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = d.screenMargin, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NetraIconButton(icon = NetraIcons.Back, contentDescription = "Previous step", onClick = onBack)
            Spacer(Modifier.width(14.dp))
            Text(
                "Step $number of $count",
                style = MaterialTheme.typography.labelLarge,
                color = c.textSecondary,
                modifier = Modifier.weight(1f),
            )
            if (onSkip != null) {
                NetraButton("Skip", onSkip, kind = ButtonKind.Text, spokenLabel = "Skip this step")
            }
        }
        ProgressBar(number, count, Modifier.padding(horizontal = d.screenMargin))
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = d.screenMargin, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(d.gap),
            content = content,
        )
        Column(
            modifier = Modifier.padding(horizontal = d.screenMargin, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(d.gapSmall),
        ) {
            NetraButton(primary, onPrimary, Modifier.fillMaxWidth(), icon = NetraIcons.ArrowRight)
            if (secondary != null) {
                NetraButton(secondary, onSecondary, Modifier.fillMaxWidth(), kind = ButtonKind.Text)
            }
        }
    }
}

/** Segments showing how far through setup the user is. Decorative: the text says it too. */
@Composable
private fun ProgressBar(number: Int, count: Int, modifier: Modifier = Modifier) {
    val c = NetraTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(count) { i ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(if (i < number) c.primary else c.outline),
            )
        }
    }
}

@Composable
private fun StepTitle(title: String, subtitle: String) {
    Text(
        title,
        style = MaterialTheme.typography.headlineLarge,
        color = NetraTheme.colors.text,
        modifier = Modifier.semantics { heading() },
    )
    Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = NetraTheme.colors.textSecondary)
}

// ── Welcome ──────────────────────────────────────────────────────────────────

@Composable
private fun WelcomeStep(screenReaderOn: Boolean, onStart: () -> Unit, onSkip: () -> Unit, modifier: Modifier) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = d.screenMargin, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(d.gap),
        ) {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(c.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                NetraLogo(Modifier.size(width = 72.dp, height = 37.dp))
            }
            Spacer(Modifier.size(4.dp))
            Text(
                "Welcome to Netra",
                style = MaterialTheme.typography.displayLarge,
                color = c.text,
                modifier = Modifier.semantics { heading() },
            )
            Text("Your surroundings, in words.", style = MaterialTheme.typography.titleLarge, color = c.primaryText)
            Text(
                "Netra describes what's around you, answers your questions and guides you on foot. " +
                    "Use it by voice, on screen, or both.",
                style = MaterialTheme.typography.bodyLarge,
                color = c.textSecondary,
            )
            CheckLine("No account needed")
            CheckLine("Set up in about two minutes")
        }
        Column(
            modifier = Modifier.padding(horizontal = d.screenMargin, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(d.gapSmall),
        ) {
            NetraButton("Get started", onStart, Modifier.fillMaxWidth(), icon = NetraIcons.ArrowRight)
            NetraButton("Skip setup", onSkip, Modifier.fillMaxWidth(), kind = ButtonKind.Text)
            Text(
                if (screenReaderOn) {
                    "You can change all of this later in Settings."
                } else {
                    "Every step is read aloud. Hold anywhere on the screen to skip setup and start talking."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary,
            )
        }
    }
}

@Composable
private fun CheckLine(text: String) {
    val c = NetraTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(c.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(NetraIcons.Check, contentDescription = null, tint = c.primaryText, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, color = c.text)
    }
}

// ── Step 1: how you use Netra ────────────────────────────────────────────────

@Composable
private fun InteractionStep(settings: NetraSettings) {
    StepTitle(
        "How would you like to use Netra?",
        "Everyone sees differently. Choose one or both, and change it any time in Settings.",
    )
    ModeCard(
        title = "Visual",
        description = "Large text, strong contrast and clear screens.",
        icon = NetraIcons.Eye,
        checked = settings.useVisual,
        onCheckedChange = settings::updateUseVisual,
    )
    ModeCard(
        title = "Audio",
        description = "Spoken descriptions, sound cues and voice commands.",
        icon = NetraIcons.Speaker,
        checked = settings.useAudio,
        onCheckedChange = settings::updateUseAudio,
    )
}

/** A large card that works like a checkbox. */
@Composable
private fun ModeCard(
    title: String,
    description: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    val shape = RoundedCornerShape(d.radiusLarge)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (checked) c.selectedContainer else c.surface)
            .border(if (checked) 3.dp else 1.5.dp, if (checked) c.primary else c.outline, shape)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
            .heightIn(min = d.homeCard - 20.dp)
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(d.touchPrimary)
                .clip(RoundedCornerShape(d.radiusMedium))
                .background(if (checked) c.primary else c.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = if (checked) c.onPrimary else c.primaryText, modifier = Modifier.size(d.icon + 4.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = c.text)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        }
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (checked) c.primary else c.surface)
                .border(2.dp, if (checked) c.primary else c.outlineStrong, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Icon(NetraIcons.Check, contentDescription = null, tint = c.onPrimary, modifier = Modifier.size(22.dp))
        }
    }
}

// ── Step 2: seeing the screen ────────────────────────────────────────────────

@Composable
private fun VisualStep(settings: NetraSettings) {
    StepTitle("Make the screen easy to see", "Adjust until the preview feels comfortable.")
    PreviewCard()
    SettingsGroup("Text size") {
        ChoiceList(
            options = TextSize.entries,
            selected = settings.textSize,
            label = { "${it.label}, ${it.percent}%" },
            onSelect = settings::updateTextSize,
        )
    }
    SettingsGroup("Colours") {
        ChoiceList(
            options = ThemeChoice.entries,
            selected = settings.theme,
            label = { it.label },
            onSelect = settings::updateTheme,
        )
    }
    SettingsGroup("Extra help") {
        ToggleRow(
            title = "Bold text",
            subtitle = "Thicker letters, easier to read",
            checked = settings.boldText,
            onCheckedChange = settings::updateBoldText,
        )
        GroupDivider()
        ToggleRow(
            title = "Bigger buttons and spacing",
            subtitle = "Easier to find and tap",
            checked = settings.biggerTargets,
            onCheckedChange = settings::updateBiggerTargets,
        )
    }
}

/** A sample navigation card, drawn in the current theme and text size. */
@Composable
private fun PreviewCard() {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(d.radiusLarge))
            .background(c.emphasis)
            .padding(20.dp)
            .semantics(mergeDescendants = true) { contentDescription = "Preview: turn left in 40 metres" },
    ) {
        Text("Preview", style = MaterialTheme.typography.labelMedium, color = c.onEmphasisSecondary)
        Spacer(Modifier.size(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(NetraIcons.TurnLeft, contentDescription = null, tint = c.onEmphasis, modifier = Modifier.size(d.iconLarge))
            Spacer(Modifier.width(12.dp))
            Text("Turn left in 40 metres", style = MaterialTheme.typography.headlineSmall, color = c.onEmphasis)
        }
        Spacer(Modifier.size(6.dp))
        Text("Then walk straight for 200 metres.", style = MaterialTheme.typography.bodyLarge, color = c.onEmphasis)
    }
}

// ── Step 3: how Netra sounds ─────────────────────────────────────────────────

@Composable
private fun AudioStep(
    settings: NetraSettings,
    speechRate: Float,
    voiceName: String,
    onSpeechRateChange: (Float) -> Unit,
    onSpeechRateDone: () -> Unit,
    onNextVoice: () -> Unit,
    onPlaySample: () -> Unit,
) {
    StepTitle("How should Netra sound?", "Netra uses your phone's own voices.")
    SettingsGroup("Voice") {
        ActionRow(title = voiceName, subtitle = "Play a sample", icon = NetraIcons.Speaker, trailing = "Play", onClick = onPlaySample)
        GroupDivider()
        ActionRow(title = "Next voice", subtitle = "Try another installed voice", onClick = onNextVoice)
        GroupDivider()
        StepperSlider(
            title = "Speaking speed",
            valueText = String.format(Locale.US, "%.1f×", speechRate),
            value = speechRate,
            range = TtsManager.MIN_RATE..TtsManager.MAX_RATE,
            step = 0.1f,
            onValueChange = onSpeechRateChange,
            onValueChangeFinished = onSpeechRateDone,
        )
    }
    SettingsGroup("Feedback") {
        ToggleRow(
            title = "Sound cues",
            subtitle = "Short beeps when the microphone opens and closes",
            checked = settings.soundCues,
            onCheckedChange = settings::updateSoundCues,
        )
        GroupDivider()
        ToggleRow(
            title = "Vibration",
            subtitle = "Taps for turns, confirmations and warnings",
            checked = settings.vibration,
            onCheckedChange = settings::updateVibration,
        )
    }
}

// ── Step 4: permissions ──────────────────────────────────────────────────────

@Composable
private fun PermissionsStep(micAllowed: Boolean) {
    StepTitle(
        "Netra only asks when it needs to",
        "Here is what each permission is for. Your phone asks you the first time a feature needs it.",
    )
    PermissionCard(
        icon = NetraIcons.Mic,
        title = "Microphone",
        status = if (micAllowed) "Allowed" else "Asked now",
        text = "So you can talk to Netra. Listening only starts when you hold the screen or press Talk.",
        highlighted = !micAllowed,
    )
    PermissionCard(
        icon = NetraIcons.Camera,
        title = "Camera",
        status = "Later",
        text = "To describe what's around you. Asked when you first open What's Around Me.",
    )
    PermissionCard(
        icon = NetraIcons.Pin,
        title = "Location",
        status = "Later",
        text = "For walking directions and telling you where you are. Asked when you first need it.",
    )
    Text(
        "You can change any of these later in Settings, under Permissions.",
        style = MaterialTheme.typography.bodyMedium,
        color = NetraTheme.colors.textSecondary,
    )
}

@Composable
private fun PermissionCard(icon: ImageVector, title: String, status: String, text: String, highlighted: Boolean = false) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    Surface(
        shape = RoundedCornerShape(d.radiusMedium),
        color = if (highlighted) c.selectedContainer else c.surface,
        contentColor = c.text,
        border = BorderStroke(if (highlighted) 2.dp else 1.5.dp, if (highlighted) c.primary else c.outline),
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
    ) {
        Row(modifier = Modifier.padding(16.dp)) {
            Icon(icon, contentDescription = null, tint = c.primaryText, modifier = Modifier.size(d.icon))
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.weight(1f))
                    Text(status, style = MaterialTheme.typography.labelMedium, color = if (highlighted) c.primaryText else c.textSecondary)
                }
                Spacer(Modifier.size(4.dp))
                Text(text, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            }
        }
    }
}

// ── Ready ────────────────────────────────────────────────────────────────────

@Composable
private fun ReadyStep(
    settings: NetraSettings,
    speechRate: Float,
    screenReaderOn: Boolean,
    onChange: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier,
) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = d.screenMargin, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(d.gap),
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(c.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(NetraIcons.Check, contentDescription = null, tint = c.onPrimary, modifier = Modifier.size(44.dp))
            }
            Text(
                "You're ready to go",
                style = MaterialTheme.typography.displayLarge,
                color = c.text,
                modifier = Modifier.semantics { heading() },
            )
            Text("Three things worth remembering:", style = MaterialTheme.typography.bodyLarge, color = c.textSecondary)
            if (screenReaderOn) {
                Tip(NetraIcons.Mic, "Double-tap Talk", "at the bottom of any screen, then speak.")
            } else {
                Tip(NetraIcons.Hand, "Hold anywhere", "on the screen and speak. Let go when you're done.")
            }
            Tip(NetraIcons.Repeat, "Say “repeat”", "to hear the last thing again.")
            Tip(NetraIcons.Settings, "Settings", "has every choice you just made, if you want to change it.")

            Surface(
                shape = RoundedCornerShape(d.radiusMedium),
                color = c.surface,
                contentColor = c.text,
                border = BorderStroke(1.5.dp, c.outline),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Your setup",
                            style = MaterialTheme.typography.titleMedium,
                            color = c.text,
                            modifier = Modifier
                                .weight(1f)
                                .semantics { heading() },
                        )
                        NetraButton("Change", onChange, kind = ButtonKind.Text, spokenLabel = "Change your setup")
                    }
                    val mode = when {
                        settings.useVisual && settings.useAudio -> "Visual and audio"
                        settings.useAudio -> "Audio only"
                        else -> "Visual only"
                    }
                    SummaryLine(mode)
                    if (settings.useVisual) {
                        SummaryLine("${settings.theme.label} colours, ${settings.textSize.label.lowercase()} text")
                    }
                    if (settings.useAudio) {
                        SummaryLine(String.format(Locale.US, "Speech at %.1f×", speechRate))
                    }
                }
            }
        }
        NetraButton(
            "Go to Home",
            onFinish,
            Modifier
                .fillMaxWidth()
                .padding(horizontal = d.screenMargin, vertical = 12.dp),
            icon = NetraIcons.Home,
        )
    }
}

@Composable
private fun Tip(icon: ImageVector, lead: String, rest: String) {
    val c = NetraTheme.colors
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(NetraTheme.dimens.touchSecondary)
                .clip(RoundedCornerShape(16.dp))
                .background(c.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = c.primaryText, modifier = Modifier.size(NetraTheme.dimens.icon))
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(lead, style = MaterialTheme.typography.titleMedium, color = c.text)
            Text(rest, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        }
    }
}

@Composable
private fun SummaryLine(text: String) {
    val c = NetraTheme.colors
    Row(modifier = Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(NetraIcons.Check, contentDescription = null, tint = c.primaryText, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = c.text)
    }
}
