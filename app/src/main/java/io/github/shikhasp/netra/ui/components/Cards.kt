package io.github.shikhasp.netra.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.theme.NetraTheme

/** Icon in a soft rounded square, used at the start of cards and rows. */
@Composable
fun IconTile(icon: ImageVector, size: Dp, modifier: Modifier = Modifier, emphasised: Boolean = false) {
    val c = NetraTheme.colors
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(NetraTheme.dimens.radiusSmall + 4.dp))
            .background(if (emphasised) c.primary else c.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (emphasised) c.onPrimary else c.primaryText,
            modifier = Modifier.size(size * 0.5f)
        )
    }
}

/** The large tappable cards on Home. TalkBack reads title and subtitle as one button. */
@Composable
fun ActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(d.radiusLarge),
        color = c.surface,
        contentColor = c.text,
        border = BorderStroke(1.5.dp, c.outline),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = d.homeCard)
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconTile(icon, size = d.iconLarge + 28.dp)
            Spacer(Modifier.width(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = c.text)
                Spacer(Modifier.size(4.dp))
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            }
            Icon(NetraIcons.ChevronRight, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(d.icon))
        }
    }
}

/** A list row with an icon tile, used on Explore. */
@Composable
fun ToolRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String? = null,
) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(d.radiusMedium),
        color = c.surface,
        contentColor = c.text,
        border = BorderStroke(1.5.dp, c.outline),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = d.touchPrimary + 24.dp)
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, size = d.touchSecondary)
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = c.text)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                if (tag != null) {
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = tag,
                        style = MaterialTheme.typography.labelMedium,
                        color = c.text,
                        modifier = Modifier
                            .border(1.5.dp, c.outlineStrong, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}
