package io.github.shikhasp.netra.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.shikhasp.netra.ui.theme.DarkCardSurface
import io.github.shikhasp.netra.ui.theme.DarkSurface
import io.github.shikhasp.netra.ui.theme.HighContrastBlack
import io.github.shikhasp.netra.ui.theme.HighContrastCyan
import io.github.shikhasp.netra.ui.theme.HighContrastWhite
import io.github.shikhasp.netra.ui.theme.HighContrastYellow

/*
 * Shared, screen-reader-correct building blocks.
 *
 * Two rules run through all of these:
 *
 *  - No decorative glyph ever reaches the accessibility tree. TalkBack reads
 *    "🎤" as "microphone" and "■" as "black medium square" in the middle of a
 *    sentence, so icons are drawn as text but hidden from semantics, and the
 *    spoken label is supplied separately.
 *  - Nothing announces itself through a live region. Netra speaks its own
 *    status with its own voice; adding a live region would make every message
 *    arrive twice for a TalkBack user.
 */

/** Screen title, exposed to TalkBack as a heading so users can jump between them. */
@Composable
fun ScreenHeading(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = HighContrastYellow,
) {
    Text(
        text = text,
        fontSize = 30.sp,
        fontWeight = FontWeight.Bold,
        color = color,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .semantics { heading() }
    )
}

/**
 * The main menu entry.
 *
 * `mergeDescendants` makes TalkBack read the number, title and description as a
 * single focusable item instead of three separate stops.
 */
@Composable
fun MenuOptionButton(
    optionNumber: Int,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            // heightIn rather than a fixed height: at large system font sizes a
            // fixed 96dp card clips the description entirely.
            .heightIn(min = 96.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "Option $optionNumber. $title. $subtitle"
            },
        colors = CardDefaults.cardColors(containerColor = DarkCardSurface),
        border = BorderStroke(2.dp, HighContrastWhite),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "$optionNumber. $title",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = HighContrastYellow
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 15.sp,
                color = HighContrastWhite
            )
        }
    }
}

/**
 * The microphone control.
 *
 * This is the reason the app is usable with TalkBack at all. With touch
 * exploration on, the system intercepts touch events for exploration, so the
 * "press and hold anywhere" gesture never reaches the app — leaving a blind
 * user with no way to open the microphone. A real focusable button works
 * through TalkBack's normal double-tap activation.
 */
@Composable
fun MicButton(
    isListening: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onToggle,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .semantics {
                contentDescription = if (isListening) "Stop listening" else "Talk to Netra"
                stateDescription = if (isListening) "Listening" else "Not listening"
            },
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isListening) HighContrastCyan else HighContrastYellow,
            contentColor = HighContrastBlack
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Text(
            text = if (isListening) "Stop listening" else "Talk to Netra",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/** Large action button with an explicit spoken label. */
@Composable
fun BigButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    container: Color = HighContrastYellow,
    content: Color = HighContrastBlack,
    /** What TalkBack reads, when the visible label carries a decorative glyph. */
    spokenLabel: String = label,
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .semantics { contentDescription = spokenLabel },
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = content
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Text(
            text = label,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * "Listening" / "Thinking" badge.
 *
 * Hidden from the accessibility tree: Netra already beeps, vibrates and speaks
 * when it opens the microphone, so a TalkBack user gets this information three
 * other ways and does not need a fourth.
 */
@Composable
fun StatusPill(isListening: Boolean, isThinking: Boolean, partialText: String = "") {
    val label = when {
        isListening && partialText.isNotBlank() -> partialText
        isListening -> "Listening…"
        isThinking -> "Thinking…"
        else -> null
    } ?: return

    Spacer(modifier = Modifier.height(24.dp))
    Box(
        modifier = Modifier
            .background(DarkSurface, RoundedCornerShape(24.dp))
            .sizeIn(minHeight = 44.dp)
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 16.sp,
            color = HighContrastCyan,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * The press-and-hold hint.
 *
 * Only shown when a screen reader is *not* running; with TalkBack on the
 * gesture does not work and the [MicButton] is the way in, so telling the user
 * to press and hold would be actively wrong.
 */
@Composable
fun TalkHint(isListening: Boolean, screenReaderOn: Boolean, modifier: Modifier = Modifier) {
    if (screenReaderOn) return
    Text(
        text = if (isListening) {
            "Listening… release to send"
        } else {
            "Press and hold anywhere to speak"
        },
        fontSize = 15.sp,
        color = if (isListening) HighContrastCyan else HighContrastWhite.copy(alpha = 0.65f),
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .clearAndSetSemantics { }
    )
}

/** Body text that TalkBack reads normally. */
@Composable
fun BodyText(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: Int = 20,
    color: Color = HighContrastWhite,
) {
    Text(
        text = text,
        fontSize = fontSize.sp,
        fontWeight = FontWeight.Medium,
        color = color,
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth()
    )
}

val ScreenBackground = HighContrastBlack
