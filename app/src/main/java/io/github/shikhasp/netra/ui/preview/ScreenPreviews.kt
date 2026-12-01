package io.github.shikhasp.netra.ui.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import io.github.shikhasp.netra.core.geo.LatLon
import io.github.shikhasp.netra.core.settings.ThemeChoice
import io.github.shikhasp.netra.feature.assistant.AnswerScreen
import io.github.shikhasp.netra.feature.assistant.ChatTurn
import io.github.shikhasp.netra.feature.explore.ExploreScreen
import io.github.shikhasp.netra.feature.home.HomeScreen
import io.github.shikhasp.netra.feature.navigation.NavigationScreen
import io.github.shikhasp.netra.feature.navigation.NavigationState
import io.github.shikhasp.netra.feature.navigation.RouteResult
import io.github.shikhasp.netra.feature.navigation.RouteStep
import io.github.shikhasp.netra.feature.places.SavedPlace
import io.github.shikhasp.netra.feature.places.SavedPlacesScreen
import io.github.shikhasp.netra.ui.theme.NetraTheme

/*
 * Android Studio previews of the main screens, so layout changes can be
 * checked in all three themes without installing the app. Open this file
 * and use the Split or Design view.
 */

@Composable
private fun Themed(theme: ThemeChoice = ThemeChoice.LIGHT, textScale: Float = 1f, content: @Composable () -> Unit) {
    NetraTheme(theme = theme, textScale = textScale) {
        Box(modifier = Modifier.background(NetraTheme.colors.background)) { content() }
    }
}

@Composable
private fun Home() = HomeScreen(
    isListening = false,
    isThinking = false,
    partialText = "",
    screenReaderOn = false,
    statusMessage = null,
    onOptionSelected = {},
    onToggleListening = {},
    onRepeat = {}
)

@Preview(name = "Home, light", widthDp = 400, heightDp = 860)
@Composable
private fun HomeLightPreview() = Themed { Home() }

@Preview(name = "Home, dark", widthDp = 400, heightDp = 860)
@Composable
private fun HomeDarkPreview() = Themed(ThemeChoice.DARK) { Home() }

@Preview(name = "Home, yellow on black", widthDp = 400, heightDp = 860)
@Composable
private fun HomeYellowPreview() = Themed(ThemeChoice.YELLOW_ON_BLACK) { Home() }

@Preview(name = "Home, largest text", widthDp = 400, heightDp = 860)
@Composable
private fun HomeLargestTextPreview() = Themed(textScale = 2f) { Home() }

@Preview(name = "Explore", widthDp = 400, heightDp = 860)
@Composable
private fun ExplorePreview() = Themed {
    ExploreScreen(
        emergencyContactName = "Aama",
        onEmergency = {},
        message = null,
        onWhereAmI = {},
        onSavedPlaces = {},
        onLandmarksNearby = {},
        onMoney = {},
        onComingSoon = {}
    )
}

@Preview(name = "Saved places", widthDp = 400, heightDp = 860)
@Composable
private fun SavedPlacesPreview() = Themed {
    SavedPlacesScreen(
        places = listOf(
            SavedPlace("Home", LatLon(27.7150, 85.3250), 6f),
            SavedPlace("College", LatLon(27.6915, 85.3420), 9f)
        ),
        distanceTo = { if (it.name == "Home") "20 meters away" else "3.4 kilometers away" },
        onSaveHere = {},
        onSaveHereNamed = {},
        onGo = {},
        onDelete = {},
        message = "You've saved 2 places: Home, 20 meters away; College, 3.4 kilometers away."
    )
}

@Preview(name = "Ask", widthDp = 400, heightDp = 860)
@Composable
private fun AskPreview() = Themed {
    AnswerScreen(
        conversation = listOf(
            ChatTurn(0, "What is an apple?", "An apple is a round fruit that grows on trees. It can be red, green or yellow."),
            ChatTurn(1, "Is there a pharmacy near me?", "The nearest pharmacy is Sunrise Pharmacy, 120 metres away, on your left. Shall I take you there?")
        ),
        isThinking = false,
        isListening = false,
        partialText = "",
        screenReaderOn = false,
        pendingDestination = "Sunrise Pharmacy",
        onConfirm = {},
        onToggleListening = {},
        onListen = {},
        onAsk = {},
        onNewConversation = {},
        onBack = {}
    )
}

@Preview(name = "Ask, empty", widthDp = 400, heightDp = 860)
@Composable
private fun AskEmptyPreview() = Themed {
    AnswerScreen(
        conversation = emptyList(),
        isThinking = false,
        isListening = false,
        partialText = "",
        screenReaderOn = false,
        pendingDestination = null,
        onConfirm = {},
        onToggleListening = {},
        onListen = {},
        onAsk = {},
        onNewConversation = {},
        onBack = {}
    )
}

@Composable
private fun Navigate(state: NavigationState, confirming: Boolean = false) = NavigationScreen(
    navState = state,
    caption = null,
    isConfirming = confirming,
    pendingDestination = if (confirming) "Bhatbhateni, Naxal" else null,
    statusMessage = null,
    isListening = false,
    isThinking = false,
    partialText = "",
    screenReaderOn = false,
    onToggleListening = {},
    onTypedDestination = {},
    onConfirm = {},
    onRepeat = {},
    onWhereAmI = {},
    onEnd = {},
    onBack = {}
)

@Preview(name = "Navigate, confirming a place", widthDp = 400, heightDp = 860)
@Composable
private fun NavigateConfirmPreview() = Themed { Navigate(NavigationState(), confirming = true) }

private val sampleRoute = NavigationState(
    isActive = true,
    destinationName = "Bhatbhateni, Naxal",
    routeResult = RouteResult(
        totalMeters = 450.0,
        totalSeconds = 380.0,
        steps = listOf(
            RouteStep("Turn left onto Naxal Marg", 40.0, 27.71, 85.32),
            RouteStep("Continue straight for 200 metres", 200.0, 27.711, 85.321)
        )
    ),
    distanceToNextTurn = 40f,
    remainingMeters = 450.0,
    isGpsWeak = true
)

@Preview(name = "Navigate, on the way", widthDp = 400, heightDp = 860)
@Composable
private fun NavigateActivePreview() = Themed { Navigate(sampleRoute) }

@Preview(name = "Navigate, on the way, dark", widthDp = 400, heightDp = 860)
@Composable
private fun NavigateActiveDarkPreview() = Themed(ThemeChoice.DARK) { Navigate(sampleRoute) }
