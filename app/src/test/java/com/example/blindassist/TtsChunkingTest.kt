package com.example.blindassist

import com.example.blindassist.audio.splitForSynthesis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsChunkingTest {

    @Test
    fun `short text is one chunk`() {
        assertEquals(listOf("Netra ready."), splitForSynthesis("Netra ready."))
    }

    @Test
    fun `even short text is split per sentence so speech starts sooner`() {
        assertEquals(
            listOf("Good morning.", "Welcome back to Netra.", "How can I help you?"),
            splitForSynthesis("Good morning. Welcome back to Netra. How can I help you?")
        )
    }

    @Test
    fun `blank text produces nothing`() {
        assertTrue(splitForSynthesis("").isEmpty())
        assertTrue(splitForSynthesis("   ").isEmpty())
    }

    @Test
    fun `long text splits on sentence boundaries`() {
        val text = "Walking to Thamel. It is about 1.2 kilometers, roughly fifteen minutes. " +
            "You are facing the right way. Head north on Tridevi Marg and keep going."
        val chunks = splitForSynthesis(text, maxChars = 60)
        assertTrue(chunks.size > 1)
        // Every sentence keeps its terminator, so the voice does not run on.
        assertTrue(chunks.first().endsWith("."))
    }

    @Test
    fun `a single very long sentence is broken at a clause`() {
        val text = "Turn left onto the main road, then continue past the temple, " +
            "and keep walking until you reach the junction near the bus park"
        val chunks = splitForSynthesis(text, maxChars = 50)
        assertTrue(chunks.all { it.length <= 55 })
        assertTrue(chunks.joinToString(" ").contains("bus park"))
    }

    @Test
    fun `no chunk is empty and nothing is lost`() {
        val text = "One. Two. Three. " + "word ".repeat(80)
        val chunks = splitForSynthesis(text, maxChars = 40)
        assertTrue(chunks.none { it.isBlank() })
        val rejoined = chunks.joinToString(" ").replace(Regex("\\s+"), " ")
        assertTrue(rejoined.startsWith("One. Two. Three."))
        assertTrue(rejoined.trim().endsWith("word"))
    }
}
