package com.example.blindassist.routing

/**
 * Holds the full state of an active navigation session.
 * Passed down to [NavigationScreen] for rendering and used by
 * the step-tracking loop in MainActivity.
 */
data class NavigationState(
    /** True while navigation is running. */
    val isActive: Boolean = false,

    /** Clean display name of the destination, e.g. "Thamel, Kathmandu". */
    val destinationName: String = "",

    /** The full route returned by OSRM. */
    val routeResult: RouteResult? = null,

    /**
     * LatLon of the final destination (the last step's location).
     * Stored separately so rerouting always has the original target.
     */
    val destinationLatLon: LatLon? = null,

    /** Index of the step the user is currently navigating toward. */
    val currentStepIndex: Int = 0,

    /** Live distance (metres) from the user to the next turn waypoint. */
    val distanceToNextTurn: Float = 0f,

    /** True while a re-route HTTP request is in-flight. */
    val isRerouting: Boolean = false,

    /** True once the user has reached the destination. */
    val isArrived: Boolean = false
) {
    /** The step the user is currently heading toward. */
    val currentStep: RouteStep?
        get() = routeResult?.steps?.getOrNull(currentStepIndex)

    /** The step AFTER the current one (shown in the top HUD). */
    val nextStep: RouteStep?
        get() = routeResult?.steps?.getOrNull(currentStepIndex + 1)

    /**
     * Sum of distances for all steps from [currentStepIndex] onward.
     * Gives a rough "remaining distance" without real-time route recalculation.
     */
    val remainingMeters: Double
        get() = routeResult?.steps?.drop(currentStepIndex)?.sumOf { it.distanceMeters } ?: 0.0
}
