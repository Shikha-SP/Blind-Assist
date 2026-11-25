package io.github.shikhasp.netra.core.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "LocationHelper"

/** How aggressively to poll the GPS. */
enum class LocationMode {
    /** Cheap background fix so a route can start the moment the user asks for one. */
    IDLE,

    /** Tight loop used while walking a route. */
    NAVIGATING,
}

class LocationHelper(private val context: Context) {

    private val fusedLocationClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)

    private var locationCallback: LocationCallback? = null

    /** Most recent fix seen by this helper, whatever asked for it. */
    @Volatile
    var lastKnown: Location? = null
        private set

    companion object {
        /** Permissions that must be granted before any of this works. */
        val PERMISSIONS = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )

        fun hasLocationPermission(context: Context): Boolean {
            val fineGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

            val coarseGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

            return fineGranted || coarseGranted
        }

        /** True only for ACCESS_FINE_LOCATION — coarse alone is useless for turn-by-turn. */
        fun hasPreciseLocationPermission(context: Context): Boolean = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        /**
         * True when the device's location toggle is on. Permission alone is not
         * enough: with Location switched off in Quick Settings every request
         * silently returns nothing, which looked like "GPS is broken".
         */
        fun isLocationEnabled(context: Context): Boolean = try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            lm?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true ||
                lm?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true
        } catch (e: Exception) {
            Log.e(TAG, "Could not read location provider state", e)
            false
        }

        /** A fix this stale or this vague should not be used to start a route. */
        private const val MAX_FIX_AGE_MS = 2 * 60 * 1000L
        private const val MAX_USABLE_ACCURACY_M = 100f

        /** A fix older than this isn't where the user is now. */
        private const val RECENT_FIX_MS = 10_000L

        fun isUsable(location: Location?): Boolean {
            if (location == null) return false
            val age = System.currentTimeMillis() - location.time
            if (age > MAX_FIX_AGE_MS) return false
            if (location.hasAccuracy() && location.accuracy > MAX_USABLE_ACCURACY_M) return false
            return true
        }
    }

    /**
     * Attempts to fetch the last known location.
     */
    fun getLastLocation(onLocationReceived: (Location?) -> Unit) {
        if (!hasLocationPermission(context)) {
            onLocationReceived(null)
            return
        }

        try {
            fusedLocationClient.lastLocation
                .addOnSuccessListener { location ->
                    if (location != null) {
                        Log.d(TAG, "Last location: ${location.latitude}, ${location.longitude}")
                        lastKnown = location
                        onLocationReceived(location)
                    } else {
                        Log.d(TAG, "Last location was null, requesting single update...")
                        requestSingleUpdate(onLocationReceived)
                    }
                }
                .addOnFailureListener { e ->
                    Log.e(TAG, "Failed to get last location", e)
                    onLocationReceived(null)
                }
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException reading location", e)
            onLocationReceived(null)
        }
    }

    /**
     * Requests continuous location updates in the given [mode].
     *
     * Safe to call repeatedly: any existing subscription is torn down first, so
     * switching between idle and navigating never leaks a callback.
     */
    fun startLocationUpdates(
        mode: LocationMode = LocationMode.NAVIGATING,
        onLocationUpdated: (Location) -> Unit,
    ) {
        if (!hasLocationPermission(context)) {
            Log.w(TAG, "startLocationUpdates called without permission")
            return
        }

        stopLocationUpdates()

        val (intervalMs, minIntervalMs, priority) = when (mode) {
            LocationMode.NAVIGATING -> Triple(2000L, 1000L, Priority.PRIORITY_HIGH_ACCURACY)
            LocationMode.IDLE -> Triple(15000L, 5000L, Priority.PRIORITY_BALANCED_POWER_ACCURACY)
        }

        val locationRequest = LocationRequest.Builder(priority, intervalMs)
            .setMinUpdateIntervalMillis(minIntervalMs)
            .setWaitForAccurateLocation(false)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val location = result.lastLocation ?: return
                lastKnown = location
                onLocationUpdated(location)
            }
        }
        locationCallback = callback

        try {
            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                callback,
                Looper.getMainLooper()
            )
            Log.d(TAG, "Location updates started in $mode mode")
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException starting location updates", e)
            locationCallback = null
        }
    }

    /**
     * Stop location updates.
     */
    fun stopLocationUpdates() {
        locationCallback?.let {
            fusedLocationClient.removeLocationUpdates(it)
            locationCallback = null
            Log.d(TAG, "Location updates stopped")
        }
    }

    /**
     * Suspends until a usable fix arrives or [timeoutMs] elapses, returning null on
     * timeout. Used so asking for directions waits a few seconds for the GPS
     * instead of immediately giving up with "step outside and try again".
     */
    suspend fun awaitFix(timeoutMs: Long = 20_000L): Location? {
        lastKnown?.takeIf { isUsable(it) }?.let { return it }
        if (!hasLocationPermission(context)) return null

        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
                    .setMinUpdateIntervalMillis(500L)
                    .setWaitForAccurateLocation(false)
                    .build()

                val callback = object : LocationCallback() {
                    override fun onLocationResult(result: LocationResult) {
                        val loc = result.lastLocation ?: return
                        lastKnown = loc
                        fusedLocationClient.removeLocationUpdates(this)
                        if (cont.isActive) cont.resume(loc)
                    }
                }

                cont.invokeOnCancellation { fusedLocationClient.removeLocationUpdates(callback) }

                try {
                    fusedLocationClient.requestLocationUpdates(
                        request,
                        callback,
                        Looper.getMainLooper()
                    )
                } catch (e: SecurityException) {
                    Log.e(TAG, "SecurityException awaiting fix", e)
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    /**
     * The most accurate fix the GPS can give within [timeoutMs]: returns as soon
     * as one is within [targetAccuracyM], otherwise the best seen by the
     * timeout. For "where am I?" and emergencies, where the cheap background
     * fix (often 50–100 m out, from Wi-Fi and cell towers) isn't good enough.
     */
    suspend fun awaitPreciseFix(targetAccuracyM: Float, timeoutMs: Long): Location? {
        if (!hasLocationPermission(context)) return null
        val recent = lastKnown?.takeIf { ageMs(it) < RECENT_FIX_MS }
        if (recent != null && recent.hasAccuracy() && recent.accuracy <= targetAccuracyM) return recent
        var best: Location? = recent
        val precise = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
                    .setMinUpdateIntervalMillis(500L)
                    .setWaitForAccurateLocation(true)
                    .build()
                val callback = object : LocationCallback() {
                    override fun onLocationResult(result: LocationResult) {
                        val loc = result.lastLocation ?: return
                        lastKnown = loc
                        if (isMoreAccurate(loc, best)) best = loc
                        if (loc.hasAccuracy() && loc.accuracy <= targetAccuracyM) {
                            fusedLocationClient.removeLocationUpdates(this)
                            if (cont.isActive) cont.resume(loc)
                        }
                    }
                }
                cont.invokeOnCancellation { fusedLocationClient.removeLocationUpdates(callback) }
                try {
                    fusedLocationClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
                } catch (e: SecurityException) {
                    Log.e(TAG, "SecurityException awaiting a precise fix", e)
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
        return (precise ?: best).also { Log.d(TAG, "Precise fix: accuracy=${it?.accuracy}") }
    }

    private fun isMoreAccurate(candidate: Location, current: Location?): Boolean {
        if (current == null) return true
        if (!candidate.hasAccuracy()) return false
        return !current.hasAccuracy() || candidate.accuracy < current.accuracy
    }

    private fun ageMs(location: Location): Long = (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000

    private fun requestSingleUpdate(onLocationReceived: (Location?) -> Unit) {
        if (!hasLocationPermission(context)) {
            onLocationReceived(null)
            return
        }

        val singleRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
            .setMaxUpdates(1)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation
                if (loc != null) lastKnown = loc
                onLocationReceived(loc)
                fusedLocationClient.removeLocationUpdates(this)
            }
        }

        try {
            fusedLocationClient.requestLocationUpdates(
                singleRequest,
                callback,
                Looper.getMainLooper()
            )
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException requesting single update", e)
            onLocationReceived(null)
        }
    }

    /**
     * Converts a [Location] into a human-readable street/city address.
     */
    fun getReadableAddress(location: Location, onAddressResult: (String) -> Unit) {
        try {
            val geocoder = android.location.Geocoder(context, java.util.Locale.getDefault())
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                geocoder.getFromLocation(
                    location.latitude,
                    location.longitude,
                    1,
                    object : android.location.Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<android.location.Address>) {
                            val addr = addresses.firstOrNull()
                            onAddressResult(formatAddress(addr, location))
                        }

                        override fun onError(errorMessage: String?) {
                            onAddressResult(fallbackCoordinatesString(location))
                        }
                    }
                )
            } else {
                @Suppress("DEPRECATION")
                val addresses = geocoder.getFromLocation(location.latitude, location.longitude, 1)
                val addr = addresses?.firstOrNull()
                onAddressResult(formatAddress(addr, location))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Geocoding error", e)
            onAddressResult(fallbackCoordinatesString(location))
        }
    }

    private fun formatAddress(addr: android.location.Address?, location: Location): String {
        if (addr == null) return fallbackCoordinatesString(location)
        val parts = mutableListOf<String>()

        val street = addr.thoroughfare ?: addr.subLocality ?: addr.featureName
        if (!street.isNullOrBlank() && street != addr.locality) parts.add(street)

        val city = addr.locality ?: addr.subAdminArea ?: addr.adminArea
        if (!city.isNullOrBlank()) parts.add(city)

        val country = addr.countryName
        if (!country.isNullOrBlank() && parts.size < 2) parts.add(country)

        return if (parts.isNotEmpty()) parts.joinToString(", ") else fallbackCoordinatesString(location)
    }

    private fun fallbackCoordinatesString(location: Location): String = "Lat: ${"%.4f".format(location.latitude)}, Lon: ${"%.4f".format(location.longitude)}"
}
