package io.github.shikhasp.netra.ui.icons

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.theme.NetraTheme

/*
 * Netra's logo, traced from the artwork into two vector shapes: the upper
 * lid and pupil, and the lower lid. Drawing them separately lets the logo
 * take the theme's colours (navy and teal in the light theme, cream and
 * light teal in the dark one), so it never disappears into the background.
 */

private const val WIDTH = 48f
private const val HEIGHT = 24.86f

private const val UPPER =
    "M17.68 18.7C14.91 18.09 12.85 17.36 7.73 15.17C6.08 14.47 4.79 13.97 3.62 13.59" +
        "C2.71 13.29 1.06 12.85 0.59 12.79C0.45 12.76 0.33 12.73 0.33 12.71C0.33 12.48 3.67 9.06 4.97 7.95" +
        "C10.08 3.57 15.54 1.09 21.46 0.43C22.48 0.32 25.3 0.34 26.26 0.46C29.36 0.86 32.26 1.78 35.16 3.28" +
        "C37.5 4.5 39.48 5.83 42.74 8.39C43.81 9.22 45.25 10.32 45.74 10.67" +
        "C45.87 10.77 45.87 10.77 45.68 10.7C45.57 10.65 45.25 10.51 44.96 10.39" +
        "C41.37 8.79 39.85 8.2 34.61 6.37C29.61 4.63 28.26 4.32 25.34 4.27C23.73 4.24 23.08 4.28 21.74 4.51" +
        "C17.82 5.18 13.89 6.92 10.92 9.3C9.6 10.35 7.81 12.1 7.94 12.21C7.96 12.23 8.24 12.44 8.56 12.68" +
        "C8.88 12.92 9.64 13.5 10.25 13.98C13.4 16.42 15.68 17.78 18.17 18.68" +
        "C18.88 18.93 18.78 18.94 17.68 18.7ZM22.94 18.2C19.95 17.66 17.79 15.14 17.79 12.21" +
        "C17.79 9.99 19.11 7.82 21.07 6.83C22.17 6.28 22.69 6.16 24.03 6.16C25.02 6.16 25.15 6.18 25.66 6.31" +
        "C27.81 6.89 29.5 8.57 30.09 10.69C30.3 11.45 30.31 12.91 30.11 13.63" +
        "C29.47 16.01 27.54 17.77 25.1 18.2C24.56 18.3 23.48 18.3 22.94 18.2ZM27.36 11.38" +
        "C28.64 10.77 28.64 9.04 27.35 8.41C26.13 7.81 24.67 8.99 25.03 10.3" +
        "C25.29 11.29 26.43 11.81 27.36 11.38Z"

private const val LOWER =
    "M21.82 24.49C16.59 23.95 12.11 21.83 5.63 16.84C4.44 15.92 2.43 14.53 2.3 14.53" +
        "C2.27 14.53 2.26 14.51 2.28 14.49C2.36 14.41 5.28 15.53 7.84 16.63" +
        "C14.21 19.34 17.42 20.28 21.29 20.55C26.92 20.95 32.96 18.92 37.58 15.08" +
        "C38.23 14.54 39.99 12.82 39.99 12.73C39.99 12.63 37.66 10.36 36.95 9.77" +
        "C35.74 8.76 34.53 7.91 33.48 7.33C33.26 7.21 33.09 7.1 33.1 7.09C33.13 7.07 34.57 7.55 35.71 7.97" +
        "C37.05 8.46 38.41 9.02 40.41 9.92C43.74 11.41 45.26 12 47.34 12.6L47.75 12.72L47.17 13.27" +
        "C40.28 19.84 32.86 23.79 26.11 24.5C25.12 24.6 22.81 24.6 21.82 24.49Z"

private fun shape(name: String, pathData: String): ImageVector = ImageVector.Builder(
    name = name,
    defaultWidth = WIDTH.dp,
    defaultHeight = HEIGHT.dp,
    viewportWidth = WIDTH,
    viewportHeight = HEIGHT
).addPath(pathData = addPathNodes(pathData), pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color.Black)).build()

private val Upper by lazy { shape("LogoUpper", UPPER) }
private val Lower by lazy { shape("LogoLower", LOWER) }

/** The logo, about twice as wide as it is tall. Decorative: hidden from TalkBack. */
@Composable
fun NetraLogo(
    modifier: Modifier = Modifier,
    upper: Color = NetraTheme.colors.text,
    lower: Color = NetraTheme.colors.primary,
) {
    Box(modifier = modifier.clearAndSetSemantics { }) {
        Icon(Upper, contentDescription = null, tint = upper, modifier = Modifier.matchParentSize())
        Icon(Lower, contentDescription = null, tint = lower, modifier = Modifier.matchParentSize())
    }
}
