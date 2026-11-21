package io.github.shikhasp.netra.feature.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.core.speech.SpokenUnits
import io.github.shikhasp.netra.ui.components.ButtonKind
import io.github.shikhasp.netra.ui.components.HazardBanner
import io.github.shikhasp.netra.ui.components.InfoBanner
import io.github.shikhasp.netra.ui.components.NetraButton
import io.github.shikhasp.netra.ui.components.NetraTopBar
import io.github.shikhasp.netra.ui.components.ScreenHeading
import io.github.shikhasp.netra.ui.components.TalkBar
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.theme.NetraTheme
import kotlin.math.roundToInt

/** Average walking speed used for the time estimate, metres per second. */
private const val WALKING_SPEED = 1.2

/**
 * Navigate: choosing where to go (by voice or typing), then turn-by-turn.
 *
 * There's no map. A map is no use to most of Netra's users and costs a lot of
 * battery; the next instruction, as large as possible, is what matters.
 */
@Composable
fun NavigationScreen(
    navState: NavigationState,
    /** Shown during a route when Audio is off, e.g. the answer to Where am I. */
    caption: String?,
    isConfirming: Boolean,
    pendingDestination: String?,
    statusMessage: String?,
    isListening: Boolean,
    isThinking: Boolean,
    partialText: String,
    screenReaderOn: Boolean,
    onToggleListening: () -> Unit,
    onTypedDestination: (String) -> Unit,
    onConfirm: (Boolean) -> Unit,
    onRepeat: () -> Unit,
    onWhereAmI: () -> Unit,
    onEnd: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onReadAloud: ((String) -> Unit)? = null,
) {
    val d = NetraTheme.dimens
    val active = navState.isActive || navState.isArrived
    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = d.screenMargin),
            verticalArrangement = Arrangement.spacedBy(d.gap)
        ) {
            if (active) {
                ActiveRoute(navState = navState, onRepeat = onRepeat, onWhereAmI = onWhereAmI, onEnd = onEnd)
                if (caption != null) InfoBanner(caption, onReadAloud = onReadAloud)
            } else {
                ChooseDestination(
                    isConfirming = isConfirming,
                    pendingDestination = pendingDestination,
                    statusMessage = statusMessage,
                    onTypedDestination = onTypedDestination,
                    onConfirm = onConfirm,
                    onBack = onBack,
                    onReadAloud = onReadAloud
                )
            }
            Spacer(Modifier.size(4.dp))
        }
        TalkBar(
            isListening = isListening,
            isThinking = isThinking,
            partialText = partialText,
            screenReaderOn = screenReaderOn,
            onClick = onToggleListening,
            idleTitle = if (active) "Talk to Netra" else "Say a destination",
            modifier = Modifier.padding(horizontal = d.screenMargin, vertical = 12.dp)
        )
    }
}

// ── Choosing a destination ───────────────────────────────────────────────────

@Composable
private fun ChooseDestination(
    isConfirming: Boolean,
    pendingDestination: String?,
    statusMessage: String?,
    onTypedDestination: (String) -> Unit,
    onConfirm: (Boolean) -> Unit,
    onBack: () -> Unit,
    onReadAloud: ((String) -> Unit)?,
) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    val focus = LocalFocusManager.current
    var typed by rememberSaveable { mutableStateOf("") }
    val submit = {
        if (typed.isNotBlank()) {
            focus.clearFocus()
            onTypedDestination(typed)
        }
    }

    NetraTopBar(title = "Navigate", onBack = onBack)
    ScreenHeading("Where do you want to go?")

    if (isConfirming && pendingDestination != null) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(d.radiusLarge))
                .background(c.surface)
                .border(2.dp, c.primary, RoundedCornerShape(d.radiusLarge))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(d.gapSmall)
        ) {
            Text("Did you mean", style = MaterialTheme.typography.bodyLarge, color = c.textSecondary)
            Text(pendingDestination, style = MaterialTheme.typography.headlineSmall, color = c.text)
            Row(horizontalArrangement = Arrangement.spacedBy(d.gapSmall)) {
                NetraButton("Yes, go", { onConfirm(true) }, Modifier.weight(1f), icon = NetraIcons.Check)
                NetraButton("No", { onConfirm(false) }, Modifier.weight(1f), icon = NetraIcons.Close, kind = ButtonKind.Secondary)
            }
        }
    } else if (statusMessage != null) {
        InfoBanner(statusMessage, onReadAloud = onReadAloud)
    }

    Text(
        "Or type a place",
        style = MaterialTheme.typography.titleMedium,
        color = c.text,
        modifier = Modifier.padding(top = 4.dp)
    )
    OutlinedTextField(
        value = typed,
        onValueChange = { typed = it },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        placeholder = { Text("For example, Naxal Bhatbhateni", style = MaterialTheme.typography.bodyLarge) },
        leadingIcon = { Icon(NetraIcons.Search, contentDescription = null, modifier = Modifier.size(d.icon)) },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { submit() }),
        shape = RoundedCornerShape(d.radiusMedium),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = c.text,
            unfocusedTextColor = c.text,
            focusedContainerColor = c.surface,
            unfocusedContainerColor = c.surface,
            focusedBorderColor = c.primary,
            unfocusedBorderColor = c.outlineStrong,
            cursorColor = c.primary,
            focusedLeadingIconColor = c.primaryText,
            unfocusedLeadingIconColor = c.textSecondary,
            focusedPlaceholderColor = c.textSecondary,
            unfocusedPlaceholderColor = c.textSecondary
        ),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Place to go to" }
    )
    NetraButton(
        text = "Find route",
        onClick = submit,
        icon = NetraIcons.Navigate,
        enabled = typed.isNotBlank(),
        modifier = Modifier.fillMaxWidth()
    )
}

// ── On the way ───────────────────────────────────────────────────────────────

@Composable
private fun ActiveRoute(
    navState: NavigationState,
    onRepeat: () -> Unit,
    onWhereAmI: () -> Unit,
    onEnd: () -> Unit,
) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    val step = navState.currentStep

    // Destination and how far is left, with End on the right.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) {}
        ) {
            Text(
                "To ${navState.destinationName}",
                style = MaterialTheme.typography.titleLarge,
                color = c.text,
                modifier = Modifier.semantics { heading() }
            )
            if (!navState.isArrived && navState.remainingMeters > 0) {
                val minutes = (navState.remainingMeters / WALKING_SPEED / 60).roundToInt().coerceAtLeast(1)
                Text(
                    "${SpokenUnits.formatDistance(navState.remainingMeters)} · about $minutes min",
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.textSecondary
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        NetraButton(
            text = if (navState.isArrived) "Done" else "End",
            onClick = onEnd,
            icon = NetraIcons.Close,
            kind = if (navState.isArrived) ButtonKind.Primary else ButtonKind.Danger,
            spokenLabel = if (navState.isArrived) "Done" else "End navigation"
        )
    }

    // The instruction card: one merged announcement for TalkBack.
    val instruction = when {
        navState.isArrived -> "You have arrived"
        navState.isRerouting -> "Finding a new route"
        step != null -> step.instruction
        else -> "Keep going"
    }
    val distance = SpokenUnits.formatDistance(navState.distanceToNextTurn.toDouble())
    val showDistance = step != null && !navState.isArrived && !navState.isRerouting
    val relative = navState.relativeTurnDirection
    val spoken = buildString {
        append(instruction)
        if (showDistance) {
            append(", in ").append(distance)
            if (relative != null) append(", ").append(relative)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(d.radiusLarge + 2.dp))
            .background(c.emphasis)
            .padding(24.dp)
            .clearAndSetSemantics { contentDescription = spoken }
    ) {
        Icon(
            turnIcon(instruction, navState.isArrived),
            contentDescription = null,
            tint = c.onEmphasis,
            modifier = Modifier.size(d.iconLarge * 1.6f)
        )
        Spacer(Modifier.size(12.dp))
        if (showDistance) {
            Text("In $distance", style = MaterialTheme.typography.displayLarge, color = c.onEmphasis)
            Spacer(Modifier.size(4.dp))
        }
        Text(instruction, style = MaterialTheme.typography.headlineSmall, color = c.onEmphasis)
        if (showDistance && relative != null) {
            Spacer(Modifier.size(12.dp))
            Text(
                relative.replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.labelLarge,
                color = c.emphasis,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(c.onEmphasis)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }
    }

    val next = navState.nextStep
    if (next != null && !navState.isArrived) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(d.radiusMedium))
                .background(c.surfaceVariant)
                .padding(16.dp)
                .semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(turnIcon(next.instruction, false), contentDescription = null, tint = c.text, modifier = Modifier.size(d.icon))
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Then", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                Text(next.instruction, style = MaterialTheme.typography.bodyLarge, color = c.text)
            }
        }
    }

    if (navState.isOffRoute && !navState.isRerouting) {
        HazardBanner("You're off the route", detail = "Netra is working out how to get you back.")
    }
    if (navState.isGpsWeak) {
        HazardBanner("Weak GPS signal", detail = "Directions may be late. Open sky helps.")
    }

    Row(horizontalArrangement = Arrangement.spacedBy(d.gapSmall)) {
        NetraButton("Repeat", onRepeat, Modifier.weight(1f), icon = NetraIcons.Repeat, kind = ButtonKind.Secondary)
        NetraButton("Where am I?", onWhereAmI, Modifier.weight(1f), icon = NetraIcons.Pin, kind = ButtonKind.Secondary)
    }
}

/** Picks an arrow from the wording of the instruction OSRM gave us. */
private fun turnIcon(instruction: String, arrived: Boolean): ImageVector {
    val text = instruction.lowercase()
    return when {
        arrived || "arrive" in text -> NetraIcons.Target
        "u-turn" in text || "uturn" in text || "turn around" in text -> NetraIcons.UTurn
        "left" in text -> NetraIcons.TurnLeft
        "right" in text -> NetraIcons.TurnRight
        else -> NetraIcons.Straight
    }
}
