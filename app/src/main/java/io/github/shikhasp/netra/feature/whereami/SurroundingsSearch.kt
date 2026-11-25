package io.github.shikhasp.netra.feature.whereami

import android.util.Log
import io.github.shikhasp.netra.core.geo.LatLon
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Looks up the roads, landmarks and neighbourhood names around a point in
 * OpenStreetMap, with one Overpass query.
 */
object SurroundingsSearch {
    private const val TAG = "SurroundingsSearch"
    private const val URL_BASE = "https://overpass-api.de/api/interpreter"
    private const val USER_AGENT = "Netra/1.0 (io.github.shikhasp.netra)"
    private const val ROAD_RADIUS_M = 70
    private const val LANDMARK_RADIUS_M = 90
    private const val AREA_RADIUS_M = 1500

    /** Map tags that make a place a landmark someone could find or ask about. */
    private val LANDMARK_KEYS = listOf(
        "amenity",
        "shop",
        "tourism",
        "office",
        "historic",
        "leisure",
        "healthcare",
        "building",
        "public_transport"
    )

    /** What's around [here], or null if the map service couldn't be reached. */
    suspend fun around(here: LatLon): Surroundings? = withContext(Dispatchers.IO) {
        val at = "${here.lat},${here.lon}"
        val landmarks = LANDMARK_KEYS.joinToString("") { "nwr(around:$LANDMARK_RADIUS_M,$at)[name][$it];" }
        val query = "[out:json][timeout:10];" +
            "way(around:$ROAD_RADIUS_M,$at)[highway][name];out tags geom 30;" +
            "($landmarks);out tags center 40;" +
            "node(around:$AREA_RADIUS_M,$at)[place~\"^(suburb|neighbourhood|quarter|village|town)$\"][name];out 10;"
        val url = URL("$URL_BASE?data=" + URLEncoder.encode(query, "UTF-8"))
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                Log.w(TAG, "Overpass HTTP ${connection.responseCode}")
                return@withContext null
            }
            parse(connection.inputStream.bufferedReader().use { it.readText() })
                .also { Log.d(TAG, "roads=${it.roads.size} landmarks=${it.landmarks.size} areas=${it.areas.size}") }
        } catch (e: IOException) {
            Log.w(TAG, "Overpass request failed: ${e.message}")
            null
        } catch (e: Exception) {
            Log.w(TAG, "Unreadable Overpass response", e)
            null
        } finally {
            connection.disconnect()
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

                else -> point(e)?.let { landmarks += Landmark(name, it) }
            }
        }
        return Surroundings(roads, landmarks, areas)
    }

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
