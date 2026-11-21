package io.github.shikhasp.netra.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.theme.NetraTheme

enum class TopLevel { Home, Explore, Settings }

@Composable
fun NetraBottomBar(current: TopLevel, onSelect: (TopLevel) -> Unit, modifier: Modifier = Modifier) {
    val c = NetraTheme.colors
    Column(modifier = modifier.background(c.surface)) {
        HorizontalDivider(thickness = 1.5.dp, color = c.outline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .selectableGroup()
        ) {
            BottomItem("Home", NetraIcons.Home, current == TopLevel.Home, { onSelect(TopLevel.Home) }, Modifier.weight(1f))
            BottomItem("Explore", NetraIcons.Explore, current == TopLevel.Explore, { onSelect(TopLevel.Explore) }, Modifier.weight(1f))
            BottomItem("Settings", NetraIcons.Settings, current == TopLevel.Settings, { onSelect(TopLevel.Settings) }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun BottomItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(d.radiusSmall))
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .heightIn(min = d.touchPrimary)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (selected) c.primaryContainer else Color.Transparent)
                .padding(horizontal = 18.dp, vertical = 4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = if (selected) c.primaryText else c.textSecondary, modifier = Modifier.size(d.icon))
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) c.primaryText else c.textSecondary
        )
    }
}
