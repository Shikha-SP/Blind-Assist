package io.github.shikhasp.netra.feature.voice

import io.github.shikhasp.netra.core.device.PhoneAnswers
import io.github.shikhasp.netra.feature.nearby.NearbyCategories
import java.util.Locale
import kotlin.math.min

/**
 * Everything the user can ask Netra to do.
 *
 * This is deliberately wider than the old [io.github.shikhasp.netra.feature.assistant.AssistantAction]
 * set: most of the "it doesn't understand me" complaints were things the app had
 * no intent for at all (where am I, how much further, say that again, talk
 * faster) rather than things it understood badly.
 */
enum class VoiceIntent {
    NAVIGATE,
    CONFIRM_YES,
    CONFIRM_NO,
    STOP_NAVIGATION,
    HOME,
    WHATS_AROUND_ME,
    SETTINGS,

    /** Re-read the option list. */
    REPEAT_MENU,

    /** Say the previous utterance again. */
    REPEAT_LAST,

    /** "Where am I?" — answered from the last known address. */
    WHERE_AM_I,

    /** "How much further?" — answered from route state. */
    HOW_FAR,

    /** "Which way now?" — re-reads the current step. */
    NEXT_TURN,

    TIME,
    DATE,

    SPEAK_FASTER,
    SPEAK_SLOWER,

    /** "Speak at 100 percent" — [RoutedIntent.number] holds the percentage. */
    SET_RATE,

    /** Step to the next installed text-to-speech voice. */
    CHANGE_VOICE,

    /** "Shorter answers", "more detailed answers": [RoutedIntent.destination] is SHORT, NORMAL or DETAILED. */
    ANSWER_LENGTH,

    /** A general question for the language model. */
    ASK,

    /** Greetings, thanks, "who are you": [RoutedIntent.reply] is the answer. */
    CHAT,

    /** "I need help": text the emergency contact. */
    EMERGENCY,

    /** "Is there a pharmacy near me?": [RoutedIntent.destination] holds the kind of place. */
    FIND_NEARBY,

    /** Battery, internet or location: [RoutedIntent.destination] holds which. */
    PHONE_STATUS,

    /** "Will it rain today?" */
    WEATHER,

    /** "Start a new conversation": clears Ask Netra and what Gemini remembers. */
    NEW_CONVERSATION,

    /** Phone someone in the user's contacts, or the emergency contact. */
    CALL_CONTACT,

    /** "What's nearby?": the closest named places, with distance and direction. */
    NEARBY_LANDMARKS,

    /** "Save this place as home". [RoutedIntent.destination] is the name, if one was said. */
    SAVE_PLACE,

    /** "What places have I saved?" */
    SAVED_PLACES,

    /** "Delete the saved place home". [RoutedIntent.destination] is the name. */
    DELETE_SAVED_PLACE,

    /** "What note is this?": the Money screen, which reads banknotes with the camera. */
    MONEY,

    /** "What is Netra Plus?", "subscribe": explains Plus and offers it. */
    NETRA_PLUS,

    /** "How many questions do I have left?" */
    PLUS_STATUS,

    /** "How is Netra Plus different?": what changes with Plus and what doesn't. */
    PLUS_DIFFERENCE,

    /** "Cancel Netra Plus." */
    CANCEL_PLUS,

    /** "Learn my voice", "record my voice again": set up "only answer my voice". */
    OWNER_VOICE_SETUP,

    /** "Only answer my voice": turn the check on, setting it up first if needed. */
    OWNER_VOICE_ON,

    /** "Answer everyone", "stop checking my voice". */
    OWNER_VOICE_OFF,

    /** "Do you ignore other people's voices?": whether the check is on. */
    OWNER_VOICE_STATUS,

    /** Nothing matched confidently. */
    UNKNOWN,
}

/** What the app is waiting for, which changes how short replies are read. */
enum class Awaiting { NOTHING, DESTINATION, CONFIRM_DESTINATION, QUESTION, PLACE_NAME }

/** App state the router needs to disambiguate short or generic utterances. */
data class RouterContext(
    val awaiting: Awaiting = Awaiting.NOTHING,
    val isNavigating: Boolean = false,
    val pendingDestination: String? = null,
    /** Names of the user's saved places, lower case, so "take me home" can mean the saved one. */
    val savedPlaces: Set<String> = emptySet(),
)

/**
 * A routing decision.
 *
 * [confidence] is what lets the app stay fast: anything at or above
 * [IntentRouter.ACT_THRESHOLD] is acted on immediately (microseconds), and only
 * genuinely ambiguous speech is worth paying the on-device LLM's multi-second
 * round trip for.
 */
data class RoutedIntent(
    val intent: VoiceIntent,
    val destination: String? = null,
    val question: String? = null,
    val confidence: Float = 0f,
    /** The candidate transcription this decision came from. */
    val transcript: String = "",
    /** A number the command carries, e.g. the percentage for [VoiceIntent.SET_RATE]. */
    val number: Int? = null,
    /** What to say back, for [VoiceIntent.CHAT]. */
    val reply: String? = null,
)

/**
 * Deterministic, context-aware intent matching.
 *
 * Pure Kotlin with no Android dependencies so the whole table is unit-testable
 * on the JVM. Matching is token-based rather than substring-based: the old
 * router used `String.contains`, so "what **can** you do" matched the "what can"
 * entry for WHATS_AROUND_ME and opened the camera.
 */
object IntentRouter {

    /** Act on anything at least this confident without consulting the LLM. */
    const val ACT_THRESHOLD = 0.6f

    // ── Public API ───────────────────────────────────────────────────────────

    /**
     * Routes a single transcription.
     */
    fun route(utterance: String, ctx: RouterContext = RouterContext()): RoutedIntent {
        val raw = utterance.trim()
        if (raw.isBlank()) return RoutedIntent(VoiceIntent.UNKNOWN, transcript = raw)

        val tokens = tokenize(raw)
        if (tokens.isEmpty()) return RoutedIntent(VoiceIntent.UNKNOWN, transcript = raw)

        // "Main menu" and "stop" must work from anywhere, including mid-prompt,
        // or the user can get stuck inside a loop they cannot talk their way out of.
        escapeHatch(tokens, ctx)?.let { return it.copy(transcript = raw) }

        // "What should I call this place?": whatever is said is the name.
        if (ctx.awaiting == Awaiting.PLACE_NAME) {
            return RoutedIntent(VoiceIntent.SAVE_PLACE, destination = nameAfterLeadIn(raw), confidence = 0.95f, transcript = raw)
        }

        // Asking for help works from anywhere. "Help me" alone still reads the
        // menu; these are unmistakable, and Netra counts down before sending.
        if (matches(tokens, EMERGENCY_PHRASES)) {
            return RoutedIntent(VoiceIntent.EMERGENCY, confidence = 1f, transcript = raw)
        }

        // "What is Netra Plus?", "cancel my subscription". Before the
        // question rules, which would send them to Gemini.
        if (ctx.awaiting != Awaiting.DESTINATION) {
            plusRequest(tokens)?.let { return it.copy(transcript = raw) }
            ownerVoiceRequest(tokens)?.let { return it.copy(transcript = raw) }
        }

        // "Save this place as home", "delete the saved place office". Early,
        // since "save my location" would otherwise be a question about location.
        if (ctx.awaiting != Awaiting.CONFIRM_DESTINATION) {
            savedPlaceCommand(raw, tokens)?.let { return it.copy(transcript = raw) }
        }

        // Voice settings work from anywhere too, including the Ask screen:
        // "can you speak in 100 percent" was answered with an encyclopedia
        // entry about percentages.
        if (ctx.awaiting != Awaiting.DESTINATION) {
            voiceSetting(tokens)?.let { return it.copy(transcript = raw) }
        }

        // "Is there a pharmacy near me?", "nearest ATM". Before navigation, so
        // "take me to the nearest pharmacy" finds the nearest one first.
        if (ctx.awaiting != Awaiting.CONFIRM_DESTINATION && NearbyCategories.isNearbyRequest(raw)) {
            NearbyCategories.match(raw)?.let {
                return RoutedIntent(VoiceIntent.FIND_NEARBY, destination = it.key, confidence = 0.95f, transcript = raw)
            }
        }

        if (ctx.awaiting != Awaiting.CONFIRM_DESTINATION && matches(tokens, NEW_CONVERSATION_PHRASES)) {
            return RoutedIntent(VoiceIntent.NEW_CONVERSATION, confidence = 0.95f, transcript = raw)
        }

        // "How much battery do I have?", "am I online?": answered from the phone.
        if (ctx.awaiting != Awaiting.CONFIRM_DESTINATION && ctx.awaiting != Awaiting.DESTINATION) {
            PhoneAnswers.match(tokens)?.let {
                return RoutedIntent(VoiceIntent.PHONE_STATUS, destination = it.name, confidence = 0.95f, transcript = raw)
            }
            if (matches(tokens, WEATHER_PHRASES)) {
                return RoutedIntent(VoiceIntent.WEATHER, confidence = 0.95f, transcript = raw)
            }
        }

        // "Hello", "thank you", "who are you". Not while a yes or no is
        // expected, where "thanks" may well mean yes.
        if (ctx.awaiting != Awaiting.CONFIRM_DESTINATION) {
            SmallTalk.reply(raw)?.let {
                return RoutedIntent(VoiceIntent.CHAT, reply = it, confidence = 0.95f, transcript = raw)
            }
        }

        when (ctx.awaiting) {
            Awaiting.CONFIRM_DESTINATION -> {
                confirmReply(tokens)?.let { return it.copy(transcript = raw) }
                correctionReply(tokens)?.let { return it.copy(transcript = raw) }
            }

            Awaiting.DESTINATION -> {
                // Anything that is not an escape hatch is the place name.
                val place = extractDestination(raw)
                if (place.isNotBlank()) {
                    return RoutedIntent(
                        VoiceIntent.NAVIGATE,
                        destination = place,
                        confidence = 0.9f,
                        transcript = raw
                    )
                }
            }

            // Scored so that, among the recognizer's alternatives, a complete
            // question beats a fragment: the phone once ranked "watch what is
            // an" above "what is an apple", and the fragment was answered.
            Awaiting.QUESTION -> return RoutedIntent(
                VoiceIntent.ASK,
                question = raw,
                confidence = when {
                    QuestionParser.definitionTopic(raw) != null -> 0.97f
                    tokens[0] in CLEAR_QUESTION_OPENERS -> 0.93f
                    else -> 0.9f
                },
                transcript = raw
            )

            Awaiting.NOTHING, Awaiting.PLACE_NAME -> Unit
        }

        // Explicit navigation request carrying a place: "take me to Thamel".
        navigationWithPlace(raw, tokens)?.let { return it.copy(transcript = raw) }

        // "What note is this?", "kati ko note ho": read money with the camera.
        moneyRequest(tokens)?.let { return it.copy(transcript = raw) }

        tableMatch(tokens, ctx)?.let { return it.copy(transcript = raw) }

        // Question-shaped but unmatched: answer it rather than telling the user
        // it was not understood. One opening with a question word ("what is an
        // apple") is unmistakably a question and is acted on straight away;
        // it used to score below the threshold, so it first sat through a
        // four-to-eight-second model call only to be routed to ASK anyway.
        if (tokens[0] in CLEAR_QUESTION_OPENERS && tokens.size >= 2) {
            return RoutedIntent(VoiceIntent.ASK, question = raw, confidence = 0.75f, transcript = raw)
        }
        if (looksLikeQuestion(tokens)) {
            return RoutedIntent(VoiceIntent.ASK, question = raw, confidence = 0.55f, transcript = raw)
        }

        return RoutedIntent(VoiceIntent.UNKNOWN, transcript = raw)
    }

    /**
     * Routes every candidate a speech recognizer returned and keeps the most
     * confident reading.
     *
     * Android hands back up to ten alternatives ranked by acoustic score, and
     * for accented English the intended phrase is very often not the first one.
     * The old code looked at `matches[0]` and threw the rest away.
     */
    fun routeBest(candidates: List<String>, ctx: RouterContext = RouterContext()): RoutedIntent {
        if (candidates.isEmpty()) return RoutedIntent(VoiceIntent.UNKNOWN)
        var best = route(candidates.first(), ctx)
        if (best.confidence >= 0.99f) return best
        for (candidate in candidates.drop(1)) {
            val routed = route(candidate, ctx)
            // Strictly greater, so an equally good later candidate never displaces
            // the acoustically preferred one.
            if (routed.confidence > best.confidence) best = routed
            if (best.confidence >= 0.99f) break
        }
        return best
    }

    // ── Matching stages ──────────────────────────────────────────────────────

    /** Commands that must win regardless of what the app is waiting for. */
    private fun escapeHatch(tokens: List<String>, ctx: RouterContext): RoutedIntent? {
        // "Take me home" walks to the saved home, once there is one; before
        // that it has always meant the main menu.
        if ("home" in ctx.savedPlaces && matches(tokens, HOME_ROUTE_PHRASES)) {
            return RoutedIntent(VoiceIntent.NAVIGATE, destination = "home", confidence = 1f)
        }
        if (matches(tokens, HOME_PHRASES)) {
            return RoutedIntent(VoiceIntent.HOME, confidence = 1f)
        }
        if (matches(tokens, STOP_PHRASES)) {
            return RoutedIntent(
                if (ctx.isNavigating) VoiceIntent.STOP_NAVIGATION else VoiceIntent.HOME,
                confidence = 1f
            )
        }
        // A bare "stop"/"cancel" only means "end the route" while one is running;
        // at the menu it is far more likely to mean "go back".
        if (tokens.size == 1 && tokens[0] in BARE_STOP_WORDS) {
            return RoutedIntent(
                if (ctx.isNavigating) VoiceIntent.STOP_NAVIGATION else VoiceIntent.HOME,
                confidence = 0.9f
            )
        }
        return null
    }

    /**
     * "Speak at 150 percent", "set the speed to 80", "normal speed", "use the
     * phone voice". A number only counts next to a speech word, so "what is
     * 100 percent of 20" stays a question.
     */
    private fun voiceSetting(tokens: List<String>): RoutedIntent? {
        val aboutSpeech = tokens.any { it in SPEECH_WORDS }
        if (aboutSpeech) {
            spokenPercent(tokens)?.let { pct ->
                return RoutedIntent(VoiceIntent.SET_RATE, number = pct, confidence = 0.95f)
            }
        }
        if (matches(tokens, NORMAL_SPEED_PHRASES)) {
            return RoutedIntent(VoiceIntent.SET_RATE, number = 100, confidence = 0.95f)
        }
        if (matches(tokens, CHANGE_VOICE_PHRASES)) return RoutedIntent(VoiceIntent.CHANGE_VOICE, confidence = 0.95f)
        val length = when {
            matches(tokens, SHORT_ANSWER_PHRASES) -> "SHORT"
            matches(tokens, LONG_ANSWER_PHRASES) -> "DETAILED"
            matches(tokens, NORMAL_ANSWER_PHRASES) -> "NORMAL"
            else -> return null
        }
        return RoutedIntent(VoiceIntent.ANSWER_LENGTH, destination = length, confidence = 0.95f)
    }

    /** A speech-rate percentage, as digits ("100") or words ("hundred", "one fifty"). */
    private fun spokenPercent(tokens: List<String>): Int? {
        tokens.firstNotNullOfOrNull { it.toIntOrNull() }
            ?.takeIf { it in 30..300 }
            ?.let { return it }
        val i = tokens.indexOf("hundred")
        if (i >= 0) {
            val before = tokens.getOrNull(i - 1)?.let { WORD_NUMBERS[it] }
            val after = tokens.getOrNull(i + 1)?.let { if (it == "and") tokens.getOrNull(i + 2) else it }
                ?.let { WORD_NUMBERS[it] } ?: 0
            return (before ?: 1) * 100 + after
        }
        // "one fifty", "one twenty"
        for (j in 0 until tokens.size - 1) {
            if (tokens[j] == "one") WORD_NUMBERS[tokens[j + 1]]?.takeIf { it >= 10 }?.let { return 100 + it }
        }
        // "eighty percent"
        if ("percent" in tokens) {
            tokens.firstNotNullOfOrNull { WORD_NUMBERS[it] }?.takeIf { it in 30..99 }?.let { return it }
        }
        return null
    }

    /** True for a short yes, false for a short no ("no thanks"), null for anything else. */
    fun yesOrNo(raw: String): Boolean? = when (confirmReply(tokenize(raw))?.intent) {
        VoiceIntent.CONFIRM_YES -> true
        VoiceIntent.CONFIRM_NO -> false
        else -> null
    }

    private fun confirmReply(tokens: List<String>): RoutedIntent? {
        // Only short replies are treated as bare confirmations; "no, take me to
        // Baneshwor instead" has to stay a new destination.
        if (tokens.size > 3) return null
        if (tokens.any { it in NO_WORDS }) return RoutedIntent(VoiceIntent.CONFIRM_NO, confidence = 1f)
        if (tokens.any { it in YES_WORDS }) return RoutedIntent(VoiceIntent.CONFIRM_YES, confidence = 1f)
        return null
    }

    /**
     * "No, I meant Balaju Bhatbhateni": while Netra is asking to confirm a
     * place, a no followed by the right name is a new destination.
     */
    private fun correctionReply(tokens: List<String>): RoutedIntent? {
        if (tokens.firstOrNull() !in NO_WORDS) return null
        val rest = tokens.drop(1).dropWhile { it in NO_WORDS || it in DISCOURSE_WORDS }
        val lead = CORRECTION_LEAD_INS.filter { startsWithPhrase(rest, it) }.maxByOrNull { it.size } ?: return null
        val place = extractDestination("take me to " + rest.drop(lead.size).joinToString(" "))
        if (place.isBlank()) return null
        return RoutedIntent(VoiceIntent.NAVIGATE, destination = place, confidence = 0.95f)
    }

    /**
     * "Save this place as home", "remember this location", "what places have
     * I saved", "delete the saved place called office".
     */
    private fun savedPlaceCommand(raw: String, tokens: List<String>): RoutedIntent? {
        val head = tokens.dropWhile { it in DISCOURSE_WORDS || it in POLITE_LEAD }
        val verb = head.firstOrNull() ?: return null
        val rest = head.drop(1)
        if (verb in SAVE_VERBS && rest.any { it in HERE_WORDS }) {
            // "as home", "called Ram's gate": the name is said after these.
            val name = NAME_AFTER.find(raw)?.groupValues?.get(1)
            return RoutedIntent(VoiceIntent.SAVE_PLACE, destination = name, confidence = 0.95f)
        }
        if (verb in DELETE_VERBS && rest.any { it == "place" || it == "places" || it == "saved" }) {
            val name = rest.filter { it !in DELETE_FILLER }.joinToString(" ").ifBlank { null }
            return RoutedIntent(VoiceIntent.DELETE_SAVED_PLACE, destination = name, confidence = 0.95f)
        }
        if (matches(tokens, SAVED_PLACES_PHRASES)) {
            return RoutedIntent(VoiceIntent.SAVED_PLACES, confidence = 0.95f)
        }
        return null
    }

    /**
     * "What note is this?", "check my money", or just "money". A bare money
     * word only counts in a very short command, so "what currency do they use
     * in Japan" stays a question.
     */
    private fun moneyRequest(tokens: List<String>): RoutedIntent? {
        val bare = tokens.size <= 2 && tokens.any { it in MONEY_WORDS }
        if (!bare && !matches(tokens, MONEY_PHRASES)) return null
        return RoutedIntent(VoiceIntent.MONEY, confidence = 0.95f)
    }

    private fun plusRequest(tokens: List<String>): RoutedIntent? {
        val intent = when {
            matches(tokens, CANCEL_PLUS_PHRASES) -> VoiceIntent.CANCEL_PLUS
            matches(tokens, PLUS_STATUS_PHRASES) -> VoiceIntent.PLUS_STATUS
            matches(tokens, PLUS_DIFFERENCE_PHRASES) -> VoiceIntent.PLUS_DIFFERENCE
            matches(tokens, NETRA_PLUS_PHRASES) -> VoiceIntent.NETRA_PLUS
            else -> return null
        }
        return RoutedIntent(intent, confidence = 0.95f)
    }

    private fun ownerVoiceRequest(tokens: List<String>): RoutedIntent? {
        val intent = when {
            asksAboutOwnerVoice(tokens) -> VoiceIntent.OWNER_VOICE_STATUS
            matches(tokens, OWNER_VOICE_OFF_PHRASES) -> VoiceIntent.OWNER_VOICE_OFF
            matches(tokens, OWNER_VOICE_SETUP_PHRASES) -> VoiceIntent.OWNER_VOICE_SETUP
            matches(tokens, OWNER_VOICE_ON_PHRASES) -> VoiceIntent.OWNER_VOICE_ON
            else -> return null
        }
        return RoutedIntent(intent, confidence = 0.95f)
    }

    /**
     * A question about the voice check rather than an order: "do you ignore
     * other voices?", "will you answer other people?", "do you know my voice?".
     */
    private fun asksAboutOwnerVoice(tokens: List<String>): Boolean {
        if (tokens.size < 3 || tokens[0] !in QUESTION_STARTS || "you" !in tokens) return false
        val voice = "voice" in tokens || "voices" in tokens
        val others = tokens.any { it in OTHER_PEOPLE }
        val onlyMe = "only" in tokens && ("me" in tokens || "my" in tokens)
        val checking = tokens.any { it in VOICE_CHECK_VERBS }
        return (voice || others || onlyMe) && (checking || voice)
    }

    /**
     * Whether [text] asks for help, like "help I need emergency". Such a
     * request is never held back by the owner-voice check.
     */
    fun isEmergency(text: String): Boolean = matches(tokenize(text), EMERGENCY_PHRASES)

    /** "Call it home", "it's the office" in answer to "what should I call this place?". */
    private fun nameAfterLeadIn(raw: String): String = NAME_LEAD_IN.replace(raw.trim(), "")

    /** "take me to X", "how do I get to X", "directions to X". */
    private fun navigationWithPlace(raw: String, tokens: List<String>): RoutedIntent? {
        // "no, take me to Kalanki instead" is a new destination, not a bare no,
        // so a leading rejection is stripped before looking for the lead-in.
        val head = tokens.dropWhile { it in NO_WORDS || it in DISCOURSE_WORDS }
        val lead = NAV_LEAD_INS.firstOrNull { startsWithPhrase(head, it) } ?: return null
        val place = extractDestination(raw)
        if (place.isBlank()) {
            // "navigate" on its own: the caller will ask where to.
            return RoutedIntent(VoiceIntent.NAVIGATE, confidence = 1f)
        }
        // A lead-in of two or more words ("take me to") is unambiguous; a single
        // word ("find") could be part of a question, so trust it a little less.
        return RoutedIntent(
            VoiceIntent.NAVIGATE,
            destination = place,
            confidence = if (lead.size >= 2) 1f else 0.75f
        )
    }

    private fun tableMatch(tokens: List<String>, ctx: RouterContext): RoutedIntent? {
        for ((intent, phrases) in TABLE) {
            if (!matches(tokens, phrases)) continue
            val resolved = when {
                // Route questions only make sense while one is running.
                intent == VoiceIntent.HOW_FAR && !ctx.isNavigating -> VoiceIntent.ASK

                intent == VoiceIntent.NEXT_TURN && !ctx.isNavigating -> VoiceIntent.ASK

                else -> intent
            }
            val confidence = if (resolved == VoiceIntent.ASK && resolved != intent) 0.6f else 0.95f
            return RoutedIntent(
                resolved,
                question = if (resolved == VoiceIntent.ASK) tokens.joinToString(" ") else null,
                confidence = confidence
            )
        }

        // Menu selection by number, e.g. "two" or "option 3".
        numberChoice(tokens)?.let { return it }
        return null
    }

    private fun numberChoice(tokens: List<String>): RoutedIntent? {
        // Only accept a bare number, or "option N" / "number N" — otherwise the
        // homophones ("to", "for") swallow ordinary sentences.
        val digit = when {
            tokens.size == 1 -> NUMBER_WORDS[tokens[0]]

            tokens.size == 2 && tokens[0] in CHOICE_PREFIXES ->
                NUMBER_WORDS[tokens[1]] ?: HOMOPHONE_NUMBERS[tokens[1]]

            else -> null
        } ?: return null

        val intent = when (digit) {
            1 -> VoiceIntent.NAVIGATE
            2 -> VoiceIntent.WHATS_AROUND_ME
            3 -> VoiceIntent.ASK
            4 -> VoiceIntent.SETTINGS
            else -> return null
        }
        return RoutedIntent(intent, confidence = 0.9f)
    }

    private fun looksLikeQuestion(tokens: List<String>): Boolean = tokens.isNotEmpty() && (tokens[0] in QUESTION_OPENERS || tokens.size >= 4)

    // ── Destination extraction ───────────────────────────────────────────────

    /**
     * Pulls the place name out of an utterance, dropping lead-ins and politeness.
     */
    fun extractDestination(raw: String): String {
        var tokens = tokenize(raw)
        tokens = tokens.dropWhile { it in NO_WORDS || it in DISCOURSE_WORDS }

        // Strip the longest matching lead-in ("how do i get to" before "get to").
        val lead = NAV_LEAD_INS
            .filter { startsWithPhrase(tokens, it) }
            .maxByOrNull { it.size }
        if (lead != null) tokens = tokens.drop(lead.size)

        tokens = tokens.dropWhile { it in FILLER_WORDS }
        tokens = tokens.dropLastWhile { it in TRAILING_WORDS }

        if (tokens.isEmpty()) return ""
        return correctPlace(tokens.joinToString(" "))
    }

    /**
     * Repairs the place names the recognizer reliably mangles.
     *
     * Exact aliases first, then a fuzzy pass so near-misses the alias list does
     * not enumerate ("thamell", "baneshwar") still land on the right place.
     */
    fun correctPlace(name: String): String {
        val cleaned = name.lowercase(Locale.ROOT).trim()
        if (cleaned.isEmpty()) return ""

        PLACE_ALIASES[cleaned]?.let { return it }

        // Alias hit on part of a longer phrase, e.g. "tamil chowk".
        // Matching is exact here: a fuzzy hit would rewrite the alias *inside*
        // the spoken word, turning "thamell" into "Thamell" instead of "Thamel".
        val cleanedTokens = tokenize(cleaned)
        for ((alias, canonical) in PLACE_ALIASES) {
            if (containsPhrase(cleanedTokens, alias.split(" "), exact = true)) {
                return cleaned.replace(alias, canonical.lowercase(Locale.ROOT))
                    .split(" ")
                    .joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
            }
        }

        // Fuzzy single-token repair, for one-word place names only. Kept strict:
        // "Bhaktapur" and "Basantapur" are both real places three edits apart, so
        // a loose budget silently sends the user to the wrong town.
        if (!cleaned.contains(" ")) {
            val hit = PLACE_ALIASES.entries
                .filter { !it.key.contains(" ") }
                .map { it to levenshtein(cleaned, it.key) }
                .filter { (entry, distance) ->
                    distance <= MAX_PLACE_EDITS && distance * 4 <= entry.key.length
                }
                .minByOrNull { it.second }
            if (hit != null) return hit.first.value
        }

        return name.trim().split(" ").joinToString(" ") { word ->
            word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
        }
    }

    /**
     * Edit budget for repairing a misheard place name. Paired with a length
     * ratio check, so only a genuine near-miss is corrected.
     */
    private const val MAX_PLACE_EDITS = 2

    // ── Text utilities ───────────────────────────────────────────────────────

    /** Lowercases, expands contractions and splits into comparable word tokens. */
    fun tokenize(raw: String): List<String> {
        val lowered = raw.lowercase(Locale.ROOT)
        val expanded = CONTRACTIONS.entries.fold(lowered) { acc, (from, to) ->
            acc.replace(from, to)
        }
        return expanded
            .replace(Regex("[^a-z0-9 ]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
    }

    /** True when any phrase appears as a run of whole words inside [tokens]. */
    private fun matches(tokens: List<String>, phrases: List<List<String>>): Boolean = phrases.any { containsPhrase(tokens, it) }

    private fun containsPhrase(
        tokens: List<String>,
        phrase: List<String>,
        exact: Boolean = false,
    ): Boolean {
        if (phrase.isEmpty() || phrase.size > tokens.size) return false
        outer@ for (start in 0..tokens.size - phrase.size) {
            for (i in phrase.indices) {
                val token = tokens[start + i]
                val ok = if (exact) token == phrase[i] else wordsMatch(token, phrase[i])
                if (!ok) continue@outer
            }
            return true
        }
        return false
    }

    private fun startsWithPhrase(tokens: List<String>, phrase: List<String>): Boolean {
        if (phrase.size > tokens.size) return false
        return phrase.indices.all { wordsMatch(tokens[it], phrase[it]) }
    }

    /** Exact match, or a near-miss for words long enough to be worth fuzzing. */
    private fun wordsMatch(spoken: String, expected: String): Boolean {
        if (spoken == expected) return true
        if (expected.length < 5) return false
        if (kotlin.math.abs(spoken.length - expected.length) > 2) return false
        return levenshtein(spoken, expected) <= 1
    }

    /** Standard edit distance, two rolling rows. */
    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val substitution = previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = min(min(current[j - 1] + 1, previous[j] + 1), substitution)
            }
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length]
    }

    // ── Tables ───────────────────────────────────────────────────────────────

    private fun phrases(vararg items: String): List<List<String>> = items.map { it.split(" ") }

    private val HOME_ROUTE_PHRASES = phrases(
        "take me home", "go home", "go back home", "walk me home", "navigate home", "directions home",
        "way home", "get home", "head home", "guide me home"
    )

    private val POLITE_LEAD = setOf("please", "can", "could", "you", "netra", "hey", "i", "want", "to", "would", "like")
    private val SAVE_VERBS = setOf("save", "remember", "mark", "bookmark", "store", "add")
    private val HERE_WORDS = setOf("this", "here", "place", "location", "spot", "position", "where")
    private val DELETE_VERBS = setOf("delete", "remove", "forget", "erase")
    private val DELETE_FILLER = setOf(
        "the", "my", "a", "saved", "place", "places", "called", "named", "from", "location", "please", "list", "of"
    )
    private val NAME_AFTER = Regex("""(?i)\b(?:as|called|named)\s+(.+)$""")
    private val NAME_LEAD_IN = Regex("""(?i)^(?:(?:please\s+)?(?:call|name|save)\s+it(?:\s+as)?|it\s+is|it's|its|this\s+is)\s+""")
    private val SAVED_PLACES_PHRASES = phrases(
        "saved places",
        "my places",
        "places i saved",
        "places have i saved",
        "places did i save",
        "list my places",
        "saved locations",
        "my saved locations"
    )

    private val SHORT_ANSWER_PHRASES = phrases(
        "shorter answers", "short answers", "shorter answer", "answer shorter", "keep it short",
        "keep answers short", "be brief", "briefer answers", "less detail"
    )
    private val LONG_ANSWER_PHRASES = phrases(
        "longer answers",
        "long answers",
        "longer answer",
        "detailed answers",
        "more detailed answers",
        "answers in more detail",
        "answer in more detail",
        "more detail in answers"
    )
    private val NORMAL_ANSWER_PHRASES = phrases(
        "normal answers",
        "normal length answers",
        "medium answers"
    )

    private val CANCEL_PLUS_PHRASES = phrases(
        "cancel netra plus", "cancel plus", "cancel my subscription", "cancel the subscription",
        "cancel subscription", "unsubscribe", "stop netra plus", "stop my subscription",
        "end my subscription"
    )
    private val PLUS_STATUS_PHRASES = phrases(
        "questions left", "answers left", "questions do i have", "answers do i have",
        "how many questions", "how many answers", "do i have netra plus", "do i have plus",
        "am i subscribed", "my subscription", "when does netra plus end", "when does my plus end"
    )
    private val PLUS_DIFFERENCE_PHRASES = phrases(
        "plus different",
        "difference between free and plus",
        "difference with plus",
        "difference with netra plus",
        "what do i get with plus",
        "what do i get with netra plus",
        "what does netra plus give",
        "what does plus give",
        "is netra plus worth",
        "is plus worth",
        "free and plus",
        "free or plus",
        "what is free"
    )
    private val NETRA_PLUS_PHRASES = phrases(
        "netra plus", "nitra plus", "netra premium", "get plus", "buy plus", "subscribe",
        "subscription", "upgrade netra", "premium version", "unlimited answers",
        "unlimited questions"
    )

    private val QUESTION_STARTS = setOf("do", "does", "are", "will", "would", "can", "is", "did")
    private val OTHER_PEOPLE = setOf("others", "other", "anyone", "anybody", "everyone", "everybody", "strangers")
    private val VOICE_CHECK_VERBS = setOf("ignore", "listen", "answer", "respond", "follow", "obey")

    private val OWNER_VOICE_SETUP_PHRASES = phrases(
        "learn my voice",
        "record my voice",
        "set up my voice",
        "setup my voice",
        "save my voice",
        "remember my voice",
        "teach you my voice",
        "change my voice print",
        "my voice again"
    )
    private val OWNER_VOICE_ON_PHRASES = phrases(
        "only answer my voice",
        "only answer me",
        "only listen to me",
        "only listen to my voice",
        "only respond to me",
        "only my voice",
        "check my voice",
        "recognise my voice",
        "recognize my voice"
    )
    private val OWNER_VOICE_OFF_PHRASES = phrases(
        "answer everyone",
        "listen to everyone",
        "anyone can talk",
        "stop checking my voice",
        "do not check my voice",
        "forget my voice",
        "turn off voice check",
        "turn off my voice check"
    )

    private val MONEY_WORDS = setOf(
        "money", "currency", "cash", "note", "notes", "banknote", "banknotes", "rupee", "rupees",
        "paisa"
    )
    private val MONEY_PHRASES = phrases(
        "what note is this", "which note is this", "what note is it", "which note is it",
        "what is this note", "how much is this note", "how much is the note",
        "how much is this money", "how much money is this", "how much money is it",
        "check this note", "check the note", "check my money", "check money", "check the money",
        "read this note", "read the note", "read money", "read my money", "read the money",
        "identify money", "identify this note", "identify the note", "recognise money",
        "recognize money", "count money", "count my money", "money reader", "rupee note",
        "rupees note",
        // Nepali: "which note is it", "how much money is it".
        "kati ko note", "kun note", "kati paisa"
    )

    private val HOME_PHRASES = phrases(
        "main menu", "home page", "homepage", "home screen", "go home", "take me home",
        "back to the menu", "back to menu", "start over", "main screen", "go back home"
    )

    private val STOP_PHRASES = phrases(
        "stop navigation", "cancel navigation", "end navigation", "stop navigating",
        "stop the route", "cancel the route", "stop guiding", "stop walking",
        "i am here", "i have arrived"
    )

    private val BARE_STOP_WORDS = setOf("stop", "cancel", "quit", "exit", "abort", "back")

    /**
     * Lead-ins that introduce a destination. Ordered longest-first matters only
     * for extraction, which picks the longest match explicitly.
     */
    private val NAV_LEAD_INS = phrases(
        "how do i get to", "how do i get", "i want to go to", "i need to go to",
        "can you take me to", "please take me to", "i want to visit",
        "take me to", "bring me to", "guide me to", "lead me to", "walk me to",
        "navigate to", "directions to", "direction to", "route to", "go to",
        "walk to", "get me to", "head to", "take me", "navigate", "navigation",
        "directions", "find", "where is"
    )

    private val FILLER_WORDS = setOf("the", "a", "an", "to", "please", "um", "uh", "er")
    private val TRAILING_WORDS =
        setOf("please", "now", "thanks", "thank", "you", "instead", "actually")

    /** Conversational filler that can precede a real command. */
    private val DISCOURSE_WORDS =
        setOf("actually", "instead", "rather", "wait", "sorry", "hmm", "well", "ok", "okay")

    /**
     * VoiceIntent table. Order matters: the first entry whose phrase appears wins, so
     * more specific intents are listed before more general ones.
     */
    private val TABLE: List<Pair<VoiceIntent, List<List<String>>>> = listOf(
        VoiceIntent.WHERE_AM_I to phrases(
            "where am i", "where are we", "what is my location", "my location",
            "what street is this", "what street am i on", "where i am",
            "current location", "what place is this", "what is this place"
        ),
        VoiceIntent.HOW_FAR to phrases(
            "how far", "how much further", "how much farther", "how much longer",
            "how long until", "how long till", "are we there yet", "how many minutes",
            "distance remaining", "how close am i", "time remaining"
        ),
        VoiceIntent.NEXT_TURN to phrases(
            "what is next", "next turn", "which way", "which way now", "where do i turn",
            "what do i do now", "say the direction", "what is the next step",
            "repeat the direction", "where to now"
        ),
        // Named places around, from the map. Before the camera's phrases, so
        // "what's around me" lists places rather than opening the camera.
        VoiceIntent.NEARBY_LANDMARKS to phrases(
            "what is around me", "around me", "what is nearby", "what is near me", "what is around here",
            "what is near here", "my surroundings", "describe my surroundings", "nearby places",
            "places nearby", "places near me", "places around me", "nearby landmarks", "landmarks near me",
            "landmarks around me", "landmarks nearby", "what is close by", "what is close to me"
        ),
        VoiceIntent.WHATS_AROUND_ME to phrases(
            "look around",
            "what is in front of me",
            "in front of me",
            "what do you see",
            "describe the scene",
            "what is ahead",
            "is there an obstacle"
        ),
        VoiceIntent.REPEAT_MENU to phrases(
            "what can you do", "what can i say", "what are my options", "the options",
            "read the options", "say the options", "list the options", "the menu",
            "help me", "what are the choices"
        ),
        VoiceIntent.REPEAT_LAST to phrases(
            "say that again",
            "repeat that",
            "what did you say",
            "come again",
            "say it again",
            "pardon",
            "repeat"
        ),
        VoiceIntent.SPEAK_FASTER to phrases(
            "speak faster",
            "talk faster",
            "speed up",
            "too slow",
            "faster please",
            "faster"
        ),
        VoiceIntent.SPEAK_SLOWER to phrases(
            "speak slower",
            "talk slower",
            "slow down",
            "too fast",
            "slower please",
            "slower"
        ),
        VoiceIntent.TIME to phrases(
            "what time is it",
            "what is the time",
            "the time",
            "current time",
            "clock"
        ),
        VoiceIntent.DATE to phrases(
            "what day is it",
            "what is the date",
            "what is today",
            "todays date",
            "what date"
        ),
        VoiceIntent.SETTINGS to phrases(
            "settings",
            "preferences",
            "configure",
            "my preferences",
            "change settings"
        ),
        VoiceIntent.WHATS_AROUND_ME to phrases("camera", "use the camera")
    )

    private val YES_WORDS = setOf(
        "yes", "yeah", "yep", "yup", "ya", "ok", "okay", "sure", "correct", "right",
        "confirm", "confirmed", "start", "go", "proceed", "please", "affirmative",
        "definitely", "absolutely", "alright", "fine"
    )

    private val NEW_CONVERSATION_PHRASES = phrases(
        // Not "start over": that has always meant the main menu.
        "new conversation", "start again", "new chat", "clear the conversation", "clear conversation",
        "clear the chat", "reset the conversation", "forget what we talked about", "forget our conversation",
        "change the topic", "new topic"
    )

    private val WEATHER_PHRASES = phrases(
        "weather", "will it rain", "is it going to rain", "is it raining", "going to rain", "need an umbrella",
        "need my umbrella", "how hot is it", "how cold is it", "is it cold", "is it hot", "temperature outside",
        "what is the temperature", "how warm is it", "rain today", "forecast", "rain tonight", "rain later",
        "rain tomorrow", "what should i wear", "what to wear", "need a jacket", "need a sweater", "need a coat"
    )

    private val EMERGENCY_PHRASES = phrases(
        "emergency",
        "sos",
        "i need help",
        "send help",
        "call for help",
        "get help",
        "help help",
        "i am in danger"
    )

    private val CORRECTION_LEAD_INS = phrases(
        "i meant", "i mean", "meant", "i said", "it is", "it was", "i want", "i wanted", "i want to go to"
    )

    private val NO_WORDS = setOf(
        "no", "nope", "nah", "not", "wrong", "cancel", "incorrect", "negative",
        "nevermind", "different", "else"
    )

    private val QUESTION_OPENERS = setOf(
        "what", "who", "when", "where", "why", "how", "is", "are", "can", "could",
        "do", "does", "did", "should", "would", "will", "tell", "explain"
    )

    private val SPEECH_WORDS = setOf(
        "speak", "speaking", "talk", "talking", "speed", "rate", "read", "reading", "voice"
    )

    private val NORMAL_SPEED_PHRASES = phrases(
        "normal speed",
        "default speed",
        "reset the speed",
        "reset speed",
        "normal speaking speed"
    )

    private val CHANGE_VOICE_PHRASES = phrases(
        "change your voice", "change the voice", "different voice", "another voice", "better voice",
        "next voice", "new voice", "phone voice", "phones voice", "phone s voice", "google voice",
        "samsung voice"
    )

    private val WORD_NUMBERS = mapOf(
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
        "ten" to 10, "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50,
        "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90
    )

    /** Openers that make an utterance a question whatever follows. */
    private val CLEAR_QUESTION_OPENERS = setOf(
        "what", "who", "why", "when", "which", "how", "explain", "define", "tell"
    )

    private val CHOICE_PREFIXES = setOf("option", "number", "choose", "select", "item")

    private val NUMBER_WORDS = mapOf(
        "1" to 1, "one" to 1, "first" to 1,
        "2" to 2, "two" to 2, "second" to 2,
        "3" to 3, "three" to 3, "third" to 3,
        "4" to 4, "four" to 4, "fourth" to 4
    )

    /** Only consulted after an explicit "option"/"number", never on their own. */
    private val HOMOPHONE_NUMBERS = mapOf(
        "won" to 1, "wun" to 1,
        "to" to 2, "too" to 2, "tu" to 2,
        "tree" to 3, "free" to 3, "sri" to 3,
        "for" to 4, "fore" to 4
    )

    private val CONTRACTIONS = mapOf(
        "what's" to "what is", "where's" to "where is", "how's" to "how is",
        "i'm" to "i am", "it's" to "it is", "that's" to "that is",
        "don't" to "do not", "can't" to "can not", "won't" to "will not",
        "let's" to "let us", "we're" to "we are", "you're" to "you are",
        "there's" to "there is", "i've" to "i have", "i'd" to "i would",
        "who's" to "who is", "isn't" to "is not", "aren't" to "are not"
    )

    /**
     * Place names the recognizer mishears, mapped to what OpenStreetMap knows.
     * Kathmandu-weighted because that is the deployment target.
     */
    private val PLACE_ALIASES = mapOf(
        "tamil" to "Thamel", "thamal" to "Thamel", "thammel" to "Thamel",
        "tamel" to "Thamel", "thamel" to "Thamel",
        "durbar mark" to "Durbar Marg", "darbar marg" to "Durbar Marg",
        "durbar marg" to "Durbar Marg", "durbar march" to "Durbar Marg",
        "banes war" to "Baneshwor", "baneswar" to "Baneshwor",
        "baneshwar" to "Baneshwor", "baneshwor" to "Baneshwor",
        "rathna park" to "Ratnapark", "ratna park" to "Ratnapark",
        "ratnapark" to "Ratnapark",
        "swayam bhu" to "Swayambhunath", "swayambhu" to "Swayambhunath",
        "swayambhunath" to "Swayambhunath", "monkey temple" to "Swayambhunath",
        "boudha nath" to "Boudhanath", "bodha" to "Boudhanath",
        "boudha" to "Boudhanath", "boudhanath" to "Boudhanath",
        "new road" to "New Road", "newroad" to "New Road",
        "pashupati nath" to "Pashupatinath", "pashupatinath" to "Pashupatinath",
        "patan durbar square" to "Patan Durbar Square",
        "basantapur" to "Basantapur", "bashantapur" to "Basantapur",
        "koteshwor" to "Koteshwor", "koteshwar" to "Koteshwor",
        "kalanki" to "Kalanki", "balaju" to "Balaju", "chabahil" to "Chabahil",
        "lazimpat" to "Lazimpat", "lajimpat" to "Lazimpat",
        "maharajgunj" to "Maharajgunj", "sinamangal" to "Sinamangal",
        "tribhuvan airport" to "Tribhuvan International Airport",
        "the airport" to "Tribhuvan International Airport"
    )
}
