package io.github.shikhasp.netra.feature.navigation

import io.github.shikhasp.netra.core.geo.Geo
import io.github.shikhasp.netra.core.geo.LatLon
import io.github.shikhasp.netra.feature.voice.IntentRouter

/**
 * A guess at a place from outside the app, such as Gemini: what it is, the
 * area it is in, and what to search OpenStreetMap for.
 */
data class PlaceHint(val name: String, val area: String?, val search: String)

/** The outcome of working out where the user wants to go. */
sealed class PlaceResolution {
    /**
     * Found somewhere.
     *
     * @param needsConfirmation true when the app had to guess — it corrected
     *   the name, picked a lower-ranked recognizer alternative, or the match's
     *   name does not resemble what was said. The app then asks "did you
     *   mean …?" instead of setting off.
     * @param others further guesses to offer if the user says no.
     */
    data class Found(
        val place: GeocodedPlace,
        val needsConfirmation: Boolean,
        val others: List<GeocodedPlace> = emptyList(),
        /** Said before the question when only part of the request could be found. */
        val note: String? = null,
        /** The area the user named, so the question can say "near Naxal". */
        val area: String? = null,
    ) : PlaceResolution() {
        /** "Bhatbhateni, near Naxal" — or just the place when that says it already. */
        val spoken: String
            get() = if (area != null && !place.displayName.contains(area, ignoreCase = true)) {
                "${place.displayName}, near $area"
            } else {
                place.displayName
            }
    }

    data object NotFound : PlaceResolution()

    /** The lookup service could not be reached at all. */
    data object Offline : PlaceResolution()
}

/**
 * Turns what the user said into a place on the map.
 *
 * OpenStreetMap search is literal: "naxal bhatai" finds nothing, and so — it
 * turns out — does the correctly spelled "Bhatbhateni Naxal", because Nominatim
 * cannot match a shop name and a neighbourhood in one free-text query. So:
 *
 *  1. Every recognizer alternative is read against [Gazetteer]; if one of
 *     them names a known place exactly, that reading goes first.
 *  2. The place part is searched for on its own, and a named area is used to
 *     choose between results (the branch nearest Naxal, not the most "important").
 *  3. Only if the name as heard finds nothing are corrections tried, and a
 *     corrected result is always confirmed with the user before routing.
 *
 * [search] is injected so the logic is testable without a network.
 */
class PlaceResolver(
    /** Places the user confirmed before, by how they were heard. */
    private val learned: (alternatives: List<String>) -> GeocodedPlace? = { null },
    /** A second opinion for when the name can't be placed with confidence. */
    private val suggest: suspend (alternatives: List<String>) -> List<PlaceHint>? = { null },
    /** The map search. Last, so tests can pass it as a trailing lambda. */
    private val search: suspend (query: String, near: LatLon?) -> List<GeocodedPlace>?,
) {

    suspend fun resolve(alternatives: List<String>, near: LatLon?): PlaceResolution {
        val spoken = alternatives.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (spoken.isEmpty()) return PlaceResolution.NotFound

        // 0. Heard exactly this way before, and the user said yes.
        learned(spoken)?.let { return PlaceResolution.Found(it, needsConfirmation = false) }

        val basic = resolveAsHeard(spoken, near)
        // Only when nothing was found, or only the area: a correction the
        // on-device matching found is good enough to confirm, and quicker.
        val unsure = basic is PlaceResolution.NotFound || (basic is PlaceResolution.Found && basic.note != null)
        if (!unsure) return basic
        return askForSuggestions(spoken, near, basic) ?: basic
    }

    /**
     * 6. When the name had to be guessed, or wasn't found at all, ask for a
     *    second opinion (Gemini knows Kathmandu well) given every alternative
     *    the recognizer heard. Its answer is still confirmed with the user.
     */
    private suspend fun askForSuggestions(spoken: List<String>, near: LatLon?, basic: PlaceResolution): PlaceResolution? {
        val hints = suggest(spoken)?.take(MAX_HINTS) ?: return null
        val earlier = (basic as? PlaceResolution.Found)?.let { listOf(it.place) + it.others }.orEmpty()
        for (hint in hints) {
            val reading = Gazetteer.Reading(
                name = hint.name,
                area = hint.area,
                asHeard = false,
                score = HINT_SCORE,
                searches = listOf(hint.search, hint.name).filter { it.isNotBlank() }.distinct(),
            )
            val hits = lookup(reading, near) ?: continue
            val best = hits.firstOrNull() ?: continue
            val others = (hits.drop(1).take(1) + earlier)
                .filter { it.latLon != best.latLon }
                .distinctBy { it.latLon }
                .take(MAX_OTHERS)
            return PlaceResolution.Found(best, needsConfirmation = true, others = others, area = hint.area)
        }
        return null
    }

    private suspend fun resolveAsHeard(spoken: List<String>, near: LatLon?): PlaceResolution {
        val primary = spoken.first()

        var offline = false
        val found = mutableListOf<Pair<GeocodedPlace, Boolean>>() // place, confident
        var foundArea: String? = null

        suspend fun attempt(reading: Gazetteer.Reading, confident: Boolean): Boolean {
            val results = lookup(reading, near)
            if (results == null) {
                offline = true
                return false
            }
            val best = results.firstOrNull() ?: return false
            if (found.isEmpty()) foundArea = reading.area.takeIf { reading.name != null }
            val matchesName = reading.name == null || resembles(best.name, reading.name)
            found += best to (confident && matchesName)
            // Other branches of the same place, for "no, the other one".
            results.drop(1).take(1).forEach { found += it to false }
            return true
        }

        // 1. A lower-ranked alternative that names a known place exactly beats
        //    a top alternative the recognizer made up.
        // Among those, the most specific: "Balaju Bhatbhateni" over "Balaju".
        val exactAlternative = spoken.filter { Gazetteer.isKnownExactly(it) }.maxByOrNull { Gazetteer.specificity(it) }
        if (exactAlternative != null) {
            val reading = Gazetteer.readings(exactAlternative).first()
            if (attempt(reading, confident = exactAlternative == primary)) {
                return finish(found, foundArea)
            }
        }

        // 2. The top alternative as heard.
        val readings = Gazetteer.readings(primary)
        val heard = readings.firstOrNull() ?: return PlaceResolution.NotFound
        if (exactAlternative != primary && attempt(heard, confident = true)) {
            return finish(found, foundArea)
        }
        if (offline) return PlaceResolution.Offline

        // 3. Corrections, always confirmed.
        for (reading in readings.drop(1)) {
            // First correction that finds anything wins: each extra lookup is
            // another second of the user waiting.
            if (attempt(reading, confident = false)) break
            if (offline) return PlaceResolution.Offline
        }
        if (found.isNotEmpty()) return finish(found, foundArea)

        // 4. Other alternatives as heard, still confirmed: they were not the
        //    recognizer's first choice.
        for (alt in spoken.drop(1).take(MAX_EXTRA_ALTERNATIVES)) {
            val reading = Gazetteer.readings(alt).firstOrNull() ?: continue
            if (attempt(reading, confident = false)) return finish(found, foundArea)
            if (offline) return PlaceResolution.Offline
        }

        // 5. Only the area could be placed: offer that rather than nothing.
        val areaName = heard.area
        if (areaName != null && heard.name != null) {
            val area = search(areaName, near)
            if (area == null) return PlaceResolution.Offline
            area.firstOrNull()?.let {
                return PlaceResolution.Found(
                    it,
                    needsConfirmation = true,
                    note = "I couldn't find ${heard.name}, but I found $areaName."
                )
            }
        }
        return PlaceResolution.NotFound
    }

    /**
     * Searches for the place part of [reading]. With an area named, results
     * are ordered by distance from that area; otherwise the search's own
     * nearest-to-the-user order stands.
     */
    private suspend fun lookup(reading: Gazetteer.Reading, near: LatLon?): List<GeocodedPlace>? {
        val target = reading.name ?: reading.area ?: return emptyList()
        val queries = if (reading.name != null) reading.searches.ifEmpty { listOf(target) } else listOf(target)

        val merged = mutableListOf<GeocodedPlace>()
        var anyWorked = false
        for (query in queries) {
            val hits = search(query, near) ?: continue
            anyWorked = true
            merged += hits
            if (reading.area == null && hits.isNotEmpty()) break
        }
        if (!anyWorked) return null
        if (merged.isEmpty()) return emptyList()

        val area = reading.area?.takeIf { reading.name != null }
            ?: return merged.distinctBy { it.latLon }
        val areaPoint = search(area, near)?.firstOrNull()?.latLon
            ?: return merged.distinctBy { it.latLon }
        return merged.distinctBy { it.latLon }.sortedBy { Geo.distance(it.latLon, areaPoint) }
    }

    private fun finish(found: List<Pair<GeocodedPlace, Boolean>>, area: String?): PlaceResolution {
        val distinct = found.distinctBy { it.first.latLon }
        val (first, confident) = distinct.first()
        return PlaceResolution.Found(
            place = first,
            needsConfirmation = !confident,
            others = distinct.drop(1).map { it.first }.take(MAX_OTHERS),
            area = area
        )
    }

    /** Whether a search hit plausibly is the place that was asked for. */
    private fun resembles(found: String, asked: String): Boolean {
        val foundTokens = IntentRouter.tokenize(found).toSet()
        val askedTokens = IntentRouter.tokenize(asked)
        if (askedTokens.isNotEmpty() && askedTokens.all { it in foundTokens }) return true
        return Gazetteer.similarity(found, asked) >= RESEMBLANCE
    }

    private companion object {
        const val RESEMBLANCE = 0.88
        const val MAX_OTHERS = 2
        const val MAX_EXTRA_ALTERNATIVES = 2
        const val MAX_HINTS = 3
        const val HINT_SCORE = 0.8
    }
}
