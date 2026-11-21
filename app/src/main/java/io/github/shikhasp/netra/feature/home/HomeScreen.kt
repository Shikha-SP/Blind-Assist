package io.github.shikhasp.netra.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.components.ActionCard
import io.github.shikhasp.netra.ui.components.InfoBanner
import io.github.shikhasp.netra.ui.components.NetraIconButton
import io.github.shikhasp.netra.ui.components.ScreenHeading
import io.github.shikhasp.netra.ui.components.TalkBar
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.theme.NetraTheme
import java.util.Calendar

/**
 * Home: three big actions and the talk bar. Everything here can also be
 * done by voice from anywhere in the app.
 */
@Composable
fun HomeScreen(
    isListening: Boolean,
    isThinking: Boolean,
    partialText: String,
    screenReaderOn: Boolean,
    statusMessage: String?,
    onOptionSelected: (MenuOption) -> Unit,
    onToggleListening: () -> Unit,
    onRepeat: () -> Unit,
    modifier: Modifier = Modifier,
    /** Set when Audio is off: adds a speaker button to messages. */
    onReadAloud: ((String) -> Unit)? = null,
) {
    val d = NetraTheme.dimens
    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = d.screenMargin),
            verticalArrangement = Arrangement.spacedBy(d.gap)
        ) {
            BrandRow(onRepeat = onRepeat)
            ScreenHeading(text = greeting(), subtitle = "What would you like to do?")
            if (statusMessage != null) InfoBanner(statusMessage, onReadAloud = onReadAloud)
            ActionCard(
                title = "What's Around Me",
                subtitle = "Hear what the camera sees",
                icon = NetraIcons.AroundMe,
                onClick = { onOptionSelected(MenuOption.WHATS_AROUND_ME) }
            )
            ActionCard(
                title = "Ask Netra",
                subtitle = "Ask a question, out loud",
                icon = NetraIcons.Ask,
                onClick = { onOptionSelected(MenuOption.ASK_NETRA) }
            )
            ActionCard(
                title = "Navigate",
                subtitle = "Walking directions to a place",
                icon = NetraIcons.Navigate,
                onClick = { onOptionSelected(MenuOption.NAVIGATE) }
            )
            Spacer(Modifier.size(4.dp))
        }
        TalkBar(
            isListening = isListening,
            isThinking = isThinking,
            partialText = partialText,
            screenReaderOn = screenReaderOn,
            onClick = onToggleListening,
            modifier = Modifier.padding(horizontal = d.screenMargin, vertical = 12.dp)
        )
    }
}

/** Logo and name on the left, Repeat on the right. */
@Composable
internal fun BrandRow(onRepeat: () -> Unit, modifier: Modifier = Modifier) {
    val c = NetraTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The name is decoration here; the screen's heading says where you are.
        Row(
            modifier = Modifier
                .weight(1f)
                .clearAndSetSemantics { },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(NetraIcons.Logo, contentDescription = null, tint = c.primaryText, modifier = Modifier.size(36.dp))
            Spacer(Modifier.width(10.dp))
            Text("Netra", style = MaterialTheme.typography.titleLarge, color = c.text)
        }
        NetraIconButton(icon = NetraIcons.Repeat, contentDescription = "Repeat what Netra said", onClick = onRepeat)
    }
}

@Composable
private fun greeting(): String {
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    return when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
}
