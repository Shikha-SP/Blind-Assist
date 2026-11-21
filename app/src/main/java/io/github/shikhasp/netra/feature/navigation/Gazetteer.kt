package io.github.shikhasp.netra.feature.navigation

import io.github.shikhasp.netra.feature.voice.IntentRouter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Place names Netra should recognise even when the speech recognizer mangles
 * them, plus the fuzzy matching that does the recognising.
 *
 * The recognizer is trained on English and routinely turns Nepali names into
 * near-misses: "Naxal Bhatbhateni" comes back as "naxal bhatai". OpenStreetMap
 * search is literal, so a near-miss finds nothing. This list gives the app
 * something to compare the near-miss against, so it can ask "did you mean
 * Bhatbhateni, in Naxal?" rather than giving up.
 *
 * Pure Kotlin and JVM-testable. Kathmandu-valley weighted because that is where
 * the app is used; anything not listed still goes to OpenStreetMap as heard.
 */
object Gazetteer {

    enum class Kind { AREA, LANDMARK }

    data class KnownPlace(
        val name: String,
        val kind: Kind,
        /** Other spellings people or the recognizer use. */
        val aliases: List<String> = emptyList(),
        /**
         * What to search OpenStreetMap for, when it differs from [name]: OSM
         * spells Bhatbhateni both joined and hyphenated, depending on the branch.
         */
        val searches: List<String> = listOf(name),
    )

    /** One way of reading what the user said. */
    data class Reading(
        /** The place itself, or null when only an area was named. */
        val name: String?,
        /** A neighbourhood named alongside it: the "Naxal" in "Naxal Bhatbhateni". */
        val area: String?,
        /** True when [name] and [area] are exactly as heard, with no correction. */
        val asHeard: Boolean,
        /** How sure the matcher is, 0..1. 1 for an as-heard reading. */
        val score: Double,
        /** Queries to try for [name], best first. */
        val searches: List<String>,
    )

    /**
     * Splits a spoken destination into place and area, and proposes corrected
     * readings for the place part. The first reading is always the phrase as
     * heard; corrections follow, best first.
     */
    fun readings(spoken: String, maxCorrections: Int = 2): List<Reading> {
        val tokens = unglue(IntentRouter.tokenize(spoken).filter { it !in NOISE })
        if (tokens.isEmpty()) return emptyList()

        val (area, rest) = splitAreaUnlessWhole(tokens)
        val heardName = rest.joinToString(" ").takeIf { it.isNotBlank() }

        val results = mutableListOf<Reading>()
        val asHeardName = heardName?.let(::titleCase)
        val exact = heardName?.let(::exactMatch)
        results += Reading(
            name = exact?.name ?: asHeardName,
            area = area?.name,
            asHeard = true,
            score = 1.0,
            searches = exact?.searches ?: listOfNotNull(asHeardName)
        )

        if (heardName != null && exact == null) {
            corrections(heardName)
                .take(maxCorrections)
                .forEach { (place, score) ->
                    results += Reading(
                        name = place.name,
                        area = area?.name?.takeIf { it != place.name },
                        asHeard = false,
                        score = score,
                        searches = place.searches
                    )
                }
        }
        return results
    }

    /** True when every part of [spoken] is a name this list knows exactly. */
    fun isKnownExactly(spoken: String): Boolean {
        val tokens = unglue(IntentRouter.tokenize(spoken).filter { it !in NOISE })
        if (tokens.isEmpty()) return false
        val (_, rest) = splitAreaUnlessWhole(tokens)
        return rest.isEmpty() || exactMatch(rest.joinToString(" ")) != null
    }

    /**
     * How specific an exactly known phrase is: 2 when it names a landmark
     * (with or without its area), 1 for an area alone. The recognizer often
     * puts "Balaji" first and "Balaji bhatteni" further down; the longer one
     * is what was said.
     */
    fun specificity(spoken: String): Int {
        val tokens = unglue(IntentRouter.tokenize(spoken).filter { it !in NOISE })
        if (tokens.isEmpty()) return 0
        val (_, rest) = splitAreaUnlessWhole(tokens)
        val named = (if (rest.isEmpty()) null else exactMatch(rest.joinToString(" "))) ?: exactMatch(tokens.joinToString(" "))
        return if (named?.kind == Kind.LANDMARK) 2 else 1
    }

    /**
     * The recognizer often runs an area into the next word: "naxalbhat
     * boteni", "naksalbad botany". When the first word starts with a known
     * area and has more after it, it is split back into two.
     */
    private fun unglue(tokens: List<String>): List<String> {
        val first = tokens.firstOrNull() ?: return tokens
        if (first.length < MIN_GLUED || exactMatch(first) != null) return tokens
        // Longest area first, so "naxal" wins over a shorter name inside it.
        for (end in first.length - MIN_GLUED_REST downTo MIN_AREA_PREFIX) {
            val head = first.substring(0, end)
            if (exactMatch(head)?.kind != Kind.AREA) continue
            return listOf(head, first.substring(end)) + tokens.drop(1)
        }
        return tokens
    }

    /**
     * A phrase that is itself one known name is never split: "banes war" is
     * Baneshwor, not the area "Banes" plus a place called "War".
     */
    private fun splitAreaUnlessWhole(tokens: List<String>): Pair<KnownPlace?, List<String>> = if (exactMatch(tokens.joinToString(" ")) != null) null to tokens else splitArea(tokens)

    /** Names to bias the speech recognizer towards. */
    val recognizerHints: List<String> by lazy { PLACES.map { it.name } }

    // ── Matching ─────────────────────────────────────────────────────────────

    /**
     * Pulls a known area out of the phrase, from either end: people say both
     * "Naxal Bhatbhateni" and "Bhatbhateni Naxal". Only near-exact matches
     * count, since the rest of the phrase is what gets corrected.
     */
    private fun splitArea(tokens: List<String>): Pair<KnownPlace?, List<String>> {
        if (tokens.size < 2) {
            // A lone area name is the destination, not a qualifier.
            return null to tokens
        }
        var best: Triple<KnownPlace, Double, IntRange>? = null
        for (size in min(3, tokens.size - 1) downTo 1) {
            for (range in listOf(0 until size, tokens.size - size until tokens.size)) {
                val phrase = tokens.slice(range).joinToString(" ")
                for (place in PLACES) {
                    if (place.kind != Kind.AREA) continue
                    val score = bestScore(phrase, place)
                    if (score >= AREA_THRESHOLD && (best == null || score > best.second)) {
                        best = Triple(place, score, range)
                    }
                }
            }
        }
        val hit = best ?: return null to tokens
        val rest = tokens.filterIndexed { i, _ -> i !in hit.third }
        return hit.first to rest
    }

    private fun exactMatch(phrase: String): KnownPlace? {
        val key = phoneticKey(phrase)
        return PLACES.firstOrNull { place -> spellings(place).any { phoneticKey(it) == key } }
    }

    /** Known places that [phrase] could be a mishearing of, best first. */
    internal fun corrections(phrase: String): List<Pair<KnownPlace, Double>> = PLACES.map { it to bestScore(phrase, it) }
        .filter { it.second >= CORRECTION_THRESHOLD }
        .sortedByDescending { it.second }

    private fun spellings(place: KnownPlace) = listOf(place.name) + place.aliases

    private fun bestScore(phrase: String, place: KnownPlace): Double = spellings(place).maxOf { similarity(phrase, it) }

    /**
     * How alike two names sound, 0..1.
     *
     * Jaro-Winkler over a phonetic key, because it rewards a shared beginning
     * and the recognizer mostly loses the *end* of an unfamiliar word
     * ("bhatbhateni" -> "bhatai"). A small bonus when one consonant skeleton
     * starts the other separates the real target from names that merely
     * share letters.
     */
    internal fun similarity(a: String, b: String): Double {
        val ka = phoneticKey(a)
        val kb = phoneticKey(b)
        if (ka.isEmpty() || kb.isEmpty()) return 0.0
        if (ka == kb) return 1.0
        // Too short to judge: "ba" is a prefix of half the city.
        if (min(ka.length, kb.length) < 4) return 0.0
        val sa = skeleton(ka)
        val sb = skeleton(kb)
        val bonus = if (sa.length >= 2 && sb.length >= 2 && (sa.startsWith(sb) || sb.startsWith(sa))) 0.04 else 0.0
        return min(0.99, jaroWinkler(ka, kb) + bonus)
    }

    /**
     * Normalises spelling differences that do not change the sound, and the
     * ones English speech recognition introduces for Nepali: aspirates lose
     * their h, sh/s and w/v merge, doubled letters collapse.
     */
    internal fun phoneticKey(raw: String): String {
        var s = raw.lowercase(Locale.ROOT).filter { it in 'a'..'z' }
        for ((from, to) in PHONETIC_RULES) s = s.replace(from, to)
        val out = StringBuilder()
        for (c in s) if (out.isEmpty() || out.last() != c) out.append(c)
        return out.toString()
    }

    private fun skeleton(key: String) = key.filter { it !in "aeiou" }

    internal fun jaroWinkler(a: String, b: String): Double {
        if (a == b) return 1.0
        val window = max(0, max(a.length, b.length) / 2 - 1)
        val aMatched = BooleanArray(a.length)
        val bMatched = BooleanArray(b.length)
        var matches = 0
        for (i in a.indices) {
            val from = max(0, i - window)
            val to = min(b.length - 1, i + window)
            for (j in from..to) {
                if (!bMatched[j] && a[i] == b[j]) {
                    aMatched[i] = true
                    bMatched[j] = true
                    matches++
                    break
                }
            }
        }
        if (matches == 0) return 0.0
        var transpositions = 0
        var k = 0
        for (i in a.indices) {
            if (!aMatched[i]) continue
            while (!bMatched[k]) k++
            if (a[i] != b[k]) transpositions++
            k++
        }
        val m = matches.toDouble()
        val jaro = (m / a.length + m / b.length + (m - transpositions / 2.0) / m) / 3.0
        var prefix = 0
        while (prefix < min(4, min(a.length, b.length)) && a[prefix] == b[prefix]) prefix++
        return jaro + prefix * 0.1 * (1 - jaro)
    }

    private fun titleCase(s: String) = s.split(" ").joinToString(" ") { w ->
        w.replaceFirstChar { it.titlecase(Locale.ROOT) }
    }

    /** Area names must match nearly exactly to be split off. */
    private const val AREA_THRESHOLD = 0.92
    private const val MIN_GLUED = 7
    private const val MIN_GLUED_REST = 3
    private const val MIN_AREA_PREFIX = 4

    /** Below this a "correction" is a guess, not a mishearing. */
    private const val CORRECTION_THRESHOLD = 0.8

    /** Words that never help locate a place. */
    private val NOISE = setOf(
        "the", "a", "an", "near", "nearest", "closest", "at", "in", "of", "area", "side", "please"
    )

    private val PHONETIC_RULES = listOf(
        "chh" to "c", "ch" to "c", "sh" to "s", "bh" to "b", "dh" to "d", "th" to "t",
        "kh" to "k", "gh" to "g", "ph" to "f", "jh" to "j", "z" to "j", "x" to "ks",
        "q" to "k", "w" to "v", "ee" to "i", "oo" to "u", "y" to "i"
    )

    // ── The list ─────────────────────────────────────────────────────────────

    private fun area(name: String, vararg aliases: String) = KnownPlace(name, Kind.AREA, aliases.toList())

    private fun landmark(name: String, vararg aliases: String) = KnownPlace(name, Kind.LANDMARK, aliases.toList())

    private val PLACES: List<KnownPlace> = listOf(
        // Neighbourhoods, chowks and towns.
        area("Thamel", "tamil", "thamal", "tamel"),
        area("Naxal", "naksal", "naxel"),
        area("Baneshwor", "baneshwar", "baneswar", "banes war"),
        area("New Baneshwor"), area("Old Baneshwor"),
        area("Koteshwor", "koteshwar"),
        area("Kalanki"), area("Balaju", "balaji", "baladu", "bala ju"), area("Chabahil"),
        area("Lazimpat", "lajimpat"), area("Maharajgunj", "maharajganj"),
        area("Baluwatar"), area("Sinamangal"), area("Gaushala"), area("Tinkune"),
        area("Jawalakhel"), area("Pulchowk"), area("Lagankhel"), area("Kupondole"),
        area("Sanepa"), area("Patan"), area("Lalitpur"), area("Bhaktapur"),
        area("Kirtipur"), area("Kathmandu"), area("Chuchepati"), area("Gongabu"),
        area("Samakhusi"), area("Basundhara"), area("Budhanilkantha"), area("Tokha"),
        area("Kalimati"), area("Teku"), area("Tripureshwor", "tripureshwar"),
        area("Thapathali"), area("Babarmahal"), area("Anamnagar"), area("Putalisadak"),
        area("Bagbazar"), area("Dillibazar"), area("Kamaladi"), area("Durbar Marg", "durbar mark", "darbar marg"),
        area("New Road", "newroad"), area("Asan"), area("Indrachowk"), area("Basantapur"),
        area("Sundhara"), area("Jamal"), area("Kantipath"), area("Tangal"), area("Hattisar"),
        area("Gyaneshwor"), area("Battisputali"), area("Mitrapark"), area("Jorpati"),
        area("Sukedhara"), area("Dhumbarahi"), area("Chakrapath"), area("Satdobato"),
        area("Imadol"), area("Kalopul"), area("Minbhawan"), area("Shantinagar"),
        area("Sankhamul"), area("Gwarko"), area("Balkumari"), area("Ekantakuna"),
        area("Kuleshwor"), area("Sitapaila"), area("Lainchaur"), area("Swayambhu"),
        area("Boudha", "bodha", "baudha"), area("Kapan"), area("Bansbari"), area("Dhapasi"),
        area("Thankot"), area("Chapagaun"), area("Godawari"), area("Banepa"),

        // Landmarks people navigate to by name.
        KnownPlace(
            "Bhatbhateni",
            Kind.LANDMARK,
            // Heard in testing on a Galaxy A57 with an Indian English recognizer.
            aliases = listOf(
                "bhat bhateni", "bhatbhatini", "bhatbateni", "bhat boteni", "bhatboteni", "bhat botany",
                "boteni", "botany", "bhattini", "bhatteni", "bhatni", "patteni", "pateni", "patte ni",
                "bhat forteini", "forteini", "bhat for any", "but botany",
            ),
            searches = listOf("Bhatbhateni", "Bhat-Bhateni")
        ),
        landmark("Ratnapark", "ratna park", "rathna park"),
        landmark("Swayambhunath", "swayambhu nath", "monkey temple"),
        landmark("Boudhanath", "boudha nath", "boudhanath stupa"),
        landmark("Pashupatinath", "pashupati", "pashupati nath"),
        landmark("Kathmandu Durbar Square", "hanuman dhoka"),
        landmark("Patan Durbar Square"), landmark("Bhaktapur Durbar Square"),
        landmark("Dharahara"), landmark("Narayanhiti Palace Museum", "narayanhiti"),
        landmark("Singha Durbar"), landmark("Tundikhel"), landmark("Rani Pokhari"),
        landmark("Garden of Dreams"), landmark("Basantapur Durbar Square"),
        landmark("Tribhuvan International Airport", "the airport", "tribhuvan airport"),
        landmark("Bir Hospital"), landmark("Teaching Hospital", "tu teaching hospital"),
        landmark("Patan Hospital"), landmark("Civil Hospital"), landmark("Norvic Hospital"),
        landmark("Grande Hospital"), landmark("Om Hospital"), landmark("Kanti Children's Hospital"),
        landmark("Tilganga Eye Hospital", "tilganga"), landmark("Nepal Eye Hospital"),
        landmark("Tribhuvan University"), landmark("Kathmandu Mall"), landmark("Civil Mall"),
        landmark("Labim Mall"), landmark("City Centre", "city center"), landmark("Big Mart"),
        landmark("Salesberry"), landmark("Old Bus Park", "ratna park bus park"),
        landmark("New Bus Park", "gongabu bus park"), landmark("Sajha Yatayat"),
        landmark("Nepal Association of the Blind"), landmark("Nepal Netra Jyoti Sangh"),
        landmark("Kathmandu Guest House"), landmark("Himalayan Java"),
        landmark("Nepal Rastra Bank"), landmark("Bishal Bazar"),

        // Colleges and campuses: a demo is likely to name one.
        landmark("Islington College"), landmark("Herald College"), landmark("Softwarica College"),
        landmark("Deerwalk College", "deerwalk institute"), landmark("St. Xavier's College", "saint xavier's college", "xavier college"),
        landmark("Trinity College", "trinity international college"), landmark("Prime College"),
        landmark("Pulchowk Campus", "pulchowk engineering campus", "ioe pulchowk"), landmark("Thapathali Campus"),
        landmark("Amrit Campus"), landmark("Tri-Chandra Campus", "trichandra campus"), landmark("Padma Kanya Campus"),
        landmark("Shanker Dev Campus", "shankar dev campus"), landmark("Kathmandu Model College"),
        landmark("The British College", "british college"), landmark("Kings College"), landmark("Apex College"),
        landmark("Ace Institute of Management", "ace college"),

        // More shops, hospitals and sights.
        landmark("Sherpa Mall"), landmark("Chhaya Center", "chhaya centre"), landmark("Bluebird Mall"),
        landmark("Rising Mall"), landmark("Central Zoo", "jawalakhel zoo", "the zoo"),
        landmark("Dasharath Stadium", "dashrath stadium"), landmark("Changu Narayan Temple", "changu narayan"),
        landmark("Kathmandu Medical College"), landmark("Mediciti Hospital", "nepal mediciti"), landmark("Hams Hospital")
    )
}
