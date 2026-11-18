package io.github.shikhasp.netra.feature.navigation

import io.github.shikhasp.netra.core.geo.Geo
import io.github.shikhasp.netra.core.geo.LatLon
import io.github.shikhasp.netra.core.speech.SpokenUnits
import kotlin.math.abs
import kotlin.math.max

/** One GPS fix, plus whatever the compass knows. Android-free so it unit-tests. */
data class Fix(
    val point: LatLon,
    val accuracyM: Float,
    val timeMs: Long,
    /** Degrees from true north the user is facing, or null if unknown. */
    val heading: Double? = null,
    /** Metres per second, when the fix reports it. */
    val speedMps: Float? = null,
)

/** Something the app should do in response to a fix. */
sealed interface NavEvent {
    /** Speak this. [tag] lets a newer callout replace a queued stale one. */
    data class Say(val text: String, val flush: Boolean = false, val tag: String? = null) : NavEvent

    /** The route is finished. */
    data object Arrived : NavEvent

    /** Ask for a fresh route from here. */
    data class Reroute(val from: LatLon) : NavEvent

    /** Short buzz: the walker has drifted off the road. */
    data object OffRouteBuzz : NavEvent

    /** Double buzz: a turn is imminent. */
    data class TurnBuzz(val leftNotRight: Boolean) : NavEvent
}

data class NavUpdate(val state: NavigationState, val events: List<NavEvent>)

/**
 * Turn-by-turn progress tracking for a walker.
 *
 * Holds the per-route progress that used to live as loose `mutableSetOf` state
 * inside the composable in MainActivity, which made it impossible to test and
 * easy to leave stale across routes.
 *
 * Tuned for walking rather than driving throughout: the callout distances are
 * 100/30/10 metres rather than 200/50, thresholds scale with the reported GPS
 * accuracy, and off-route is judged against the road polyline instead of the
 * distance to the next turn.
 */
class NavigationEngine(private val prefsHeadingGuidance: () -> Boolean = { true }) {

    private val announced = mutableSetOf<String>()

    /** Consecutive fixes that landed far from the route. */
    private var offRouteStreak = 0

    // Null means "never", rather than 0. Comparing `now - 0L > cooldown` only
    // happens to work because wall-clock millis are enormous; it silently fails
    // for any smaller time base, including SystemClock.elapsedRealtime().
    private var lastRerouteAt: Long? = null
    private var lastGpsWarningAt: Long? = null
    private var lastHeadingNudgeAt: Long? = null

    /** Reset between routes so nothing carries over. */
    fun reset() {
        announced.clear()
        offRouteStreak = 0
        lastRerouteAt = null
        lastGpsWarningAt = null
        lastHeadingNudgeAt = null
    }

    /** True when [last] never happened, or happened longer ago than [cooldownMs]. */
    private fun due(last: Long?, now: Long, cooldownMs: Long): Boolean = last == null || now - last > cooldownMs

    private fun once(key: String, block: () -> Unit) {
        if (announced.add(key)) block()
    }

    /**
     * Folds a new fix into [state], returning the updated snapshot plus anything
     * that should be said or felt.
     */
    fun update(state: NavigationState, fix: Fix): NavUpdate {
        val route = state.routeResult
        if (!state.isActive || route == null || state.isRerouting) {
            return NavUpdate(state, emptyList())
        }

        val events = mutableListOf<NavEvent>()
        val accuracy = fix.accuracyM.coerceIn(MIN_ACCURACY, MAX_ACCURACY)

        // ── Unusable fix ─────────────────────────────────────────────────────
        if (fix.accuracyM > USABLE_ACCURACY) {
            if (due(lastGpsWarningAt, fix.timeMs, GPS_WARNING_COOLDOWN_MS)) {
                lastGpsWarningAt = fix.timeMs
                events += NavEvent.Say(
                    "The GPS signal is weak, so my directions may be off. " +
                        "Try moving away from tall buildings.",
                    tag = TAG_NAV
                )
            }
            return NavUpdate(state.copy(isGpsWeak = true), events)
        }

        val steps = route.steps
        val stepIdx = state.currentStepIndex
        val destination = route.destination ?: state.destinationLatLon

        // ── Arrival ──────────────────────────────────────────────────────────
        // Measured against the real destination, not the last turn. OSRM filters
        // its `arrive` manoeuvre out of `steps`, so judging arrival by the last
        // remaining step announced success at the final corner instead.
        val arriveThreshold = max(ARRIVE_BASE_M, accuracy * 1.5f)
        if (destination != null) {
            val toDestination = Geo.distance(fix.point, destination)
            if (toDestination < arriveThreshold) {
                events += NavEvent.Say(
                    "You have arrived at ${state.destinationName}.",
                    flush = true
                )
                events += NavEvent.Arrived
                return NavUpdate(
                    state.copy(
                        isActive = false,
                        isArrived = true,
                        isGpsWeak = false,
                        isOffRoute = false,
                        remainingMeters = 0.0
                    ),
                    events
                )
            }
        }

        if (stepIdx >= steps.size) {
            // Out of turns but not yet at the destination: keep walking, and say
            // how far is left rather than going silent.
            val remaining = remainingAlongRoute(route, fix.point)
            once("final_leg") {
                events += NavEvent.Say(
                    "Continue for ${SpokenUnits.formatDistance(remaining)} to " +
                        state.destinationName + ".",
                    tag = TAG_NAV
                )
            }
            return NavUpdate(
                state.copy(remainingMeters = remaining, isGpsWeak = false),
                events
            )
        }

        val step = steps[stepIdx]
        val distToStep = Geo.distance(fix.point, step.latLon)
        val bearingToStep = Geo.bearing(fix.point, step.latLon)
        val remaining = remainingAlongRoute(route, fix.point)

        var next = state.copy(
            distanceToNextTurn = distToStep.toFloat(),
            remainingMeters = remaining,
            userHeading = fix.heading,
            bearingToNextTurn = bearingToStep,
            isGpsWeak = false
        )

        // ── Off route ────────────────────────────────────────────────────────
        val offRouteThreshold = max(OFF_ROUTE_BASE_M, accuracy * 2.5f)
        val distToPath = Geo.distanceToPath(fix.point, route.geometry)
        val hasGeometry = route.geometry.size >= 2

        if (hasGeometry && distToPath > offRouteThreshold) {
            offRouteStreak++
        } else {
            offRouteStreak = 0
        }

        // Several fixes in a row, so one bad sample cannot trigger a reroute.
        if (offRouteStreak >= OFF_ROUTE_FIXES) {
            next = next.copy(isOffRoute = true)
            if (due(lastRerouteAt, fix.timeMs, REROUTE_COOLDOWN_MS)) {
                lastRerouteAt = fix.timeMs
                offRouteStreak = 0
                events += NavEvent.OffRouteBuzz
                events += NavEvent.Say("You've left the route. Recalculating.", flush = true)
                events += NavEvent.Reroute(fix.point)
                return NavUpdate(next.copy(isRerouting = true), events)
            }
            return NavUpdate(next, events)
        }
        next = next.copy(isOffRoute = false)

        // ── Reaching the current turn ────────────────────────────────────────
        val advanceThreshold = max(ADVANCE_BASE_M, accuracy)
        if (distToStep < advanceThreshold) {
            once("step_${stepIdx}_now") {
                events += NavEvent.Say("${step.instruction} now.", flush = true, tag = TAG_NAV)
                turnSide(step, fix)?.let { events += NavEvent.TurnBuzz(it) }
            }
            // Drop this step's callout keys so the same distances can fire again
            // for the next one.
            announced.removeAll { it.startsWith("step_${stepIdx}_") }
            return NavUpdate(next.copy(currentStepIndex = stepIdx + 1), events)
        }

        // ── Countdown, at walking distances ──────────────────────────────────
        val instruction = step.instruction.replaceFirstChar { it.lowercaseChar() }
        when {
            distToStep < NEAR_M -> once("step_${stepIdx}_near") {
                events += NavEvent.Say("In ${NEAR_M.toInt()} meters, $instruction.", tag = TAG_NAV)
            }

            distToStep < MID_M -> once("step_${stepIdx}_mid") {
                events += NavEvent.Say("In ${MID_M.toInt()} meters, $instruction.", tag = TAG_NAV)
            }

            distToStep < FAR_M -> once("step_${stepIdx}_far") {
                events += NavEvent.Say("In ${FAR_M.toInt()} meters, $instruction.", tag = TAG_NAV)
            }
        }

        // ── Facing the wrong way ─────────────────────────────────────────────
        // Only worth saying when the user is actually walking; someone standing
        // at a crossing turning to listen for traffic does not need correcting.
        val heading = fix.heading
        if (prefsHeadingGuidance() && heading != null && distToStep > advanceThreshold) {
            val delta = Geo.bearingDelta(heading, bearingToStep)
            val moving = (fix.speedMps ?: 0f) >= MOVING_MPS
            if (moving && abs(delta) > WRONG_WAY_DEGREES &&
                due(lastHeadingNudgeAt, fix.timeMs, HEADING_NUDGE_COOLDOWN_MS)
            ) {
                lastHeadingNudgeAt = fix.timeMs
                events += NavEvent.Say(
                    "You're heading the wrong way. The route is ${Geo.relativeDirection(delta)}.",
                    flush = true,
                    tag = TAG_NAV
                )
            }
        }

        return NavUpdate(next, events)
    }

    /**
     * The first thing said when a route starts: distance, time, and which way to
     * physically set off — the part a sighted user gets from the map.
     */
    fun departureAnnouncement(state: NavigationState, fix: Fix?): String {
        val route = state.routeResult ?: return ""
        val first = route.steps.firstOrNull()
        val distText = SpokenUnits.formatDistance(route.totalMeters)
        val timeText = SpokenUnits.formatDuration(route.totalSeconds)

        return buildString {
            append("Walking to ${state.destinationName}. ")
            append("$distText, about $timeText. ")
            if (first != null) {
                val heading = fix?.heading
                if (heading != null) {
                    val bearing = Geo.bearing(fix.point, first.latLon)
                    val delta = Geo.bearingDelta(heading, bearing)
                    append(
                        if (abs(delta) <= FACING_OK_DEGREES) {
                            "You're facing the right way. "
                        } else {
                            "First, turn ${Geo.relativeDirection(delta)}. "
                        }
                    )
                } else {
                    append("Head ${Geo.compassPoint(first.bearingAfter)}. ")
                }
                append(first.instruction).append(".")
            }
        }
    }

    /** Answer for "how much further?". */
    fun progressAnswer(state: NavigationState): String {
        if (!state.isActive) return "You're not navigating anywhere right now."
        val remaining = state.remainingMeters
        val walkingSeconds = remaining / WALKING_MPS
        return "About ${SpokenUnits.formatDistance(remaining)} left to " +
            "${state.destinationName}, roughly " +
            "${SpokenUnits.formatDuration(walkingSeconds)} of walking."
    }

    /** Answer for "which way now?". */
    fun nextTurnAnswer(state: NavigationState): String {
        val step = state.currentStep
            ?: return "Keep going straight to ${state.destinationName}."
        val distance = SpokenUnits.formatDistance(state.distanceToNextTurn.toDouble())
        val relative = state.relativeTurnDirection
        return if (relative != null) {
            "${step.instruction}, in $distance. It's $relative."
        } else {
            "${step.instruction}, in $distance."
        }
    }

    /** Metres left along the road, rather than straight-line to the destination. */
    private fun remainingAlongRoute(route: RouteResult, here: LatLon): Double {
        if (route.geometry.size < 2) {
            // No geometry: fall back to summing the steps still ahead.
            return route.steps.sumOf { it.distanceMeters }
        }
        val idx = Geo.nearestIndex(here, route.geometry)
        if (idx < 0) return route.totalMeters
        return Geo.distance(here, route.geometry[idx]) + Geo.pathLength(route.geometry, idx)
    }

    /** Which side a turn is on, for the haptic cue. Null when it is not a turn. */
    private fun turnSide(step: RouteStep, fix: Fix): Boolean? {
        val instruction = step.instruction.lowercase()
        return when {
            instruction.contains("left") -> true
            instruction.contains("right") -> false
            else -> null
        }
    }

    companion object {
        const val TAG_NAV = "nav"

        /** Walking callout distances, in metres. */
        const val FAR_M = 100.0
        const val MID_M = 30.0
        const val NEAR_M = 10.0

        private const val MIN_ACCURACY = 5f
        private const val MAX_ACCURACY = 60f

        /** Above this the fix is too vague to navigate on at walking scale. */
        private const val USABLE_ACCURACY = 40f

        private const val ADVANCE_BASE_M = 12f
        private const val ARRIVE_BASE_M = 18f
        private const val OFF_ROUTE_BASE_M = 25f

        /** Consecutive off-route fixes before believing it. */
        private const val OFF_ROUTE_FIXES = 3

        private const val REROUTE_COOLDOWN_MS = 20_000L
        private const val GPS_WARNING_COOLDOWN_MS = 45_000L
        private const val HEADING_NUDGE_COOLDOWN_MS = 15_000L

        /** Beyond this many degrees off, the walker is going the wrong way. */
        private const val WRONG_WAY_DEGREES = 75.0

        /** Within this, "you're facing the right way". */
        private const val FACING_OK_DEGREES = 30.0

        /** Roughly 2.5 km/h; below this the user is not really walking. */
        private const val MOVING_MPS = 0.7f

        /** Average pedestrian pace, ~5 km/h, for time estimates. */
        private const val WALKING_MPS = 1.35
    }
}
