package io.github.shikhasp.netra.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.theme.NetraTheme

/*
 * Shared building blocks. Three rules run through all of them:
 *
 *  - Every icon sits next to a text label and is hidden from TalkBack, so
 *    nothing is ever read twice ("Settings, settings").
 *  - Tappable things are at least 56 dp, and grow with "Bigger buttons".
 *  - Nothing announces itself through a live region. Netra speaks its own
 *    status with its own voice; a live region would make every message
 *    arrive twice for a TalkBack user.
 */

enum class ButtonKind { Primary, Secondary, Tonal, Danger, Text }

@Composable
fun NetraButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    kind: ButtonKind = ButtonKind.Primary,
    enabled: Boolean = true,
    /** Read by TalkBack instead of [text], when the label alone would be unclear. */
    spokenLabel: String? = null,
) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    val (container, content, border) = when (kind) {
        ButtonKind.Primary -> Triple(c.primary, c.onPrimary, null)
        ButtonKind.Secondary -> Triple(c.surface, c.text, BorderStroke(2.dp, c.outlineStrong))
        ButtonKind.Tonal -> Triple(c.primaryContainer, c.onPrimaryContainer, null)
        ButtonKind.Danger -> Triple(c.danger, c.onDanger, null)
        ButtonKind.Text -> Triple(Color.Transparent, c.primaryText, null)
    }
    val height = if (kind == ButtonKind.Primary || kind == ButtonKind.Danger) d.touchPrimary else d.touchSecondary
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(d.radiusMedium),
        color = container,
        contentColor = content,
        border = border,
        modifier = modifier
            .heightIn(min = height)
            .then(if (spokenLabel != null) Modifier.semantics { contentDescription = spokenLabel } else Modifier)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(d.icon))
                Spacer(Modifier.width(10.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

/** A round, outlined icon-only button. [contentDescription] is required: it is the only label. */
@Composable
fun NetraIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = c.surface,
        contentColor = c.text,
        border = BorderStroke(2.dp, c.outlineStrong),
        modifier = modifier
            .size(d.touchSecondary)
            .semantics { this.contentDescription = contentDescription }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(d.icon))
        }
    }
}
