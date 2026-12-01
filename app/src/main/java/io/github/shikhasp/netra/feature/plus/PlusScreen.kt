package io.github.shikhasp.netra.feature.plus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.components.ButtonKind
import io.github.shikhasp.netra.ui.components.InfoBanner
import io.github.shikhasp.netra.ui.components.NetraButton
import io.github.shikhasp.netra.ui.components.ScreenHeading
import io.github.shikhasp.netra.ui.components.SectionHeading
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.theme.NetraTheme

/**
 * Netra Plus, reached from Settings. One status line, what is free and what
 * isn't, and one button. Everything here can also be done by voice ("what
 * is Netra Plus", "how many questions do I have left", "cancel Netra Plus").
 */
@Composable
fun PlusScreen(
    status: PlusStatus,
    message: String?,
    onGetPlus: () -> Unit,
    onCancelPlus: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onReadAloud: ((String) -> Unit)? = null,
) {
    val d = NetraTheme.dimens
    val c = NetraTheme.colors
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = d.screenMargin),
        verticalArrangement = Arrangement.spacedBy(d.gap)
    ) {
        Spacer(Modifier.size(12.dp))
        ScreenHeading("Netra Plus", subtitle = "Unlimited online answers. Everything else stays free.")
        InfoBanner(message ?: statusLine(status), onReadAloud = onReadAloud)

        SectionHeading("Always free")
        Text(
            "Navigation, where am I and landmarks. Emergency help and calls. Reading money. " +
                "Ask Netra, with ${NetraPlus.FREE_ANSWERS_PER_DAY} Gemini answers a day, then simpler answers " +
                "from Wikipedia and the phone.",
            style = MaterialTheme.typography.bodyLarge,
            color = c.text
        )
        SectionHeading("With Netra Plus")
        Text(
            "Unlimited online answers from Google Gemini, for ${NetraPlus.PRICE}.",
            style = MaterialTheme.typography.bodyLarge,
            color = c.text
        )

        when {
            !status.isPlus -> NetraButton(
                "Get Netra Plus",
                onGetPlus,
                Modifier.fillMaxWidth(),
                icon = NetraIcons.Star,
                spokenLabel = "Get Netra Plus, ${NetraPlus.PRICE}. Demo, no money is taken."
            )

            !status.cancelled -> NetraButton(
                "Cancel Netra Plus",
                onCancelPlus,
                Modifier.fillMaxWidth(),
                kind = ButtonKind.Secondary,
                spokenLabel = "Cancel Netra Plus. It stays on until ${status.until}."
            )
        }
        Text(
            "This is a demo for the project: no money is taken.",
            style = MaterialTheme.typography.bodyMedium,
            color = c.textSecondary
        )
        NetraButton("Back to Settings", onBack, Modifier.fillMaxWidth(), icon = NetraIcons.Back, kind = ButtonKind.Text)
        Spacer(Modifier.size(16.dp))
    }
}

/** The status, as both shown and spoken. */
fun statusLine(status: PlusStatus): String = when {
    status.isPlus && status.cancelled -> "You have Netra Plus until ${status.until}. It won't renew."

    status.isPlus -> "You have Netra Plus until ${status.until}."

    !status.onlineAvailable -> "Gemini answers are off, so there's nothing to count."

    status.remainingToday == 1 -> "You have 1 online answer left today."

    else -> "You have ${status.remainingToday} online answers left today."
}
