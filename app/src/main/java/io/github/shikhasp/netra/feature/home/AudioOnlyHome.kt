package io.github.shikhasp.netra.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.components.ButtonKind
import io.github.shikhasp.netra.ui.components.NetraButton
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.theme.NetraTheme

/**
 * Home for people who chose audio only. Almost the whole screen is one talk
 * button, so it can be found without looking, with three large buttons along
 * the bottom edge, which is easy to find by touch.
 */
@Composable
fun AudioOnlyHome(
    isListening: Boolean,
    isThinking: Boolean,
    partialText: String,
    onToggleListening: () -> Unit,
    onRepeat: () -> Unit,
    onWhereAmI: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    val title = when {
        isListening -> "Listening…"
        isThinking -> "Thinking…"
        else -> "Talk to Netra"
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(d.screenMargin),
        verticalArrangement = Arrangement.spacedBy(d.gap),
    ) {
        Surface(
            onClick = onToggleListening,
            shape = RoundedCornerShape(d.radiusLarge + 8.dp),
            color = c.emphasis,
            contentColor = c.onEmphasis,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clearAndSetSemantics {
                    role = Role.Button
                    contentDescription = if (isListening) "Stop listening" else "Talk to Netra"
                    onClick {
                        onToggleListening()
                        true
                    }
                },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        if (isListening) NetraIcons.Close else NetraIcons.Mic,
                        contentDescription = null,
                        tint = c.onEmphasis,
                        modifier = Modifier.size(96.dp),
                    )
                    Spacer(Modifier.size(20.dp))
                    Text(title, style = MaterialTheme.typography.displayLarge, color = c.onEmphasis, textAlign = TextAlign.Center)
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = when {
                            isListening && partialText.isNotBlank() -> "“$partialText”"
                            isListening -> "Tap to stop"
                            else -> "Tap anywhere here"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = c.onEmphasisSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(d.gapSmall)) {
            NetraButton("Repeat", onRepeat, Modifier.weight(1f), kind = ButtonKind.Secondary)
            NetraButton("Where am I", onWhereAmI, Modifier.weight(1f), kind = ButtonKind.Secondary)
        }
        NetraButton("Settings", onSettings, Modifier.fillMaxWidth(), icon = NetraIcons.Settings, kind = ButtonKind.Secondary)
    }
}
