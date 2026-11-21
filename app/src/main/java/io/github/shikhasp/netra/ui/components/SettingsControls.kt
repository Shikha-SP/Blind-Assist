package io.github.shikhasp.netra.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.theme.NetraColors
import io.github.shikhasp.netra.ui.theme.NetraTheme

/** A titled card holding rows of settings, separated by dividers. */
@Composable
fun SettingsGroup(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = NetraTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        SectionHeading(title)
        Surface(
            shape = RoundedCornerShape(NetraTheme.dimens.radiusMedium),
            color = c.surface,
            contentColor = c.text,
            border = BorderStroke(1.5.dp, c.outline)
        ) {
            Column(modifier = Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Composable
fun GroupDivider() {
    HorizontalDivider(thickness = 1.5.dp, color = NetraTheme.colors.outline, modifier = Modifier.padding(horizontal = 16.dp))
}

/** A whole-row switch: the label, explanation and state are read and toggled as one. */
@Composable
fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    Row(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .heightIn(min = d.touchPrimary)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = c.primaryText, modifier = Modifier.size(d.icon))
            Spacer(Modifier.width(14.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = c.text)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null, colors = switchColors(c))
    }
}

@Composable
private fun switchColors(c: NetraColors) = SwitchDefaults.colors(
    checkedThumbColor = c.onPrimary,
    checkedTrackColor = c.primary,
    checkedBorderColor = c.primary,
    checkedIconColor = c.primary,
    uncheckedThumbColor = c.surface,
    uncheckedTrackColor = c.switchOffTrack,
    uncheckedBorderColor = c.switchOffTrack,
    uncheckedIconColor = c.switchOffTrack
)

/** A row that does something when tapped, e.g. "Next voice". */
@Composable
fun ActionRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailing: String? = null,
) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    Surface(onClick = onClick, color = Color.Transparent, contentColor = c.text, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .heightIn(min = d.touchPrimary)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = c.primaryText, modifier = Modifier.size(d.icon))
                Spacer(Modifier.width(14.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = c.text)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                Text(trailing, style = MaterialTheme.typography.labelLarge, color = c.primaryText)
            } else {
                Icon(NetraIcons.ChevronRight, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(d.icon))
            }
        }
    }
}

/**
 * A slider with − and + buttons either side. Dragging a slider precisely is
 * hard with a tremor or low vision; the buttons move one step at a time.
 */
@Composable
fun StepperSlider(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onValueChangeFinished: () -> Unit = {},
) {
    val c = NetraTheme.colors
    val steps = ((range.endInclusive - range.start) / step).toInt() - 1
    val nudge = { delta: Float ->
        onValueChange((value + delta).coerceIn(range.start, range.endInclusive))
        onValueChangeFinished()
    }
    Column(modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = c.primaryText)
        }
        Spacer(Modifier.size(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            NetraIconButton(NetraIcons.Minus, contentDescription = "Decrease $title", onClick = { nudge(-step) })
            Slider(
                value = value,
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
                valueRange = range,
                steps = steps.coerceAtLeast(0),
                colors = SliderDefaults.colors(
                    thumbColor = c.primary,
                    activeTrackColor = c.primary,
                    inactiveTrackColor = c.switchOffTrack,
                    activeTickColor = c.onPrimary,
                    inactiveTickColor = c.surface
                ),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
                    .semantics {
                        contentDescription = title
                        stateDescription = valueText
                    }
            )
            NetraIconButton(NetraIcons.Plus, contentDescription = "Increase $title", onClick = { nudge(step) })
        }
    }
}

/**
 * A vertical list of mutually exclusive options. Vertical, not a segmented
 * row, so it still fits when the text is at 200 percent.
 */
@Composable
fun <T> ChoiceList(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable (T) -> Unit)? = null,
) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    Column(modifier = modifier.selectableGroup()) {
        options.forEachIndexed { index, option ->
            val isSelected = option == selected
            if (index > 0) GroupDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(option) })
                    .background(if (isSelected) c.selectedContainer else Color.Transparent)
                    .heightIn(min = d.touchPrimary)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (leading != null) {
                    leading(option)
                    Spacer(Modifier.width(14.dp))
                }
                Text(label(option), style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.weight(1f))
                RadioMark(isSelected)
            }
        }
    }
}

@Composable
private fun RadioMark(selected: Boolean) {
    val c = NetraTheme.colors
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(if (selected) c.primary else Color.Transparent)
            .border(2.dp, if (selected) c.primary else c.outlineStrong, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (selected) Icon(NetraIcons.Check, contentDescription = null, tint = c.onPrimary, modifier = Modifier.size(20.dp))
    }
}
