package io.github.shikhasp.netra.feature.camera

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.components.BigButton
import io.github.shikhasp.netra.ui.components.BodyText
import io.github.shikhasp.netra.ui.components.MicButton
import io.github.shikhasp.netra.ui.components.ScreenBackground
import io.github.shikhasp.netra.ui.components.ScreenHeading
import io.github.shikhasp.netra.ui.components.StatusPill
import io.github.shikhasp.netra.ui.components.TalkHint
import io.github.shikhasp.netra.ui.theme.HighContrastWhite

/**
 * Full-screen live camera. Object detection is not wired up yet — the feed is
 * bound now so the detector can be added as a
 * [io.github.shikhasp.netra.feature.camera.FrameAnalyzer] without touching this screen.
 */
@Composable
fun CameraScreen(
    onBack: () -> Unit,
    isListening: Boolean,
    isThinking: Boolean,
    partialText: String,
    screenReaderOn: Boolean,
    onToggleListening: () -> Unit,
    /** Whatever the assistant last said about the surroundings. */
    statusMessage: String? = null,
    modifier: Modifier = Modifier,
) {
    var cameraError by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ScreenBackground)
    ) {
        // The preview itself carries no information for a blind user, so it is
        // hidden from the accessibility tree rather than announced as an image.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clearAndSetSemantics { }
        ) {
            CameraPreview(
                modifier = Modifier.fillMaxSize(),
                onCameraError = { cameraError = it }
            )
            // Dim the feed so the overlay text stays legible.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ScreenHeading("What's Around Me")

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                BodyText(
                    cameraError?.let { "Camera unavailable. $it" }
                        ?: statusMessage
                        ?: "Camera is on. Obstacle detection is still being built."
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
                    onClick = onBack,
                    container = Color(0xFF333333),
                    content = HighContrastWhite
                )
            }
        }
    }
}
