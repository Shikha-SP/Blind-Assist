package io.github.shikhasp.netra.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.theme.NetraTheme

/**
 * Neutral information. Netra also says it out loud, so this is not a live region.
 * With [onReadAloud] it gets a speaker button, used when Audio is off.
 */
@Composable
fun InfoBanner(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = NetraIcons.Info,
    onReadAloud: ((String) -> Unit)? = null,
) {
    val c = NetraTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(NetraTheme.dimens.radiusMedium))
            .background(c.primaryContainer)
            .padding(16.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = c.primaryText, modifier = Modifier.size(NetraTheme.dimens.icon))
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = c.onPrimaryContainer, modifier = Modifier.weight(1f))
        if (onReadAloud != null) {
            Spacer(Modifier.width(8.dp))
            NetraIconButton(icon = NetraIcons.Speaker, contentDescription = "Read aloud", onClick = { onReadAloud(text) })
        }
    }
}

/** A warning: weak GPS, off route, something in the way. */
@Composable
fun HazardBanner(title: String, modifier: Modifier = Modifier, detail: String? = null) {
    val c = NetraTheme.colors
    val shape = RoundedCornerShape(NetraTheme.dimens.radiusMedium)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.hazardContainer)
            .border(2.dp, c.hazardBorder, shape)
            .padding(16.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(NetraIcons.Alert, contentDescription = null, tint = c.hazard, modifier = Modifier.size(NetraTheme.dimens.icon))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = c.hazard)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = c.text)
        }
    }
}
