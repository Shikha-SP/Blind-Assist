package io.github.shikhasp.netra.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.theme.NetraColors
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

// ── Text ─────────────────────────────────────────────────────────────────────

/** Screen title, exposed to TalkBack as a heading so users can jump between screens. */
@Composable
fun ScreenHeading(text: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = text,
            style = MaterialTheme.typography.headlineLarge,
            color = NetraTheme.colors.text,
            modifier = Modifier.semantics { heading() },
        )
        if (subtitle != null) {
            Spacer(Modifier.size(6.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = NetraTheme.colors.textSecondary)
        }
    }
}

/** Small heading above a group of controls. */
@Composable
fun SectionHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = NetraTheme.colors.text,
        modifier = modifier
            .padding(top = 8.dp, bottom = 10.dp)
            .semantics { heading() },
    )
}

// ── Top bar ──────────────────────────────────────────────────────────────────

/** Back button plus title, for screens below the top level. */
@Composable
fun NetraTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    backLabel: String = "Back to main menu",
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NetraIconButton(icon = NetraIcons.Back, contentDescription = backLabel, onClick = onBack)
        Spacer(Modifier.width(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = NetraTheme.colors.text,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        actions()
    }
}

// ── Buttons ──────────────────────────────────────────────────────────────────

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
            .then(if (spokenLabel != null) Modifier.semantics { contentDescription = spokenLabel } else Modifier),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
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
            .semantics { this.contentDescription = contentDescription },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(d.icon))
        }
    }
}

// ── Cards ────────────────────────────────────────────────────────────────────

/** Icon in a soft rounded square, used at the start of cards and rows. */
@Composable
fun IconTile(icon: ImageVector, size: Dp, modifier: Modifier = Modifier, emphasised: Boolean = false) {
    val c = NetraTheme.colors
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(NetraTheme.dimens.radiusSmall + 4.dp))
            .background(if (emphasised) c.primary else c.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (emphasised) c.onPrimary else c.primaryText,
            modifier = Modifier.size(size * 0.5f),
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
            .heightIn(min = d.homeCard),
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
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
            .heightIn(min = d.touchPrimary + 24.dp),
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
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

// ── Talking ──────────────────────────────────────────────────────────────────

/**
 * The always-present way to start talking. It works with TalkBack, where the
 * press-and-hold gesture can't, and tells everyone else the gesture exists.
 */
@Composable
fun TalkBar(
    isListening: Boolean,
    isThinking: Boolean,
    partialText: String,
    screenReaderOn: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    idleTitle: String = "Talk to Netra",
) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    val title = when {
        isListening -> "Listening…"
        isThinking -> "Thinking…"
        else -> idleTitle
    }
    val subtitle = when {
        isListening && partialText.isNotBlank() -> "“$partialText”"
        isListening -> "Tap to stop"
        isThinking -> "One moment"
        screenReaderOn -> null
        else -> "Or hold anywhere on the screen"
    }
    val toggle = onClick
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(percent = 50),
        color = c.emphasis,
        contentColor = c.onEmphasis,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = d.talkHeight)
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = if (isListening) "Stop listening" else idleTitle
                if (isThinking) stateDescription = "Thinking"
                this.onClick(label = null) {
                    toggle()
                    true
                }
            },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(d.talkHeight - 20.dp)
                    .clip(CircleShape)
                    .background(c.onEmphasis),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (isListening) NetraIcons.Close else NetraIcons.Mic,
                    contentDescription = null,
                    tint = c.emphasis,
                    modifier = Modifier.size(d.icon + 4.dp),
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = c.onEmphasis)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = c.onEmphasisSecondary, maxLines = 2)
                }
            }
        }
    }
}

// ── Bottom bar ───────────────────────────────────────────────────────────────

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
                .selectableGroup(),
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
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (selected) c.primaryContainer else Color.Transparent)
                .padding(horizontal = 18.dp, vertical = 4.dp),
        ) {
            Icon(icon, contentDescription = null, tint = if (selected) c.primaryText else c.textSecondary, modifier = Modifier.size(d.icon))
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) c.primaryText else c.textSecondary,
        )
    }
}

// ── Settings controls ────────────────────────────────────────────────────────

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
            border = BorderStroke(1.5.dp, c.outline),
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
        verticalAlignment = Alignment.CenterVertically,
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
    uncheckedIconColor = c.switchOffTrack,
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
            verticalAlignment = Alignment.CenterVertically,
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
                    inactiveTickColor = c.surface,
                ),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
                    .semantics {
                        contentDescription = title
                        stateDescription = valueText
                    },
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
                verticalAlignment = Alignment.CenterVertically,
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
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(NetraIcons.Check, contentDescription = null, tint = c.onPrimary, modifier = Modifier.size(20.dp))
    }
}

// ── Banners ──────────────────────────────────────────────────────────────────

/** Neutral information. Netra also says it out loud, so this is not a live region. */
@Composable
fun InfoBanner(text: String, modifier: Modifier = Modifier, icon: ImageVector = NetraIcons.Info) {
    val c = NetraTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(NetraTheme.dimens.radiusMedium))
            .background(c.primaryContainer)
            .padding(16.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = c.primaryText, modifier = Modifier.size(NetraTheme.dimens.icon))
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = c.onPrimaryContainer)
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
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NetraIcons.Alert, contentDescription = null, tint = c.hazard, modifier = Modifier.size(NetraTheme.dimens.icon))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = c.hazard)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = c.text)
        }
    }
}
