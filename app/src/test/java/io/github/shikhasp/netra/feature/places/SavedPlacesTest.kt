package io.github.shikhasp.netra.feature.places

import io.github.shikhasp.netra.core.geo.LatLon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedPlacesTest {
    private var stored: String? = null
    private fun places() = SavedPlaces(load = { stored }, save = { stored = it })

    private val gate = LatLon(27.7150, 85.3250)
    private val office = LatLon(27.7000, 85.3100)

    @Test
    fun `names are cleaned up`() {
        assertEquals("Home", SavedPlaces.cleanName("my home"))
        assertEquals("Office", SavedPlaces.cleanName("the office please"))
        assertEquals("Ram's Gate", SavedPlaces.cleanName("Ram's gate."))
        assertNull(SavedPlaces.cleanName("this place"))
    }

    @Test
    fun `a saved place is found again after a restart`() {
        places().put("my home", gate, 6f)
        val found = places().find(listOf("home"))!!
        assertEquals("Home", found.name)
        assertEquals(gate, found.at)
        assertEquals(6f, found.accuracyM)
    }

    @Test
    fun `saving the same name again replaces it`() {
        assertFalse(places().put("office", gate, null)!!.second)
        assertTrue(places().put("Office", office, null)!!.second)
        assertEquals(listOf(office), places().all.map { it.at })
    }

    @Test
    fun `a misheard name still finds the place`() {
        places().put("office", office, null)
        assertEquals("Office", places().find(listOf("the ofice"))?.name)
        assertEquals("Office", places().find(listOf("offic"))?.name)
    }

    @Test
    fun `short names need to match exactly`() {
        places().put("gym", gate, null)
        assertNull(places().find(listOf("jim's")))
        assertEquals("Gym", places().find(listOf("gym"))?.name)
    }

    @Test
    fun `deleting a place`() {
        places().put("home", gate, null)
        assertEquals("Home", places().remove("my home")?.name)
        assertTrue(places().all.isEmpty())
        assertNull(places().remove("home"))
    }
}
