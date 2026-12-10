package io.github.shikhasp.netra.feature.ownervoice

import kotlin.math.log10
import kotlin.math.sqrt

/**
 * The rules for deciding whether a turn was the owner speaking, kept apart
 * from the speaker model so they are tested on the JVM.
 */
object OwnerCheck {

    enum class Verdict {
        /** Sounded like the owner. */
        OWNER,

        /** Sounded like someone else. */
        STRANGER,

        /** Too little speech to tell, so it is let through. */
        UNSURE,
    }

    /**
     * On a second or two of speech, the same person scores about 0.55 to
     * 0.85 against their voice print and different people below about 0.45
     * (3D-Speaker's test recordings). To be tuned on Netra's own users with
     * ml/voice/speaker_check.py.
     */
    const val THRESHOLD = 0.5f

    /** Less speech than this and the model's answer is little better than a guess. */
    const val MIN_SPEECH_S = 0.7f

    /** The shortest setup sentence worth keeping. */
    const val MIN_SETUP_SPEECH_S = 1.2f

    /** Setup recordings less alike than this probably weren't all the same person, or were very noisy. */
    const val MIN_CONSISTENCY = 0.35f

    fun decide(similarity: Float, speechSeconds: Float): Verdict = when {
        speechSeconds < MIN_SPEECH_S -> Verdict.UNSURE
        similarity >= THRESHOLD -> Verdict.OWNER
        else -> Verdict.STRANGER
    }

    private const val FRAME = 320 // 20 ms at 16 kHz

    /** Each 20 ms frame's loudness in decibels. */
    private fun levels(samples: ShortArray): FloatArray = FloatArray(samples.size / FRAME) { f ->
        var sum = 0.0
        for (i in f * FRAME until (f + 1) * FRAME) sum += samples[i].toDouble() * samples[i]
        (10 * log10(sum / FRAME + 1.0)).toFloat()
    }

    /** Frames this much louder than the quietest tenth count as speech. */
    private const val SPEECH_ABOVE_DB = 12f

    private fun speechFrames(samples: ShortArray): BooleanArray {
        val db = levels(samples)
        if (db.isEmpty()) return BooleanArray(0)
        val sorted = db.sorted()
        val floor = sorted[sorted.size / 10]
        val loudest = sorted.last()
        // A recording that is all one level, silence or steady noise, has no speech in it.
        if (loudest - floor < SPEECH_ABOVE_DB) return BooleanArray(db.size)
        return BooleanArray(db.size) { db[it] > floor + SPEECH_ABOVE_DB }
    }

    /** Roughly how many seconds of [samples] (16 kHz) are speech. */
    fun speechSeconds(samples: ShortArray): Float = speechFrames(samples).count { it } * FRAME / 16_000f

    /**
     * [samples] from a little before the first speech to a little after the
     * last, so the model hears the voice rather than seconds of street.
     */
    fun speechPart(samples: ShortArray): ShortArray {
        val speech = speechFrames(samples)
        val first = speech.indexOfFirst { it }
        if (first < 0) return samples
        val last = speech.indexOfLast { it }
        val pad = 10 // 0.2 s
        val from = maxOf(0, first - pad) * FRAME
        val to = minOf(speech.size, last + 1 + pad) * FRAME
        return samples.copyOfRange(from, to)
    }

    /** Root-mean-square level, for the log. */
    fun level(samples: ShortArray): Float = if (samples.isEmpty()) {
        0f
    } else {
        sqrt(samples.sumOf { it.toDouble() * it } / samples.size).toFloat()
    }
}
