package io.github.shikhasp.netra.feature.assistant

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.components.ButtonKind
import io.github.shikhasp.netra.ui.components.NetraButton
import io.github.shikhasp.netra.ui.components.NetraTopBar
import io.github.shikhasp.netra.ui.components.TalkBar
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.theme.NetraTheme

/** Ask Netra: the question as a bubble, the answer in a card, and a way to hear it again. */
@Composable
fun AnswerScreen(
    question: String?,
    answer: String?,
    isThinking: Boolean,
    statusMessage: String?,
    isListening: Boolean,
    partialText: String,
    screenReaderOn: Boolean,
    onToggleListening: () -> Unit,
    /** Reads the answer out loud, even with Audio off. */
    onListen: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = d.screenMargin),
            verticalArrangement = Arrangement.spacedBy(d.gap)
        ) {
            NetraTopBar(title = "Ask Netra", onBack = onBack)

            if (question != null) {
                Column(
                    modifier = Modifier
                        .align(Alignment.End)
                        .widthIn(max = 320.dp)
                        .clip(RoundedCornerShape(d.radiusLarge, d.radiusLarge, 6.dp, d.radiusLarge))
                        .background(c.primaryContainer)
                        .padding(16.dp)
                        .semantics(mergeDescendants = true) {}
                ) {
                    Text("You asked", style = MaterialTheme.typography.labelMedium, color = c.onPrimaryContainer)
                    Text(question, style = MaterialTheme.typography.bodyLarge, color = c.onPrimaryContainer)
                }
            }

            val body = when {
                isThinking -> "Looking that up…"
                answer != null -> answer
                statusMessage != null -> statusMessage
                else -> "Ask me anything. For example: what is an apple? Or: who was Bhanubhakta?"
            }
            Surface(
                shape = RoundedCornerShape(d.radiusLarge),
                color = c.surface,
                contentColor = c.text,
                border = BorderStroke(1.5.dp, c.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {}
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(NetraIcons.Logo, contentDescription = null, tint = c.primaryText, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Netra", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                    }
                    Spacer(Modifier.size(10.dp))
                    Text(body, style = MaterialTheme.typography.bodyLarge, color = c.text)
                }
            }
            if (answer != null && !isThinking) {
                NetraButton(
                    text = "Listen to the answer",
                    onClick = { onListen(answer) },
                    icon = NetraIcons.Speaker,
                    kind = ButtonKind.Tonal,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.size(4.dp))
        }
        TalkBar(
            isListening = isListening,
            isThinking = isThinking,
            partialText = partialText,
            screenReaderOn = screenReaderOn,
            onClick = onToggleListening,
            idleTitle = if (question == null) "Ask a question" else "Ask another question",
            modifier = Modifier.padding(horizontal = d.screenMargin, vertical = 12.dp)
        )
    }
}
