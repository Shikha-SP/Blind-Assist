package io.github.shikhasp.netra.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.components.BodyText
import io.github.shikhasp.netra.ui.components.MenuOptionButton
import io.github.shikhasp.netra.ui.components.MicButton
import io.github.shikhasp.netra.ui.components.ScreenBackground
import io.github.shikhasp.netra.ui.components.ScreenHeading
import io.github.shikhasp.netra.ui.components.StatusPill
import io.github.shikhasp.netra.ui.components.TalkHint

@Composable
fun HomeScreen(
    isListening: Boolean,
    isThinking: Boolean,
    partialText: String,
    screenReaderOn: Boolean,
    statusMessage: String?,
    onOptionSelected: (MenuOption) -> Unit,
    onToggleListening: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ScreenBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ScreenHeading("Netra", modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))

            // Netra speaks this itself on launch, so it is on screen for a
            // sighted helper but kept out of the accessibility tree.
            Column(modifier = Modifier.clearAndSetSemantics { }) {
                BodyText(
                    statusMessage ?: "What would you like to do?",
                    fontSize = 18
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (screenReaderOn) {
                MicButton(isListening = isListening, onToggle = onToggleListening)
                Spacer(modifier = Modifier.height(16.dp))
            } else {
                TalkHint(isListening = isListening, screenReaderOn = false)
                Spacer(modifier = Modifier.height(16.dp))
            }

            MENU_ITEMS.forEachIndexed { index, item ->
                MenuOptionButton(
                    optionNumber = index + 1,
                    title = item.title,
                    subtitle = item.subtitle,
                    onClick = { onOptionSelected(item.option) }
                )
                Spacer(modifier = Modifier.height(16.dp))
            }

            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Top
            ) {
                StatusPill(
                    isListening = isListening,
                    isThinking = isThinking,
                    partialText = partialText
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

private data class MenuItem(val option: MenuOption, val title: String, val subtitle: String)

private val MENU_ITEMS = listOf(
    MenuItem(MenuOption.NAVIGATE, "Navigate", "Walking directions to a place."),
    MenuItem(MenuOption.WHATS_AROUND_ME, "What's Around Me", "Describe nearby places and objects."),
    MenuItem(MenuOption.ASK_NETRA, "Ask Netra", "Ask a question or get help."),
    MenuItem(MenuOption.SETTINGS, "Settings", "Speech speed and guidance options.")
)
