package io.github.shikhasp.netra.feature.places

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.components.ButtonKind
import io.github.shikhasp.netra.ui.components.InfoBanner
import io.github.shikhasp.netra.ui.components.NetraButton
import io.github.shikhasp.netra.ui.components.NetraIconButton
import io.github.shikhasp.netra.ui.components.ScreenHeading
import io.github.shikhasp.netra.ui.components.SectionHeading
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.theme.NetraTheme

/**
 * The user's saved places: go to one, delete one, or save where they are.
 * Everything here can also be said ("save this place as home", "take me
 * home", "what places have I saved?"); the screen is for low-vision users
 * and for checking what's there.
 */
@Composable
fun SavedPlacesScreen(
    places: List<SavedPlace>,
    /** "1.2 kilometers away", or null when the current position isn't known. */
    distanceTo: (SavedPlace) -> String?,
    /** Asks for a name by voice, then saves where the user is. */
    onSaveHere: () -> Unit,
    /** Saves where the user is under a typed name. */
    onSaveHereNamed: (String) -> Unit,
    onGo: (SavedPlace) -> Unit,
    onDelete: (SavedPlace) -> Unit,
    message: String?,
    modifier: Modifier = Modifier,
    onReadAloud: ((String) -> Unit)? = null,
) {
    val d = NetraTheme.dimens
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = d.screenMargin),
        verticalArrangement = Arrangement.spacedBy(d.gapSmall)
    ) {
        Spacer(Modifier.size(12.dp))
        ScreenHeading("Saved places", subtitle = "Places you've saved, to walk back to any time.")
        if (message != null) InfoBanner(message, onReadAloud = onReadAloud)

        NetraButton(
            text = "Save where I am",
            onClick = onSaveHere,
            icon = NetraIcons.Star,
            modifier = Modifier.fillMaxWidth()
        )
        NameBox(onSave = onSaveHereNamed)

        SectionHeading(if (places.isEmpty()) "No saved places yet" else "Your places")
        if (places.isEmpty()) {
            Text(
                "Stand somewhere and say \"save this place as home\", or press Save where I am. " +
                    "Then \"take me home\" walks you back.",
                style = MaterialTheme.typography.bodyLarge,
                color = NetraTheme.colors.textSecondary
            )
        }
        places.forEach { place ->
            PlaceCard(place, distanceTo(place), onGo = { onGo(place) }, onDelete = { onDelete(place) })
        }
        Spacer(Modifier.size(16.dp))
    }
}

@Composable
private fun PlaceCard(place: SavedPlace, distance: String?, onGo: () -> Unit, onDelete: () -> Unit) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    Surface(
        shape = RoundedCornerShape(d.radiusMedium),
        color = c.surface,
        contentColor = c.text,
        border = BorderStroke(1.5.dp, c.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(modifier = Modifier.semantics(mergeDescendants = true) {}) {
                Text(place.name, style = MaterialTheme.typography.titleMedium, color = c.text)
                if (distance != null) {
                    Text(distance, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NetraButton(
                    text = "Take me there",
                    onClick = onGo,
                    icon = NetraIcons.ArrowRight,
                    spokenLabel = "Take me to ${place.name}",
                    modifier = Modifier.weight(1f)
                )
                NetraButton(
                    text = "Delete",
                    onClick = onDelete,
                    kind = ButtonKind.Secondary,
                    spokenLabel = "Delete ${place.name}"
                )
            }
        }
    }
}

/** Typing a name instead of saying it. */
@Composable
private fun NameBox(onSave: (String) -> Unit) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    val focus = LocalFocusManager.current
    var typed by rememberSaveable { mutableStateOf("") }
    val save = {
        if (typed.isNotBlank()) {
            onSave(typed)
            typed = ""
            focus.clearFocus()
        }
    }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge,
            placeholder = { Text("Or type a name, like Home", style = MaterialTheme.typography.bodyLarge) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
            shape = RoundedCornerShape(d.radiusMedium),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = c.text,
                unfocusedTextColor = c.text,
                focusedContainerColor = c.surface,
                unfocusedContainerColor = c.surface,
                focusedBorderColor = c.primary,
                unfocusedBorderColor = c.outlineStrong,
                cursorColor = c.primary,
                focusedPlaceholderColor = c.textSecondary,
                unfocusedPlaceholderColor = c.textSecondary
            ),
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = "Name for this place" }
        )
        Spacer(Modifier.width(10.dp))
        NetraIconButton(icon = NetraIcons.ArrowRight, contentDescription = "Save this place with that name", onClick = save)
    }
}
