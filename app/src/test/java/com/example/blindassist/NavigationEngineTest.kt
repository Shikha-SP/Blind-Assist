package com.example.blindassist

import com.example.blindassist.routing.Fix
import com.example.blindassist.routing.Geo
import com.example.blindassist.routing.LatLon
import com.example.blindassist.routing.NavEvent
import com.example.blindassist.routing.NavigationEngine
import com.example.blindassist.routing.NavigationState
import com.example.blindassist.routing.RouteResult
import com.example.blindassist.routing.RouteStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoTest {

    private val kathmandu = LatLon(27.7172, 85.3240)

    @Test
    fun `distance matches a known separation`() {
        // 0.001 degrees of latitude is ~111.2 m anywhere on Earth.
        val north = LatLon(kathmandu.lat + 0.001, kathmandu.lon)
        assertEquals(111.2, Geo.distance(kathmandu, north), 1.0)
    }

    @Test
    fun `longitude distance shrinks with latitude`() {
        val east = LatLon(kathmandu.lat, kathmandu.lon + 0.001)
        // cos(27.72 deg) ~= 0.885, so ~98.4 m rather than a full 111 m.
        assertEquals(98.4, Geo.distance(kathmandu, east), 1.5)
    }

    @Test
    fun `bearing points the right way`() {
        assertEquals(0.0, Geo.bearing(kathmandu, LatLon(kathmandu.lat + 0.01, kathmandu.lon)), 1.0)
        assertEquals(90.0, Geo.bearing(kathmandu, LatLon(kathmandu.lat, kathmandu.lon + 0.01)), 1.0)
        assertEquals(180.0, Geo.bearing(kathmandu, LatLon(kathmandu.lat - 0.01, kathmandu.lon)), 1.0)
    }

    @Test
    fun `bearing delta wraps across north`() {
        assertEquals(20.0, Geo.bearingDelta(350.0, 10.0), 0.001)
        assertEquals(-20.0, Geo.bearingDelta(10.0, 350.0), 0.001)
        assertEquals(180.0, Geo.bearingDelta(0.0, 180.0), 0.001)
    }

    @Test
    fun `point on the line has no cross track distance`() {
        val a = LatLon(27.7172, 85.3240)
        val b = LatLon(27.7272, 85.3240)
        val midpoint = LatLon(27.7222, 85.3240)
        assertTrue(Geo.distanceToSegment(midpoint, a, b) < 1.0)
    }

    @Test
    fun `point beside the line measures the perpendicular`() {
        val a = LatLon(27.7172, 85.3240)
        val b = LatLon(27.7272, 85.3240)
        val beside = LatLon(27.7222, 85.3250)  // ~98 m east of the line
        assertEquals(98.4, Geo.distanceToSegment(beside, a, b), 2.0)
    }

    @Test
    fun `point past the end measures to the endpoint not the infinite line`() {
        val a = LatLon(27.7172, 85.3240)
        val b = LatLon(27.7182, 85.3240)          // ~111 m long segment
        val beyond = LatLon(27.7192, 85.3240)     // ~111 m past b
        assertEquals(111.2, Geo.distanceToSegment(beyond, a, b), 2.0)
    }

    @Test
    fun `empty path is never considered on route`() {
        assertEquals(Double.MAX_VALUE, Geo.distanceToPath(kathmandu, emptyList()), 0.0)
    }

    @Test
    fun `relative direction turns bearing deltas into usable words`() {
        assertEquals("straight ahead", Geo.relativeDirection(0.0))
        assertEquals("straight ahead", Geo.relativeDirection(-20.0))
        assertEquals("on your right", Geo.relativeDirection(90.0))
        assertEquals("on your left", Geo.relativeDirection(-90.0))
        assertEquals("behind you", Geo.relativeDirection(180.0))
        assertEquals("behind you", Geo.relativeDirection(-170.0))
    }

    @Test
    fun `compass points name the eight directions`() {
        assertEquals("north", Geo.compassPoint(0.0))
        assertEquals("north", Geo.compassPoint(359.0))
        assertEquals("east", Geo.compassPoint(90.0))
        assertEquals("south-west", Geo.compassPoint(225.0))
    }
}

class NavigationEngineTest {

    // A straight 500 m route due north, with one turn 200 m in.
    private val start = LatLon(27.7000, 85.3000)
    private fun north(meters: Double) = LatLon(start.lat + meters / 111_200.0, start.lon)

    private val turnPoint = north(200.0)
    private val destination = north(500.0)

    private val route = RouteResult(
        totalMeters = 500.0,
        totalSeconds = 380.0,
        steps = listOf(
            RouteStep("Head north on Main Road", 200.0, turnPoint.lat, turnPoint.lon, 0.0)
        ),
        geometry = (0..50).map { north(it * 10.0) },
        destination = destination
    )

    private fun state() = NavigationState(
        isActive = true,
        destinationName = "Thamel",
        routeResult = route,
        destinationLatLon = destination,
        currentStepIndex = 0
    )

    private fun fixAt(point: LatLon, accuracy: Float = 8f, timeMs: Long = 1000L, heading: Double? = null, speed: Float? = 1.2f) =
        Fix(point, accuracy, timeMs, heading, speed)

    private fun sayings(events: List<NavEvent>) =
        events.filterIsInstance<NavEvent.Say>().map { it.text }

    // ── The early-arrival bug ────────────────────────────────────────────────

    @Test
    fun `does not announce arrival at the last turn`() {
        val engine = NavigationEngine()
        // Standing exactly on the final turn point, 300 m short of the destination.
        val update = engine.update(state(), fixAt(turnPoint))
        assertFalse(
            "arrival must not fire at the last manoeuvre",
            update.state.isArrived
        )
        assertTrue(update.events.none { it is NavEvent.Arrived })
    }

    @Test
    fun `announces arrival at the actual destination`() {
        val engine = NavigationEngine()
        val update = engine.update(state().copy(currentStepIndex = 1), fixAt(destination))
        assertTrue(update.state.isArrived)
        assertTrue(update.events.any { it is NavEvent.Arrived })
        assertTrue(sayings(update.events).any { it.contains("arrived at Thamel") })
    }

    // ── Off-route detection ──────────────────────────────────────────────────

    @Test
    fun `walking towards a distant turn is not off route`() {
        // The old logic measured distance to the next turn, so being 200 m from
        // it -- i.e. at the start of the leg -- looked like having left the route.
        val engine = NavigationEngine()
        val update = engine.update(state(), fixAt(start))
        assertFalse(update.state.isOffRoute)
        assertTrue(update.events.none { it is NavEvent.Reroute })
    }

    @Test
    fun `straying from the road triggers a reroute after several fixes`() {
        val engine = NavigationEngine()
        var current = state()
        // 200 m east of the route line, well beyond any accuracy allowance.
        val strayed = LatLon(north(100.0).lat, start.lon + 0.002)

        var rerouted = false
        repeat(3) { i ->
            val update = engine.update(current, fixAt(strayed, timeMs = 1000L + i * 2000L))
            current = update.state
            if (update.events.any { it is NavEvent.Reroute }) rerouted = true
        }
        assertTrue("three off-route fixes should trigger a reroute", rerouted)
    }

    @Test
    fun `a single bad fix does not trigger a reroute`() {
        val engine = NavigationEngine()
        val strayed = LatLon(north(100.0).lat, start.lon + 0.002)
        val update = engine.update(state(), fixAt(strayed))
        assertTrue(update.events.none { it is NavEvent.Reroute })
    }

    // ── Callouts ─────────────────────────────────────────────────────────────

    @Test
    fun `uses walking callout distances`() {
        val engine = NavigationEngine()
        val far = engine.update(state(), fixAt(north(120.0)))
        assertTrue("100 m callout", sayings(far.events).any { it.contains("100 meters") })

        val mid = engine.update(far.state, fixAt(north(175.0), timeMs = 3000L))
        assertTrue("30 m callout", sayings(mid.events).any { it.contains("30 meters") })
    }

    @Test
    fun `each callout fires only once`() {
        val engine = NavigationEngine()
        var current = state()
        var farCallouts = 0
        listOf(120.0, 115.0, 110.0, 105.0).forEachIndexed { i, m ->
            val update = engine.update(current, fixAt(north(m), timeMs = 1000L + i * 1000L))
            current = update.state
            farCallouts += sayings(update.events).count { it.contains("100 meters") }
        }
        assertEquals(1, farCallouts)
    }

    @Test
    fun `reaching the turn advances the step`() {
        val engine = NavigationEngine()
        val update = engine.update(state(), fixAt(turnPoint))
        assertEquals(1, update.state.currentStepIndex)
        assertTrue(sayings(update.events).any { it.contains("now") })
    }

    // ── GPS quality ──────────────────────────────────────────────────────────

    @Test
    fun `a hopeless fix is reported rather than silently ignored`() {
        val engine = NavigationEngine()
        val update = engine.update(state(), fixAt(start, accuracy = 90f))
        assertTrue(update.state.isGpsWeak)
        assertTrue(sayings(update.events).any { it.contains("GPS signal is weak") })
    }

    @Test
    fun `the weak gps warning is not repeated on every fix`() {
        val engine = NavigationEngine()
        var current = state()
        var warnings = 0
        repeat(5) { i ->
            val update = engine.update(current, fixAt(start, accuracy = 90f, timeMs = 1000L + i * 1000L))
            current = update.state
            warnings += sayings(update.events).count { it.contains("GPS signal is weak") }
        }
        assertEquals(1, warnings)
    }

    // ── Heading guidance ─────────────────────────────────────────────────────

    @Test
    fun `warns when walking away from the route`() {
        val engine = NavigationEngine()
        // Route runs north; the walker is facing south.
        val update = engine.update(state(), fixAt(start, heading = 180.0, speed = 1.3f))
        assertTrue(sayings(update.events).any { it.contains("wrong way") })
    }

    @Test
    fun `does not nag someone standing still`() {
        val engine = NavigationEngine()
        val update = engine.update(state(), fixAt(start, heading = 180.0, speed = 0.1f))
        assertTrue(sayings(update.events).none { it.contains("wrong way") })
    }

    @Test
    fun `says nothing about heading when facing the right way`() {
        val engine = NavigationEngine()
        val update = engine.update(state(), fixAt(start, heading = 5.0, speed = 1.3f))
        assertTrue(sayings(update.events).none { it.contains("wrong way") })
    }

    // ── Departure and progress answers ───────────────────────────────────────

    @Test
    fun `departure tells the walker which way to face`() {
        val engine = NavigationEngine()
        val facingSouth = engine.departureAnnouncement(state(), fixAt(start, heading = 180.0))
        assertTrue(facingSouth, facingSouth.contains("turn"))

        val facingNorth = engine.departureAnnouncement(state(), fixAt(start, heading = 0.0))
        assertTrue(facingNorth, facingNorth.contains("facing the right way"))
    }

    @Test
    fun `progress answer reports remaining distance along the route`() {
        val engine = NavigationEngine()
        val update = engine.update(state(), fixAt(north(100.0)))
        val answer = engine.progressAnswer(update.state)
        assertTrue(answer, answer.contains("Thamel"))
        // ~400 m left, so it must not still be quoting the full 500 m.
        assertTrue(answer, answer.contains("400 meters") || answer.contains("390 meters"))
    }

    @Test
    fun `remaining distance follows the road not the crow`() {
        val engine = NavigationEngine()
        val update = engine.update(state(), fixAt(north(250.0)))
        assertEquals(250.0, update.state.remainingMeters, 25.0)
    }
}

class NavigationHelperFormatTest {

    private val fmt = com.example.blindassist.audio.NavigationHelper

    @Test
    fun `distances are rounded to something worth saying`() {
        assertEquals("250 meters", fmt.formatDistance(247.0))
        assertEquals("40 meters", fmt.formatDistance(41.0))
        assertEquals("1.4 kilometers", fmt.formatDistance(1420.0))
    }

    @Test
    fun `very short distances are described not counted`() {
        assertEquals("a few steps", fmt.formatDistance(1.0))
    }

    @Test
    fun `durations read naturally`() {
        assertEquals("less than a minute", fmt.formatDuration(30.0))
        assertEquals("about a minute", fmt.formatDuration(90.0))
        assertEquals("15 minutes", fmt.formatDuration(900.0))
        assertEquals("1 hour and 5 minutes", fmt.formatDuration(3900.0))
    }
}
