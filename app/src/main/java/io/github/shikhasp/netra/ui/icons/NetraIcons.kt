package io.github.shikhasp.netra.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/*
 * Netra's icon set: simple 2 px outline icons on a 24 px grid, drawn to match
 * the design file. They are black here and tinted by Icon(), so they follow
 * the theme. Every icon that appears next to a text label is decorative and
 * should be given contentDescription = null.
 */

/** A full circle as SVG path data. */
private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

/** A rounded rectangle as SVG path data. */
private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float) =
    "M${x + r} ${y}h${w - 2 * r}a$r $r 0 0 1 $r ${r}v${h - 2 * r}a$r $r 0 0 1 ${-r} ${r}h${-(w - 2 * r)}" +
        "a$r $r 0 0 1 ${-r} ${-r}v${-(h - 2 * r)}a$r $r 0 0 1 $r ${-r}z"

private const val SCAN_CORNERS = "M3 7V5a2 2 0 0 1 2-2h2M17 3h2a2 2 0 0 1 2 2v2M21 17v2a2 2 0 0 1-2 2h-2M7 21H5a2 2 0 0 1-2-2v-2"

private fun icon(name: String, vararg strokes: String, filled: List<String> = emptyList(), grid: Float = 24f): ImageVector {
    val builder = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = grid,
        viewportHeight = grid,
    )
    val width = 2f * grid / 24f
    strokes.forEach { d ->
        builder.addPath(
            pathData = addPathNodes(d),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    filled.forEach { d -> builder.addPath(pathData = addPathNodes(d), fill = SolidColor(Color.Black)) }
    return builder.build()
}

object NetraIcons {
    /** Netra's logo: an open eye. */
    val Logo by lazy {
        icon(
            "Logo",
            "M6 24c4.5-8 10.6-12 18-12s13.5 4 18 12c-4.5 8-10.6 12-18 12S10.5 32 6 24z",
            filled = listOf(circle(24f, 24f, 6.5f)),
            grid = 48f,
        )
    }

    // Home actions
    val AroundMe by lazy { icon("AroundMe", SCAN_CORNERS, "M6.5 12s2-4 5.5-4 5.5 4 5.5 4-2 4-5.5 4-5.5-4-5.5-4z", circle(12f, 12f, 1.6f)) }
    val Ask by lazy { icon("Ask", "M21 12a8.5 8.5 0 0 1-12.3 7.6L3.5 21l1.4-4.9A8.5 8.5 0 1 1 21 12z", "M9 10.5v3M12 9v6M15 10.5v3") }
    val Navigate by lazy { icon("Navigate", "M12 2.8l6.5 17.4L12 16.6l-6.5 3.6z") }

    // Bottom bar
    val Home by lazy { icon("Home", "M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1z") }
    val Explore by lazy { icon("Explore", circle(12f, 12f, 9f), "M15.5 8.5l-2 5-5 2 2-5z") }
    val Settings by lazy {
        icon(
            "Settings",
            "M4 6h9M17 6h3M4 12h3M11 12h9M4 18h11M19 18h1",
            circle(15f, 6f, 2f),
            circle(9f, 12f, 2f),
            circle(17f, 18f, 2f),
        )
    }

    // Actions
    val Mic by lazy { icon("Mic", rect(9f, 3f, 6f, 11f, 3f), "M5 11a7 7 0 0 0 14 0M12 18v3") }
    val Repeat by lazy { icon("Repeat", "M3 12a9 9 0 1 0 3-6.7", "M3 4v5h5") }
    val Speaker by lazy { icon("Speaker", "M4 9h4l5-4v14l-5-4H4z", "M16.5 8.5a5 5 0 0 1 0 7", "M19 6a8.5 8.5 0 0 1 0 12") }
    val Back by lazy { icon("Back", "M15 18l-6-6 6-6") }
    val ChevronRight by lazy { icon("ChevronRight", "M9 6l6 6-6 6") }
    val ArrowRight by lazy { icon("ArrowRight", "M5 12h14", "M13 6l6 6-6 6") }
    val Check by lazy { icon("Check", "M5 12.5l4.5 4.5L19 7.5") }
    val Close by lazy { icon("Close", "M6 6l12 12", "M18 6L6 18") }
    val Plus by lazy { icon("Plus", "M12 5v14", "M5 12h14") }
    val Minus by lazy { icon("Minus", "M5 12h14") }
    val Search by lazy { icon("Search", circle(11f, 11f, 7f), "M20 20l-4-4") }
    val Keyboard by lazy { icon("Keyboard", rect(2.5f, 6f, 19f, 12f, 2f), "M6 10h.01M10 10h.01M14 10h.01M18 10h.01", "M7 14h10") }

    // Things
    val Camera by lazy { icon("Camera", "M4 8h3l2-3h6l2 3h3a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1z", circle(12f, 13.5f, 3.5f)) }
    val Eye by lazy { icon("Eye", "M2.5 12s3.5-6.5 9.5-6.5 9.5 6.5 9.5 6.5-3.5 6.5-9.5 6.5S2.5 12 2.5 12z", circle(12f, 12f, 3f)) }
    val Pin by lazy { icon("Pin", "M12 21s-7-6.2-7-11.5a7 7 0 0 1 14 0C19 14.8 12 21 12 21z", circle(12f, 9.5f, 2.5f)) }
    val Document by lazy { icon("Document", rect(5f, 3f, 14f, 18f, 2f), "M8.5 8h7M8.5 12h7M8.5 16h4") }
    val FindObject by lazy { icon("FindObject", circle(11f, 11f, 7f), "M20 20l-4-4", "M11 8v6M8 11h6") }
    val Building by lazy { icon("Building", "M4 21V8l8-5 8 5v13", "M9.5 21v-6h5v6", "M3 21h18") }
    val Target by lazy { icon("Target", circle(12f, 12f, 8.5f), circle(12f, 12f, 4.5f), circle(12f, 12f, 1f)) }
    val Money by lazy { icon("Money", rect(2.5f, 6f, 19f, 12f, 2f), circle(12f, 12f, 2.5f), "M6 9.5v5M18 9.5v5") }
    val Star by lazy { icon("Star", "M12 3l2.8 5.7 6.2.9-4.5 4.4 1.1 6.2L12 17.2l-5.6 3 1.1-6.2L3 9.6l6.2-.9z") }
    val School by lazy { icon("School", "M12 3l9 4.5-9 4.5-9-4.5z", "M6 9.5v5c0 1.7 2.7 3.5 6 3.5s6-1.8 6-3.5v-5") }
    val Clock by lazy { icon("Clock", circle(12f, 12f, 9f), "M12 7v5l3 2") }
    val Globe by lazy { icon("Globe", circle(12f, 12f, 9f), "M3 12h18", "M12 3a14 14 0 0 1 0 18a14 14 0 0 1 0-18z") }
    val Hand by lazy {
        icon(
            "Hand",
            "M9 11V5.5a1.5 1.5 0 0 1 3 0V10",
            "M12 9.5a1.5 1.5 0 0 1 3 0V11",
            "M15 10.5a1.5 1.5 0 0 1 3 0V15a6 6 0 0 1-6 6h-.6a6 6 0 0 1-4.6-2.2L4.3 15.6a1.5 1.5 0 0 1 2.3-1.9L9 16",
        )
    }

    // Status
    val Info by lazy { icon("Info", circle(12f, 12f, 9f), "M12 11v5", "M12 8v.01") }
    val Alert by lazy { icon("Alert", "M12 3.5l9.5 16.5h-19z", "M12 10v4.5", "M12 17.5v.01") }

    // Turn-by-turn
    val Straight by lazy { icon("Straight", "M12 19V5", "M6 11l6-6 6 6") }
    val TurnLeft by lazy { icon("TurnLeft", "M9 13L4 8l5-5", "M4 8h9a6 6 0 0 1 6 6v7") }
    val TurnRight by lazy { icon("TurnRight", "M15 13l5-5-5-5", "M20 8h-9a6 6 0 0 0-6 6v7") }
    val UTurn by lazy { icon("UTurn", "M9 14L4 9l5-5", "M4 9h10.5a5.5 5.5 0 0 1 0 11H11") }
}
