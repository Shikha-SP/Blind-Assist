package io.github.shikhasp.netra.feature.navigation

import io.github.shikhasp.netra.core.geo.Geo
import io.github.shikhasp.netra.core.geo.LatLon

/**
 * Immutable snapshot of an active navigation session, rendered by
 * [io.github.shikhasp.netra.feature.navigation.NavigationScreen] and produced by
 * [NavigationEngine].
 */
data class NavigationState(
    /** True while navigation is running. */
    val isActive: Boolean = false,

    /** Clean display name of the destination, e.g. "Thamel, Kathmandu". */
    val destinationName: String = "",

    /** The full route returned by OSRM. */
    val routeResult: RouteResult? = null,

    /**
     * LatLon of the final destination.
     * Stored separately so rerouting always has the original target.
     */
    val destinationLatLon: LatLon? = null,

    /** Index of the step the user is currently navigating toward. */
    val currentStepIndex: Int = 0,

    /** Live distance (metres) from the user to the next turn waypoint. */
    val distanceToNextTurn: Float = 0f,

    /** Metres still to walk, measured along the route rather than as the crow flies. */
    val remainingMeters: Double = 0.0,

    /** True while a re-route HTTP request is in-flight. */
    val isRerouting: Boolean = false,

    /** True once the user has reached the destination. */
    val isArrived: Boolean = false,

    /** True when the walker has strayed far enough from the road to matter. */
    val isOffRoute: Boolean = false,

    /**
     * True when the GPS fix is too vague to navigate on. Surfaced rather than
     * silently ignored: standing still hearing nothing is indistinguishable
     * from the app having crashed.
     */
    val isGpsWeak: Boolean = false,

    /** Which way the user is facing, degrees from true north, if known. */
    val userHeading: Double? = null,

    /** Bearing from the user to the next turn, degrees from true north. */
    val bearingToNextTurn: Double? = null,
) {
    /** The step the user is currently heading toward. */
    val currentStep: RouteStep?
        get() = routeResult?.steps?.getOrNull(currentStepIndex)

    /** The step AFTER the current one (shown in the top HUD). */
    val nextStep: RouteStep?
        get() = routeResult?.steps?.getOrNull(currentStepIndex + 1)

    /**
     * Where the next turn lies relative to the way the user is facing, e.g.
     * "on your right" — null when the heading is unknown.
     */
    val relativeTurnDirection: String?
        get() {
            val heading = userHeading ?: return null
            val bearing = bearingToNextTurn ?: return null
            return Geo.relativeDirection(Geo.bearingDelta(heading, bearing))
        }
}
