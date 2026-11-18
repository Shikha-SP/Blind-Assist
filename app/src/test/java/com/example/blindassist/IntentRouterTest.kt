package com.example.blindassist

import com.example.blindassist.voice.Awaiting
import com.example.blindassist.voice.Intent
import com.example.blindassist.voice.IntentRouter
import com.example.blindassist.voice.RouterContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentRouterTest {

    private val home = RouterContext()
    private val walking = RouterContext(isNavigating = true)
    private val awaitingDest = RouterContext(awaiting = Awaiting.DESTINATION)
    private val confirming = RouterContext(
        awaiting = Awaiting.CONFIRM_DESTINATION,
        pendingDestination = "Thamel"
    )

    private fun intentOf(text: String, ctx: RouterContext = home) =
        IntentRouter.route(text, ctx).intent

    // ── Navigation ───────────────────────────────────────────────────────────

    @Test
    fun `extracts destination from common phrasings`() {
        val phrasings = listOf(
            "take me to Baneshwor",
            "navigate to Baneshwor",
            "go to Baneshwor",
            "how do I get to Baneshwor",
            "I want to go to Baneshwor",
            "directions to Baneshwor",
            "walk me to Baneshwor",
            "guide me to Baneshwor please"
        )
        for (phrase in phrasings) {
            val routed = IntentRouter.route(phrase, home)
            assertEquals(phrase, Intent.NAVIGATE, routed.intent)
            assertEquals(phrase, "Baneshwor", routed.destination)
        }
    }

    @Test
    fun `bare navigate asks for a destination rather than inventing one`() {
        val routed = IntentRouter.route("navigate", home)
        assertEquals(Intent.NAVIGATE, routed.intent)
        assertEquals(null, routed.destination)
    }

    @Test
    fun `anything said while awaiting a destination is treated as the place`() {
        val routed = IntentRouter.route("Pashupatinath", awaitingDest)
        assertEquals(Intent.NAVIGATE, routed.intent)
        assertEquals("Pashupatinath", routed.destination)
    }

    @Test
    fun `corrects place names the recognizer mangles`() {
        assertEquals("Thamel", IntentRouter.route("take me to tamil", home).destination)
        assertEquals("Durbar Marg", IntentRouter.route("go to durbar mark", home).destination)
        assertEquals("Ratnapark", IntentRouter.route("navigate to rathna park", home).destination)
        // Not in the alias list verbatim — has to be repaired by edit distance.
        assertEquals("Thamel", IntentRouter.route("take me to thamell", home).destination)
    }

    @Test
    fun `does not mangle unknown place names`() {
        assertEquals("Bhaktapur", IntentRouter.route("take me to Bhaktapur", home).destination)
    }

    // ── Confirmation ─────────────────────────────────────────────────────────

    @Test
    fun `short yes and no are confirmations`() {
        listOf("yes", "yeah", "yep", "ok", "sure", "go", "alright").forEach {
            assertEquals(it, Intent.CONFIRM_YES, intentOf(it, confirming))
        }
        listOf("no", "nope", "nah", "wrong").forEach {
            assertEquals(it, Intent.CONFIRM_NO, intentOf(it, confirming))
        }
    }

    @Test
    fun `a rejection naming a new place is a new destination not a bare no`() {
        val routed = IntentRouter.route("no take me to Kalanki instead", confirming)
        assertEquals(Intent.NAVIGATE, routed.intent)
        assertTrue(routed.destination!!.contains("Kalanki"))
    }

    // ── Escape hatches ───────────────────────────────────────────────────────

    @Test
    fun `main menu works even mid confirmation`() {
        assertEquals(Intent.HOME, intentOf("main menu", confirming))
        assertEquals(Intent.HOME, intentOf("go home", awaitingDest))
        assertEquals(Intent.HOME, intentOf("start over", walking))
    }

    @Test
    fun `stop ends the route while walking and goes home otherwise`() {
        assertEquals(Intent.STOP_NAVIGATION, intentOf("stop", walking))
        assertEquals(Intent.STOP_NAVIGATION, intentOf("cancel navigation", walking))
        assertEquals(Intent.HOME, intentOf("stop", home))
    }

    // ── Intents the old router had no concept of ─────────────────────────────

    @Test
    fun `where am i is understood`() {
        listOf(
            "where am I", "where are we", "what is my location",
            "what street am I on", "what's my location"
        ).forEach { assertEquals(it, Intent.WHERE_AM_I, intentOf(it, walking)) }
    }

    @Test
    fun `route progress questions are understood while walking`() {
        listOf("how far", "how much further", "are we there yet", "how much longer")
            .forEach { assertEquals(it, Intent.HOW_FAR, intentOf(it, walking)) }
        listOf("which way", "what is next", "where do I turn")
            .forEach { assertEquals(it, Intent.NEXT_TURN, intentOf(it, walking)) }
    }

    @Test
    fun `progress questions become general questions when not navigating`() {
        assertEquals(Intent.ASK, intentOf("how far", home))
    }

    @Test
    fun `speech rate can be changed by voice`() {
        assertEquals(Intent.SPEAK_FASTER, intentOf("speak faster", home))
        assertEquals(Intent.SPEAK_FASTER, intentOf("too slow", home))
        assertEquals(Intent.SPEAK_SLOWER, intentOf("slow down", home))
    }

    @Test
    fun `repeat and menu are distinct`() {
        assertEquals(Intent.REPEAT_LAST, intentOf("say that again", home))
        assertEquals(Intent.REPEAT_LAST, intentOf("what did you say", home))
        assertEquals(Intent.REPEAT_MENU, intentOf("what are my options", home))
    }

    @Test
    fun `time and date are answered locally`() {
        assertEquals(Intent.TIME, intentOf("what time is it", home))
        assertEquals(Intent.DATE, intentOf("what is the date", home))
    }

    // ── Regressions from the old substring router ────────────────────────────

    @Test
    fun `what can you do is the menu not the camera`() {
        // The old router matched the substring "what can" and opened the camera.
        assertEquals(Intent.REPEAT_MENU, intentOf("what can you do", home))
    }

    @Test
    fun `a question containing a number word is not a menu selection`() {
        // The old router matched the homophone "to"/"for" anywhere in a sentence.
        assertTrue(intentOf("what is the fourth largest city", home) != Intent.SETTINGS)
        assertTrue(intentOf("I need to find a pharmacy", home) != Intent.WHATS_AROUND_ME)
    }

    @Test
    fun `option numbers still work when said deliberately`() {
        assertEquals(Intent.NAVIGATE, intentOf("one", home))
        assertEquals(Intent.WHATS_AROUND_ME, intentOf("two", home))
        assertEquals(Intent.WHATS_AROUND_ME, intentOf("option two", home))
        assertEquals(Intent.SETTINGS, intentOf("number four", home))
    }

    // ── N-best handling ──────────────────────────────────────────────────────

    @Test
    fun `picks the best reading out of the recognizer alternatives`() {
        // Android ranks acoustically, so the intended phrase is often not first.
        val candidates = listOf("tell me to tamil", "take me to tamil", "take me tamil")
        val routed = IntentRouter.routeBest(candidates, home)
        assertEquals(Intent.NAVIGATE, routed.intent)
        assertEquals("Thamel", routed.destination)
    }

    @Test
    fun `keeps the first candidate when none is better`() {
        val routed = IntentRouter.routeBest(listOf("yes", "guess"), confirming)
        assertEquals(Intent.CONFIRM_YES, routed.intent)
    }

    // ── Confidence ───────────────────────────────────────────────────────────

    @Test
    fun `clear commands are confident enough to skip the language model`() {
        listOf(
            "take me to Thamel" to home,
            "main menu" to home,
            "where am I" to walking,
            "yes" to confirming
        ).forEach { (text, ctx) ->
            assertTrue(
                "$text should be actionable without the LLM",
                IntentRouter.route(text, ctx).confidence >= IntentRouter.ACT_THRESHOLD
            )
        }
    }

    @Test
    fun `gibberish stays unknown so it can fall through to the model`() {
        val routed = IntentRouter.route("brgl mnfr", home)
        assertEquals(Intent.UNKNOWN, routed.intent)
        assertTrue(routed.confidence < IntentRouter.ACT_THRESHOLD)
    }

    @Test
    fun `blank input is unknown`() {
        assertEquals(Intent.UNKNOWN, intentOf("", home))
        assertEquals(Intent.UNKNOWN, intentOf("   ", home))
    }
}
