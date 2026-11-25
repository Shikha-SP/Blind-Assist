package io.github.shikhasp.netra.feature.whereami

import io.github.shikhasp.netra.core.geo.Geo
import io.github.shikhasp.netra.core.geo.LatLon
import io.github.shikhasp.netra.feature.navigation.Gazetteer
import kotlin.math.abs

/** "What's nearby?": the closest landmarks, nearest first. Pure Kotlin so it can be tested. */
object NearbyLandmarks {
    const val RADIUS_M = 150.0
    private const val MAX_LISTED = 5

    /** The landmarks that would be listed, nearest first. */
    fun closest(here: LatLon, landmarks: List<Landmark>): List<Landmark> = landmarks
        .map { it to Geo.distance(here, it.at) }
        .filter { it.second <= RADIUS_M }
        .sortedBy { it.second }
        .distinctBy { it.first.name.lowercase() }
        .take(MAX_LISTED)
        .map { it.first }

    fun describe(here: LatLon, facing: Double?, landmarks: List<Landmark>, formatDistance: (Double) -> String): String {
        val listed = closest(here, landmarks)
        if (listed.isEmpty()) {
            return "I couldn't find any named places within ${formatDistance(RADIUS_M)} of you on the map."
        }
        val items = listed.joinToString(" ") { place ->
            val meters = Geo.distance(here, place.at)
            "${spoken(place)}, ${formatDistance(meters)} ${direction(here, facing, place.at)}."
        }
        return "Nearest to you: $items Say take me to, and a name, to go there."
    }

    /** The listed landmark [spoken] names, for "take me to Sanima Bank" right after the list. */
    fun find(spoken: List<String>, landmarks: List<Landmark>): Landmark? {
        val keys = spoken.map { Gazetteer.phoneticKey(it) }.filter { it.length >= 3 }
        return landmarks.firstOrNull { place ->
            val name = Gazetteer.phoneticKey(place.name)
            keys.any { it == name || (it.length >= 4 && name.startsWith(it)) || Gazetteer.jaroWinkler(it, name) >= 0.9 }
        }
    }

    /** "Sanima Bank" or "Ktm Espresso, a cafe": the kind only when the name doesn't say it. */
    fun spoken(place: Landmark): String {
        val kind = place.kind ?: return place.name
        if (kind.split(' ').filter { it.length >= 3 }.any { place.name.contains(it, ignoreCase = true) }) return place.name
        val article = if (kind.first().lowercaseChar() in "aeiou") "an" else "a"
        return "${place.name}, $article $kind"
    }

    /** "on your right", or "to the north" without a compass. */
    fun direction(here: LatLon, facing: Double?, to: LatLon): String {
        val bearing = Geo.bearing(here, to)
        return facing?.let { Geo.relativeDirection(Geo.bearingDelta(it, bearing)) } ?: "to the ${Geo.compassPoint(bearing)}"
    }
}

/**
 * Mentions landmarks as the user walks past them during a route: "Passing
 * Sanima Bank, on your right." Never more often than every [gapMs], never
 * the same place twice within [repeatAfterMs], and never a place already
 * behind them. Pure Kotlin so it can be tested.
 */
class LandmarkCallouts(
    private val radiusM: Double = 30.0,
    private val gapMs: Long = 20_000,
    private val repeatAfterMs: Long = 10 * 60_000L,
) {
    private val announced = HashMap<String, Long>()
    private var lastAt: Long? = null

    fun next(here: LatLon, facing: Double?, landmarks: List<Landmark>, nowMs: Long): String? {
        lastAt?.let { if (nowMs - it < gapMs) return null }
        val (place, _) = landmarks
            .asSequence()
            .filter { place -> announced[key(place)]?.let { nowMs - it > repeatAfterMs } ?: true }
            .map { it to Geo.distance(here, it.at) }
            .filter { it.second <= radiusM }
            .filter { (place, _) -> facing == null || !isBehind(here, facing, place.at) }
            .minByOrNull { it.second }
            ?: return null
        announced[key(place)] = nowMs
        lastAt = nowMs
        val direction = facing?.let { ", " + NearbyLandmarks.direction(here, it, place.at) }.orEmpty()
        return "Passing ${NearbyLandmarks.spoken(place)}$direction."
    }

    private fun isBehind(here: LatLon, facing: Double, at: LatLon): Boolean {
        val delta = ((Geo.bearingDelta(facing, Geo.bearing(here, at)) + 540.0) % 360.0) - 180.0
        return abs(delta) > BEHIND_DEGREES
    }

    private fun key(place: Landmark) = place.name.lowercase()

    private companion object {
        const val BEHIND_DEGREES = 120.0
    }
}
