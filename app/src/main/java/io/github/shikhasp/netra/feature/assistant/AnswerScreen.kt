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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.components.ButtonKind
import io.github.shikhasp.netra.ui.components.NetraButton
import io.github.shikhasp.netra.ui.components.NetraIconButton
import io.github.shikhasp.netra.ui.components.NetraTopBar
import io.github.shikhasp.netra.ui.components.SectionHeading
import io.github.shikhasp.netra.ui.components.TalkBar
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.icons.NetraLogo
import io.github.shikhasp.netra.ui.theme.NetraTheme

/** Examples on an empty Ask screen, for people who aren't sure what to ask. */
private val SUGGESTIONS = listOf(
    "Is there a pharmacy near me?",
    "Where am I?",
    "What time is it?",
    "What is Dashain?",
    "Tell me a fun fact",
)

/**
 * Ask Netra: the conversation so far, newest at the bottom, each answer with
 * its own Listen button. Questions can be spoken, typed, or picked from the
 * suggestions.
 */
@Composable
fun AnswerScreen(
    conversation: List<ChatTurn>,
    isThinking: Boolean,
    isListening: Boolean,
    partialText: String,
    screenReaderOn: Boolean,
    /** "Shall I take you there?" after a nearby search: Yes and No buttons. */
    pendingDestination: String?,
    onConfirm: (Boolean) -> Unit,
    onToggleListening: () -> Unit,
    /** Reads an answer out loud, even with Audio off. */
    onListen: (String) -> Unit,
    onAsk: (String) -> Unit,
    onNewConversation: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val d = NetraTheme.dimens
    val scroll = rememberScrollState()
    // Keep the newest answer in view as it arrives.
    LaunchedEffect(conversation.size, conversation.lastOrNull()?.answer, pendingDestination) {
        scroll.animateScrollTo(scroll.maxValue)
    }
    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scroll)
                .padding(horizontal = d.screenMargin),
            verticalArrangement = Arrangement.spacedBy(d.gap),
        ) {
            NetraTopBar(title = "Ask Netra", onBack = onBack) {
                if (conversation.isNotEmpty()) {
                    NetraIconButton(icon = NetraIcons.Plus, contentDescription = "New conversation", onClick = onNewConversation)
                }
            }

            if (conversation.isEmpty()) {
                Intro()
                SectionHeading("Try asking")
                SUGGESTIONS.forEach { suggestion ->
                    NetraButton(
                        text = suggestion,
                        onClick = { onAsk(suggestion) },
                        kind = ButtonKind.Secondary,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            conversation.forEach { turn ->
                if (turn.question.isNotBlank()) QuestionBubble(turn.question)
                AnswerCard(answer = turn.answer, onListen = onListen)
            }

            if (pendingDestination != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(d.gapSmall)) {
                    NetraButton("Take me there", { onConfirm(true) }, Modifier.weight(1f), icon = NetraIcons.Navigate)
                    NetraButton("No thanks", { onConfirm(false) }, Modifier.weight(1f), kind = ButtonKind.Secondary)
                }
            }
            Spacer(Modifier.size(4.dp))
        }

        TypeBox(onAsk = onAsk, enabled = !isThinking, modifier = Modifier.padding(horizontal = d.screenMargin))
        TalkBar(
            isListening = isListening,
            isThinking = isThinking,
            partialText = partialText,
            screenReaderOn = screenReaderOn,
            onClick = onToggleListening,
            idleTitle = if (conversation.isEmpty()) "Ask a question" else "Ask another question",
            modifier = Modifier.padding(horizontal = d.screenMargin, vertical = 12.dp),
        )
    }
}

@Composable
private fun Intro() {
    val c = NetraTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) {}) {
        NetraLogo(Modifier.size(width = 48.dp, height = 25.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            "Ask me anything, out loud or by typing. I can also find places near you.",
            style = MaterialTheme.typography.bodyLarge,
            color = c.textSecondary,
        )
    }
}

@Composable
private fun QuestionBubble(question: String) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Column(
            modifier = Modifier
                .widthIn(max = 320.dp)
                .clip(RoundedCornerShape(d.radiusLarge, d.radiusLarge, 6.dp, d.radiusLarge))
                .background(c.primaryContainer)
                .padding(16.dp)
                .semantics(mergeDescendants = true) {},
        ) {
            Text("You asked", style = MaterialTheme.typography.labelMedium, color = c.onPrimaryContainer)
            Text(question, style = MaterialTheme.typography.bodyLarge, color = c.onPrimaryContainer)
        }
    }
}

@Composable
private fun AnswerCard(answer: String?, onListen: (String) -> Unit) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    Surface(
        shape = RoundedCornerShape(d.radiusLarge),
        color = c.surface,
        contentColor = c.text,
        border = BorderStroke(1.5.dp, c.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(modifier = Modifier.semantics(mergeDescendants = true) {}) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NetraLogo(Modifier.size(width = 34.dp, height = 18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Netra", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                }
                Spacer(Modifier.size(8.dp))
                Text(answer ?: "Looking that up…", style = MaterialTheme.typography.bodyLarge, color = c.text)
            }
            if (answer != null) {
                NetraButton(
                    text = "Listen",
                    onClick = { onListen(answer) },
                    icon = NetraIcons.Speaker,
                    kind = ButtonKind.Tonal,
                    spokenLabel = "Listen to this answer",
                )
            }
        }
    }
}

/** For when speaking isn't possible or wanted. */
@Composable
private fun TypeBox(onAsk: (String) -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    val focus = LocalFocusManager.current
    var typed by rememberSaveable { mutableStateOf("") }
    val send = {
        if (typed.isNotBlank()) {
            onAsk(typed)
            typed = ""
            focus.clearFocus()
        }
    }
    Row(modifier = modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it },
            enabled = enabled,
            singleLine = false,
            maxLines = 3,
            textStyle = MaterialTheme.typography.bodyLarge,
            placeholder = { Text("Type a question", style = MaterialTheme.typography.bodyLarge) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send() }),
            shape = RoundedCornerShape(d.radiusMedium),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = c.text,
                unfocusedTextColor = c.text,
                focusedContainerColor = c.surface,
                unfocusedContainerColor = c.surface,
                focusedBorderColor = c.primary,
                unfocusedBorderColor = c.outlineStrong,
                cursorColor = c.primary,
                focusedPlaceholderColor = c.textSecondary,
                unfocusedPlaceholderColor = c.textSecondary,
            ),
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = "Type a question" },
        )
        Spacer(Modifier.width(10.dp))
        NetraIconButton(icon = NetraIcons.ArrowRight, contentDescription = "Send question", onClick = send)
    }
}
