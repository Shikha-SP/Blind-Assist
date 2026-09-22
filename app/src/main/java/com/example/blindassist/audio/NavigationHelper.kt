package com.example.blindassist.audio

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log

object NavigationHelper {

    /**
     * Opens Google Maps turn-by-turn navigation to [destination].
     * Falls back to a geo search if Maps is not installed.
     */
    fun navigateTo(context: Context, destination: String) {
        val encoded = Uri.encode(destination)
        // google.navigation:q=<dest> triggers turn-by-turn in Maps
        val mapsUri  = Uri.parse("google.navigation:q=$encoded")
        val mapsIntent = Intent(Intent.ACTION_VIEW, mapsUri).apply {
            setPackage("com.google.android.apps.maps")
        }

        if (mapsIntent.resolveActivity(context.packageManager) != null) {
            Log.d("NavigationHelper", "Launching Maps navigation to: $destination")
            context.startActivity(mapsIntent)
        } else {
            // Maps not installed → open browser geo search as fallback
            Log.w("NavigationHelper", "Maps not found, falling back to geo URI")
            val geoUri    = Uri.parse("geo:0,0?q=$encoded")
            val geoIntent = Intent(Intent.ACTION_VIEW, geoUri)
            if (geoIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(geoIntent)
            } else {
                Log.e("NavigationHelper", "No map app found at all")
            }
        }
    }
}
