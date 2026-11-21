package io.github.shikhasp.netra.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Sizes and spacing. Even the default set is well above the 48 dp minimum,
 * and "Bigger buttons" scales it up again for users with tremor or low
 * precision.
 */
@Immutable
data class NetraDimens(
    val screenMargin: Dp,
    val gap: Dp,
    val gapSmall: Dp,
    /** Secondary buttons, rows, icon buttons. */
    val touchSecondary: Dp,
    /** Primary actions. */
    val touchPrimary: Dp,
    /** The Talk to Netra bar. */
    val talkHeight: Dp,
    /** The three action cards on Home. */
    val homeCard: Dp,
    val icon: Dp,
    val iconLarge: Dp,
    val radiusSmall: Dp = 12.dp,
    val radiusMedium: Dp = 20.dp,
    val radiusLarge: Dp = 26.dp,
)

val DefaultDimens = NetraDimens(
    screenMargin = 20.dp,
    gap = 16.dp,
    gapSmall = 10.dp,
    touchSecondary = 56.dp,
    touchPrimary = 64.dp,
    talkHeight = 80.dp,
    homeCard = 140.dp,
    icon = 28.dp,
    iconLarge = 40.dp,
)

val BiggerDimens = NetraDimens(
    screenMargin = 20.dp,
    gap = 20.dp,
    gapSmall = 14.dp,
    touchSecondary = 68.dp,
    touchPrimary = 80.dp,
    talkHeight = 96.dp,
    homeCard = 168.dp,
    icon = 34.dp,
    iconLarge = 48.dp,
)
