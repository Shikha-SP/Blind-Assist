package io.github.shikhasp.netra.feature.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GazetteerTest {

    @Test
    fun `a misheard landmark next to a known area is split and corrected`() {
        // The report that prompted all this: "Naxal Bhatbhateni" came back as
        // "naxal bhatai" and the app gave up.
        val readings = Gazetteer.readings("naxal bhatai")

        val heard = readings.first()
        assertTrue(heard.asHeard)
        assertEquals("Naxal", heard.area)
        assertEquals("Bhatai", heard.name)

        val fix = readings.drop(1).first()
        assertFalse(fix.asHeard)
        assertEquals("Bhatbhateni", fix.name)
        assertEquals("Naxal", fix.area)
        assertTrue(fix.searches.contains("Bhat-Bhateni"))
    }

    @Test
    fun `area may come before or after the place`() {
        val readings = Gazetteer.readings("bhatbhateni naxal")
        assertEquals(1, readings.size)
        assertEquals("Bhatbhateni", readings[0].name)
        assertEquals("Naxal", readings[0].area)
        assertTrue(readings[0].asHeard)
    }

    @Test
    fun `a lone area name is the destination, not a qualifier`() {
        val r = Gazetteer.readings("thamel").first()
        assertEquals("Thamel", r.name)
        assertNull(r.area)
    }

    @Test
    fun `known alternative spellings count as exact`() {
        assertTrue(Gazetteer.isKnownExactly("banes war"))
        assertTrue(Gazetteer.isKnownExactly("bhat bhateni"))
        assertTrue(Gazetteer.isKnownExactly("naxal bhatbhateni"))
        assertFalse(Gazetteer.isKnownExactly("naxal bhatai"))
    }

    @Test
    fun `the truncated name scores closest to what was meant`() {
        val toTarget = Gazetteer.similarity("bhatai", "Bhatbhateni")
        val toDecoy = Gazetteer.similarity("bhatai", "Bhaktapur")
        assertTrue("target $toTarget vs decoy $toDecoy", toTarget > toDecoy)
        assertEquals("Bhatbhateni", Gazetteer.corrections("bhatai").first().first.name)
    }

    @Test
    fun `near misses of common places are corrected`() {
        assertEquals("Thamel", Gazetteer.corrections("thamell").first().first.name)
        assertEquals("Swayambhunath", Gazetteer.corrections("swoyambhunath").first().first.name)
        assertEquals("Maharajgunj", Gazetteer.corrections("maharaj gunj").first().first.name)
    }

    @Test
    fun `the phrase as heard is always tried first`() {
        // A real place missing from the list must not be silently swapped for a
        // listed one that happens to sound similar.
        val r = Gazetteer.readings("sundarijal").first()
        assertTrue(r.asHeard)
        assertEquals("Sundarijal", r.name)
    }

    @Test
    fun `unrelated words are not corrected into places`() {
        assertTrue(Gazetteer.corrections("hospital").none { it.first.name == "Thamel" })
        assertTrue(Gazetteer.corrections("xyz").isEmpty())
    }

    @Test
    fun `phonetic key merges spellings that sound the same`() {
        assertEquals(Gazetteer.phoneticKey("Baneshwor"), Gazetteer.phoneticKey("baneshwor"))
        assertEquals(Gazetteer.phoneticKey("Lazimpat"), Gazetteer.phoneticKey("lajimpat"))
        assertEquals(Gazetteer.phoneticKey("Bhat-Bhateni"), Gazetteer.phoneticKey("bhatbhateni"))
    }

    // ── Recorded on a Galaxy A57, 2026-11-21 ─────────────────────────────────

    @Test
    fun `an area run into the next word is split back out`() {
        listOf("naxalbhat boteni", "naksalbad botany", "naxalbhattini", "naxalbhatni").forEach { heard ->
            val reading = Gazetteer.readings(heard).first()
            assertEquals(heard, "Naxal", reading.area)
        }
    }

    @Test
    fun `recorded mishearings of Bhatbhateni are known`() {
        listOf("naxalbhattini", "naxalbhatni", "Balaji bhatteni", "Balaji patteni", "Balaju Patte Ni").forEach {
            assertTrue(it, Gazetteer.isKnownExactly(it))
        }
    }

    @Test
    fun `a landmark with its area is more specific than the area alone`() {
        assertTrue(Gazetteer.specificity("Balaju Patteni") > Gazetteer.specificity("Balaju"))
    }
}
