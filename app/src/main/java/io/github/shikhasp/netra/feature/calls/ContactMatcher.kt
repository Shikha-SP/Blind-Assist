package io.github.shikhasp.netra.feature.calls

import io.github.shikhasp.netra.feature.navigation.Gazetteer
import java.util.Locale

/** Someone Netra can phone. */
data class PhoneContact(val name: String, val number: String)

/** What to do with "call <name>". */
sealed interface CallMatch {
    /** Sure enough to call straight away. */
    data class Call(val contact: PhoneContact) : CallMatch

    /** Close, but ask "did you mean …?" first, best guess first. */
    data class Ask(val choices: List<PhoneContact>) : CallMatch

    /** No one sounds like that. */
    data object NotFound : CallMatch
}

/** A contact's score for what was heard; [exact] when it sounds exactly like their name. */
data class RankedContact(val contact: PhoneContact, val score: Double, val exact: Boolean)

/**
 * Works out which contact the user meant from what the recognizer heard.
 *
 * Every contact is scored with the trained [NameModel]: each run of the heard
 * words is compared with the contact's name, word by word and as a whole,
 * ignoring "dai", "didi" or "sir" when the contact wasn't saved with them and
 * trying relation synonyms ("mom" for a contact saved as "Aama"). The same
 * logic as ml/name_matching/matcher.py, which the thresholds were tuned on.
 */
object ContactMatcher {
    // Words people put around a name: "Biru dai", "Ram sir", "Arjun mama". On
    // their own they say who someone is to you, not which one.
    private val HONORIFICS = setOf(
        "dai", "didi", "bhai", "baini", "bahini", "daju", "dada", "ji", "jee", "sir", "madam",
        "maam", "miss", "mister", "mr", "mrs", "ms", "uncle", "aunty", "auntie", "bro", "sis",
        "mama", "maiju", "kaka", "kaki", "phupu", "fupu", "sanima", "bhinaju", "bhauju"
    )

    // "Mama" is left out: in Nepali it is an uncle, not a mother.
    private val RELATIONS = listOf(
        setOf("mom", "mum", "mummy", "mommy", "mother", "aama", "ama", "amma", "mamu"),
        setOf("dad", "daddy", "papa", "father", "buwa", "buba", "baba", "bua"),
        setOf("brother", "dai", "daju", "dada", "bhai"),
        setOf("sister", "didi", "baini", "bahini"),
        setOf("grandma", "granny", "grandmother", "hajuraama", "hajurama"),
        setOf("grandpa", "grandfather", "hajurbuwa", "hajurba"),
        setOf("wife", "srimati"),
        setOf("husband", "srimaan")
    )

    private const val HONORIFIC_PENALTY = 0.98

    // "Mama" said for "Arjun Mama": which mama?
    private const val HONORIFIC_ONLY_PENALTY = 0.95

    // Low enough that a contact saved under the exact word said ("Mamu") is
    // called rather than asked about when another is saved as "Mummy".
    private const val RELATION_PENALTY = 0.92
    private const val SPAN_PENALTY = 0.1
    private const val MAX_CHOICES = 3

    /**
     * @param alternatives the name as each of the recognizer's guesses heard it,
     *   as words: [["viru"], ["biru"], ["veeru"]].
     */
    fun match(
        alternatives: List<List<String>>,
        contacts: List<PhoneContact>,
        pairScore: (String, String) -> Double = NameModel::probability,
    ): CallMatch = decide(rank(alternatives, contacts, pairScore))

    /** Contacts with their scores, best first, one entry per phone number. */
    fun rank(
        alternatives: List<List<String>>,
        contacts: List<PhoneContact>,
        pairScore: (String, String) -> Double = NameModel::probability,
    ): List<RankedContact> {
        val cache = HashMap<Pair<String, String>, Double>()
        val cached = { heard: String, name: String -> cache.getOrPut(heard to name) { pairScore(heard, name) } }
        return contacts
            .distinctBy { digits(it.number) }
            .map { contact ->
                RankedContact(
                    contact = contact,
                    score = alternatives.maxOf { contactScore(it, contact.name, cached) },
                    exact = alternatives.any { isExact(it, contact.name) }
                )
            }
            .sortedByDescending { it.score }
    }

    fun decide(
        ranked: List<RankedContact>,
        callThreshold: Double = NameModelWeights.CALL_THRESHOLD,
        askThreshold: Double = NameModelWeights.ASK_THRESHOLD,
        margin: Double = NameModelWeights.CALL_MARGIN,
    ): CallMatch {
        val best = ranked.firstOrNull()?.score ?: return CallMatch.NotFound
        if (best < askThreshold) return CallMatch.NotFound
        val second = ranked.getOrNull(1)?.score ?: 0.0
        // Heard exactly as one contact is saved, and no other: "Mamu" is Mamu,
        // however close "Arjun Mama" sounds.
        val onlyExact = ranked[0].exact && ranked.drop(1).none { it.exact && it.score >= askThreshold }
        if (best >= callThreshold && (best - second >= margin || onlyExact)) return CallMatch.Call(ranked[0].contact)
        return CallMatch.Ask(ranked.take(MAX_CHOICES).filter { it.score >= askThreshold }.map { it.contact })
    }

    /** True when [heardWords] sound exactly like this contact's name (not just a "didi" in it). */
    fun isExact(heardWords: List<String>, contactName: String): Boolean {
        val tokens = nameTokens(contactName)
        val words = heardWords.filter { it.isNotEmpty() }
        if (words.isEmpty() || tokens.isEmpty()) return false
        val keys = tokens.map(Gazetteer::phoneticKey).toSet()
        val plain = words.filter { it !in HONORIFICS }
        if (plain.isEmpty()) {
            // "Didi" is exactly the contact saved as "Didi", not "Gita Didi".
            return tokens.all { it in HONORIFICS } && words.all { Gazetteer.phoneticKey(it) in keys }
        }
        val names = tokens.filter { it !in HONORIFICS }
        return plain.all { Gazetteer.phoneticKey(it) in keys } ||
            Gazetteer.phoneticKey(plain.joinToString("")) == Gazetteer.phoneticKey(names.joinToString(""))
    }

    /** A saved contact name as words: "Biru Dai 2 🙂" -> [biru, dai]. */
    fun nameTokens(name: String): List<String> = name.lowercase(Locale.ROOT).split(Regex("[^a-z]+")).filter { it.length > 1 }

    /** How likely the user meant this contact, from 0 to 1. */
    fun contactScore(heardWords: List<String>, contactName: String, pairScore: (String, String) -> Double): Double {
        val tokens = nameTokens(contactName)
        val words = heardWords.filter { it.isNotEmpty() }
        if (words.isEmpty() || tokens.isEmpty()) return 0.0
        var best = 0.0
        val n = words.size
        // Every run of the heard words, so "Biru at home" still finds Biru.
        for (start in 0 until n) {
            for (end in start + 1..n) {
                val span = words.subList(start, end)
                val penalty = 1.0 - SPAN_PENALTY * (n - span.size)
                best = maxOf(best, penalty * spanScore(span, tokens, pairScore))
            }
        }
        return best
    }

    private fun spanScore(span: List<String>, tokens: List<String>, pairScore: (String, String) -> Double): Double {
        val plain = span.filter { it !in HONORIFICS }
        if (plain.isEmpty()) {
            // Only "didi" or "mama": the name of a contact saved as just that,
            // but only a hint for "Arjun Mama", who may be one of several.
            val score = withRelations(span, tokens, pairScore)
            return if (tokens.any { it !in HONORIFICS }) score * HONORIFIC_ONLY_PENALTY else score
        }
        var score = withRelations(plain, tokens, pairScore)
        // "Sita didi": the name decides; "didi" only counts against a contact
        // saved without it, and only a little.
        if (span.any { it in HONORIFICS && it !in tokens }) score *= HONORIFIC_PENALTY
        return score
    }

    private fun withRelations(words: List<String>, tokens: List<String>, pairScore: (String, String) -> Double): Double {
        var best = scoreWords(words, tokens, pairScore)
        for (variant in relationVariants(words)) {
            best = maxOf(best, RELATION_PENALTY * scoreWords(variant, tokens, pairScore))
        }
        return best
    }

    private fun scoreWords(words: List<String>, tokens: List<String>, pairScore: (String, String) -> Double): Double {
        if (words.isEmpty() || tokens.isEmpty()) return 0.0
        val whole = pairScore(words.joinToString(""), tokens.joinToString(""))
        var sum = 0.0
        for (w in words) sum += tokens.maxOf { pairScore(w, it) }
        return maxOf(whole, sum / words.size)
    }

    private fun relationVariants(words: List<String>): List<List<String>> {
        val variants = mutableListOf<List<String>>()
        words.forEachIndexed { i, w ->
            for (group in RELATIONS) {
                if (w !in group) continue
                for (other in group.sorted()) {
                    if (other != w) variants += words.toMutableList().also { it[i] = other }
                }
            }
        }
        return variants
    }

    private fun digits(number: String) = number.filter { it.isDigit() }.takeLast(10)
}
