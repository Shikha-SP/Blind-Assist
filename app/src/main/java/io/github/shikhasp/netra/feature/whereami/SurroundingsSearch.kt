package io.github.shikhasp.netra.feature.whereami

import android.util.Log
import io.github.shikhasp.netra.core.geo.LatLon
import io.github.shikhasp.netra.core.net.OverpassClient
import org.json.JSONObject

/**
 * Looks up the roads, landmarks and neighbourhood names around a point in
 * OpenStreetMap, with one Overpass query. Slow (often over ten seconds), so
 * Netra fetches ahead while the user walks and keeps the answer.
 */
object SurroundingsSearch {
    private const val TAG = "SurroundingsSearch"

    /** Map tags that make a place a landmark someone could find or ask about. */
    private const val LANDMARK_KEYS = "amenity|shop|tourism|office|historic|leisure|healthcare|building|public_transport"

    /** Radii for answering now: just what's in earshot. */
    val NEAR = Radii(roads = 70, landmarks = 90, areas = 1500, maxLandmarks = 60)

    /** Radii for "what's nearby?": a little further, for a list. */
    val LIST = Radii(roads = 70, landmarks = 160, areas = 1500, maxLandmarks = 150)

    /** Radii for fetching ahead while walking, so later answers need no wait. */
    val AHEAD = Radii(roads = 180, landmarks = 200, areas = 2000, maxLandmarks = 400)

    data class Radii(val roads: Int, val landmarks: Int, val areas: Int, val maxLandmarks: Int)

    /** What's around [here], or null if no map server answered within [timeoutMs]. */
    suspend fun around(here: LatLon, radii: Radii, timeoutMs: Long): Surroundings? {
        val at = "${here.lat},${here.lon}"
        val query = "[out:json][timeout:25];" +
            "way(around:${radii.roads},$at)[highway][name];out tags geom 60;" +
            "nwr(around:${radii.landmarks},$at)[name][~\"^($LANDMARK_KEYS)$\"~\".\"];out tags center ${radii.maxLandmarks};" +
            "node(around:${radii.areas},$at)[place~\"^(suburb|neighbourhood|quarter|village|town)$\"][name];out 10;"
        val json = OverpassClient.shared.query(query, timeoutMs) ?: return null
        return try {
            parse(json).also { Log.d(TAG, "roads=${it.roads.size} landmarks=${it.landmarks.size} areas=${it.areas.size}") }
        } catch (e: Exception) {
            Log.w(TAG, "Unreadable Overpass response", e)
            null
        }
    }

    /** Splits an Overpass response into roads, landmarks and areas. */
    fun parse(json: String): Surroundings {
        val roads = mutableListOf<Road>()
        val landmarks = mutableListOf<Landmark>()
        val areas = mutableListOf<Landmark>()
        val elements = JSONObject(json).optJSONArray("elements") ?: return Surroundings(roads, landmarks, areas)
        for (i in 0 until elements.length()) {
            val e = elements.optJSONObject(i) ?: continue
            val tags = e.optJSONObject("tags") ?: continue
            val name = spokenName(tags) ?: continue
            val geometry = e.optJSONArray("geometry")
            when {
                tags.has("highway") && geometry != null -> {
                    val path = (0 until geometry.length()).mapNotNull { j ->
                        geometry.optJSONObject(j)?.let { LatLon(it.optDouble("lat"), it.optDouble("lon")) }
                    }
                    if (path.isNotEmpty()) roads += Road(name, path)
                }

                tags.has("place") -> point(e)?.let { areas += Landmark(name, it) }

                else -> point(e)?.let { landmarks += Landmark(name, it, kindOf(tags)) }
            }
        }
        return Surroundings(roads, landmarks, areas)
    }

    /** "cafe", "bank", "pharmacy": what the place is, from its main map tag. */
    private fun kindOf(tags: JSONObject): String? = KIND_KEYS
        .map { tags.optString(it) }
        .firstOrNull { it.isNotBlank() && it !in VAGUE_KINDS }
        ?.let { KIND_NAMES[it] ?: it.replace('_', ' ') }

    private val KIND_KEYS = listOf("amenity", "shop", "tourism", "healthcare", "historic", "leisure", "office", "building")

    /** Tag values that say nothing a listener could use. */
    private val VAGUE_KINDS = setOf("yes", "commercial", "residential", "company", "retail", "house", "apartments", "construction")

    private val KIND_NAMES = mapOf(
        "place_of_worship" to "place of worship",
        "fast_food" to "fast food place",
        "doityourself" to "hardware shop",
        "convenience" to "shop",
        "fuel" to "petrol pump",
        "atm" to "ATM",
        "bus_station" to "bus station",
        "marketplace" to "market"
    )

    private fun point(e: JSONObject): LatLon? {
        val p = if (e.has("lat")) e else e.optJSONObject("center") ?: return null
        return LatLon(p.optDouble("lat"), p.optDouble("lon"))
    }

    /**
     * The English name if there is one. Many Kathmandu places are named only
     * in Devanagari, which an English voice can't read, so those are skipped.
     */
    private fun spokenName(tags: JSONObject): String? = listOf("name:en", "name")
        .map { tags.optString(it).trim() }
        .firstOrNull { name -> name.isNotEmpty() && name.any { it in 'a'..'z' || it in 'A'..'Z' } }
}
