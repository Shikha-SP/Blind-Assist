package io.github.shikhasp.netra.feature.plus

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.components.ButtonKind
import io.github.shikhasp.netra.ui.components.InfoBanner
import io.github.shikhasp.netra.ui.components.NetraButton
import io.github.shikhasp.netra.ui.components.NetraIconButton
import io.github.shikhasp.netra.ui.components.ScreenHeading
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.theme.NetraTheme

/**
 * Netra Plus, reached from Settings.
 *
 * Top to bottom: your plan (and, on the free plan, today's Gemini answers
 * as a bar), what is free and what Plus adds, then one button. Every block
 * is read by TalkBack as one sentence, so nothing depends on seeing the bar
 * or the table. Everything here can also be done by voice ("what is Netra
 * Plus", "how many questions do I have left", "cancel Netra Plus").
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
    /** Plus is paid for with Khalti rather than given away as a demo. */
    paysWithKhalti: Boolean = false,
    /** A Khalti payment is being started or checked. */
    paying: Boolean = false,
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            NetraIconButton(icon = NetraIcons.Back, contentDescription = "Back to Settings", onClick = onBack)
            Spacer(Modifier.size(12.dp))
            ScreenHeading("Netra Plus", subtitle = "Unlimited Gemini answers. Everything else stays free.")
        }
        if (message != null) InfoBanner(message, onReadAloud = onReadAloud)

        PlanCard(status)

        Text(
            "What you get",
            style = MaterialTheme.typography.titleMedium,
            color = c.text,
            modifier = Modifier.semantics { heading() }
        )
        Comparison()

        Text(
            "How Free and Plus differ",
            style = MaterialTheme.typography.titleMedium,
            color = c.text,
            modifier = Modifier.semantics { heading() }
        )
        PlusDifferences.ALL.forEach { DifferenceCard(it) }

        when {
            !status.isPlus -> NetraButton(
                when {
                    paying -> "Talking to Khalti…"
                    paysWithKhalti -> "Pay with Khalti, ${NetraPlus.PRICE}"
                    else -> "Get Netra Plus, ${NetraPlus.PRICE}"
                },
                { if (!paying) onGetPlus() },
                Modifier.fillMaxWidth(),
                icon = NetraIcons.Star,
                spokenLabel = when {
                    paying -> "Talking to Khalti. Please wait."
                    paysWithKhalti -> "Get Netra Plus, ${NetraPlus.PRICE}, paid with Khalti. Test mode, no real money is taken."
                    else -> "Get Netra Plus, ${NetraPlus.PRICE}. Demo, no money is taken."
                }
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
            if (paysWithKhalti) {
                "Paid through Khalti's test mode, for the project: on Khalti's page use Khalti ID " +
                    "${Khalti.TEST_ID}, MPIN ${Khalti.TEST_MPIN} and code ${Khalti.TEST_OTP}. No real money is taken. " +
                    "Cancelling keeps Plus until the end of the month you paid for."
            } else {
                "Demo for the project: no money is taken. Cancelling keeps Plus until the end of the month you paid for."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = c.textSecondary
        )
        Spacer(Modifier.size(16.dp))
    }
}

/** Your plan, and on the free plan how many Gemini answers are left today. */
@Composable
private fun PlanCard(status: PlusStatus) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    val shape = RoundedCornerShape(d.radiusMedium)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (status.isPlus) c.primaryContainer else c.surface)
            .border(2.dp, if (status.isPlus) c.primary else c.outline, shape)
            .padding(20.dp)
            // One sentence for TalkBack instead of a label, a bar and a number.
            .clearAndSetSemantics { contentDescription = planSentence(status) },
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            if (status.isPlus) "Your plan: Netra Plus" else "Your plan: Free",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = c.text
        )
        when {
            status.isPlus && status.cancelled -> PlanLine("Cancelled. Plus stays on until ${status.until}, then you're back on Free.")

            status.isPlus -> PlanLine("Renews on ${status.until}. Unlimited Gemini answers.")

            !status.onlineAvailable -> PlanLine("Gemini answers are switched off in Settings, so there's nothing to count.")

            else -> {
                PlanLine("${status.remainingToday} of ${status.dailyFree} Gemini answers left today")
                AnswersBar(used = status.usedToday, total = status.dailyFree)
                PlanLine("After that, Ask Netra still answers, from Wikipedia and the phone. The count starts again tomorrow.")
            }
        }
    }
}

@Composable
private fun PlanLine(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = NetraTheme.colors.text)
}

/** Answers left today as a bar: full at the start of the day, empty at the limit. */
@Composable
private fun AnswersBar(used: Int, total: Int) {
    val c = NetraTheme.colors
    val left = if (total > 0) (total - used).coerceIn(0, total) / total.toFloat() else 0f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(14.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(c.outline)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(left)
                .fillMaxHeight()
                .clip(RoundedCornerShape(7.dp))
                .background(c.primary)
        )
    }
}

/** One thing explained: what it's like on Free, and with Plus. */
@Composable
private fun DifferenceCard(difference: PlusDifferences.Difference) {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    val shape = RoundedCornerShape(d.radiusMedium)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.outline, shape)
            .padding(16.dp)
            .semantics(mergeDescendants = true) { },
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(difference.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.text)
        Text("Free: ${difference.free}", style = MaterialTheme.typography.bodyMedium, color = c.text)
        Text("Plus: ${difference.plus}", style = MaterialTheme.typography.bodyMedium, color = c.text)
    }
}

/** Free and Plus side by side, one row per feature, each read as a sentence. */
@Composable
private fun Comparison() {
    val c = NetraTheme.colors
    val d = NetraTheme.dimens
    val shape = RoundedCornerShape(d.radiusMedium)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(2.dp, c.outline, shape)
    ) {
        ComparisonRow("", "Free", "Plus", header = true)
        FEATURES.forEach { (feature, free, plus) -> ComparisonRow(feature, free, plus) }
    }
}

@Composable
private fun ComparisonRow(feature: String, free: String, plus: String, header: Boolean = false) {
    val c = NetraTheme.colors
    val style = if (header) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyLarge
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (header) c.surfaceVariant else c.background)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .then(
                if (header) {
                    Modifier.clearAndSetSemantics { }
                } else {
                    Modifier.clearAndSetSemantics { contentDescription = "$feature. Free: $free. Plus: $plus." }
                }
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(feature, style = style, color = c.text, modifier = Modifier.weight(1.6f))
        Text(free, style = style, color = c.text, modifier = Modifier.weight(1f))
        Text(plus, style = style, color = c.text, fontWeight = if (header) FontWeight.Bold else null, modifier = Modifier.weight(1f))
    }
}

private val FEATURES = listOf(
    Triple("Gemini answers", "${NetraPlus.FREE_ANSWERS_PER_DAY} a day", "Unlimited"),
    Triple("Ask Netra", "Yes", "Yes"),
    Triple("Navigation and safety", "Yes", "Yes"),
    Triple("Reading money", "Yes", "Yes"),
    Triple("Understanding commands", "Always", "Always")
)

/** What TalkBack reads for the plan card, and what Netra says for "how many questions do I have left". */
fun planSentence(status: PlusStatus): String = when {
    status.isPlus && status.cancelled -> "Your plan is Netra Plus, cancelled. It stays on until ${status.until}."

    status.isPlus -> "Your plan is Netra Plus. It renews on ${status.until}. Unlimited Gemini answers."

    !status.onlineAvailable -> "Your plan is Free. Gemini answers are switched off, so there's nothing to count."

    else -> "Your plan is Free. ${statusLine(status)}"
}

/** The status in one line, as both shown and spoken. */
fun statusLine(status: PlusStatus): String = when {
    status.isPlus && status.cancelled -> "You have Netra Plus until ${status.until}. It won't renew."
    status.isPlus -> "You have Netra Plus until ${status.until}."
    !status.onlineAvailable -> "Gemini answers are off, so there's nothing to count."
    status.remainingToday == 1 -> "You have 1 Gemini answer left today."
    else -> "You have ${status.remainingToday} Gemini answers left today."
}
