package io.github.shikhasp.netra.feature.places

import io.github.shikhasp.netra.core.geo.LatLon
import io.github.shikhasp.netra.feature.navigation.Gazetteer
import java.util.Locale

/** A place the user saved by standing there: "save this place as home". */
data class SavedPlace(val name: String, val at: LatLon, val accuracyM: Float?)

/**
 * The user's own places, by the name they gave them. Home, a friend's
 * gate, the shop where the bus stops: places no map knows by that name.
 *
 * Stored as plain lines ([load]/[save]) so this stays pure Kotlin and
 * testable, like LearnedPlaces.
 */
class SavedPlaces(
    private val load: () -> String?,
    private val save: (String) -> Unit,
) {
    private val places: MutableList<SavedPlace> by lazy { parse(load().orEmpty()) }

    val all: List<SavedPlace> get() = places.toList()

    /**
     * Saves [at] under [rawName] ("my home" is saved as "Home"), replacing a
     * place already saved under that name. Returns the place and whether it
     * replaced one, or null if there was no usable name.
     */
    fun put(rawName: String, at: LatLon, accuracyM: Float?): Pair<SavedPlace, Boolean>? {
        val name = cleanName(rawName) ?: return null
        val place = SavedPlace(name, at, accuracyM)
        val existing = places.indexOfFirst { key(it.name) == key(name) }
        if (existing >= 0) places[existing] = place else places += place
        persist()
        return place to (existing >= 0)
    }

    /** The saved place any of [alternatives] names, if one does. */
    fun find(alternatives: List<String>): SavedPlace? {
        val keys = alternatives.mapNotNull { cleanName(it) }.map(::key).filter { it.isNotEmpty() }
        keys.firstNotNullOfOrNull { k -> places.firstOrNull { key(it.name) == k } }?.let { return it }
        // Misheard: "offis" for "office". Only for names long enough that a
        // near miss isn't some other short word.
        return keys.firstNotNullOfOrNull { k ->
            places
                .filter { minOf(k.length, key(it.name).length) >= MIN_FUZZY_LENGTH }
                .map { it to Gazetteer.jaroWinkler(k, key(it.name)) }
                .filter { it.second >= FUZZY_MATCH }
                .maxByOrNull { it.second }
                ?.first
        }
    }

    fun remove(rawName: String): SavedPlace? {
        val place = find(listOf(rawName)) ?: return null
        places.remove(place)
        persist()
        return place
    }

    private fun persist() = save(places.joinToString("\n") { "${it.name}\t${it.at.lat}\t${it.at.lon}\t${it.accuracyM ?: ""}" })

    private fun parse(text: String): MutableList<SavedPlace> = text.lines().mapNotNull { line ->
        val parts = line.split('\t')
        if (parts.size < 3) return@mapNotNull null
        val lat = parts[1].toDoubleOrNull() ?: return@mapNotNull null
        val lon = parts[2].toDoubleOrNull() ?: return@mapNotNull null
        SavedPlace(parts[0], LatLon(lat, lon), parts.getOrNull(3)?.toFloatOrNull())
    }.toMutableList()

    companion object {
        private const val MIN_FUZZY_LENGTH = 4
        private const val FUZZY_MATCH = 0.9

        /** Words around a name that aren't part of it: "the place called my office please". */
        private val FILLER = setOf(
            "my", "the", "our", "a", "an", "this", "that", "place", "location", "spot", "called", "named",
            "it", "as", "please", "is", "to", "saved"
        )

        /** "my home please" -> "Home"; null if nothing is left. */
        fun cleanName(raw: String): String? {
            val words = raw.trim().split(Regex("\\s+")).map { it.trim('.', ',', '?', '!', '"', '\'') }.filter { it.isNotEmpty() }
            val name = words
                .dropWhile { it.lowercase(Locale.ROOT) in FILLER }
                .dropLastWhile { it.lowercase(Locale.ROOT) in FILLER }
            if (name.isEmpty()) return null
            return name.joinToString(" ") { word -> word.replaceFirstChar { it.titlecase(Locale.ROOT) } }
        }

        private fun key(name: String) = Gazetteer.phoneticKey(name)
    }
}
