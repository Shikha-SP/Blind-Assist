package io.github.shikhasp.netra.feature.navigation

import io.github.shikhasp.netra.core.geo.LatLon
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Uses a fake map search that behaves like Nominatim did when tested against
 * Kathmandu on 2026-09-24: literal matching only, and a name plus an area in
 * one query ("Bhatbhateni Naxal") finds nothing.
 */
class PlaceResolverTest {

    private val naxal = GeocodedPlace(27.7145, 85.3250, "Naxal", "Naxal")
    private val bbNaxal = GeocodedPlace(27.7192, 85.3312, "Bhatbhateni", "Bhatbhateni")
    private val bbBaluwatar = GeocodedPlace(27.7290, 85.3300, "Bhatbhateni, a supermarket in Baluwatar", "Bhatbhateni")
    private val bbKalanki = GeocodedPlace(27.6930, 85.2810, "Bhatbhateni, a supermarket in Kalanki", "Bhatbhateni")
    private val thamel = GeocodedPlace(27.7150, 85.3120, "Thamel", "Thamel")

    private val here = LatLon(27.70, 85.30) // nearer Kalanki than Naxal
    val queries = mutableListOf<String>()

    private val fakeMap = PlaceResolver { query, _ ->
        queries += query
        when (query.lowercase()) {
            // Distance-sorted from `here`, as the real search returns them.
            "bhatbhateni" -> listOf(bbKalanki, bbNaxal, bbBaluwatar)

            "bhat-bhateni" -> emptyList()

            "naxal" -> listOf(naxal)

            "thamel" -> listOf(thamel)

            else -> emptyList()
        }
    }

    @Test
    fun `the reported case finds the Naxal branch and asks first`() = runBlocking {
        val result = fakeMap.resolve(listOf("Naxal Bhatai"), here)
        result as PlaceResolution.Found
        // Nearest to Naxal, not nearest to the user or first in the search.
        assertEquals(bbNaxal, result.place)
        assertTrue("a corrected name must be confirmed", result.needsConfirmation)
        assertEquals("Bhatbhateni, near Naxal", result.spoken)
        assertTrue(result.others.isNotEmpty())
    }

    @Test
    fun `a place heard correctly goes straight through`() = runBlocking {
        val result = fakeMap.resolve(listOf("Thamel"), here)
        result as PlaceResolution.Found
        assertEquals(thamel, result.place)
        assertFalse(result.needsConfirmation)
    }

    @Test
    fun `a correct name in a lower alternative is preferred and confirmed`() = runBlocking {
        val result = fakeMap.resolve(listOf("Naxal Bhatai", "Naxal Bhatbhateni"), here)
        result as PlaceResolution.Found
        assertEquals(bbNaxal, result.place)
        assertTrue(result.needsConfirmation)
    }

    @Test
    fun `nothing found is reported as not found`() = runBlocking {
        assertEquals(PlaceResolution.NotFound, fakeMap.resolve(listOf("Qwxyz"), here))
    }

    @Test
    fun `a failed network is reported as offline, not as not found`() = runBlocking {
        val offline = PlaceResolver { _, _ -> null }
        assertEquals(PlaceResolution.Offline, offline.resolve(listOf("Thamel"), here))
    }

    // ── Learned places and suggestions ───────────────────────────────────────

    @Test
    fun `a place learned from an earlier yes goes straight through`() = runBlocking {
        val resolver = PlaceResolver(learned = { alts -> if (alts.any { it.equals("naksal bhattarai", true) }) bbNaxal else null }) { _, _ -> emptyList() }
        val result = resolver.resolve(listOf("Naksal Bhattarai"), here) as PlaceResolution.Found
        assertEquals(bbNaxal, result.place)
        assertFalse(result.needsConfirmation)
    }

    @Test
    fun `a suggestion is tried when nothing is found, and still confirmed`() = runBlocking {
        val resolver = PlaceResolver(
            suggest = { listOf(PlaceHint(name = "Thamel", area = null, search = "Thamel")) }
        ) { query, _ -> if (query.equals("thamel", ignoreCase = true)) listOf(thamel) else emptyList() }
        val result = resolver.resolve(listOf("tamil chowk"), here) as PlaceResolution.Found
        assertEquals(thamel, result.place)
        assertTrue(result.needsConfirmation)
    }

    @Test
    fun `no suggestions are asked for when the name was heard clearly`() = runBlocking {
        var asked = false
        val resolver = PlaceResolver(suggest = {
            asked = true
            null
        }) { query, _ ->
            if (query.equals("thamel", ignoreCase = true)) listOf(thamel) else emptyList()
        }
        resolver.resolve(listOf("Thamel"), here)
        assertFalse(asked)
    }

    @Test
    fun `a longer alternative naming the shop beats a truncated first guess`() = runBlocking {
        // The recognizer put "Balaji" first and the full name further down.
        val result = fakeMap.resolve(listOf("Balaju", "Balaju Patte Ni", "Balaju Patteni"), here) as PlaceResolution.Found
        assertEquals("Bhatbhateni", result.place.name)
        assertTrue("not the first guess, so it is confirmed", result.needsConfirmation)
    }
}
