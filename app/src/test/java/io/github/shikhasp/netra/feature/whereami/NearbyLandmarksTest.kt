package io.github.shikhasp.netra.feature.whereami

import io.github.shikhasp.netra.core.geo.LatLon
import io.github.shikhasp.netra.core.speech.SpokenUnits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NearbyLandmarksTest {
    private val here = LatLon(27.7150, 85.3250)
    private fun at(northM: Double, eastM: Double) = LatLon(here.lat + northM / 111_320.0, here.lon + eastM / 98_550.0)

    private val bank = Landmark("Sanima Bank", at(0.0, 20.0), "bank")
    private val cafe = Landmark("Ktm Espresso", at(40.0, 0.0), "cafe")
    private val far = Landmark("Narayanhiti Museum", at(400.0, 0.0), "museum")

    @Test
    fun `lists the closest places with distance and direction`() {
        val answer = NearbyLandmarks.describe(here, 0.0, listOf(cafe, far, bank), SpokenUnits::formatDistance)
        assertEquals(
            "Nearest to you: Sanima Bank, 20 meters on your right. Ktm Espresso, a cafe, 40 meters straight ahead. " +
                "Say take me to, and a name, to go there.",
            answer
        )
    }

    @Test
    fun `nothing close by`() {
        val answer = NearbyLandmarks.describe(here, null, listOf(far), SpokenUnits::formatDistance)
        assertTrue(answer, answer.startsWith("I couldn't find any named places"))
    }

    @Test
    fun `finds a listed place by name`() {
        assertEquals(bank, NearbyLandmarks.find(listOf("sanima bank"), listOf(bank, cafe)))
        assertEquals(cafe, NearbyLandmarks.find(listOf("ktm espresso"), listOf(bank, cafe)))
        assertNull(NearbyLandmarks.find(listOf("thamel"), listOf(bank, cafe)))
    }

    @Test
    fun `callouts name a place being passed, once`() {
        val callouts = LandmarkCallouts(gapMs = 0)
        val passing = callouts.next(here, 0.0, listOf(bank), nowMs = 0)
        assertEquals("Passing Sanima Bank, on your right.", passing)
        assertNull(callouts.next(here, 0.0, listOf(bank), nowMs = 1_000))
    }

    @Test
    fun `callouts wait between places and skip ones behind`() {
        val callouts = LandmarkCallouts(gapMs = 20_000)
        val behind = Landmark("Old Temple", at(-20.0, 0.0))
        assertNull(callouts.next(here, 0.0, listOf(behind), nowMs = 0))
        callouts.next(here, 0.0, listOf(bank), nowMs = 0)
        val near = Landmark("Nabil Bank", at(15.0, 0.0))
        assertNull(callouts.next(here, 0.0, listOf(near), nowMs = 5_000))
        assertEquals("Passing Nabil Bank, straight ahead.", callouts.next(here, 0.0, listOf(near), nowMs = 25_000))
    }

    @Test
    fun `callouts are only for places within reach`() {
        assertNull(LandmarkCallouts().next(here, 0.0, listOf(cafe), nowMs = 0))
    }
}
