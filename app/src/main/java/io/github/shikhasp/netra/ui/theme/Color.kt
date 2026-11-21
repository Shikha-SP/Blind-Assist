package io.github.shikhasp.netra.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Every colour a Netra screen uses. Screens read these through [NetraTheme.colors]
 * rather than hard-coding values, so all three themes stay consistent.
 *
 * Text pairs are at least 4.5:1 and borders/icons at least 3:1 against the
 * surface they sit on (WCAG 2.2 AA).
 */
@Immutable
data class NetraColors(
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val outline: Color,
    val outlineStrong: Color,
    val text: Color,
    val textSecondary: Color,
    val primary: Color,
    val onPrimary: Color,
    /** Primary colour when used for text or icons on [background]/[surface]. */
    val primaryText: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val selectedContainer: Color,
    /** The talk bar and the navigation instruction card. */
    val emphasis: Color,
    val onEmphasis: Color,
    val onEmphasisSecondary: Color,
    val hazard: Color,
    val hazardContainer: Color,
    val hazardBorder: Color,
    val danger: Color,
    val onDanger: Color,
    val switchOffTrack: Color,
    val focusRing: Color,
    val isDark: Boolean,
)

val LightColors = NetraColors(
    background = Color(0xFFFFF8EE),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF1EADD),
    outline = Color(0xFFE4DACA),
    outlineStrong = Color(0xFF6F7D90),
    text = Color(0xFF152E50),
    textSecondary = Color(0xFF3E4F66),
    primary = Color(0xFF0D817F),
    onPrimary = Color(0xFFFFFFFF),
    primaryText = Color(0xFF0A6E6C),
    primaryContainer = Color(0xFFE3F1EF),
    onPrimaryContainer = Color(0xFF0A4F4E),
    selectedContainer = Color(0xFFF1F8F7),
    emphasis = Color(0xFF152E50),
    onEmphasis = Color(0xFFFFF8EE),
    onEmphasisSecondary = Color(0xFFC7D2DF),
    hazard = Color(0xFF8A5A00),
    hazardContainer = Color(0xFFFFF1CC),
    hazardBorder = Color(0xFFE8B640),
    danger = Color(0xFFB3261E),
    onDanger = Color(0xFFFFFFFF),
    switchOffTrack = Color(0xFF7A8799),
    focusRing = Color(0xFF0D817F),
    isDark = false,
)

val DarkColors = NetraColors(
    background = Color(0xFF0E1F38),
    surface = Color(0xFF152E50),
    surfaceVariant = Color(0xFF1C3A60),
    outline = Color(0xFF5A79A0),
    outlineStrong = Color(0xFF8FA6C4),
    text = Color(0xFFFFF8EE),
    textSecondary = Color(0xFFC7D2DF),
    primary = Color(0xFF5FD4CF),
    onPrimary = Color(0xFF0E1F38),
    primaryText = Color(0xFF5FD4CF),
    primaryContainer = Color(0xFF1E4A5E),
    onPrimaryContainer = Color(0xFFFFF8EE),
    selectedContainer = Color(0xFF1B3D5C),
    emphasis = Color(0xFF5FD4CF),
    onEmphasis = Color(0xFF0E1F38),
    onEmphasisSecondary = Color(0xFF173A45),
    hazard = Color(0xFFFFD166),
    hazardContainer = Color(0xFF3A2E10),
    hazardBorder = Color(0xFFFFD166),
    danger = Color(0xFFFF8A80),
    onDanger = Color(0xFF0E1F38),
    switchOffTrack = Color(0xFF8FA6C4),
    focusRing = Color(0xFF5FD4CF),
    isDark = true,
)

val YellowOnBlackColors = NetraColors(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceVariant = Color(0xFF141414),
    outline = Color(0xFFFFE14D),
    outlineStrong = Color(0xFFFFE14D),
    text = Color(0xFFFFE14D),
    textSecondary = Color(0xFFFFFFFF),
    primary = Color(0xFFFFE14D),
    onPrimary = Color(0xFF000000),
    primaryText = Color(0xFFFFE14D),
    primaryContainer = Color(0xFF2A2500),
    onPrimaryContainer = Color(0xFFFFE14D),
    selectedContainer = Color(0xFF2A2500),
    emphasis = Color(0xFFFFE14D),
    onEmphasis = Color(0xFF000000),
    onEmphasisSecondary = Color(0xFF2A2500),
    hazard = Color(0xFFFFE14D),
    hazardContainer = Color(0xFF2A2500),
    hazardBorder = Color(0xFFFFE14D),
    danger = Color(0xFFFF6B6B),
    onDanger = Color(0xFF000000),
    switchOffTrack = Color(0xFF8A8A8A),
    focusRing = Color(0xFFFFFFFF),
    isDark = true,
)
