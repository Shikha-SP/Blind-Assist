package io.github.shikhasp.netra.feature.plus

/**
 * How Free and Plus differ, in plain words. Shown on the Netra Plus page and
 * spoken for "how is Netra Plus different?", from the same text so the two
 * never disagree.
 */
object PlusDifferences {

    /** One thing that does or doesn't change with Plus. */
    data class Difference(val title: String, val free: String, val plus: String)

    val ASK_NETRA = Difference(
        title = "Ask Netra",
        free = "Your first ${NetraPlus.FREE_ANSWERS_PER_DAY} questions each day are answered by Google Gemini, " +
            "which understands follow-ups and gives fuller, up-to-date answers. After that, Netra still " +
            "answers, from Wikipedia and what the phone knows: fine for \"what is\" questions, the time " +
            "and the date, but not for follow-up questions, advice or longer explanations. The count " +
            "starts again the next day.",
        plus = "Every question is answered by Gemini, as many as you like."
    )

    val UNDERSTANDING = Difference(
        title = "Understanding what you say",
        free = "Exactly the same on both. Netra's own rules on the phone understand most commands straight " +
            "away. When you say something in an unusual way, or a place name is misheard, Gemini helps " +
            "work out what you meant, and this is never limited or counted.",
        plus = "The same as Free."
    )

    val EVERYTHING_ELSE = Difference(
        title = "Navigation, safety, calls and money",
        free = "Exactly the same on both, and never limited: walking directions, where am I, landmarks, " +
            "emergency help, calling people and reading money.",
        plus = "The same as Free."
    )

    val ALL = listOf(ASK_NETRA, UNDERSTANDING, EVERYTHING_ELSE)

    /** What Netra says for "how is Netra Plus different?". */
    fun spoken(isPlus: Boolean): String {
        val ending = if (isPlus) {
            "You have Plus, so every question gets a Gemini answer."
        } else {
            "Say get Netra Plus if you'd like it."
        }
        return "Free and Plus are the same for everything except Gemini answers in Ask Netra. " +
            "On Free, your first ${NetraPlus.FREE_ANSWERS_PER_DAY} questions each day are answered by Gemini. " +
            "After that I still answer, from Wikipedia and the phone, which is fine for simple facts but not " +
            "for follow-ups or advice. With Plus, every question gets a Gemini answer. Understanding your " +
            "commands, directions, emergency help, calls and reading money are the same on both, and never " +
            "limited. $ending"
    }
}
