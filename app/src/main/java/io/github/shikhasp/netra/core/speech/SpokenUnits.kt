package io.github.shikhasp.netra.core.speech

import kotlin.math.roundToInt

/**
 * Formats distances and durations into natural-language strings for TTS.
 *
 * Everything here is rounded to what is actually meaningful when spoken. GPS on
 * a phone is good to roughly ten metres, so announcing "247 meters" implies a
 * precision the app does not have and takes longer to say than "250 meters".
 */
object SpokenUnits {

    /**
     * Converts metres to a spoken distance.
     *
     * Examples: 6 → "about 5 meters", 247 → "250 meters", 1420 → "1.4 kilometers".
     */
    fun formatDistance(meters: Double): String {
        if (meters.isNaN() || meters <= 0) return "0 meters"
        return when {
            meters < 10 -> {
                val rounded = (meters / 5).roundToInt() * 5
                if (rounded <= 0) "a few steps" else "about $rounded meters"
            }

            meters < 100 -> "${(meters / 5).roundToInt() * 5} meters"

            meters < 1000 -> "${(meters / 10).roundToInt() * 10} meters"

            meters < 10_000 -> "${"%.1f".format(meters / 1000)} kilometers"

            else -> "${(meters / 1000).roundToInt()} kilometers"
        }
    }

    /**
     * Converts seconds to a spoken duration.
     *
     * Examples: 45 → "less than a minute", 900 → "15 minutes",
     * 3900 → "1 hour and 5 minutes".
     */
    fun formatDuration(seconds: Double): String {
        if (seconds.isNaN() || seconds < 0) return "less than a minute"
        return when {
            seconds < 60 -> "less than a minute"

            seconds < 120 -> "about a minute"

            seconds < 3600 -> "${(seconds / 60).roundToInt()} minutes"

            else -> {
                val h = (seconds / 3600).toInt()
                val m = ((seconds % 3600) / 60).roundToInt()
                buildString {
                    append("$h hour${if (h > 1) "s" else ""}")
                    if (m > 0) append(" and $m minute${if (m > 1) "s" else ""}")
                }
            }
        }
    }
}
