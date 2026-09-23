package com.example.blindassist.routing

import android.location.Location
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

// ── Data classes ────────────────────────────────────────────────────────────

data class LatLon(val lat: Double, val lon: Double)

data class GeocodedPlace(
    val lat: Double,
    val lon: Double,
    val displayName: String   // clean short name for TTS, e.g. "Thamel, Kathmandu"
)

data class RouteStep(
    val instruction: String,  // human-readable, e.g. "Turn left onto Thamel Marg"
    val distanceMeters: Double,
    val lat: Double,          // waypoint where this step starts
    val lon: Double
)

data class RouteResult(
    val totalMeters: Double,
    val totalSeconds: Double,
    val steps: List<RouteStep>
)

// ── RoutingManager ──────────────────────────────────────────────────────────

object RoutingManager {

    private val client = OkHttpClient.Builder()
        // Keep the (Long, TimeUnit) overloads. The IDE offers a Duration
        // overload, but OkHttp 4.12 only provides java.time.Duration, which
        // needs API 26 - this module is minSdk 24 with no core library
        // desugaring, so that swap would crash on Android 7.
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    // Required by Nominatim usage policy
    private const val USER_AGENT = "Netra/1.0 (com.example.blindassist)"

    // ── Geocoding ────────────────────────────────────────────────────────────

    /**
     * Converts a place name string (e.g. "Thamel") into GPS coordinates + a clean
     * display name suitable for TTS pronunciation, using Nominatim (OpenStreetMap).
     *
     * When [near] is supplied the search is biased to a box around the user, then
     * retried worldwide if that finds nothing. Without the bias, a generic query
     * like "the hospital" or a common street name resolves to whichever match
     * Nominatim ranks highest globally, which is how users ended up being routed
     * to a same-named place in another country.
     *
     * Returns null if no result is found or the network fails.
     */
    suspend fun geocodePlace(name: String, near: LatLon? = null): GeocodedPlace? =
        withContext(Dispatchers.IO) {
            if (near != null) {
                lookup(name, near)?.let { return@withContext it }
                Log.d("RoutingManager", "No nearby match for '$name', widening the search")
            }
            lookup(name, null)
        }

    private fun lookup(name: String, near: LatLon?): GeocodedPlace? {
        val encoded = URLEncoder.encode(name, "UTF-8")
        val bias = if (near != null) {
            // Roughly a 100 km box. bounded=1 makes it a hard filter, which is safe
            // because geocodePlace falls back to an unbiased search when it misses.
            val d = 0.5
            "&viewbox=${near.lon - d},${near.lat + d},${near.lon + d},${near.lat - d}&bounded=1"
        } else ""

        val url = "https://nominatim.openstreetmap.org/search" +
                "?q=$encoded&format=json&limit=1&accept-language=en$bias"

        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w("RoutingManager", "Nominatim HTTP ${response.code} for '$name'")
                    return null
                }
                val body = response.body?.string() ?: return null

                val arr = JSONArray(body)
                if (arr.length() == 0) {
                    Log.w("RoutingManager", "Nominatim: no results for '$name' (near=$near)")
                    return null
                }

                val obj = arr.getJSONObject(0)
                val lat = obj.getString("lat").toDouble()
                val lon = obj.getString("lon").toDouble()
                val displayName = cleanDisplayName(obj.getString("display_name"))

                Log.d("RoutingManager", "Geocoded '$name' -> ($lat,$lon) as '$displayName'")
                GeocodedPlace(lat, lon, displayName)
            }
        } catch (e: Exception) {
            Log.e("RoutingManager", "Geocoding failed for '$name'", e)
            null
        }
    }

    // ── Routing ──────────────────────────────────────────────────────────────

    /**
     * Fetches a walking route from [from] to [to] using the OSRM public API.
     * Returns turn-by-turn [RouteResult] or null on failure.
     */
    suspend fun fetchRoute(from: LatLon, to: LatLon): RouteResult? = withContext(Dispatchers.IO) {
        val url = "https://router.project-osrm.org/route/v1/walking/" +
                "${from.lon},${from.lat};${to.lon},${to.lat}" +
                "?steps=true&geometries=geojson&overview=false"

        return@withContext try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()

            val body = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w("RoutingManager", "OSRM HTTP ${response.code}")
                    return@withContext null
                }
                response.body?.string()
            } ?: return@withContext null

            val json = JSONObject(body)
            if (json.optString("code") != "Ok") {
                Log.w("RoutingManager", "OSRM error code: ${json.optString("code")}")
                return@withContext null
            }

            val route     = json.getJSONArray("routes").getJSONObject(0)
            val totalM    = route.getDouble("distance")
            val totalSec  = route.getDouble("duration")
            val leg       = route.getJSONArray("legs").getJSONObject(0)
            val stepsArr  = leg.getJSONArray("steps")

            val steps = mutableListOf<RouteStep>()
            for (i in 0 until stepsArr.length()) {
                val step        = stepsArr.getJSONObject(i)
                val maneuver    = step.getJSONObject("maneuver")
                val locArr      = maneuver.getJSONArray("location")
                val stepLon     = locArr.getDouble(0)
                val stepLat     = locArr.getDouble(1)
                val dist        = step.getDouble("distance")
                val instruction = buildInstruction(step)

                if (instruction.isBlank()) continue  // skip empty / arrive steps
                steps.add(RouteStep(instruction, dist, stepLat, stepLon))
            }

            Log.d("RoutingManager", "Route: ${totalM}m, ${totalSec}s, ${steps.size} steps")
            RouteResult(totalM, totalSec, steps)
        } catch (e: Exception) {
            Log.e("RoutingManager", "Routing failed", e)
            null
        }
    }

    // ── Proximity helpers ─────────────────────────────────────────────────────

    /** Returns distance in metres between two lat/lon points. */
    fun distanceBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val result = FloatArray(1)
        Location.distanceBetween(lat1, lon1, lat2, lon2, result)
        return result[0]
    }

    // ── Instruction builder ───────────────────────────────────────────────────

    /**
     * Converts an OSRM step JSON object into a natural-language instruction
     * suitable for TTS reading.
     */
    private fun buildInstruction(step: JSONObject): String {
        val maneuver  = step.getJSONObject("maneuver")
        val type      = maneuver.optString("type", "")
        val modifier  = maneuver.optString("modifier", "")
        val roadName  = step.optString("name", "").trim()

        fun onto(road: String) = if (road.isNotBlank()) " onto $road" else ""

        return when (type) {
            "depart" -> {
                val dir = when (modifier) {
                    "left"        -> "left"
                    "right"       -> "right"
                    "slight left" -> "slightly left"
                    "slight right"-> "slightly right"
                    else          -> "forward"
                }
                if (roadName.isNotBlank()) "Head $dir on $roadName"
                else "Start your journey"
            }

            "arrive" -> ""   // filtered out — arrival is handled separately

            "turn" -> {
                when (modifier) {
                    "uturn"        -> "Make a U-turn"
                    "left"         -> "Turn left${onto(roadName)}"
                    "right"        -> "Turn right${onto(roadName)}"
                    "slight left"  -> "Turn slightly left${onto(roadName)}"
                    "slight right" -> "Turn slightly right${onto(roadName)}"
                    "sharp left"   -> "Turn sharply left${onto(roadName)}"
                    "sharp right"  -> "Turn sharply right${onto(roadName)}"
                    else           -> "Continue straight${onto(roadName)}"
                }
            }

            "new name", "continue" ->
                if (roadName.isNotBlank()) "Continue onto $roadName" else ""

            "roundabout", "rotary" -> {
                val exit    = maneuver.optInt("exit", 1)
                val exitStr = when (exit) { 1 -> "first"; 2 -> "second"; 3 -> "third"; else -> "${exit}th" }
                "At the roundabout, take the $exitStr exit${onto(roadName)}"
            }

            "merge" ->
                if (roadName.isNotBlank()) "Merge onto $roadName" else "Merge"

            "fork", "end of road" -> {
                val dir = when {
                    modifier.contains("left")  -> "left"
                    modifier.contains("right") -> "right"
                    else                       -> "straight"
                }
                "Keep $dir${onto(roadName)}"
            }

            else -> if (roadName.isNotBlank()) "Continue on $roadName" else ""
        }
    }

    // ── Display name cleaner ──────────────────────────────────────────────────

    /**
     * Nominatim returns long strings like "Thamel, Kathmandu Metropolitan City,
     * Bagmati Province, Nepal". This trims it to the first 1–2 meaningful parts.
     */
    private fun cleanDisplayName(raw: String): String {
        val parts = raw.split(",").map { it.trim() }.filter { it.isNotBlank() }
        return when {
            parts.size >= 2 -> "${parts[0]}, ${parts[1]}"
            parts.isNotEmpty() -> parts[0]
            else -> raw
        }
    }
}
