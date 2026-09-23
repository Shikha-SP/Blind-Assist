package com.example.blindassist.audio

/**
 * Utility functions for formatting distances and durations into
 * natural-language strings suitable for TTS read-out.
 *
 * (Previously launched Google Maps; that functionality has been replaced
 *  by the in-app RoutingManager.)
 */
object NavigationHelper {

    /**
     * Converts metres to a spoken distance string.
     * Examples: 8 → "8 meters", 350 → "350 meters", 1400 → "1.4 kilometers"
     */
    fun formatDistance(meters: Double): String = when {
        meters < 1000 -> "${meters.toInt()} meters"
        else          -> "${"%.1f".format(meters / 1000)} kilometers"
    }

    /**
     * Converts seconds to a spoken duration string.
     * Examples: 45s → "less than a minute", 900s → "15 minutes", 3900s → "1 hour and 5 minutes"
     */
    fun formatDuration(seconds: Double): String = when {
        seconds < 60   -> "less than a minute"
        seconds < 3600 -> "${(seconds / 60).toInt()} minutes"
        else -> {
            val h = (seconds / 3600).toInt()
            val m = ((seconds % 3600) / 60).toInt()
            buildString {
                append("$h hour${if (h > 1) "s" else ""}")
                if (m > 0) append(" and $m minute${if (m > 1) "s" else ""}")
            }
        }
    }
}
