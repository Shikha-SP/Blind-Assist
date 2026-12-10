package io.github.shikhasp.netra.feature.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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

    private fun intentOf(text: String, ctx: RouterContext = home) = IntentRouter.route(text, ctx).intent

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
            assertEquals(phrase, VoiceIntent.NAVIGATE, routed.intent)
            assertEquals(phrase, "Baneshwor", routed.destination)
        }
    }

    @Test
    fun `bare navigate asks for a destination rather than inventing one`() {
        val routed = IntentRouter.route("navigate", home)
        assertEquals(VoiceIntent.NAVIGATE, routed.intent)
        assertEquals(null, routed.destination)
    }

    @Test
    fun `anything said while awaiting a destination is treated as the place`() {
        val routed = IntentRouter.route("Pashupatinath", awaitingDest)
        assertEquals(VoiceIntent.NAVIGATE, routed.intent)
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
            assertEquals(it, VoiceIntent.CONFIRM_YES, intentOf(it, confirming))
        }
        listOf("no", "nope", "nah", "wrong").forEach {
            assertEquals(it, VoiceIntent.CONFIRM_NO, intentOf(it, confirming))
        }
    }

    @Test
    fun `a rejection naming a new place is a new destination not a bare no`() {
        val routed = IntentRouter.route("no take me to Kalanki instead", confirming)
        assertEquals(VoiceIntent.NAVIGATE, routed.intent)
        assertTrue(routed.destination!!.contains("Kalanki"))
    }

    // ── Escape hatches ───────────────────────────────────────────────────────

    @Test
    fun `main menu works even mid confirmation`() {
        assertEquals(VoiceIntent.HOME, intentOf("main menu", confirming))
        assertEquals(VoiceIntent.HOME, intentOf("go home", awaitingDest))
        assertEquals(VoiceIntent.HOME, intentOf("start over", walking))
    }

    @Test
    fun `stop ends the route while walking and goes home otherwise`() {
        assertEquals(VoiceIntent.STOP_NAVIGATION, intentOf("stop", walking))
        assertEquals(VoiceIntent.STOP_NAVIGATION, intentOf("cancel navigation", walking))
        assertEquals(VoiceIntent.HOME, intentOf("stop", home))
    }

    // ── Intents the old router had no concept of ─────────────────────────────

    @Test
    fun `where am i is understood`() {
        listOf(
            "where am I",
            "where are we",
            "what is my location",
            "what street am I on",
            "what's my location"
        ).forEach { assertEquals(it, VoiceIntent.WHERE_AM_I, intentOf(it, walking)) }
    }

    @Test
    fun `route progress questions are understood while walking`() {
        listOf("how far", "how much further", "are we there yet", "how much longer")
            .forEach { assertEquals(it, VoiceIntent.HOW_FAR, intentOf(it, walking)) }
        listOf("which way", "what is next", "where do I turn")
            .forEach { assertEquals(it, VoiceIntent.NEXT_TURN, intentOf(it, walking)) }
    }

    @Test
    fun `progress questions become general questions when not navigating`() {
        assertEquals(VoiceIntent.ASK, intentOf("how far", home))
    }

    @Test
    fun `speech rate can be changed by voice`() {
        assertEquals(VoiceIntent.SPEAK_FASTER, intentOf("speak faster", home))
        assertEquals(VoiceIntent.SPEAK_FASTER, intentOf("too slow", home))
        assertEquals(VoiceIntent.SPEAK_SLOWER, intentOf("slow down", home))
    }

    @Test
    fun `repeat and menu are distinct`() {
        assertEquals(VoiceIntent.REPEAT_LAST, intentOf("say that again", home))
        assertEquals(VoiceIntent.REPEAT_LAST, intentOf("what did you say", home))
        assertEquals(VoiceIntent.REPEAT_MENU, intentOf("what are my options", home))
    }

    @Test
    fun `time and date are answered locally`() {
        assertEquals(VoiceIntent.TIME, intentOf("what time is it", home))
        assertEquals(VoiceIntent.DATE, intentOf("what is the date", home))
    }

    // ── Regressions from the old substring router ────────────────────────────

    @Test
    fun `what can you do is the menu not the camera`() {
        // The old router matched the substring "what can" and opened the camera.
        assertEquals(VoiceIntent.REPEAT_MENU, intentOf("what can you do", home))
    }

    @Test
    fun `a question containing a number word is not a menu selection`() {
        // The old router matched the homophone "to"/"for" anywhere in a sentence.
        assertTrue(intentOf("what is the fourth largest city", home) != VoiceIntent.SETTINGS)
        assertTrue(intentOf("I need to find a pharmacy", home) != VoiceIntent.WHATS_AROUND_ME)
    }

    @Test
    fun `option numbers still work when said deliberately`() {
        assertEquals(VoiceIntent.NAVIGATE, intentOf("one", home))
        assertEquals(VoiceIntent.WHATS_AROUND_ME, intentOf("two", home))
        assertEquals(VoiceIntent.WHATS_AROUND_ME, intentOf("option two", home))
        assertEquals(VoiceIntent.SETTINGS, intentOf("number four", home))
    }

    // ── N-best handling ──────────────────────────────────────────────────────

    @Test
    fun `picks the best reading out of the recognizer alternatives`() {
        // Android ranks acoustically, so the intended phrase is often not first.
        val candidates = listOf("tell me to tamil", "take me to tamil", "take me tamil")
        val routed = IntentRouter.routeBest(candidates, home)
        assertEquals(VoiceIntent.NAVIGATE, routed.intent)
        assertEquals("Thamel", routed.destination)
    }

    @Test
    fun `keeps the first candidate when none is better`() {
        val routed = IntentRouter.routeBest(listOf("yes", "guess"), confirming)
        assertEquals(VoiceIntent.CONFIRM_YES, routed.intent)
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
        assertEquals(VoiceIntent.UNKNOWN, routed.intent)
        assertTrue(routed.confidence < IntentRouter.ACT_THRESHOLD)
    }

    @Test
    fun `blank input is unknown`() {
        assertEquals(VoiceIntent.UNKNOWN, intentOf("", home))
        assertEquals(VoiceIntent.UNKNOWN, intentOf("   ", home))
    }

    @Test
    fun `no, I meant X while confirming is a new destination`() {
        val routed = IntentRouter.route("no I meant Balaji bhatteni", confirming)
        assertEquals(VoiceIntent.NAVIGATE, routed.intent)
        // The place part is passed on as heard; Gazetteer reads "Balaji" as Balaju.
        assertTrue(routed.destination.orEmpty(), routed.destination.orEmpty().lowercase().endsWith("bhatteni"))
    }

    @Test
    fun `asking for help works from anywhere, but help me still reads the menu`() {
        listOf("I need help", "emergency", "call for help", "SOS").forEach {
            assertEquals(it, VoiceIntent.EMERGENCY, intentOf(it))
            assertEquals(it, VoiceIntent.EMERGENCY, intentOf(it, awaitingDest))
        }
        assertEquals(VoiceIntent.REPEAT_MENU, intentOf("help me"))
    }

    @Test
    fun `nearest something is a nearby search, even after take me to`() {
        val routed = IntentRouter.route("take me to the nearest pharmacy")
        assertEquals(VoiceIntent.FIND_NEARBY, routed.intent)
        assertEquals("pharmacy", routed.destination)
        assertEquals(VoiceIntent.FIND_NEARBY, intentOf("is there an ATM near me"))
        assertEquals(VoiceIntent.NEARBY_LANDMARKS, intentOf("what is around me"))
    }

    @Test
    fun `weather and phone questions are answered on the phone`() {
        assertEquals(VoiceIntent.WEATHER, intentOf("will it rain today"))
        assertEquals(VoiceIntent.WEATHER, intentOf("what's the weather like"))
        assertEquals(VoiceIntent.PHONE_STATUS, intentOf("how much battery do I have"))
        assertEquals("BATTERY", IntentRouter.route("how much battery do I have").destination)
    }

    @Test
    fun `a new conversation can be asked for in words`() {
        assertEquals(VoiceIntent.NEW_CONVERSATION, intentOf("can we start a new conversation"))
        assertEquals(VoiceIntent.NEW_CONVERSATION, intentOf("let's start again"))
        assertEquals(VoiceIntent.NEW_CONVERSATION, intentOf("clear the chat", RouterContext(awaiting = Awaiting.QUESTION)))
    }

    @Test
    fun `saving, listing and deleting places`() {
        val save = IntentRouter.route("save this place as my home", home)
        assertEquals(VoiceIntent.SAVE_PLACE, save.intent)
        assertEquals("my home", save.destination)
        assertEquals(VoiceIntent.SAVE_PLACE, intentOf("remember this location"))
        assertEquals(null, IntentRouter.route("remember this location", home).destination)
        assertEquals(VoiceIntent.SAVE_PLACE, intentOf("save my location"))
        assertEquals(VoiceIntent.SAVED_PLACES, intentOf("what places have I saved"))
        assertEquals(VoiceIntent.SAVED_PLACES, intentOf("my saved places"))
        val delete = IntentRouter.route("delete the saved place called office", home)
        assertEquals(VoiceIntent.DELETE_SAVED_PLACE, delete.intent)
        assertEquals("office", delete.destination)
    }

    @Test
    fun `the answer to what should I call this place is the name`() {
        val naming = RouterContext(awaiting = Awaiting.PLACE_NAME)
        assertEquals("Ram's gate", IntentRouter.route("call it Ram's gate", naming).destination)
        assertEquals(VoiceIntent.SAVE_PLACE, IntentRouter.route("office", naming).intent)
        assertEquals(VoiceIntent.HOME, intentOf("main menu", naming))
    }

    @Test
    fun `take me home goes to the saved home once there is one`() {
        assertEquals(VoiceIntent.HOME, intentOf("take me home"))
        val withHome = RouterContext(savedPlaces = setOf("home"))
        val routed = IntentRouter.route("take me home", withHome)
        assertEquals(VoiceIntent.NAVIGATE, routed.intent)
        assertEquals("home", routed.destination)
        assertEquals(VoiceIntent.HOME, intentOf("main menu", withHome))
    }

    @Test
    fun `nearby landmarks`() {
        assertEquals(VoiceIntent.NEARBY_LANDMARKS, intentOf("what's nearby"))
        assertEquals(VoiceIntent.NEARBY_LANDMARKS, intentOf("what is near me"))
        assertEquals(VoiceIntent.NEARBY_LANDMARKS, intentOf("any landmarks near me"))
        assertEquals(VoiceIntent.WHATS_AROUND_ME, intentOf("what is in front of me"))
        assertEquals(VoiceIntent.FIND_NEARBY, intentOf("is there a pharmacy near me"))
    }

    @Test
    fun `money questions open the note reader`() {
        assertEquals(VoiceIntent.MONEY, intentOf("what note is this"))
        assertEquals(VoiceIntent.MONEY, intentOf("how much is this note"))
        assertEquals(VoiceIntent.MONEY, intentOf("hey netra check my money"))
        assertEquals(VoiceIntent.MONEY, intentOf("money"))
        assertEquals(VoiceIntent.MONEY, intentOf("open currency"))
        assertEquals(VoiceIntent.MONEY, intentOf("yo kati ko note ho"))
        assertEquals(VoiceIntent.ASK, intentOf("what currency do they use in japan"))
        assertEquals(VoiceIntent.NAVIGATE, intentOf("take me to the money exchange"))
    }

    @Test
    fun `owner voice by voice`() {
        assertEquals(VoiceIntent.OWNER_VOICE_SETUP, intentOf("learn my voice"))
        assertEquals(VoiceIntent.OWNER_VOICE_SETUP, intentOf("record my voice again"))
        assertEquals(VoiceIntent.OWNER_VOICE_ON, intentOf("only answer my voice"))
        assertEquals(VoiceIntent.OWNER_VOICE_ON, intentOf("only listen to me"))
        assertEquals(VoiceIntent.OWNER_VOICE_OFF, intentOf("answer everyone"))
        assertEquals(VoiceIntent.OWNER_VOICE_OFF, intentOf("stop checking my voice"))
        assertEquals(VoiceIntent.OWNER_VOICE_OFF, intentOf("don't check my voice"))
        assertEquals(VoiceIntent.OWNER_VOICE_STATUS, intentOf("do you ignore other people's voices"))
        assertEquals(VoiceIntent.OWNER_VOICE_STATUS, intentOf("will you answer anyone else"))
        assertEquals(VoiceIntent.OWNER_VOICE_STATUS, intentOf("do you only listen to me"))
        assertEquals(VoiceIntent.OWNER_VOICE_STATUS, intentOf("do you know my voice"))
        assertNotEquals(VoiceIntent.OWNER_VOICE_STATUS, intentOf("can you check if someone is at the door"))
        assertNotEquals(VoiceIntent.OWNER_VOICE_STATUS, intentOf("do people listen to music in Nepal"))
        assertNotEquals(VoiceIntent.OWNER_VOICE_STATUS, intentOf("do you know the way to Thamel"))
        assertTrue(IntentRouter.isEmergency("help I need emergency"))
        assertFalse(IntentRouter.isEmergency("take me home"))
    }

    @Test
    fun `netra plus by voice`() {
        assertEquals(VoiceIntent.NETRA_PLUS, intentOf("what is netra plus"))
        assertEquals(VoiceIntent.NETRA_PLUS, intentOf("I want to subscribe"))
        assertEquals(VoiceIntent.PLUS_STATUS, intentOf("how many questions do I have left"))
        assertEquals(VoiceIntent.CANCEL_PLUS, intentOf("cancel my subscription"))
        assertEquals(VoiceIntent.CANCEL_PLUS, intentOf("cancel netra plus"))
        assertEquals(VoiceIntent.HOME, intentOf("cancel"))
        assertEquals(VoiceIntent.PLUS_DIFFERENCE, intentOf("how is netra plus different"))
        assertEquals(VoiceIntent.PLUS_DIFFERENCE, intentOf("what do I get with netra plus"))
        assertEquals(VoiceIntent.PLUS_DIFFERENCE, intentOf("what's the difference between free and plus"))
    }

    @Test
    fun `answer length by voice`() {
        val short = IntentRouter.route("give me shorter answers", home)
        assertEquals(VoiceIntent.ANSWER_LENGTH, short.intent)
        assertEquals("SHORT", short.destination)
        assertEquals("DETAILED", IntentRouter.route("I want more detailed answers", home).destination)
        assertEquals("NORMAL", IntentRouter.route("normal answers please", home).destination)
    }
}
