package com.example.blindassist.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

class LocationHelper(private val context: Context) {

    private val fusedLocationClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)

    private var locationCallback: LocationCallback? = null

    companion object {
        fun hasLocationPermission(context: Context): Boolean {
            val fineGranted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

            val coarseGranted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

            return fineGranted || coarseGranted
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
                        Log.d("LocationHelper", "Last location: ${location.latitude}, ${location.longitude}")
                        onLocationReceived(location)
                    } else {
                        Log.d("LocationHelper", "Last location was null, requesting single update...")
                        requestSingleUpdate(onLocationReceived)
                    }
                }
                .addOnFailureListener { e ->
                    Log.e("LocationHelper", "Failed to get last location", e)
                    onLocationReceived(null)
                }
        } catch (e: SecurityException) {
            Log.e("LocationHelper", "SecurityException reading location", e)
            onLocationReceived(null)
        }
    }

    /**
     * Requests continuous location updates.
     */
    fun startLocationUpdates(onLocationUpdated: (Location) -> Unit) {
        if (!hasLocationPermission(context)) return

        val locationRequest = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY, 5000L
        ).apply {
            setMinUpdateIntervalMillis(2000L)
        }.build()

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                for (location in result.locations) {
                    onLocationUpdated(location)
                }
            }
        }

        try {
            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                locationCallback!!,
                Looper.getMainLooper()
            )
        } catch (e: SecurityException) {
            Log.e("LocationHelper", "SecurityException starting location updates", e)
        }
    }

    /**
     * Stop location updates.
     */
    fun stopLocationUpdates() {
        locationCallback?.let {
            fusedLocationClient.removeLocationUpdates(it)
            locationCallback = null
        }
    }

    private fun requestSingleUpdate(onLocationReceived: (Location?) -> Unit) {
        if (!hasLocationPermission(context)) return

        val singleRequest = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY, 1000L
        ).setMaxUpdates(1).build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation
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
            Log.e("LocationHelper", "SecurityException requesting single update", e)
        }
    }
}
