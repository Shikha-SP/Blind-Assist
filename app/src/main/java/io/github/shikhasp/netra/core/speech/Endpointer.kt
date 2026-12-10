package io.github.shikhasp.netra.core.speech

/**
 * Decides, 20 ms at a time, when someone has started and finished saying a
 * sentence, for recordings Netra makes itself (like setting up "only answer
 * my voice"). Speech is anything clearly louder than the quietest the room
 * has been.
 *
 * Pure Kotlin, so it is tested on the JVM.
 */
class Endpointer(
    private val frameMs: Int = 20,
    /** Give up if nobody starts talking within this long. */
    private val waitMs: Int = 6_000,
    /** Quiet this long after speech ends the sentence. */
    private val endSilenceMs: Int = 1_200,
    /** The longest a sentence may run. */
    private val maxMs: Int = 10_000,
) {
    enum class State { WAITING, SPEAKING, DONE, NO_SPEECH }

    var state = State.WAITING
        private set

    private var elapsed = 0
    private var floor = Float.MAX_VALUE
    private var loudRun = 0
    private var quietRun = 0

    /** Feeds one frame's root-mean-square [level]; returns the new state. */
    fun offer(level: Float): State {
        if (state == State.DONE || state == State.NO_SPEECH) return state
        elapsed += frameMs
        // The quietest the room gets, drifting up slowly so a room that
        // starts silent and turns noisy doesn't count as one long sentence.
        floor = if (level < floor) level else floor * 1.002f
        val loud = level > maxOf(floor * LOUDER, MIN_SPEECH_LEVEL)
        when (state) {
            State.WAITING -> {
                loudRun = if (loud) loudRun + 1 else 0
                if (loudRun * frameMs >= START_MS) {
                    state = State.SPEAKING
                    quietRun = 0
                } else if (elapsed >= waitMs) {
                    state = State.NO_SPEECH
                }
            }

            State.SPEAKING -> {
                quietRun = if (loud) 0 else quietRun + 1
                if (quietRun * frameMs >= endSilenceMs || elapsed >= maxMs) state = State.DONE
            }

            else -> Unit
        }
        if (elapsed >= maxMs && state == State.WAITING) state = State.NO_SPEECH
        return state
    }

    private companion object {
        /** Speech is at least this many times the room's level (about 10 dB). */
        const val LOUDER = 3.2f

        /** And above this, so a silent room's tiny hiss doesn't count. */
        const val MIN_SPEECH_LEVEL = 200f

        /** This much loud audio in a row starts a sentence. */
        const val START_MS = 100
    }
}
