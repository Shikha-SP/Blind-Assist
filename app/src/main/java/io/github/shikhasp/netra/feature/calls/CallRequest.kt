package io.github.shikhasp.netra.feature.calls

import io.github.shikhasp.netra.feature.navigation.Gazetteer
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
    private const val MAX_REPLY_WORDS = 5
    private const val NAME_REPLY_MATCH = 0.9

    /** Only the recognizer's best few guesses: a yes must not come from far down the list. */
    private const val MAX_REPLY_GUESSES = 3

    private val REPLY_FILLER = setOf("please", "them", "him", "her", "now", "it", "do")

    private val YES_REPLIES = setOf(
        "yes", "yeah", "yep", "yup", "ya", "yah", "yas", "yess", "yesh",
        // What "call" comes out as.
        "kal", "kol", "cal", "col", "cole", "coal", "cool", "caul", "carl",
        // Nepali.
        "ho", "hajur", "huncha", "hunchha", "haan", "han", "hus"
    )

    /** Yes to "did you mean Mamu?", but not to "say call to phone them". */
    private val LOOSE_YES = setOf("ok", "okay", "sure", "correct")

    private val NO_REPLIES = setOf(
        "no", "nope", "nah", "not", "dont", "don't", "cancel", "stop", "wrong", "hoina", "hoena", "chaina", "pardaina"
    )

    /**
     * A yes or no to "did you mean Mamu?" or "say call to phone them", from
     * any of the recognizer's guesses. Short words are what it hears worst
     * ("yes" as "yas", "call" as "kal"), so the usual mishearings count, and
     * so does Nepali ("ho", "hajur"). Null when it's neither.
     *
     * @param strict only "yes" and "call" words: after a help message, "I'm
     *   okay" must not phone anyone.
     * @param name who Netra asked about: "yes, Mamu" and "call Mamu" are a yes
     *   to Mamu, but "call Mamu" is never a yes to Arjun Mama.
     */
    fun confirmReply(candidates: List<String>, strict: Boolean = false, name: String? = null): Boolean? {
        val isName = nameMatcher(name)
        for (candidate in candidates.take(MAX_REPLY_GUESSES)) {
            val words = IntentRouter.tokenize(candidate)
            if (words.isEmpty() || words.size > MAX_REPLY_WORDS) continue
            if (words.any { it in NO_REPLIES }) return false
            val yes = YES_REPLIES + VERBS + (if (strict) emptySet() else LOOSE_YES)
            // The whole reply must be a yes: "call Mamu" in answer to "did you
            // mean Arjun Mama?" is a new request, not a yes to Arjun.
            if (words.all { it in yes || it in REPLY_FILLER || isName(it) } && words.any { it in yes }) return true
        }
        return null
    }

    /**
     * Only the name Netra asked about: the user repeating it, or the end of
     * Netra's own question heard back. Never taken as a yes.
     */
    fun isOnlyName(candidates: List<String>, name: String): Boolean {
        val words = IntentRouter.tokenize(candidates.firstOrNull() ?: return false)
        val isName = nameMatcher(name)
        return words.isNotEmpty() && words.all { isName(it) || it in REPLY_FILLER }
    }

    private fun nameMatcher(name: String?): (String) -> Boolean {
        val keys = name?.let { ContactMatcher.nameTokens(it) }.orEmpty().map(Gazetteer::phoneticKey)
        return { word ->
            val key = Gazetteer.phoneticKey(word)
            keys.any { it == key || (key.length >= 3 && Gazetteer.jaroWinkler(it, key) >= NAME_REPLY_MATCH) }
        }
    }

    /**
     * @param afterHelp true just after a help message, when Netra has asked
     *   "say call to phone them", so a plain "yes" or "call them" is enough.
     */
    fun parse(candidates: List<String>, afterHelp: Boolean = false): CallCommand? {
        // "Say call to phone them": a plain "yes", "kal" or "ho" will do.
        if (afterHelp && confirmReply(candidates, strict = true) == true) return CallCommand.EmergencyContact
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
