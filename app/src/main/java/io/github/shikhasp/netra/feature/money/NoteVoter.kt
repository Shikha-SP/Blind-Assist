package io.github.shikhasp.netra.feature.money

/**
 * Turns the classifier's guess for each camera frame into the few things
 * worth saying.
 *
 * One frame is not to be trusted. A hand moving the note blurs it, a fold
 * hides the number, and the model can be sure of one note on one frame and of
 * another on the next. So a note is only said once the same one has been
 * read confidently on [streakNeeded] frames in a row, or [bigStreakNeeded]
 * for the 500 and 1000: those two get mixed up more than any others, and
 * being told 500 for a 1000 costs the most. It isn't said again
 * while it stays in view, or holding a note still would mean hearing "one
 * hundred rupees" every second; it is said again when the note goes away and
 * comes back, or as a reminder after [REPEAT_MS].
 *
 * Pure Kotlin, so the timing rules are tested on the JVM.
 */
class NoteVoter(
    private val threshold: Float = THRESHOLD,
    private val streakNeeded: Int = STREAK,
    private val bigStreakNeeded: Int = BIG_STREAK,
) {
    /** Something worth telling the user. */
    sealed interface Event {
        /**
         * A note was read. [label] is the classifier's, like "100".
         * [correction] means a different note was just said for what is
         * still the same note in view, so the first one was wrong.
         */
        data class Note(val label: String, val correction: Boolean = false) : Event

        /** The picture has been too dark to read anything for a while. */
        data object Dark : Event

        /** Nothing readable for a while: tell the user how to hold the note. */
        data object Hint : Event
    }

    private var candidate: String? = null
    private var streak = 0

    private var lastSpoken: String? = null
    private var lastSpokenAt = 0L

    /** The last frame on which [lastSpoken] was still confidently in view. */
    private var lastConfirmedAt = 0L

    private var darkSince: Long? = null
    private var darkReported = false

    /** When Netra last said anything from here, or when reading started. */
    private var quietSince: Long? = null
    private var hints = 0

    /**
     * One frame's reading: the most likely [label], how sure the model was,
     * and the picture's mean [brightness] from 0 to 255.
     */
    fun offer(label: String, confidence: Float, brightness: Float, nowMs: Long): Event? {
        val quietStart = quietSince ?: nowMs.also { quietSince = it }

        if (brightness < DARK_LEVEL) {
            breakStreak()
            val since = darkSince ?: nowMs.also { darkSince = it }
            if (!darkReported && nowMs - since >= DARK_MS) {
                darkReported = true
                quietSince = nowMs
                return Event.Dark
            }
            return null
        }
        darkSince = null
        // A little above the dark level, so a picture hovering around it
        // doesn't report the dark over and over.
        if (brightness >= BRIGHT_AGAIN_LEVEL) darkReported = false

        val isNote = label != Rupees.NONE && confidence >= threshold
        if (!isNote) {
            breakStreak()
            return hintIfDue(quietStart, nowMs)
        }

        if (label == candidate) streak++ else startStreak(label)
        val needed = if (label in BIG_NOTES) bigStreakNeeded else streakNeeded
        if (streak < needed) return null

        val sameNote = label == lastSpoken
        val cameBack = nowMs - lastConfirmedAt >= CLEAR_MS
        val heldLong = nowMs - lastSpokenAt >= REPEAT_MS
        lastConfirmedAt = nowMs
        if (sameNote && !cameBack && !heldLong) return null

        val correction = lastSpoken != null && !sameNote && !cameBack
        lastSpoken = label
        lastSpokenAt = nowMs
        quietSince = nowMs
        hints = 0
        return Event.Note(label, correction)
    }

    private fun startStreak(label: String) {
        candidate = label
        streak = 1
    }

    private fun breakStreak() {
        candidate = null
        streak = 0
    }

    private fun hintIfDue(quietStart: Long, nowMs: Long): Event? {
        if (hints >= MAX_HINTS) return null
        val wait = if (hints == 0) HINT_MS else HINT_AGAIN_MS
        if (nowMs - quietStart < wait) return null
        hints++
        quietSince = nowMs
        return Event.Hint
    }

    companion object {
        /** The model must be at least this sure. The same cut-off as ml/currency/train_currency.py. */
        const val THRESHOLD = 0.85f

        /** Frames in a row that must agree before a note is said. */
        const val STREAK = 4

        /** The same for the 500 and 1000, about 1.2 seconds instead of 0.8. */
        const val BIG_STREAK = 6
        val BIG_NOTES = setOf("500", "1000")

        /** A note out of view this long has gone away; showing it again says it again. */
        const val CLEAR_MS = 1_500L

        /** A note held in view is said again after this long. */
        const val REPEAT_MS = 10_000L

        /** Mean brightness, 0 to 255, below which the picture is too dark to read. */
        const val DARK_LEVEL = 35f
        const val BRIGHT_AGAIN_LEVEL = 60f

        /** How long it must stay dark before saying so. */
        const val DARK_MS = 1_500L

        /** Nothing read for this long: explain how to hold the note. */
        const val HINT_MS = 6_000L
        const val HINT_AGAIN_MS = 20_000L
        const val MAX_HINTS = 3
    }
}
