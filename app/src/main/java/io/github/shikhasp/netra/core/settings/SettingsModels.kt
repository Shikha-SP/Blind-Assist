package io.github.shikhasp.netra.core.settings

import kotlin.math.abs

/** Colour theme. Chosen in Settings, independently of the phone's dark mode. */
enum class ThemeChoice(val key: String, val label: String) {
    LIGHT("light", "Light"),
    DARK("dark", "Dark"),
    YELLOW_ON_BLACK("yellow", "Yellow on black"),
    ;

    companion object {
        fun fromKey(key: String?): ThemeChoice = entries.firstOrNull { it.key == key } ?: LIGHT
    }
}

/**
 * Text size steps offered in Settings, applied on top of the phone's own font size.
 *
 * Small is there because bigger isn't always better: with tunnel vision
 * (glaucoma, retinitis pigmentosa) large text means fewer words fit in what
 * the person can see at once. It stops at 85 % so body text stays above 16 sp.
 */
enum class TextSize(val scale: Float, val label: String) {
    SMALL(0.85f, "Small"),
    DEFAULT(1.0f, "Default"),
    LARGE(1.3f, "Large"),
    LARGER(1.6f, "Larger"),
    LARGEST(2.0f, "Largest"),
    ;

    val percent: Int get() = (scale * 100).toInt()

    companion object {
        fun fromScale(scale: Float): TextSize = entries.minBy { abs(it.scale - scale) }
    }
}
