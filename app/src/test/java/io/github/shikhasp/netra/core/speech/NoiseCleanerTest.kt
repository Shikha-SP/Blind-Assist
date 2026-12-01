package io.github.shikhasp.netra.core.speech

import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertTrue
import org.junit.Test

class NoiseCleanerTest {

    private val rate = 16_000
    private val block = rate / 50

    /** A tone at [hz], [seconds] long, cut into 20 ms blocks run through [cleaner]. */
    private fun run(cleaner: NoiseCleaner, hz: Double, amplitude: Double, seconds: Double): Double {
        val total = (rate * seconds).toInt()
        var sum = 0.0
        var counted = 0
        var t = 0
        while (t < total) {
            val chunk = ShortArray(block) { i -> (amplitude * sin(2 * PI * hz * (t + i) / rate)).toInt().toShort() }
            cleaner.process(chunk)
            // Only the second half counts, once the filter and gate have settled.
            if (t > total / 2) {
                for (s in chunk) sum += s.toDouble() * s
                counted += chunk.size
            }
            t += block
        }
        return sqrt(sum / counted)
    }

    private fun rms(amplitude: Double) = amplitude / sqrt(2.0)

    @Test
    fun `traffic rumble below the voice is mostly removed`() {
        val out = run(NoiseCleaner(rate), hz = 40.0, amplitude = 8000.0, seconds = 2.0)
        assertTrue("40 Hz came through at $out", out < rms(8000.0) * 0.2)
    }

    @Test
    fun `a voice-pitched sound louder than the background passes`() {
        val cleaner = NoiseCleaner(rate)
        run(cleaner, hz = 1000.0, amplitude = 300.0, seconds = 2.0)
        val out = run(cleaner, hz = 300.0, amplitude = 8000.0, seconds = 0.5)
        assertTrue("speech came through at $out", out > rms(8000.0) * 0.8)
    }

    @Test
    fun `a steady background is turned down`() {
        val out = run(NoiseCleaner(rate), hz = 1000.0, amplitude = 1500.0, seconds = 4.0)
        assertTrue("background came through at $out", out < rms(1500.0) * 0.5)
    }
}
