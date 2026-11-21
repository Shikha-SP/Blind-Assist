package io.github.shikhasp.netra.core.feedback

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log

/**
 * Distinct vibration patterns.
 *
 * Outdoors, traffic regularly drowns out speech, and a walker's hands are often
 * occupied with a cane. A cue that can be told apart by feel alone lets the most
 * urgent information land without the user having to hear anything, so each
 * pattern here is deliberately different in *rhythm* rather than just length —
 * duration alone is very hard to judge through a pocket.
 */
class Haptics(context: Context, private val isEnabled: () -> Boolean = { true }) {

    private val vibrator: Vibrator? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(VibratorManager::class.java)
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
    } catch (t: Throwable) {
        Log.w(TAG, "No vibrator available", t)
        null
    }

    val isAvailable: Boolean get() = vibrator?.hasVibrator() == true

    /** Single short tap: the microphone just opened. */
    fun micOpen() = pattern(longArrayOf(0, 40))

    /** Two quick taps: your command was understood. */
    fun confirm() = pattern(longArrayOf(0, 30, 60, 30))

    /** One long buzz: something went wrong. */
    fun error() = pattern(longArrayOf(0, 250))

    /** Two long pulses: you have left the route. */
    fun offRoute() = pattern(longArrayOf(0, 150, 100, 150))

    /** Left turn: one pulse. Right turn: two. Deliberately countable. */
    fun turn(leftNotRight: Boolean) = if (leftNotRight) {
        pattern(longArrayOf(0, 120))
    } else {
        pattern(longArrayOf(0, 120, 120, 120))
    }

    /** Long celebratory buzz: you are there. */
    fun arrived() = pattern(longArrayOf(0, 100, 80, 100, 80, 300))

    private fun pattern(timings: LongArray) {
        if (!isEnabled()) return
        val v = vibrator ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createWaveform(timings, -1))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(timings, -1)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Vibration failed", t)
        }
    }

    private companion object {
        const val TAG = "Haptics"
    }
}
