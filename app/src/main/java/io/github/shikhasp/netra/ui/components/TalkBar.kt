package io.github.shikhasp.netra.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.theme.NetraTheme

/**
 * The always-present way to start talking. It works with TalkBack, where the
 * press-and-hold gesture can't, and tells everyone else the gesture exists.
 */
@Composable
fun TalkBar(
    isListening: Boolean,
    isThinking: Boolean,
    partialText: String,
    screenReaderOn: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    idleTitle: String = "Talk to Netra",
) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    val title = when {
        isListening -> "Listening…"
        isThinking -> "Thinking…"
        else -> idleTitle
    }
    val subtitle = when {
        isListening && partialText.isNotBlank() -> "“$partialText”"
        isListening -> "Tap to stop"
        isThinking -> "One moment"
        screenReaderOn -> null
        else -> "Or hold anywhere on the screen"
    }
    val toggle = onClick
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(percent = 50),
        color = c.emphasis,
        contentColor = c.onEmphasis,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = d.talkHeight)
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = if (isListening) "Stop listening" else idleTitle
                if (isThinking) stateDescription = "Thinking"
                this.onClick(label = null) {
                    toggle()
                    true
                }
            }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(d.talkHeight - 20.dp)
                    .clip(CircleShape)
                    .background(c.onEmphasis),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (isListening) NetraIcons.Close else NetraIcons.Mic,
                    contentDescription = null,
                    tint = c.emphasis,
                    modifier = Modifier.size(d.icon + 4.dp)
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = c.onEmphasis)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = c.onEmphasisSecondary, maxLines = 2)
                }
            }
        }
    }
}
