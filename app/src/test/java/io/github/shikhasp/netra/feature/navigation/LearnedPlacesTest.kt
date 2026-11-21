package io.github.shikhasp.netra.feature.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LearnedPlacesTest {

    private val bbNaxal = GeocodedPlace(27.7192, 85.3312, "Bhatbhateni, a supermarket in Naxal", "Bhatbhateni")
    private var stored: String? = null
    private fun places() = LearnedPlaces(load = { stored }, save = { stored = it })

    @Test
    fun `remembers how a place was heard, across restarts`() {
        places().remember(listOf("naxal bhatai", "naxal by tie"), bbNaxal)
        val later = places() // reloaded from storage
        assertEquals(bbNaxal, later.find(listOf("Naxal Bhatai")))
        assertEquals(bbNaxal, later.find(listOf("something else", "take me to naxal by tie")))
        assertNull(later.find(listOf("thamel")))
    }

    @Test
    fun `small differences in how it was heard still match`() {
        val learned = places()
        learned.remember(listOf("naxal bhatai"), bbNaxal)
        assertEquals(bbNaxal, learned.find(listOf("naxel bhattai")))
    }

    @Test
    fun `forgets everything when asked`() {
        val learned = places()
        learned.remember(listOf("naxal bhatai"), bbNaxal)
        learned.forgetAll()
        assertNull(places().find(listOf("naxal bhatai")))
        assertEquals(0, places().size)
    }
}
