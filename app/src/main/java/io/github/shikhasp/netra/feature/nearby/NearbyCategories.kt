package io.github.shikhasp.netra.feature.nearby

import io.github.shikhasp.netra.feature.voice.IntentRouter

/**
 * A kind of place the user can ask for ("is there a pharmacy near me?"),
 * with the words people use for it and the OpenStreetMap tags that mark it.
 */
data class NearbyCategory(
    val key: String,
    val singular: String,
    val plural: String,
    /** OpenStreetMap tags, as "key=value". */
    val tags: List<String>,
    val words: List<String>,
)

/** Pure Kotlin so the matching can be unit-tested. */
object NearbyCategories {

    val ALL: List<NearbyCategory> = listOf(
        category(
            "pharmacy", "pharmacy", "pharmacies", listOf("amenity=pharmacy", "shop=chemist"),
            "pharmacy", "pharmacies", "medical", "medical shop", "medical store", "chemist", "medicine shop", "drug store"
        ),
        category("atm", "ATM", "ATMs", listOf("amenity=atm"), "atm", "atms", "cash machine", "cash point"),
        category("bank", "bank", "banks", listOf("amenity=bank"), "bank", "banks"),
        category("hospital", "hospital", "hospitals", listOf("amenity=hospital"), "hospital", "hospitals"),
        category(
            "clinic", "clinic", "clinics", listOf("amenity=clinic", "amenity=doctors"),
            "clinic", "clinics", "doctor", "doctors", "health post"
        ),
        category(
            "restaurant", "place to eat", "places to eat", listOf("amenity=restaurant", "amenity=fast_food"),
            "restaurant", "restaurants", "food", "something to eat", "place to eat", "momo", "momo shop", "eatery"
        ),
        category("cafe", "cafe", "cafes", listOf("amenity=cafe"), "cafe", "cafes", "coffee", "coffee shop", "tea shop"),
        category(
            "toilets", "public toilet", "public toilets", listOf("amenity=toilets"),
            "toilet", "toilets", "bathroom", "restroom", "washroom"
        ),
        category(
            "bus_stop", "bus stop", "bus stops", listOf("highway=bus_stop", "amenity=bus_station"),
            "bus stop", "bus stops", "bus station", "bus park", "micro stop", "tempo stop"
        ),
        category(
            "grocery", "grocery shop", "grocery shops", listOf("shop=supermarket", "shop=convenience", "shop=grocery"),
            "supermarket", "grocery", "grocery store", "grocery shop", "convenience store", "kirana", "general store"
        ),
        category(
            "temple", "place of worship", "places of worship", listOf("amenity=place_of_worship"),
            "temple", "temples", "mandir", "stupa", "gumba", "monastery", "church", "mosque"
        ),
        category("police", "police station", "police stations", listOf("amenity=police"), "police", "police station"),
        category("fuel", "petrol pump", "petrol pumps", listOf("amenity=fuel"), "petrol pump", "petrol", "fuel", "gas station"),
        category("school", "school", "schools", listOf("amenity=school"), "school", "schools"),
        category(
            "college",
            "college",
            "colleges",
            listOf("amenity=college", "amenity=university"),
            "college",
            "colleges",
            "university",
            "campus"
        ),
        category(
            "hotel",
            "hotel",
            "hotels",
            listOf("tourism=hotel", "tourism=guest_house"),
            "hotel",
            "hotels",
            "guest house",
            "lodge"
        ),
        category("park", "park", "parks", listOf("leisure=park"), "park", "parks")
    )

    /** Words that make "pharmacy" a request for the nearest one. */
    private val PROXIMITY = listOf(
        "nearest", "closest", "near me", "nearby", "near here", "around here", "close by", "close to me",
        "around me", "near by", "is there a", "is there an", "are there any", "where can i find"
    ).map { it.split(" ") }

    fun byKey(key: String): NearbyCategory? = ALL.firstOrNull { it.key == key }

    /** The category named in [phrase], preferring the longest matching words. */
    fun match(phrase: String): NearbyCategory? {
        val tokens = IntentRouter.tokenize(phrase)
        return ALL.flatMap { c -> c.words.map { w -> c to w.split(" ") } }
            .filter { (_, words) -> contains(tokens, words) }
            .maxByOrNull { (_, words) -> words.size }
            ?.first
    }

    /** True when [phrase] asks for the nearest of something, e.g. "is there an ATM near me". */
    fun isNearbyRequest(phrase: String): Boolean {
        val tokens = IntentRouter.tokenize(phrase)
        return match(phrase) != null && PROXIMITY.any { contains(tokens, it) }
    }

    private fun contains(tokens: List<String>, words: List<String>): Boolean = words.isNotEmpty() && tokens.windowed(words.size).any { it == words }

    private fun category(key: String, singular: String, plural: String, tags: List<String>, vararg words: String) = NearbyCategory(key, singular, plural, tags, words.toList())
}

/** One place found nearby, with how far it is and which way. */
data class NearbyPlace(val name: String?, val lat: Double, val lon: Double, val meters: Double, val direction: String?)

/** What Netra says about the places found. Pure Kotlin so it can be tested. */
object NearbyAnswer {
    private fun article(word: String): String {
        val first = word.firstOrNull()?.lowercaseChar() ?: return "a"
        return if (first in VOWELS) "an" else "a"
    }
    private val VOWELS = setOf('a', 'e', 'i', 'o', 'u')

    fun describe(category: NearbyCategory, places: List<NearbyPlace>, formatDistance: (Double) -> String, radiusMeters: Int): String {
        if (places.isEmpty()) {
            return "I couldn't find ${article(category.singular)} ${category.singular} " +
                "within ${formatDistance(radiusMeters.toDouble())} on the map."
        }
        val first = places.first()
        return buildString {
            append("The nearest ").append(category.singular).append(" is ")
            append(first.name ?: "one with no name on the map")
            append(", ").append(formatDistance(first.meters)).append(" away")
            first.direction?.let { append(", ").append(it) }
            append('.')
            val second = places.getOrNull(1)
            if (second != null) {
                append(" There's also ").append(second.name ?: "another").append(", ")
                append(formatDistance(second.meters)).append(" away.")
            }
            append(" Shall I take you to ").append(first.name ?: "the nearest one").append('?')
        }
    }
}
