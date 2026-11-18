package io.github.shikhasp.netra.feature.voice

/**
 * Recognises Netra hearing itself.
 *
 * The phone's speaker is centimetres from its microphone and the platform
 * recognizer applies no echo cancellation, so if the microphone is open while
 * anything is still coming out of the speaker, the transcript is Netra's own
 * words — which then get routed as a command ("I heard, where do you want to
 * go. But I'm not sure what you meant"). Timing the microphone properly is the
 * real fix; this is the safety net for the cases timing cannot cover.
 */
object EchoFilter {

    /**
     * True when [heard] is essentially a fragment of something Netra said.
     *
     * Needs at least [MIN_TOKENS] words, so a bare "yes" or a single place name
     * is never discarded, and most of those words must appear in the spoken
     * text — a real reply like "no, take me to Thamel" to "did you say Thamel?"
     * shares only a word or two.
     */
    fun isEcho(heard: String, recentlySpoken: List<String>): Boolean {
        val heardTokens = IntentRouter.tokenize(heard)
        if (heardTokens.size < MIN_TOKENS) return false
        return recentlySpoken.any { spoken ->
            val spokenTokens = IntentRouter.tokenize(spoken).toSet()
            if (spokenTokens.isEmpty()) return@any false
            val shared = heardTokens.count { it in spokenTokens }
            shared.toFloat() / heardTokens.size >= OVERLAP
        }
    }

    private const val MIN_TOKENS = 3
    private const val OVERLAP = 0.75f
}
