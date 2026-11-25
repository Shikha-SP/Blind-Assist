package io.github.shikhasp.netra.core.feedback

import android.media.AudioManager
import android.media.ToneGenerator
import android.util.Log

/**
 * Short tones that tell a blind user what the app is doing.
 *
 * A sighted user can see the "Listening…" badge; without an audible cue there is
 * no way to know the microphone has opened, so people talk into a closed mic or
 * wait silently until the recognizer times out.
 */
class Earcons(private val isEnabled: () -> Boolean = { true }) {

    private var generator: ToneGenerator? = null

    private fun obtain(): ToneGenerator? {
        generator?.let { return it }
        return try {
            // The music stream is the one TTS uses, so the cue follows the same
            // volume the user has already set for speech.
            ToneGenerator(AudioManager.STREAM_MUSIC, VOLUME).also { generator = it }
        } catch (e: Exception) {
            // Some devices refuse to allocate a ToneGenerator when audio is busy.
            Log.w(TAG, "ToneGenerator unavailable", e)
            null
        }
    }

    /** Rising blip: the microphone is open, start talking. */
    fun micOpen() = play(ToneGenerator.TONE_PROP_BEEP, 120)

    /** Lower blip: the microphone has closed. */
    fun micClosed() = play(ToneGenerator.TONE_PROP_ACK, 90)

    /** A soft pip: still working on it. Said in words only if it takes much longer. */
    fun thinking() = play(ToneGenerator.TONE_CDMA_PIP, 80)

    /** Two-tone error cue, used when nothing could be understood. */
    fun failure() = play(ToneGenerator.TONE_PROP_NACK, 200)

    private fun play(tone: Int, durationMs: Int) {
        if (!isEnabled()) return
        try {
            obtain()?.startTone(tone, durationMs)
        } catch (e: Exception) {
            Log.w(TAG, "Could not play earcon", e)
        }
    }

    fun release() {
        try {
            generator?.release()
        } catch (e: Exception) {
            Log.w(TAG, "Could not release ToneGenerator", e)
        }
        generator = null
    }

    private companion object {
        const val TAG = "Earcons"

        /** Loud enough to hear outdoors without drowning out the TTS that follows. */
        const val VOLUME = 80
    }
}
