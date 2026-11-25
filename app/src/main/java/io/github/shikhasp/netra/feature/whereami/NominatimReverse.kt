package io.github.shikhasp.netra.feature.whereami

import android.util.Log
import io.github.shikhasp.netra.core.geo.LatLon
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** What OpenStreetMap has at a point: the nearest named place, its street and neighbourhood. */
data class PointAddress(val place: Landmark?, val road: String?, val area: String?)

/**
 * Nominatim's reverse lookup: one fast request (well under a second) that
 * answers "where am I?" even when Overpass, which finds everything around,
 * is too slow or down. Asked in English, so names come from `name:en`
 * where the map has it rather than in Devanagari.
 */
object NominatimReverse {
    private const val TAG = "NominatimReverse"
    private const val USER_AGENT = "Netra/1.0 (io.github.shikhasp.netra)"

    suspend fun lookup(here: LatLon): PointAddress? = withContext(Dispatchers.IO) {
        val url = URL(
            "https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=18&addressdetails=1" +
                "&namedetails=1&accept-language=en&lat=${here.lat}&lon=${here.lon}"
        )
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 6_000
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                Log.w(TAG, "HTTP ${connection.responseCode}")
                return@withContext null
            }
            parse(connection.inputStream.bufferedReader().use { it.readText() })
        } catch (e: IOException) {
            Log.w(TAG, "Reverse lookup failed: ${e.message}")
            null
        } catch (e: Exception) {
            Log.w(TAG, "Unreadable reverse lookup", e)
            null
        } finally {
            connection.disconnect()
        }
    }

    fun parse(json: String): PointAddress? {
        val o = JSONObject(json)
        if (o.has("error")) return null
        val address = o.optJSONObject("address")
        val names = o.optJSONObject("namedetails")
        val name = listOfNotNull(names?.optString("name:en"), o.optString("name"), names?.optString("name"))
            .map { it.trim() }
            .firstOrNull(::isSpeakable)
        // A road is the street, not a landmark; anything else named is a place to mention.
        val place = if (name != null && o.optString("category") != "highway") {
            val kind = o.optString("type").takeIf { it.isNotBlank() && it != "yes" }?.replace('_', ' ')
            Landmark(name, LatLon(o.optString("lat").toDouble(), o.optString("lon").toDouble()), kind)
        } else {
            null
        }
        val road = address?.optString("road")?.trim()?.takeIf(::isSpeakable)
            ?: name.takeIf { o.optString("category") == "highway" }
        val area = AREA_KEYS.firstNotNullOfOrNull { key -> address?.optString(key)?.trim()?.takeIf(::isSpeakable) }
        return PointAddress(place, road, area)
    }

    /** Most specific first. Not city_district: in Kathmandu that's a ward number. */
    private val AREA_KEYS = listOf("neighbourhood", "quarter", "suburb", "village", "town")

    /** Has Latin letters, so an English voice can read it. */
    private fun isSpeakable(s: String) = s.any { it in 'a'..'z' || it in 'A'..'Z' }
}
