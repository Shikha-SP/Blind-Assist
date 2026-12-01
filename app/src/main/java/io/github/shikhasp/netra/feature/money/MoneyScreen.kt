package io.github.shikhasp.netra.feature.money

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.feature.camera.CameraPreview
import io.github.shikhasp.netra.feature.camera.FrameAnalyzer
import io.github.shikhasp.netra.feature.camera.PictureMessage
import io.github.shikhasp.netra.ui.components.ButtonKind
import io.github.shikhasp.netra.ui.components.InfoBanner
import io.github.shikhasp.netra.ui.components.NetraButton
import io.github.shikhasp.netra.ui.components.NetraIconButton
import io.github.shikhasp.netra.ui.components.TalkBar
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.theme.NetraTheme

/**
 * Money: hold a rupee note in front of the camera and Netra says what it is.
 *
 * Laid out like What's Around Me. The camera works even with the picture
 * turned off in Settings; only the drawing is skipped. The last note read
 * stays on screen in large type for anyone with some sight.
 */
@Composable
fun MoneyScreen(
    showPicture: Boolean,
    hasCameraPermission: Boolean,
    /** False until currency.tflite has been copied into the app's assets. */
    modelInstalled: Boolean,
    /** Null while the model is loading. */
    analyzer: FrameAnalyzer?,
    lightOn: Boolean,
    /** "One hundred rupees", or null before any note has been read. */
    lastNote: String?,
    statusMessage: String?,
    isListening: Boolean,
    isThinking: Boolean,
    partialText: String,
    screenReaderOn: Boolean,
    onToggleListening: () -> Unit,
    onToggleLight: () -> Unit,
    onRepeat: () -> Unit,
    onAllowCamera: () -> Unit,
    onCameraReady: (hasLight: Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onReadAloud: ((String) -> Unit)? = null,
) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    var cameraError by remember { mutableStateOf<String?>(null) }
    val cameraRuns = modelInstalled && hasCameraPermission && cameraError == null

    Column(modifier = modifier.fillMaxSize()) {
        // ── Picture ──────────────────────────────────────────────────────────
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(if (cameraRuns && showPicture) c.text else c.surfaceVariant)
        ) {
            when {
                !modelInstalled -> PictureMessage("The note model hasn't been added to this copy of Netra yet.")

                !hasCameraPermission -> PictureMessage("Netra needs the camera to read money.") {
                    NetraButton("Allow camera", onAllowCamera, icon = NetraIcons.Camera)
                }

                cameraError != null -> PictureMessage("Camera unavailable. $cameraError")

                else -> {
                    CameraPreview(
                        modifier = Modifier
                            .fillMaxSize()
                            .clearAndSetSemantics { },
                        analyzer = analyzer,
                        onCameraError = { cameraError = it },
                        showPicture = showPicture,
                        torchOn = lightOn,
                        rgbaFrames = true,
                        onCameraReady = onCameraReady
                    )
                    if (!showPicture) {
                        PictureMessage("Camera picture is off, but Netra is still reading notes.")
                    }
                }
            }
            NetraIconButton(
                icon = NetraIcons.Back,
                contentDescription = "Back to Explore",
                onClick = onBack,
                modifier = Modifier.padding(d.screenMargin)
            )
        }

        // ── Sheet ────────────────────────────────────────────────────────────
        Surface(
            shape = RoundedCornerShape(topStart = d.radiusLarge, topEnd = d.radiusLarge),
            color = c.background,
            contentColor = c.text
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = d.screenMargin, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(d.gapSmall + 2.dp)
            ) {
                Text(
                    "Money",
                    style = MaterialTheme.typography.headlineSmall,
                    color = c.text,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    lastNote ?: "No note yet",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                    color = if (lastNote != null) c.text else c.textSecondary
                )
                InfoBanner(
                    statusMessage
                        ?: "Hold a note in front of the back camera, about a hand's length away. I'll say what it is.",
                    onReadAloud = onReadAloud
                )
                Row(horizontalArrangement = Arrangement.spacedBy(d.gapSmall)) {
                    NetraButton(
                        if (lightOn) "Light off" else "Light on",
                        onToggleLight,
                        Modifier.weight(1f),
                        icon = NetraIcons.Torch,
                        kind = ButtonKind.Tonal
                    )
                    NetraButton("Repeat", onRepeat, Modifier.weight(1f), icon = NetraIcons.Repeat, kind = ButtonKind.Secondary)
                }
                TalkBar(
                    isListening = isListening,
                    isThinking = isThinking,
                    partialText = partialText,
                    screenReaderOn = screenReaderOn,
                    onClick = onToggleListening
                )
            }
        }
    }
}
