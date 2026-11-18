package com.example.blindassist.routing

import android.location.Location
import android.util.Log
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    /** How the place is read aloud, e.g. "Bhatbhateni, a supermarket in Baluwatar". */
    val displayName: String,
    /** The bare name, e.g. "Bhatbhateni", for comparing with what was said. */
    val name: String = displayName,
) {
    val latLon: LatLon get() = LatLon(lat, lon)
}

data class RouteStep(
    val instruction: String,  // human-readable, e.g. "Turn left onto Thamel Marg"
    val distanceMeters: Double,
    val lat: Double,          // waypoint where this step starts
    val lon: Double,
    /**
     * Compass bearing the walker should be heading once this manoeuvre is done.
     * Drives the spoken heading guidance ("you are facing the wrong way").
     */
    val bearingAfter: Double = 0.0
) {
    val latLon: LatLon get() = LatLon(lat, lon)
}

data class RouteResult(
    val totalMeters: Double,
    val totalSeconds: Double,
    val steps: List<RouteStep>,
    /**
     * The full road geometry, not just the turn points.
     *
     * Off-route detection needs this: measuring the distance to the *next turn*
     * cannot tell walking-towards-a-far-turn apart from having-left-the-route,
     * which is why the old version only noticed a wrong turn after the walker
     * had already been near the junction.
     */
    val geometry: List<LatLon> = emptyList(),
    /**
     * Where the route actually ends.
     *
     * OSRM's final step is an `arrive` manoeuvre, which gets filtered out of
     * [steps] because it has no spoken instruction. Arrival used to be judged
     * against the last *remaining* step — the final turn — so the app announced
     * "you have arrived" as far short as the last corner before the destination.
     */
    val destination: LatLon? = null
)

// ── RoutingManager ──────────────────────────────────────────────────────────

object RoutingManager {

    private const val TAG = "RoutingManager"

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
     * Converts a place name into coordinates, using Nominatim (OpenStreetMap).
     *
     * When [near] is supplied the search is limited to a box around the user,
     * then retried worldwide if that finds nothing. Without the bias, a generic
     * query like "the hospital" resolves to whichever match Nominatim ranks
     * highest globally, which is how users ended up routed to a same-named
     * place in another country.
     *
     * Returns null if no result is found or the network fails.
     */
    suspend fun geocodePlace(name: String, near: LatLon? = null): GeocodedPlace? {
        if (near != null) {
            searchPlaces(name, near)?.firstOrNull()?.let { return it }
            Log.d(TAG, "No nearby match for '$name', widening the search")
        }
        return searchPlaces(name, null)?.firstOrNull()
    }

    /**
     * Every match for [query], nearest to [near] first when it is given.
     *
     * Nominatim ranks by global importance, not distance, so with several
     * branches of one shop the top hit was often the far one.
     *
     * Returns null when the lookup itself failed (no network, server error),
     * and an empty list when it worked but found nothing — the caller says
     * different things for the two.
     */
    suspend fun searchPlaces(query: String, near: LatLon?, limit: Int = 8): List<GeocodedPlace>? =
        withContext(Dispatchers.IO) {
            val key = "$query|${near?.let { "%.2f,%.2f".format(it.lat, it.lon) }}"
            synchronized(searchCache) { searchCache[key] }?.let { return@withContext it }

            val encoded = URLEncoder.encode(query, "UTF-8")
            val bias = if (near != null) {
                // Roughly a 100 km box. bounded=1 makes it a hard filter.
                val d = 0.5
                "&viewbox=${near.lon - d},${near.lat + d},${near.lon + d},${near.lat - d}&bounded=1"
            } else ""
            val url = "https://nominatim.openstreetmap.org/search" +
                    "?q=$encoded&format=json&limit=$limit&addressdetails=1&accept-language=en$bias"

            try {
                throttle()
                val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
                val body = client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.w(TAG, "Nominatim HTTP ${response.code} for '$query'")
                        return@withContext null
                    }
                    response.body?.string()
                } ?: return@withContext null

                val arr = JSONArray(body)
                val places = (0 until arr.length()).map { i ->
                    val obj = arr.getJSONObject(i)
                    val name = obj.optString("name").ifBlank {
                        obj.getString("display_name").substringBefore(",").trim()
                    }
                    GeocodedPlace(
                        lat = obj.getString("lat").toDouble(),
                        lon = obj.getString("lon").toDouble(),
                        displayName = spokenName(name, obj),
                        name = name
                    )
                }
                val sorted = if (near == null) places else places.sortedBy {
                    distanceBetween(near.lat, near.lon, it.lat, it.lon)
                }
                Log.d(TAG, "Nominatim '$query' (near=${near != null}): ${sorted.map { it.displayName }}")
                synchronized(searchCache) { searchCache[key] = sorted }
                sorted
            } catch (e: Exception) {
                Log.e(TAG, "Geocoding failed for '$query'", e)
                null
            }
        }

    /**
     * Nominatim's usage policy allows one request a second. Place resolution
     * can make several in a row (the name as heard, a correction, the area),
     * so they are spaced out rather than risking the app being blocked.
     */
    private suspend fun throttle() {
        throttleLock.withLock {
            val wait = lastRequestAt + MIN_REQUEST_GAP_MS - SystemClock.elapsedRealtime()
            if (wait > 0) delay(wait)
            lastRequestAt = SystemClock.elapsedRealtime()
        }
    }

    private val throttleLock = Mutex()
    private var lastRequestAt = 0L
    private const val MIN_REQUEST_GAP_MS = 1_000L

    /** Session cache, so confirming or retrying a place costs no extra request. */
    private val searchCache = object : LinkedHashMap<String, List<GeocodedPlace>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<GeocodedPlace>>?) =
            size > 64
    }

    /**
     * "Bhatbhateni, a supermarket in Baluwatar" rather than the raw
     * "Bhatbhateni, Kathmandu-02, Kathmandu Metropolitan City, ...": ward
     * numbers read aloud as "Kathmandu minus zero two", and two branches of the
     * same shop are only told apart by their neighbourhood.
     */
    private fun spokenName(name: String, obj: JSONObject): String {
        val address = obj.optJSONObject("address")
        val kind = obj.optString("type").takeIf {
            obj.optString("class") in DESCRIBED_CLASSES && it.isNotBlank() && it != "yes"
        }?.replace('_', ' ')
        val locality = LOCALITY_KEYS.asSequence()
            .mapNotNull { address?.optString(it)?.takeIf { v -> v.isNotBlank() } }
            .firstOrNull { it != name && !WARD.containsMatchIn(it) && !it.contains("Metropolitan") }
        return buildString {
            append(name)
            if (kind != null && !name.contains(kind, ignoreCase = true)) {
                append(", ").append(if (kind.first() in "aeiou") "an " else "a ").append(kind)
            }
            if (locality != null) append(if (kind != null) " in " else ", ").append(locality)
        }
    }

    private val DESCRIBED_CLASSES = setOf("shop", "amenity", "tourism", "leisure", "healthcare", "historic")
    private val LOCALITY_KEYS = listOf("neighbourhood", "suburb", "quarter", "road", "city", "town", "village")
    private val WARD = Regex("-\\s*\\d+$")

    // ── Routing ──────────────────────────────────────────────────────────────

    /**
     * Fetches a walking route from [from] to [to] using the OSRM public API.
     * Returns turn-by-turn [RouteResult] or null on failure.
     */
    suspend fun fetchRoute(from: LatLon, to: LatLon): RouteResult? = withContext(Dispatchers.IO) {
        // overview=full returns the road polyline. The old call asked for
        // geojson geometry but then set overview=false, so no geometry ever
        // arrived and off-route detection had nothing to measure against.
        val url = "https://router.project-osrm.org/route/v1/walking/" +
                "${from.lon},${from.lat};${to.lon},${to.lat}" +
                "?steps=true&geometries=geojson&overview=full"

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
            var arrival: LatLon? = null
            for (i in 0 until stepsArr.length()) {
                val step        = stepsArr.getJSONObject(i)
                val maneuver    = step.getJSONObject("maneuver")
                val locArr      = maneuver.getJSONArray("location")
                val stepLon     = locArr.getDouble(0)
                val stepLat     = locArr.getDouble(1)
                val dist        = step.getDouble("distance")
                val bearing     = maneuver.optDouble("bearing_after", 0.0)
                val instruction = buildInstruction(step)

                // The arrive manoeuvre has no spoken instruction but it is the
                // only thing that says where the route actually ends.
                if (maneuver.optString("type") == "arrive") {
                    arrival = LatLon(stepLat, stepLon)
                }
                if (instruction.isBlank()) continue  // skip empty / arrive steps
                steps.add(RouteStep(instruction, dist, stepLat, stepLon, bearing))
            }

            val geometry = parseGeometry(route.optJSONObject("geometry"))

            Log.d(
                "RoutingManager",
                "Route: ${totalM}m, ${totalSec}s, ${steps.size} steps, " +
                        "${geometry.size} geometry points, arrival=$arrival"
            )
            RouteResult(
                totalM,
                totalSec,
                steps,
                geometry,
                arrival ?: geometry.lastOrNull() ?: to
            )
        } catch (e: Exception) {
            Log.e("RoutingManager", "Routing failed", e)
            null
        }
    }

    /** GeoJSON LineString coordinates are [lon, lat] pairs, in that order. */
    private fun parseGeometry(geometry: JSONObject?): List<LatLon> {
        val coords = geometry?.optJSONArray("coordinates") ?: return emptyList()
        val points = ArrayList<LatLon>(coords.length())
        for (i in 0 until coords.length()) {
            val pair = coords.optJSONArray(i) ?: continue
            if (pair.length() < 2) continue
            points.add(LatLon(pair.getDouble(1), pair.getDouble(0)))
        }
        return points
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
                val exitStr = when (exit) {
                    1 -> "first"; 2 -> "second"; 3 -> "third"; 4 -> "fourth"
                    5 -> "fifth"; 6 -> "sixth"; else -> "${exit}th"
                }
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
}
