package io.github.shikhasp.netra.feature.camera

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.components.ButtonKind
import io.github.shikhasp.netra.ui.components.InfoBanner
import io.github.shikhasp.netra.ui.components.NetraButton
import io.github.shikhasp.netra.ui.components.NetraIconButton
import io.github.shikhasp.netra.ui.components.TalkBar
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.theme.NetraTheme

/**
 * What's Around Me. The camera picture is optional: it helps people with some
 * sight aim the phone, and is just a battery cost for people with none, so
 * Settings can turn it off. Obstacle detection isn't built yet, and the
 * screen says so rather than pretending.
 */
@Composable
fun CameraScreen(
    showPicture: Boolean,
    hasCameraPermission: Boolean,
    statusMessage: String?,
    isListening: Boolean,
    isThinking: Boolean,
    partialText: String,
    screenReaderOn: Boolean,
    onToggleListening: () -> Unit,
    onWhereAmI: () -> Unit,
    onRepeat: () -> Unit,
    onAllowCamera: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onReadAloud: ((String) -> Unit)? = null,
) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    var cameraError by remember { mutableStateOf<String?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        // ── Picture ──────────────────────────────────────────────────────────
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(if (showPicture && hasCameraPermission) c.text else c.surfaceVariant)
        ) {
            when {
                !hasCameraPermission -> PictureMessage("Netra needs the camera for this.") {
                    NetraButton("Allow camera", onAllowCamera, icon = NetraIcons.Camera)
                }

                !showPicture -> PictureMessage("Camera picture is off. You can turn it on in Settings.")

                cameraError != null -> PictureMessage("Camera unavailable. $cameraError")

                else -> CameraPreview(
                    // The picture itself carries nothing TalkBack could read.
                    modifier = Modifier
                        .fillMaxSize()
                        .clearAndSetSemantics { },
                    onCameraError = { cameraError = it }
                )
            }
            NetraIconButton(
                icon = NetraIcons.Back,
                contentDescription = "Back to main menu",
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
                    "What's Around Me",
                    style = MaterialTheme.typography.headlineSmall,
                    color = c.text,
                    modifier = Modifier.semantics { heading() }
                )
                InfoBanner(
                    statusMessage
                        ?: "Describing obstacles is still being built. For now I can tell you where you are.",
                    onReadAloud = onReadAloud
                )
                Row(horizontalArrangement = Arrangement.spacedBy(d.gapSmall)) {
                    NetraButton("Where am I?", onWhereAmI, Modifier.weight(1f), icon = NetraIcons.Pin, kind = ButtonKind.Tonal)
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

@Composable
internal fun PictureMessage(text: String, action: (@Composable () -> Unit)? = null) {
    val c = NetraTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 88.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(NetraIcons.Eye, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(56.dp))
        Spacer(Modifier.size(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = c.text, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.size(16.dp))
            action()
        }
    }
}
