package io.github.shikhasp.netra.feature.whereami

import io.github.shikhasp.netra.core.geo.Geo
import io.github.shikhasp.netra.core.geo.LatLon

/** A named road from the map, as its line of points. */
data class Road(val name: String, val path: List<LatLon>)

/** A named place on the map: a shop, temple, bank, school or building, and what kind ("cafe"). */
data class Landmark(val name: String, val at: LatLon, val kind: String? = null)

/** What is around a point: roads, landmarks and the nearest neighbourhood names. */
data class Surroundings(val roads: List<Road>, val landmarks: List<Landmark>, val areas: List<Landmark>)

/**
 * What Netra says for "where am I?". Pure Kotlin so it can be tested.
 *
 * Area names alone ("near Naxal") cover half a kilometre, which is no use to
 * someone who can't look around. So the answer is the street the user is
 * on (or the corner), the closest landmarks with how far and which way, the
 * neighbourhood, which way they're facing, and honestly how accurate the
 * fix is.
 */
object WhereAmIAnswer {
    /** Within this of a road's line counts as being on it (GPS plus the road's width). */
    private const val ON_ROAD_M = 25.0

    /** Two roads both this close means a junction. */
    private const val CORNER_M = 20.0
    private const val NEAR_ROAD_M = 60.0
    private const val LANDMARK_M = 80.0
    private const val RIGHT_BY_M = 8.0
    private const val IN_AREA_M = 600.0
    private const val MAX_LANDMARKS = 2
    private const val AT_SAVED_M = 25.0
    private const val NEAR_SAVED_M = 500.0

    /** Above this the user is told the fix is weak. */
    private const val WEAK_FIX_M = 30f

    fun describe(
        here: LatLon,
        accuracy: Float?,
        facing: Double?,
        surroundings: Surroundings,
        formatDistance: (Double) -> String,
        /** The street from the address lookup, used when the map has no road shapes. */
        knownRoad: String? = null,
        /** The neighbourhood from the address lookup, more exact than the nearest place name. */
        knownArea: String? = null,
        /** The user's saved places: "You're at Home" says more than any street name. */
        saved: List<Landmark> = emptyList(),
    ): String {
        val sentences = mutableListOf<String>()
        val nearestSaved = saved.map { it to Geo.distance(here, it.at) }.minByOrNull { it.second }
        // Within the fix's own error of a saved place, the user is there.
        val atSaved = nearestSaved?.takeIf { it.second <= maxOf(AT_SAVED_M, accuracy?.toDouble() ?: 0.0) }
        atSaved?.let { sentences += "You're at ${it.first.name}." }
        sentences += where(here, facing, surroundings, formatDistance, knownRoad, knownArea)
        landmarks(here, facing, surroundings.landmarks, formatDistance)?.let { sentences += it }
        if (atSaved == null && nearestSaved != null && nearestSaved.second <= NEAR_SAVED_M) {
            val (place, meters) = nearestSaved
            val bearing = Geo.bearing(here, place.at)
            val direction = facing?.let { Geo.relativeDirection(Geo.bearingDelta(it, bearing)) } ?: "to the ${Geo.compassPoint(bearing)}"
            sentences += "Your saved place ${place.name} is ${formatDistance(meters)} away, $direction."
        }
        accuracy?.let { sentences += accuracyNote(it, formatDistance) }
        return sentences.joinToString(" ")
    }

    private fun where(
        here: LatLon,
        facing: Double?,
        s: Surroundings,
        formatDistance: (Double) -> String,
        knownRoad: String?,
        knownArea: String?,
    ): String {
        // Each road once, by its closest stretch: OSM splits a street into many ways.
        val roads = s.roads
            .groupBy { it.name.lowercase() }
            .map { (_, ways) -> ways.first().name to ways.minOf { Geo.distanceToPath(here, it.path) } }
            .sortedBy { it.second }
        val area = knownArea?.let { "in $it" } ?: s.areas
            .map { it.name to Geo.distance(here, it.at) }
            .minByOrNull { it.second }
            ?.let { (name, meters) -> if (meters <= IN_AREA_M) "in $name" else "near $name" }
        val first = roads.getOrNull(0)
        val second = roads.getOrNull(1)
        val road = when {
            first != null && second != null && second.second <= CORNER_M ->
                "You're at the corner of ${first.first} and ${second.first}"

            first != null && first.second <= ON_ROAD_M -> "You're on ${first.first}"

            first != null && first.second <= NEAR_ROAD_M ->
                "You're ${formatDistance(first.second)} from ${first.first}"

            // Only the address's street, without its shape to measure from.
            knownRoad != null -> "You're near $knownRoad"

            else -> null
        }
        val facingText = facing?.let { "facing ${Geo.compassPoint(it)}" }
        val parts = listOfNotNull(road, area, facingText)
        return when {
            road != null -> parts.joinToString(", ") + "."
            area != null -> "You're " + listOfNotNull(area, facingText).joinToString(", ") + "."
            else -> "I couldn't find a street name on the map here" + (facingText?.let { ". You're $it" } ?: "") + "."
        }
    }

    private fun landmarks(here: LatLon, facing: Double?, landmarks: List<Landmark>, formatDistance: (Double) -> String): String? {
        val closest = landmarks
            .map { it to Geo.distance(here, it.at) }
            .filter { it.second <= LANDMARK_M }
            .sortedBy { it.second }
            .distinctBy { it.first.name.lowercase() }
            .take(MAX_LANDMARKS)
        if (closest.isEmpty()) return null
        return closest.mapIndexed { i, (place, meters) ->
            if (meters <= RIGHT_BY_M) {
                "You're right by ${place.name}."
            } else {
                val bearing = Geo.bearing(here, place.at)
                val direction = facing?.let { Geo.relativeDirection(Geo.bearingDelta(it, bearing)) }
                    ?: "to the ${Geo.compassPoint(bearing)}"
                val lead = if (i == 0) "" else "And "
                "$lead${place.name} is ${formatDistance(meters)} away, $direction."
            }
        }.joinToString(" ")
    }

    private fun accuracyNote(accuracy: Float, formatDistance: (Double) -> String): String = if (accuracy <= WEAK_FIX_M) {
        "Accurate to within ${formatDistance(accuracy.toDouble())}."
    } else {
        "The GPS signal is weak here, so this could be ${formatDistance(accuracy.toDouble())} out. It's better in the open."
    }
}
