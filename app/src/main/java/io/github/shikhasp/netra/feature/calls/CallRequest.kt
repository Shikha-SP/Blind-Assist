package io.github.shikhasp.netra.feature.calls

import io.github.shikhasp.netra.feature.voice.IntentRouter

/** "Call …", worked out from what was said. */
sealed interface CallCommand {
    /** "Call", "call my emergency contact", or "yes" after a help message. */
    data object EmergencyContact : CallCommand

    /**
     * "Call Biru dai". [alternatives] is the name as each recognizer guess
     * heard it, best guess first; [verb] is the word used to ask ("call",
     * "phone", "ring" or "dial").
     */
    data class Named(val alternatives: List<List<String>>, val verb: String) : CallCommand {
        /** The name as first heard, for "I couldn't find Biru". */
        val spoken: String get() = alternatives.first().joinToString(" ")
    }
}

/**
 * Spots a request to phone someone. Checked before anything else, so a call
 * is never sent to Gemini to be talked about instead of made. Pure Kotlin so
 * it can be unit-tested.
 */
object CallRequest {
    private val VERBS = setOf("call", "phone", "ring", "dial")

    /** Said before the verb: "hey Netra, can you please call …". */
    private val LEAD = setOf(
        "hey", "hi", "ok", "okay", "netra", "please", "can", "could", "would", "will", "you", "i",
        "want", "wanna", "to", "need", "like", "just", "so", "now", "quickly", "kindly", "go", "ahead",
        "and", "yes", "no", "then"
    )

    /** Between the verb and the name: "call up Biru", "call to my mom". */
    private val BEFORE_NAME = setOf("to", "up", "my", "the", "a", "an")

    /** After the name: "call Biru now please". */
    private val AFTER_NAME = setOf(
        "now", "please", "for", "me", "right", "away", "quickly", "immediately", "again", "back",
        "netra", "too", "urgently", "then", "and"
    )

    private val PRONOUNS = setOf("them", "him", "her")

    /** "Call it a day", "call this", "call off": not a phone call. */
    private val NOT_A_PERSON = setOf("it", "this", "that", "out", "off", "what", "how", "who")

    private const val MAX_NAME_WORDS = 4

    /**
     * @param afterHelp true just after a help message, when Netra has asked
     *   "say call to phone them", so a plain "yes" or "call them" is enough.
     */
    fun parse(candidates: List<String>, afterHelp: Boolean = false): CallCommand? {
        // The recognizer's best guess decides whether this is a call at all:
        // "take me to Thamel" must not become a call because a lesser guess
        // was "call Thamel". The other guesses only help with the name.
        val top = parseOne(IntentRouter.tokenize(candidates.firstOrNull() ?: return null), afterHelp)
        if (top !is CallCommand.Named) return top
        val names = candidates.mapNotNull { candidate ->
            (parseOne(IntentRouter.tokenize(candidate), afterHelp) as? CallCommand.Named)?.alternatives?.first()
        }
        return CallCommand.Named(names.distinct(), top.verb)
    }

    private fun parseOne(tokens: List<String>, afterHelp: Boolean): CallCommand? {
        if (afterHelp && (tokens == listOf("yes") || tokens == listOf("yes", "please"))) {
            return CallCommand.EmergencyContact
        }
        var words = tokens.dropWhile { it in LEAD }
        var verb = words.firstOrNull() ?: return null
        when {
            // "Make a (phone) call to Biru".
            verb == "make" -> {
                val rest = words.drop(1).dropWhile { it == "a" || it == "an" || it == "phone" }
                if (rest.firstOrNull() != "call") return null
                verb = "call"
                words = rest
            }

            // "Give Biru a call".
            verb == "give" && words.size >= 3 && words[words.size - 2] == "a" && words.last() in VERBS -> {
                verb = "call"
                words = listOf(verb) + words.subList(1, words.size - 2)
            }

            verb !in VERBS -> return null
        }
        var name = words.drop(1).dropWhile { it in BEFORE_NAME }
        val cut = name.indexOfFirst { it == "and" || it == "then" }
        if (cut >= 0) name = name.take(cut)
        name = name.dropLastWhile { it in AFTER_NAME }
        return when {
            // "Call for help" is the help message, not a call.
            "help" in name -> null

            name.isEmpty() -> CallCommand.EmergencyContact

            // "Call them" means the contact only right after a help message.
            name.all { it in PRONOUNS } -> if (afterHelp) CallCommand.EmergencyContact else null

            "emergency" in name || "contact" in name -> CallCommand.EmergencyContact

            name.first() in NOT_A_PERSON || name.size > MAX_NAME_WORDS -> null

            else -> CallCommand.Named(listOf(name), verb)
        }
    }
}
