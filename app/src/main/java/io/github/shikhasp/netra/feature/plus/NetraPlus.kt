package io.github.shikhasp.netra.feature.plus

/**
 * Netra Plus: unlimited online (Gemini) answers. Everything else in Netra is
 * free, and safety features are never limited.
 *
 * Free users get [dailyFree] online answers a day; after that Netra answers
 * offline until the next day, so there is never a dead end. This version is
 * a demo: subscribing takes no money and simply turns Plus on for
 * [PERIOD_DAYS] days. See docs/decisions.md and the Netra Plus design notes.
 *
 * Days are counted as epoch days (days since 1 January 1970, local time), so
 * this is pure Kotlin and testable, and works on Android 7 without java.time.
 */
class NetraPlus(
    private val load: () -> String?,
    private val save: (String) -> Unit,
    val dailyFree: Int = FREE_ANSWERS_PER_DAY,
) {
    private var day = -1L
    private var used = 0

    /** The last day Plus is on, or null when it isn't. */
    var plusUntil: Long? = null
        private set

    /** Cancelled: Plus stays on until [plusUntil] but won't renew. */
    var cancelled = false
        private set

    /** The day the user was last told the free answers ran out. */
    private var toldDay = -1L

    init {
        load()?.split("|")?.let { parts ->
            day = parts.getOrNull(0)?.toLongOrNull() ?: -1L
            used = parts.getOrNull(1)?.toIntOrNull() ?: 0
            plusUntil = parts.getOrNull(2)?.toLongOrNull()
            cancelled = parts.getOrNull(3) == "1"
            toldDay = parts.getOrNull(4)?.toLongOrNull() ?: -1L
        }
    }

    fun isPlus(today: Long): Boolean = plusUntil?.let { today <= it } == true

    /** Free online answers left today; [Int.MAX_VALUE] with Plus. */
    fun remaining(today: Long): Int {
        if (isPlus(today)) return Int.MAX_VALUE
        return (dailyFree - usedOn(today)).coerceAtLeast(0)
    }

    fun canAnswerOnline(today: Long): Boolean = remaining(today) > 0

    /**
     * Counts one online answer. Returns true when it was the last free one
     * and the user hasn't been told yet today: the one time Netra mentions it.
     */
    fun recordOnlineAnswer(today: Long): Boolean {
        if (isPlus(today)) return false
        if (day != today) {
            day = today
            used = 0
        }
        used++
        val tell = used >= dailyFree && toldDay != today
        if (tell) toldDay = today
        persist()
        return tell
    }

    /** Demo purchase: Plus for [PERIOD_DAYS] days from today, or added on to what's left. */
    fun subscribe(today: Long) {
        val from = plusUntil?.takeIf { it >= today } ?: (today - 1)
        plusUntil = from + PERIOD_DAYS
        cancelled = false
        persist()
    }

    /** Stops renewal. Plus stays on until the end of what was paid for. */
    fun cancel() {
        cancelled = true
        persist()
    }

    /** Gemini answers counted today (not counted while Plus is on). */
    fun usedOn(today: Long): Int = if (day == today) used else 0

    private fun persist() {
        save(listOf(day, used, plusUntil ?: "", if (cancelled) "1" else "0", toldDay).joinToString("|"))
    }

    companion object {
        const val FREE_ANSWERS_PER_DAY = 15
        const val PERIOD_DAYS = 30L

        /** A placeholder price for the demo. */
        const val PRICE = "199 rupees a month"
    }
}

/** What the Netra Plus screen shows. */
data class PlusStatus(
    val isPlus: Boolean,
    /** "5 January", while Plus is on. */
    val until: String?,
    val cancelled: Boolean,
    val remainingToday: Int,
    /** Gemini answers used today, out of [dailyFree], for free users. */
    val usedToday: Int = 0,
    val dailyFree: Int = NetraPlus.FREE_ANSWERS_PER_DAY,
    /** False when online answers are off or not set up, so there's nothing to limit. */
    val onlineAvailable: Boolean,
)
