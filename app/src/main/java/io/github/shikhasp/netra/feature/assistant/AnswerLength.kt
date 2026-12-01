package io.github.shikhasp.netra.feature.assistant

/**
 * How long Ask Netra's answers are. Listening takes longer than reading, so
 * some people want the gist and others want the detail.
 */
enum class AnswerLength(
    val label: String,
    /** Shown under the choice in Settings. */
    val example: String,
    /** Added to Gemini's instructions. */
    val rule: String,
) {
    SHORT(
        "Short",
        "Just the answer, in a sentence or two",
        "Keep every reply to one or two short sentences: just the answer."
    ),
    NORMAL(
        "Normal",
        "The answer with a little explanation",
        "Use one to three short sentences."
    ),
    DETAILED(
        "Detailed",
        "A fuller explanation, up to about six sentences",
        "Give a fuller answer of up to six sentences, still as plain spoken English, " +
            "with the most important point first."
    ),
    ;

    companion object {
        fun fromKey(key: String?): AnswerLength = entries.firstOrNull { it.name == key } ?: NORMAL
    }
}
