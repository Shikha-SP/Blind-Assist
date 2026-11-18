package com.example.blindassist

import com.example.blindassist.audio.voiceQuality
import com.example.blindassist.knowledge.spokenExtract
import com.example.blindassist.voice.EchoFilter
import com.example.blindassist.voice.Intent
import com.example.blindassist.voice.IntentRouter
import com.example.blindassist.voice.QuestionParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AskAndEchoTest {

    // ── Questions ────────────────────────────────────────────────────────────

    @Test
    fun `what is apple goes straight to Ask Netra without the model`() {
        for (q in listOf("what is apple", "what is an apple", "who is Gautam Buddha", "tell me about Mount Everest")) {
            val routed = IntentRouter.route(q)
            assertEquals(q, Intent.ASK, routed.intent)
            assertTrue(q, routed.confidence >= IntentRouter.ACT_THRESHOLD)
        }
    }

    @Test
    fun `definition topics are extracted`() {
        assertEquals("apple", QuestionParser.definitionTopic("what is apple"))
        assertEquals("apple", QuestionParser.definitionTopic("What is an apple?"))
        assertEquals("Gautam Buddha", QuestionParser.definitionTopic("who was Gautam Buddha"))
        assertEquals("Mount Everest", QuestionParser.definitionTopic("tell me about Mount Everest"))
        assertEquals("photosynthesis", QuestionParser.definitionTopic("what does photosynthesis mean"))
        assertEquals("black holes", QuestionParser.definitionTopic("explain black holes"))
    }

    @Test
    fun `personal and app questions are not encyclopedia lookups`() {
        assertNull(QuestionParser.definitionTopic("what is the time"))
        assertNull(QuestionParser.definitionTopic("what is your name"))
        assertNull(QuestionParser.definitionTopic("what is in front of me"))
        assertNull(QuestionParser.definitionTopic("how do I cook rice"))
        assertNull(QuestionParser.definitionTopic("what is"))
    }

    @Test
    fun `commands are not mistaken for questions`() {
        assertEquals(Intent.WHERE_AM_I, IntentRouter.route("where am i").intent)
        assertEquals(Intent.WHATS_AROUND_ME, IntentRouter.route("what is around me").intent)
        assertEquals(Intent.NAVIGATE, IntentRouter.route("take me to thamel").intent)
    }

    @Test
    fun `encyclopedia extracts are trimmed for speech`() {
        val raw = "An apple is the round, edible fruit of an apple tree (Malus spp.). Fruit trees " +
                "of the orchard are cultivated worldwide. The tree originated in Central Asia."
        assertEquals(
            "An apple is the round, edible fruit of an apple tree. Fruit trees of the orchard are cultivated worldwide.",
            spokenExtract(raw)
        )
        // Wikipedia's Everest extract opens a bracket and never closes it.
        val unbalanced = "Mount Everest (known in Nepali as Sagarmatha is the highest mountain on Earth."
        assertFalse(spokenExtract(unbalanced).contains("("))
    }

    @Test
    fun `speech speed can be set as a percentage`() {
        // Heard on the phone, 2026-09-24; it used to be answered with the
        // encyclopedia entry for Percentage.
        for ((said, pct) in listOf(
            "can you speak in hundred percent" to 100,
            "can you speak in 100%" to 100,
            "speak at 150 percent" to 150,
            "set the speaking speed to 80" to 80,
            "talk at one fifty" to 150,
            "normal speed" to 100
        )) {
            val routed = IntentRouter.route(said)
            assertEquals(said, Intent.SET_RATE, routed.intent)
            assertEquals(said, pct, routed.number)
        }
        // A sum is not a speed.
        assertEquals(Intent.ASK, IntentRouter.route("what is 100 percent of 20").intent)
        // Works on the Ask screen too, where everything else is a question.
        val asking = com.example.blindassist.voice.RouterContext(awaiting = com.example.blindassist.voice.Awaiting.QUESTION)
        assertEquals(Intent.SET_RATE, IntentRouter.route("speak at 100 percent", asking).intent)
    }

    @Test
    fun `the voice can be switched by voice`() {
        assertEquals(Intent.USE_PHONE_VOICE, IntentRouter.route("use the phone's voice").intent)
        assertEquals(Intent.USE_PHONE_VOICE, IntentRouter.route("change your voice").intent)
        assertEquals(Intent.USE_NETRA_VOICE, IntentRouter.route("use netra's voice").intent)
    }

    @Test
    fun `a complete question beats a fragment among recognizer alternatives`() {
        val asking = com.example.blindassist.voice.RouterContext(awaiting = com.example.blindassist.voice.Awaiting.QUESTION)
        val heard = listOf("watch what is an", "what what is an", "what is an", "watch what is an apple", "what is an apple")
        assertEquals("what is an apple", IntentRouter.routeBest(heard, asking).question)
    }

    // ── Hearing itself ───────────────────────────────────────────────────────

    @Test
    fun `a fragment of what Netra just said is recognised as echo`() {
        val said = listOf("Good morning. Welcome back to Netra. How can I help you?")
        assertTrue(EchoFilter.isEcho("how can I help you", said))
        assertTrue(EchoFilter.isEcho("welcome back to netra", said))
    }

    @Test
    fun `real replies are never discarded as echo`() {
        val said = listOf("Did you mean Bhatbhateni, near Naxal?")
        assertFalse(EchoFilter.isEcho("yes", said))
        assertFalse(EchoFilter.isEcho("no take me to thamel", said))
        assertFalse(EchoFilter.isEcho("bhatbhateni", said))
        assertFalse(EchoFilter.isEcho("what is an apple", listOf("Where do you want to go?")))
    }

    // ── Voice choice ─────────────────────────────────────────────────────────

    @Test
    fun `better piper voices outrank worse ones`() {
        assertTrue(voiceQuality("en_US-lessac-medium") > voiceQuality("en_US-amy-low"))
        assertTrue(voiceQuality("en_US-libritts-high") > voiceQuality("en_US-lessac-medium"))
    }
}
