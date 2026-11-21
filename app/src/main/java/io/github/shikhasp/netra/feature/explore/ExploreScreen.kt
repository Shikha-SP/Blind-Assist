package io.github.shikhasp.netra.feature.explore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.components.InfoBanner
import io.github.shikhasp.netra.ui.components.ScreenHeading
import io.github.shikhasp.netra.ui.components.SectionHeading
import io.github.shikhasp.netra.ui.components.ToolRow
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.theme.NetraTheme

private const val COMING_SOON = "Coming soon"

/**
 * Everything beyond the three main actions. Tools that are designed but not
 * built yet are listed honestly as coming soon, and say so when tapped.
 */
@Composable
fun ExploreScreen(
    /** Null when no emergency contact has been chosen yet. */
    emergencyContactName: String?,
    onEmergency: () -> Unit,
    /** The last thing Netra said, e.g. the answer to Where am I. */
    message: String?,
    onWhereAmI: () -> Unit,
    onComingSoon: (String) -> Unit,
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
        ScreenHeading("Explore", subtitle = "More things Netra can help with.")
        if (message != null) InfoBanner(message, onReadAloud = onReadAloud)
        Spacer(Modifier.size(4.dp))

        SectionHeading("Safety")
        ToolRow(
            title = "I need help",
            subtitle = if (emergencyContactName != null) {
                "Text your location to $emergencyContactName"
            } else {
                "Choose an emergency contact in Settings first"
            },
            icon = NetraIcons.Alert,
            onClick = onEmergency,
        )

        SectionHeading("Where you are")
        ToolRow(
            title = "Where am I?",
            subtitle = "The street or area you're in",
            icon = NetraIcons.Pin,
            onClick = onWhereAmI
        )
        ToolRow(
            title = "Saved places",
            subtitle = "Home, college and places you go often",
            icon = NetraIcons.Star,
            onClick = { onComingSoon("Saved places") },
            tag = COMING_SOON
        )
        ToolRow(
            title = "Landmarks nearby",
            subtitle = "Shops, temples and bus stops around you",
            icon = NetraIcons.Building,
            onClick = { onComingSoon("Landmarks nearby") },
            tag = COMING_SOON
        )

        SectionHeading("With the camera")
        ToolRow(
            title = "Read text",
            subtitle = "Signs, labels and letters",
            icon = NetraIcons.Document,
            onClick = { onComingSoon("Reading text") },
            tag = COMING_SOON
        )
        ToolRow(
            title = "Find an object",
            subtitle = "A door, a chair, your bag",
            icon = NetraIcons.FindObject,
            onClick = { onComingSoon("Finding objects") },
            tag = COMING_SOON
        )
        ToolRow(
            title = "Money",
            subtitle = "Tell Nepali rupee notes apart",
            icon = NetraIcons.Money,
            onClick = { onComingSoon("Recognising money") },
            tag = COMING_SOON
        )
        Spacer(Modifier.size(16.dp))
    }
}
