package io.github.shikhasp.netra.feature.navigation

import io.github.shikhasp.netra.feature.voice.IntentRouter

/**
 * Places the user has confirmed after Netra misheard them, keyed by how the
 * speech recognizer heard the name.
 *
 * Everyone pronounces Kathmandu's place names a little differently, and the
 * recognizer is consistent about how it gets each person wrong. So once
 * someone has said "yes" to "did you mean Bhatbhateni, Naxal?", hearing the
 * same thing again goes straight there. It learns the user's own voice
 * without any training.
 *
 * Stored as plain lines ([load]/[save]) rather than JSON so this stays pure
 * Kotlin and testable on the JVM.
 */
class LearnedPlaces(
    private val load: () -> String?,
    private val save: (String) -> Unit,
) {
    private data class Entry(val place: GeocodedPlace)

    private val entries: MutableMap<String, Entry> by lazy { parse(load().orEmpty()) }

    val size: Int get() = entries.size

    /** Bare names of learned places, to help the recognizer hear them. */
    val names: List<String> get() = entries.values.map { it.place.name }.distinct()

    /**
     * The learned place for any of [alternatives], best alternative first:
     * an exact match on how it sounds, or failing that the same consonants
     * (the recognizer rarely mishears a name exactly the same way twice, but
     * it mostly varies the vowels: "naxal" and "naxel").
     */
    fun find(alternatives: List<String>): GeocodedPlace? {
        val keys = alternatives.map(::key).filter { it.isNotBlank() }
        keys.firstNotNullOfOrNull { entries[it]?.place }?.let { return it }
        return keys.firstNotNullOfOrNull { heard ->
            val consonants = skeleton(heard)
            if (consonants.length < MIN_SKELETON) return@firstNotNullOfOrNull null
            entries.entries.firstOrNull { (known, _) -> skeleton(known) == consonants }?.value?.place
        }
    }

    /** Links every way [alternatives] heard the name to [place]. */
    fun remember(alternatives: List<String>, place: GeocodedPlace) {
        alternatives.map(::key).filter { it.isNotBlank() }.forEach { entries[it] = Entry(place) }
        // Oldest first in insertion order, so the cap drops the oldest.
        while (entries.size > MAX_ENTRIES) entries.remove(entries.keys.first())
        save(serialise())
    }

    fun forgetAll() {
        entries.clear()
        save("")
    }

    private fun serialise(): String = entries.entries.joinToString("\n") { (k, e) ->
        listOf(k, e.place.name, e.place.displayName, e.place.lat.toString(), e.place.lon.toString())
            .joinToString(SEPARATOR) { it.replace(SEPARATOR, " ").replace("\n", " ") }
    }

    private fun parse(text: String): MutableMap<String, Entry> {
        val map = LinkedHashMap<String, Entry>()
        text.lineSequence().forEach { line ->
            val parts = line.split(SEPARATOR)
            if (parts.size != 5) return@forEach
            val lat = parts[3].toDoubleOrNull() ?: return@forEach
            val lon = parts[4].toDoubleOrNull() ?: return@forEach
            map[parts[0]] = Entry(GeocodedPlace(lat = lat, lon = lon, displayName = parts[2], name = parts[1]))
        }
        return map
    }

    companion object {
        private const val SEPARATOR = "\t"
        private const val MAX_ENTRIES = 200

        /** Shorter consonant patterns match too many different names. */
        private const val MIN_SKELETON = 4
        private val FILLER = setOf("to", "the", "take", "me", "go", "please", "navigate", "netra")

        /** How a phrase is compared: the words that matter, by how they sound. */
        internal fun key(phrase: String): String = IntentRouter.tokenize(phrase)
            .filter { it !in FILLER }
            .joinToString(" ")
            .let { Gazetteer.phoneticKey(it) }

        private fun skeleton(key: String) = key.filter { it !in "aeiou" }
    }
}
