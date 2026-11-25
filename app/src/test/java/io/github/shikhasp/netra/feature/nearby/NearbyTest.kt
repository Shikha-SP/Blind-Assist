package io.github.shikhasp.netra.feature.nearby

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NearbyTest {

    @Test
    fun `recognises the kind of place asked for`() {
        assertEquals("pharmacy", NearbyCategories.match("is there a medical shop near me")?.key)
        assertEquals("atm", NearbyCategories.match("where is the nearest ATM")?.key)
        assertEquals("bus_stop", NearbyCategories.match("closest bus stop")?.key)
        assertEquals("toilets", NearbyCategories.match("I need a toilet nearby")?.key)
        assertNull(NearbyCategories.match("what is an apple"))
    }

    @Test
    fun `only counts as nearby with a word like nearest or near me`() {
        assertTrue(NearbyCategories.isNearbyRequest("is there a pharmacy near me"))
        assertTrue(NearbyCategories.isNearbyRequest("take me to the nearest hospital"))
        assertFalse(NearbyCategories.isNearbyRequest("what is a pharmacy"))
        assertFalse(NearbyCategories.isNearbyRequest("what is around me"))
    }

    @Test
    fun `describes the nearest place and offers to go`() {
        val pharmacy = NearbyCategories.byKey("pharmacy")!!
        val text = NearbyAnswer.describe(
            pharmacy,
            listOf(
                NearbyPlace("Sunrise Pharmacy", 27.7, 85.3, 120.0, "on your left"),
                NearbyPlace(null, 27.7, 85.3, 300.0, null),
            ),
            formatDistance = { "${it.toInt()} meters" },
            radiusMeters = 1500,
        )
        assertEquals(
            "The nearest pharmacy is Sunrise Pharmacy, 120 meters away, on your left. " +
                "There's also another, 300 meters away. Shall I take you to Sunrise Pharmacy?",
            text,
        )
    }

    @Test
    fun `says so when nothing is found`() {
        val atm = NearbyCategories.byKey("atm")!!
        val text = NearbyAnswer.describe(atm, emptyList(), formatDistance = { "${it.toInt() / 1000} kilometers" }, radiusMeters = 4000)
        assertEquals("I couldn't find an ATM within 4 kilometers on the map.", text)
    }
}
