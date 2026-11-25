package io.github.shikhasp.netra.feature.nearby

import android.util.Log
import io.github.shikhasp.netra.core.geo.LatLon
import io.github.shikhasp.netra.core.net.OverpassClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Finds the nearest places of a kind with the Overpass API, which searches
 * OpenStreetMap by tag within a radius. Nominatim, used for place names,
 * ranks by importance rather than distance, so "pharmacy" there finds a
 * well-known one across town instead of the one round the corner.
 */
object NearbySearch {

    private const val TAG = "NearbySearch"
    private const val TIMEOUT_MS = 20_000L
    private const val MAX_RESULTS = 30

    data class Hit(val name: String?, val lat: Double, val lon: Double)

    /** Places tagged as [category] within [radiusMeters] of [near], or null if the service failed. */
    suspend fun find(category: NearbyCategory, near: LatLon, radiusMeters: Int): List<Hit>? = withContext(Dispatchers.IO) {
        val around = "(around:$radiusMeters,${near.lat},${near.lon})"
        val filters = category.tags.joinToString("") { tag ->
            val (k, v) = tag.split("=", limit = 2)
            "nwr[\"$k\"=\"$v\"]$around;"
        }
        val query = "[out:json][timeout:15];($filters);out center $MAX_RESULTS;"
        // Several servers, since the main one is often at capacity.
        val body = OverpassClient.shared.query(query, TIMEOUT_MS) ?: return@withContext null
        try {
            val elements = JSONObject(body).optJSONArray("elements") ?: return@withContext emptyList()
            (0 until elements.length()).mapNotNull { i ->
                val e = elements.optJSONObject(i) ?: return@mapNotNull null
                val point = if (e.has("lat")) e else e.optJSONObject("center") ?: return@mapNotNull null
                val tags = e.optJSONObject("tags")
                val name = tags?.optString("name:en")?.takeIf { it.isNotBlank() }
                    ?: tags?.optString("name")?.takeIf { it.isNotBlank() }
                Hit(name, point.optDouble("lat"), point.optDouble("lon"))
            }.also { Log.d(TAG, "${category.key} within $radiusMeters m: ${it.size}") }
        } catch (e: Exception) {
            Log.w(TAG, "Unreadable Overpass response", e)
            null
        }
    }
}
