package io.github.shikhasp.netra.feature.emergency

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.components.ButtonKind
import io.github.shikhasp.netra.ui.components.NetraButton
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.theme.NetraTheme

/**
 * "I need help". A short countdown first, because a misheard "help" or a
 * stray tap must not text someone in a panic, then the text, then a big
 * button to call. Netra says each step out loud as well.
 */
@Composable
fun EmergencyScreen(
    state: EmergencyState,
    contact: EmergencyContact?,
    onCancel: () -> Unit,
    onSendNow: () -> Unit,
    onCall: () -> Unit,
    onRetry: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    val name = contact?.name ?: "your contact"
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(d.screenMargin),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(d.gap)
    ) {
        Spacer(Modifier.size(12.dp))
        when (state) {
            is EmergencyState.Countdown -> {
                Title("Sending a help message")
                Big(state.secondsLeft.toString(), filled = true)
                Body("Netra will text your location to $name.")
                NetraButton(
                    "Cancel",
                    onCancel,
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = d.talkHeight),
                    icon = NetraIcons.Close,
                    kind = ButtonKind.Secondary,
                    spokenLabel = "Cancel the help message"
                )
                NetraButton("Send now", onSendNow, Modifier.fillMaxWidth(), kind = ButtonKind.Danger)
            }

            EmergencyState.Sending -> {
                Title("Sending")
                Body("Finding your location and texting $name…")
            }

            is EmergencyState.Sent -> {
                Title(if (state.viaMessagesApp) "Message ready" else "Message sent")
                Big(null, filled = false)
                Body(
                    when {
                        state.viaMessagesApp -> "Your messages app is open with the text to $name. Press send."
                        state.withLocation -> "$name has your location. Say \u201ccall\u201d to phone them."
                        else -> "$name has been asked to call you. Your location wasn't available. Say \u201ccall\u201d to phone them."
                    }
                )
                CallButton(name, onCall)
                NetraButton("Done", onDone, Modifier.fillMaxWidth(), kind = ButtonKind.Secondary)
            }

            is EmergencyState.Failed -> {
                Title("Couldn't send")
                Body(state.reason)
                NetraButton("Try again", onRetry, Modifier.fillMaxWidth(), icon = NetraIcons.Repeat)
                CallButton(name, onCall)
                NetraButton("Done", onDone, Modifier.fillMaxWidth(), kind = ButtonKind.Text)
            }
        }
        if (contact != null) {
            Text(
                "${contact.name}, ${contact.number}",
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary
            )
        }
    }
}

@Composable
private fun CallButton(name: String, onCall: () -> Unit) {
    NetraButton(
        "Call $name",
        onCall,
        Modifier
            .fillMaxWidth()
            .heightIn(min = NetraTheme.dimens.talkHeight),
        kind = ButtonKind.Danger
    )
}

@Composable
private fun Title(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.headlineLarge,
        color = NetraTheme.colors.text,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { heading() }
    )
}

@Composable
private fun Body(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = NetraTheme.colors.text, textAlign = TextAlign.Center)
}

/** The countdown number, or a tick once sent. Decorative: Netra says it. */
@Composable
private fun Big(number: String?, filled: Boolean) {
    val c = NetraTheme.colors
    Box(
        modifier = Modifier
            .size(160.dp)
            .clip(CircleShape)
            .background(if (filled) c.danger else c.primaryContainer)
            .border(4.dp, if (filled) c.danger else c.primary, CircleShape)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center
    ) {
        if (number != null) {
            Text(number, style = MaterialTheme.typography.displayLarge, color = c.onDanger)
        } else {
            Icon(NetraIcons.Check, contentDescription = null, tint = c.primaryText, modifier = Modifier.size(80.dp))
        }
    }
}
