package io.github.shikhasp.netra.feature.navigation

import io.github.shikhasp.netra.core.geo.LatLon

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
    /** Human-readable, e.g. "Turn left onto Thamel Marg". */
    val instruction: String,
    val distanceMeters: Double,
    /** Where this step starts. */
    val lat: Double,
    val lon: Double,
    /**
     * Compass bearing the walker should be heading once this manoeuvre is done.
     * Drives the spoken heading guidance ("you are facing the wrong way").
     */
    val bearingAfter: Double = 0.0,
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
    val destination: LatLon? = null,
)
