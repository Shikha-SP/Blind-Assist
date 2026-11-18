package io.github.shikhasp.netra.feature.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.components.BigButton
import io.github.shikhasp.netra.ui.components.BodyText
import io.github.shikhasp.netra.ui.components.MicButton
import io.github.shikhasp.netra.ui.components.ScreenBackground
import io.github.shikhasp.netra.ui.components.ScreenHeading
import io.github.shikhasp.netra.ui.components.StatusPill
import io.github.shikhasp.netra.ui.components.TalkHint

/** Shows whatever Netra last answered, plus a way back. */
@Composable
fun AnswerScreen(
    title: String,
    message: String,
    /** What the user asked, shown above the answer so a helper can follow along. */
    question: String? = null,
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
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 24.dp)
        ) {
            ScreenHeading(title)
            Spacer(modifier = Modifier.height(20.dp))
            if (question != null) {
                BodyText("You asked: $question", fontSize = 18)
                Spacer(modifier = Modifier.height(16.dp))
            }
            BodyText(message, fontSize = 22)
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
