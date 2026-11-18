package io.github.shikhasp.netra.feature.voice

/**
 * Picks the subject out of "what is X" style questions.
 *
 * These are the questions people most often ask a voice assistant, and the
 * on-device 270M model has close to no world knowledge to answer them with. An
 * encyclopedia lookup answers them accurately in well under a second, so they
 * are recognised here and sent there first.
 */
object QuestionParser {

    /**
     * The topic of a definitional question, or null when the question is not
     * one. "What is an apple?" -> "apple"; "who was Gautam Buddha" -> "Gautam
     * Buddha"; "what time is it" -> null.
     */
    fun definitionTopic(question: String): String? {
        val tokens = IntentRouter.tokenize(question)
        if (tokens.isEmpty()) return null

        var rest: List<String>? = null
        for (lead in LEADS) {
            if (tokens.size > lead.size && tokens.subList(0, lead.size) == lead) {
                rest = tokens.drop(lead.size)
                break
            }
        }
        // "what does photosynthesis mean"
        if (rest == null && tokens.size >= 4 && tokens[0] == "what" && tokens[1] == "does" &&
            tokens.last() == "mean"
        ) {
            rest = tokens.subList(2, tokens.size - 1)
        }
        rest ?: return null

        val topic = rest
            .dropWhile { it in ARTICLES }
            .dropLastWhile { it in TRAILING }
        if (topic.isEmpty() || topic.size > MAX_TOPIC_WORDS) return null
        // "what is the time", "what is your name" — personal or app questions,
        // not encyclopedia ones.
        if (topic.any { it in NOT_ENCYCLOPEDIC }) return null

        // Keep the user's capitalisation where the recognizer supplied it,
        // which helps with names.
        val original = question.trim().trimEnd('?', '.', '!')
        val joined = topic.joinToString(" ")
        val start = original.lowercase().lastIndexOf(joined)
        return if (start >= 0) original.substring(start, start + joined.length) else joined
    }

    private fun lead(s: String) = s.split(" ")

    private val LEADS = listOf(
        "tell me something about", "tell me about", "what do you know about",
        "can you tell me about", "can you tell me what is", "can you explain",
        "do you know what is", "do you know who is",
        "what is the meaning of", "what is meant by", "meaning of", "define", "explain",
        "what is", "what are", "what was", "what were",
        "who is", "who are", "who was", "who were",
        "where is"
    ).map(::lead).sortedByDescending { it.size }

    private val ARTICLES = setOf("a", "an", "the")
    private val TRAILING = setOf("please", "exactly", "actually", "mean", "means")

    private val NOT_ENCYCLOPEDIC = setOf(
        "time", "date", "day", "today", "tomorrow", "yesterday", "weather",
        "you", "your", "yourself", "i", "my", "me", "this", "that", "it", "here",
        "next", "around", "nearby", "front", "ahead", "happening", "wrong", "going", "up"
    )

    private const val MAX_TOPIC_WORDS = 6
}
