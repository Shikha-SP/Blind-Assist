package io.github.shikhasp.netra.core.device

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.util.Log

/** What a phone question is about. */
enum class PhoneQuestion { BATTERY, INTERNET, LOCATION }

/**
 * Answers the things a sighted person checks at a glance in the status bar:
 * battery, internet, whether location is on. Read straight from Android,
 * so the answer is instant and works offline.
 */
class PhoneStatus(private val context: Context) {

    fun battery(): String {
        val manager = context.getSystemService(BatteryManager::class.java)
            ?: return "I can't read the battery on this phone."
        val percent = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (percent !in 0..100) return "I can't read the battery on this phone."
        return PhoneAnswers.battery(percent, manager.isCharging)
    }

    fun internet(): String {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return PhoneAnswers.internet(null)
        return try {
            val caps = manager.getNetworkCapabilities(manager.activeNetwork)
            val via = when {
                caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> null
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile data"
                else -> "a network"
            }
            PhoneAnswers.internet(via, working = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true)
        } catch (e: SecurityException) {
            Log.w("PhoneStatus", "No network state permission", e)
            PhoneAnswers.internet(null)
        }
    }

    fun location(enabled: Boolean, allowed: Boolean): String = PhoneAnswers.location(enabled, allowed)
}

/** The wording, kept pure so it can be unit-tested. */
object PhoneAnswers {

    fun battery(percent: Int, charging: Boolean): String = buildString {
        append("Your battery is at ").append(percent).append(" percent")
        append(if (charging) ", and charging." else ".")
        if (!charging && percent <= LOW_BATTERY) append(" That's low. It's worth charging before a long walk.")
    }

    fun internet(via: String?, working: Boolean = true): String = when {
        via == null ->
            "You're not connected to the internet. Directions for a route already planned still work, " +
                "but I can't look up new places or answer most questions."

        !working -> "You're connected to $via, but the internet doesn't seem to be working through it."

        else -> "Yes, you're connected to the internet over $via."
    }

    fun location(enabled: Boolean, allowed: Boolean): String = when {
        !enabled -> "Location is switched off on your phone. Turn it on in quick settings for directions and Where am I."
        !allowed -> "Location is on, but Netra isn't allowed to use it yet. You can allow it in Settings, under Permissions."
        else -> "Location is on, and Netra can use it."
    }

    private const val LOW_BATTERY = 20

    private val PHRASES = mapOf(
        PhoneQuestion.BATTERY to listOf(
            "battery",
            "battery level",
            "how much charge",
            "is my phone charging",
            "is it charging",
            "phone charge"
        ),
        PhoneQuestion.INTERNET to listOf(
            "internet", "am i online", "am i connected", "is wifi on", "is the wifi on", "wifi", "mobile data",
            "do i have data", "network connection"
        ),
        PhoneQuestion.LOCATION to listOf(
            "is my location on",
            "is location on",
            "is gps on",
            "is my gps on",
            "location services",
            "is location turned on"
        )
    ).mapValues { (_, list) -> list.map { it.split(" ") } }

    /**
     * Which phone question [tokens] ask, if any. It has to be about this
     * phone ("my", "how much", "is it on") or just the word itself: "what is
     * the internet" is a question for Gemini, not the status bar.
     */
    fun match(tokens: List<String>): PhoneQuestion? {
        if (tokens.size > MAX_WORDS) return null
        val aboutThisPhone = tokens.size <= 2 || tokens.any { it in STATUS_CUES }
        if (!aboutThisPhone) return null
        return PHRASES.entries.firstOrNull { (_, phrases) ->
            phrases.any { p -> tokens.windowed(p.size).any { it == p } }
        }?.key
    }

    private val STATUS_CUES = setOf(
        "my", "i", "am", "phone", "level", "charging", "charge", "connected", "online", "on", "much", "have", "left"
    )

    private const val MAX_WORDS = 9
}
