package io.github.shikhasp.netra.feature.emergency

import java.util.Locale
import kotlin.math.roundToInt

/** Who to text when the user asks for help. */
data class EmergencyContact(val name: String, val number: String)

/** Where the "I need help" flow has got to. */
sealed interface EmergencyState {
    /** Counting down before sending, so an accidental trigger can be cancelled. */
    data class Countdown(val secondsLeft: Int) : EmergencyState

    data object Sending : EmergencyState

    /**
     * Sent. [viaMessagesApp] when the app had no SMS permission and opened
     * the messages app with the text ready instead.
     */
    data class Sent(val viaMessagesApp: Boolean, val withLocation: Boolean) : EmergencyState

    data class Failed(val reason: String) : EmergencyState
}

/** The text that is sent. Pure Kotlin so it can be unit-tested. */
object EmergencyMessage {
    fun build(lat: Double?, lon: Double?, accuracyMeters: Float?, nearby: String?): String = buildString {
        append("Netra emergency: I need help.")
        if (nearby != null) append(" I'm near ").append(nearby).append('.')
        if (lat != null && lon != null) {
            append(" My location: https://maps.google.com/?q=")
            append(String.format(Locale.US, "%.5f,%.5f", lat, lon))
            if (accuracyMeters != null) append(" (accurate to about ").append(accuracyMeters.roundToInt()).append(" m)")
            append('.')
        } else {
            append(" I couldn't get my location. Please call me.")
        }
        append(" Sent automatically by Netra.")
    }
}
