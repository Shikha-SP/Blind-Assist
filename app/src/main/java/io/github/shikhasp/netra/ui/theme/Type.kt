package io.github.shikhasp.netra.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import io.github.shikhasp.netra.R

/**
 * Atkinson Hyperlegible Next, designed by the Braille Institute for low-vision
 * readers: letters that are easy to confuse (I l 1, O 0, b d p q) are drawn to
 * look distinct. Licensed under the SIL Open Font License, see docs/licenses.
 */
val Atkinson = FontFamily(
    Font(R.font.atkinson_hyperlegible_next_regular, FontWeight.Normal),
    Font(R.font.atkinson_hyperlegible_next_semibold, FontWeight.SemiBold),
    Font(R.font.atkinson_hyperlegible_next_bold, FontWeight.Bold),
    Font(R.font.atkinson_hyperlegible_next_extrabold, FontWeight.ExtraBold),
)

private fun style(size: TextUnit, lineHeight: TextUnit, weight: FontWeight, spacing: TextUnit = 0.sp) = TextStyle(
    fontFamily = Atkinson,
    fontWeight = weight,
    fontSize = size,
    lineHeight = lineHeight,
    letterSpacing = spacing,
)

/**
 * Netra's type scale. Nothing goes below 15 sp. With [bold] every regular style
 * becomes semibold, for users who find thin strokes hard to read.
 */
fun netraTypography(bold: Boolean): Typography {
    val body = if (bold) FontWeight.SemiBold else FontWeight.Normal
    val label = if (bold) FontWeight.ExtraBold else FontWeight.Bold
    return Typography(
        displayLarge = style(40.sp, 46.sp, FontWeight.ExtraBold, (-0.5).sp),
        displayMedium = style(36.sp, 42.sp, FontWeight.ExtraBold, (-0.5).sp),
        displaySmall = style(34.sp, 40.sp, FontWeight.ExtraBold),
        headlineLarge = style(32.sp, 38.sp, FontWeight.ExtraBold),
        headlineMedium = style(28.sp, 34.sp, FontWeight.ExtraBold),
        headlineSmall = style(26.sp, 32.sp, FontWeight.ExtraBold),
        titleLarge = style(23.sp, 28.sp, FontWeight.ExtraBold),
        titleMedium = style(20.sp, 26.sp, FontWeight.Bold),
        titleSmall = style(18.sp, 24.sp, FontWeight.Bold),
        bodyLarge = style(19.sp, 28.sp, body),
        bodyMedium = style(17.sp, 25.sp, body),
        bodySmall = style(15.sp, 22.sp, body),
        labelLarge = style(20.sp, 24.sp, label),
        labelMedium = style(15.sp, 20.sp, label, 0.2.sp),
        labelSmall = style(15.sp, 20.sp, label, 0.2.sp),
    )
}
