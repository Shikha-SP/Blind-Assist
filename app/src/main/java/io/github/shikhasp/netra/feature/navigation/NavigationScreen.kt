package io.github.shikhasp.netra.feature.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.shikhasp.netra.core.speech.SpokenUnits
import io.github.shikhasp.netra.ui.components.BigButton
import io.github.shikhasp.netra.ui.components.MicButton
import io.github.shikhasp.netra.ui.components.ScreenBackground
import io.github.shikhasp.netra.ui.components.ScreenHeading
import io.github.shikhasp.netra.ui.components.StatusPill
import io.github.shikhasp.netra.ui.components.TalkHint
import io.github.shikhasp.netra.ui.theme.HighContrastCyan
import io.github.shikhasp.netra.ui.theme.HighContrastWhite
import io.github.shikhasp.netra.ui.theme.HighContrastYellow

/**
 * Turn-by-turn screen.
 *
 * The camera preview that used to sit in the top strip has been removed. It was
 * bound with no analyzer attached, so it burned camera, GPU and battery to
 * display a picture that no blind user was looking at and that nothing in the
 * app consumed. It belongs here again once obstacle detection actually exists.
 */
@Composable
fun NavigationScreen(
    navState: NavigationState,
    onStop: () -> Unit,
    isListening: Boolean,
    isThinking: Boolean,
    partialText: String,
    screenReaderOn: Boolean,
    onToggleListening: () -> Unit,
    /** Spoken-aloud status shown while the route is still being worked out. */
    statusMessage: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ScreenBackground)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (navState.destinationName.isNotBlank()) {
                ScreenHeading("Walking to ${navState.destinationName}")
            } else {
                ScreenHeading("Navigate")
            }

            if (navState.isGpsWeak) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Weak GPS signal",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = WARNING_AMBER,
                    textAlign = TextAlign.Center
                )
            }
        }

        // ── The instruction ──────────────────────────────────────────────────
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val instruction = when {
                navState.isArrived -> "You have arrived"
                navState.isRerouting -> "Recalculating"
                navState.isOffRoute -> "Off route"
                navState.currentStep != null -> navState.currentStep!!.instruction
                statusMessage != null -> statusMessage
                navState.routeResult == null -> "Where would you like to go?"
                else -> "Keep going"
            }

            // One merged announcement: instruction, how far, and which way it
            // lies relative to the way the walker is currently facing.
            val distance = SpokenUnits.formatDistance(navState.distanceToNextTurn.toDouble())
            val relative = navState.relativeTurnDirection
            val spoken = buildString {
                append(instruction)
                if (navState.currentStep != null && !navState.isArrived) {
                    append(", in ").append(distance)
                    if (relative != null) append(", ").append(relative)
                }
            }

            Column(
                modifier = Modifier.semantics(mergeDescendants = true) {
                    contentDescription = spoken
                }
            ) {
                Text(
                    text = instruction,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = HighContrastWhite,
                    textAlign = TextAlign.Center,
                    lineHeight = 42.sp,
                    modifier = Modifier.fillMaxWidth()
                )

                if (navState.currentStep != null && !navState.isArrived) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "In $distance",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = HighContrastCyan,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (relative != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = relative.replaceFirstChar { it.uppercase() },
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = HighContrastYellow,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            if (navState.remainingMeters > 20.0) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "${SpokenUnits.formatDistance(navState.remainingMeters)} to go",
                    fontSize = 15.sp,
                    color = HighContrastWhite.copy(alpha = 0.5f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clearAndSetSemantics { }
                )
            }

            StatusPill(
                isListening = isListening,
                isThinking = isThinking,
                partialText = partialText
            )
        }

        // ── Controls ─────────────────────────────────────────────────────────
        Column(modifier = Modifier.fillMaxWidth()) {
            if (screenReaderOn) {
                MicButton(isListening = isListening, onToggle = onToggleListening)
                Spacer(modifier = Modifier.height(12.dp))
            } else {
                TalkHint(isListening = isListening, screenReaderOn = false)
                Spacer(modifier = Modifier.height(12.dp))
            }
            BigButton(
                label = "Stop Navigation",
                spokenLabel = "Stop navigation",
                onClick = onStop,
                container = STOP_RED,
                content = HighContrastWhite
            )
        }
    }
}

private val STOP_RED = Color(0xFFCC2222)
private val WARNING_AMBER = Color(0xFFFFB300)
