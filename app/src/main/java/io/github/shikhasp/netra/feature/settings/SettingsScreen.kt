package io.github.shikhasp.netra.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.shikhasp.netra.ui.components.BigButton
import io.github.shikhasp.netra.ui.components.MicButton
import io.github.shikhasp.netra.ui.components.ScreenBackground
import io.github.shikhasp.netra.ui.components.ScreenHeading
import io.github.shikhasp.netra.ui.components.StatusPill
import io.github.shikhasp.netra.ui.components.TalkHint
import io.github.shikhasp.netra.ui.theme.DarkCardSurface
import io.github.shikhasp.netra.ui.theme.HighContrastBlack
import io.github.shikhasp.netra.ui.theme.HighContrastCyan
import io.github.shikhasp.netra.ui.theme.HighContrastWhite
import io.github.shikhasp.netra.ui.theme.HighContrastYellow

/**
 * The settings that actually change how the app feels to use.
 *
 * Everything here is also reachable by voice, because a blind user walking
 * down a street cannot practically hunt for a switch.
 */
@Composable
fun SettingsScreen(
    speechRate: Float,
    onSpeechRateChange: (Float) -> Unit,
    useLlmFallback: Boolean,
    onUseLlmFallbackChange: (Boolean) -> Unit,
    headingGuidance: Boolean,
    onHeadingGuidanceChange: (Boolean) -> Unit,
    voiceName: String,
    onNextVoice: () -> Unit,
    onMoreVoices: () -> Unit,
    onBack: () -> Unit,
    isListening: Boolean,
    isThinking: Boolean,
    partialText: String,
    screenReaderOn: Boolean,
    onToggleListening: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ScreenBackground)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ScreenHeading("Settings", modifier = Modifier.padding(top = 16.dp, bottom = 20.dp))

            SettingRow(
                label = "Speech speed",
                value = "${(speechRate * 100).toInt()} percent"
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BigButton(
                        label = "Slower",
                        onClick = { onSpeechRateChange(speechRate - RATE_STEP) },
                        modifier = Modifier.weight(1f),
                        container = DarkCardSurface,
                        content = HighContrastWhite
                    )
                    BigButton(
                        label = "Faster",
                        onClick = { onSpeechRateChange(speechRate + RATE_STEP) },
                        modifier = Modifier.weight(1f),
                        container = DarkCardSurface,
                        content = HighContrastWhite
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            SettingRow(
                label = "Voice",
                value = voiceName
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BigButton(
                        label = "Next voice",
                        onClick = onNextVoice,
                        modifier = Modifier.weight(1f),
                        container = DarkCardSurface,
                        content = HighContrastWhite
                    )
                    BigButton(
                        label = "More voices",
                        spokenLabel = "More voices, opens the phone's voice settings",
                        onClick = onMoreVoices,
                        modifier = Modifier.weight(1f),
                        container = DarkCardSurface,
                        content = HighContrastWhite
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            ToggleRow(
                label = "Compass guidance",
                description = "Tells you which way to face and warns when you walk the wrong way.",
                checked = headingGuidance,
                onCheckedChange = onHeadingGuidanceChange
            )

            Spacer(modifier = Modifier.height(16.dp))

            ToggleRow(
                label = "Use the language model",
                description = "Handles unusual phrasing, but adds several seconds. " +
                    "Turn off for the fastest responses.",
                checked = useLlmFallback,
                onCheckedChange = onUseLlmFallbackChange
            )

            StatusPill(
                isListening = isListening,
                isThinking = isThinking,
                partialText = partialText
            )
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            if (screenReaderOn) {
                MicButton(isListening = isListening, onToggle = onToggleListening)
                Spacer(modifier = Modifier.height(12.dp))
            } else {
                TalkHint(isListening = isListening, screenReaderOn = false)
                Spacer(modifier = Modifier.height(12.dp))
            }
            BigButton(
                label = "Back to Main Menu",
                spokenLabel = "Back to main menu",
                onClick = onBack
            )
        }
    }
}

@Composable
private fun SettingRow(
    label: String,
    value: String,
    controls: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = HighContrastYellow
        )
        Text(
            text = value,
            fontSize = 17.sp,
            color = HighContrastCyan,
            modifier = Modifier.padding(bottom = 10.dp)
        )
        controls()
    }
}

@Composable
private fun ToggleRow(
    label: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            // Merged so TalkBack reads the label, the explanation and the switch
            // state as one item and toggles it with a double tap.
            .semantics(mergeDescendants = true) {
                contentDescription = "$label. $description"
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = HighContrastYellow
            )
            Text(
                text = description,
                fontSize = 14.sp,
                color = HighContrastWhite.copy(alpha = 0.75f)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = HighContrastBlack,
                checkedTrackColor = HighContrastYellow,
                uncheckedThumbColor = HighContrastWhite,
                uncheckedTrackColor = DarkCardSurface
            )
        )
    }
}

private const val RATE_STEP = 0.15f
