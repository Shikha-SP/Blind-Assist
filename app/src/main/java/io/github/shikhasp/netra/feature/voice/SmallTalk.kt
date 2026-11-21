package io.github.shikhasp.netra.feature.voice

/**
 * Greetings, thanks and questions about Netra itself, answered instantly
 * without a model.
 *
 * Only whole utterances match: "hello" does, "hello, take me to Thamel" does
 * not, so a greeting in front of a real command never hides the command.
 * "What can you do" is left to the router, which reads the menu.
 */
object SmallTalk {

    fun reply(utterance: String): String? {
        val tokens = IntentRouter.tokenize(utterance).filterNot { it in FILLER }
        if (tokens.isEmpty()) return null

        // "Hi, how are you" is a greeting followed by the real question.
        val afterGreeting = tokens.dropWhile { it in GREETINGS }
        if (afterGreeting.isNotEmpty() && afterGreeting != tokens) {
            reply(afterGreeting)?.let { return it }
        }
        return reply(tokens)
    }

    private fun reply(tokens: List<String>): String? {
        val words = tokens.toSet()
        return when {
            isGreeting(tokens) -> greetingReply(words)

            tokens in HOW_ARE_YOU -> "I'm doing well, thank you. How can I help you?"

            words.any { it in THANKS } && tokens.all { it in THANKS || it in THANKS_EXTRA } -> "You're welcome."

            tokens in WHO_ARE_YOU ->
                "I'm Netra. I can guide you on foot, tell you where you are, and answer your questions."

            tokens in WHO_MADE_YOU -> "I was made by Shikha, as her final year project."

            isGoodbye(tokens) -> "Goodbye. I'm here whenever you need me."

            else -> null
        }
    }

    private fun isGreeting(tokens: List<String>): Boolean {
        if (!tokens.all { it in GREETINGS || it in GREETING_EXTRA }) return false
        return tokens.any { it in GREETINGS } || ("good" in tokens && tokens.any { it in TIMES_OF_DAY })
    }

    private fun greetingReply(words: Set<String>): String {
        val hello = when {
            "namaste" in words || "namaskar" in words -> "Namaste!"
            "good" in words && "morning" in words -> "Good morning!"
            "good" in words && "afternoon" in words -> "Good afternoon!"
            "good" in words && "evening" in words -> "Good evening!"
            else -> "Hello!"
        }
        return "$hello How can I help you?"
    }

    private fun isGoodbye(tokens: List<String>): Boolean = tokens.all { it in BYE } || tokens in BYE_PHRASES

    /** Words that don't change the meaning: "hello Netra", "thanks so much". */
    private val FILLER = setOf("netra", "please", "oh", "um", "uh", "well")

    private val GREETINGS = setOf("hello", "hi", "hii", "hey", "helo", "hallo", "namaste", "namaskar", "yo")
    private val TIMES_OF_DAY = setOf("morning", "afternoon", "evening")
    private val GREETING_EXTRA = TIMES_OF_DAY + setOf("good", "there", "everyone", "again")

    private val THANKS = setOf("thank", "thanks", "thankyou", "dhanyabad", "dhanyavad", "dhanyabaad")
    private val THANKS_EXTRA = setOf("you", "so", "much", "very", "a", "lot", "for", "that", "the", "help", "your")

    private val BYE = setOf("bye", "goodbye", "byebye")
    private val BYE_PHRASES = phrases("good night", "see you", "see you later", "bye bye", "talk to you later")

    private val HOW_ARE_YOU = phrases(
        "how are you",
        "how are you doing",
        "how is it going",
        "how do you do",
        "how have you been",
        "what is up",
    )
    private val WHO_ARE_YOU = phrases(
        "who are you",
        "what are you",
        "what is your name",
        "tell me about yourself",
        "introduce yourself",
    )
    private val WHO_MADE_YOU = phrases(
        "who made you",
        "who created you",
        "who built you",
        "who is your creator",
        "who developed you",
    )

    private fun phrases(vararg text: String): Set<List<String>> = text.map { it.split(" ") }.toSet()
}
