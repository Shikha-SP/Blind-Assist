package io.github.shikhasp.netra.feature.nearby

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
 * Finds the nearest places of a kind with the Overpass API, which searches
 * OpenStreetMap by tag within a radius. Nominatim, used for place names,
 * ranks by importance rather than distance, so "pharmacy" there finds a
 * well-known one across town instead of the one round the corner.
 */
object NearbySearch {

    private const val TAG = "NearbySearch"
    private const val URL_BASE = "https://overpass-api.de/api/interpreter"
    private const val USER_AGENT = "Netra/1.0 (io.github.shikhasp.netra)"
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
        val url = URL("$URL_BASE?data=" + URLEncoder.encode(query, "UTF-8"))
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                Log.w(TAG, "Overpass HTTP ${connection.responseCode}")
                return@withContext null
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val elements = JSONObject(body).optJSONArray("elements") ?: return@withContext emptyList()
            (0 until elements.length()).mapNotNull { i ->
                val e = elements.optJSONObject(i) ?: return@mapNotNull null
                val point = if (e.has("lat")) e else e.optJSONObject("center") ?: return@mapNotNull null
                val tags = e.optJSONObject("tags")
                val name = tags?.optString("name:en")?.takeIf { it.isNotBlank() }
                    ?: tags?.optString("name")?.takeIf { it.isNotBlank() }
                Hit(name, point.optDouble("lat"), point.optDouble("lon"))
            }.also { Log.d(TAG, "${category.key} within $radiusMeters m: ${it.size}") }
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
}
