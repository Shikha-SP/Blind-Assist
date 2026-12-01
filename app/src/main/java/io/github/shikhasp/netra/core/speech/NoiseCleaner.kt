package io.github.shikhasp.netra.core.speech

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Cleans up microphone audio before the speech recognizer hears it.
 *
 * Two simple steps, both cheap enough to run on every 20 ms of audio:
 *
 *  1. A high-pass filter at [cutoffHz]. Traffic rumble, engines and wind
 *     sit mostly below the lowest notes of a voice, so they can be removed
 *     without touching the speech.
 *  2. A noise gate. It keeps track of how loud the background is, and turns
 *     the audio down whenever it's no louder than that, so the steady hum of
 *     a street between words doesn't reach the recognizer at full volume.
 *     Speech, being louder than the background, passes untouched.
 *
 * This is the first step of voice isolation. A trained model can replace
 * [process] later without anything else changing.
 *
 * Pure Kotlin, so it is tested on the JVM.
 */
class NoiseCleaner(
    sampleRate: Int,
    cutoffHz: Double = 120.0,
    /** How many times louder than the background counts as speech. */
    private val gateRatio: Float = 2.0f,
    /** How far the background is turned down, 0 to 1. */
    private val floorGain: Float = 0.25f,
) {
    // High-pass biquad coefficients (Robert Bristow-Johnson's cookbook, Q = 0.707).
    private val b0: Double
    private val b1: Double
    private val b2: Double
    private val a1: Double
    private val a2: Double

    init {
        val w0 = 2 * PI * cutoffHz / sampleRate
        val alpha = sin(w0) / (2 * 0.7071)
        val cosW = cos(w0)
        val a0 = 1 + alpha
        b0 = (1 + cosW) / 2 / a0
        b1 = -(1 + cosW) / a0
        b2 = (1 + cosW) / 2 / a0
        a1 = -2 * cosW / a0
        a2 = (1 - alpha) / a0
    }

    private var x1 = 0.0
    private var x2 = 0.0
    private var y1 = 0.0
    private var y2 = 0.0

    /** The background level, as a root-mean-square sample value. */
    var noiseFloor = INITIAL_FLOOR
        private set

    /** The loudness of the last block, after filtering. */
    var lastLevel = 0f
        private set

    private var gain = 1f

    /** Cleans [count] samples of [samples] in place. Call with blocks of about 20 ms. */
    fun process(samples: ShortArray, count: Int = samples.size) {
        if (count <= 0) return
        var sum = 0.0
        for (i in 0 until count) {
            val x = samples[i].toDouble()
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x
            y2 = y1
            y1 = y
            samples[i] = clip(y)
            sum += y * y
        }
        val level = sqrt(sum / count).toFloat()
        lastLevel = level

        // Falls quickly to a quieter background, rises slowly, so speech
        // doesn't get counted as background.
        noiseFloor = if (level < noiseFloor) {
            noiseFloor * 0.8f + level * 0.2f
        } else {
            noiseFloor * FLOOR_RISE
        }.coerceAtLeast(MIN_FLOOR)

        val target = if (level > noiseFloor * gateRatio) 1f else floorGain
        for (i in 0 until count) {
            // Opens within a few milliseconds, so the start of a word isn't
            // lost; closes over about a fifth of a second.
            gain += (target - gain) * if (target > gain) ATTACK else RELEASE
            samples[i] = clip(samples[i] * gain.toDouble())
        }
    }

    private fun clip(v: Double): Short = v.coerceIn(Short.MIN_VALUE.toDouble(), Short.MAX_VALUE.toDouble()).toInt().toShort()

    private companion object {
        const val INITIAL_FLOOR = 300f
        const val MIN_FLOOR = 30f
        const val FLOOR_RISE = 1.01f
        const val ATTACK = 0.02f
        const val RELEASE = 0.0003f
    }
}
