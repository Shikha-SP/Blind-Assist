package com.example.blindassist

import com.example.blindassist.audio.AssistantAction
import com.example.blindassist.audio.actionOf
import com.example.blindassist.audio.fallbackAnswer
import com.example.blindassist.audio.parseFunctionCalls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM tests for the offline FunctionGemma pipeline: the model output
 * parser (<start_function_call> grammar), the action mapper, and the
 * deterministic answers used when the model has nothing useful to say.
 *
 * Intent routing itself is no longer tested here: it moved to
 * [com.example.blindassist.voice.IntentRouter], which runs before the model
 * rather than only as its fallback. See IntentRouterTest.
 */
class FunctionGemmaRouterTest {

    // ── Function-call parsing ────────────────────────────────────────────────

    @Test
    fun `parses a handle_command call with escaped values`() {
        val raw = "<start_function_call>call:handle_command{action:<escape>NAVIGATE<escape>," +
                "destination:<escape>Thamel<escape>,question:<escape><escape>," +
                "speak:<escape>Thamel.<escape>}<end_function_call>"

        val calls = parseFunctionCalls(raw)
        assertEquals(1, calls.size)

        val call = calls[0]
        assertEquals("handle_command", call.name)
        assertEquals("NAVIGATE", call.arguments["action"])
        assertEquals("Thamel", call.arguments["destination"])
        assertEquals("Thamel.", call.arguments["speak"])
    }

    @Test
    fun `parses an answer_netra call`() {
        val raw = "<start_function_call>call:answer_netra{response:<escape>Kathmandu is the capital of Nepal.<escape>}<end_function_call>"

        val calls = parseFunctionCalls(raw)
        assertEquals(1, calls.size)
        assertEquals("answer_netra", calls[0].name)
        assertEquals("Kathmandu is the capital of Nepal.", calls[0].arguments["response"])
    }

    @Test
    fun `empty output produces no calls`() {
        assertTrue(parseFunctionCalls("").isEmpty())
        assertTrue(parseFunctionCalls("just some plain speech").isEmpty())
    }

    @Test
    fun `escaped commas inside values survive parsing`() {
        val raw = "<start_function_call>call:handle_command{action:<escape>ASK<escape>," +
                "question:<escape>What is the weather, in Thamel?<escape>," +
                "speak:<escape>Okay.<escape>}<end_function_call>"
        val calls = parseFunctionCalls(raw)
        assertEquals("What is the weather, in Thamel?", calls[0].arguments["question"])
    }

    // ── Action mapping ───────────────────────────────────────────────────────

    @Test
    fun `actionOf maps known values`() {
        assertEquals(AssistantAction.NAVIGATE, actionOf("NAVIGATE"))
        assertEquals(AssistantAction.CONFIRM_YES, actionOf("yes"))
        assertEquals(AssistantAction.STOP_NAVIGATION, actionOf("stop"))
        assertEquals(AssistantAction.HOME, actionOf("main_menu"))
        assertEquals(AssistantAction.WHATS_AROUND_ME, actionOf("around_me"))
        assertEquals(AssistantAction.ASK, actionOf("ask"))
        assertEquals(AssistantAction.SETTINGS, actionOf("SETTINGS"))
        assertEquals(AssistantAction.REPEAT, actionOf("repeat"))
        assertEquals(AssistantAction.UNKNOWN, actionOf("gibberish"))
    }

    // ── Deterministic fallback answer for Ask ────────────────────────────────

    @Test
    fun `fallbackAnswer handles weather honestly`() {
        val answer = fallbackAnswer("What is the weather in Kathmandu?")
        assertTrue(answer.contains("weather", ignoreCase = true))
    }

    @Test
    fun `fallbackAnswer urges emergency help for danger`() {
        val answer = fallbackAnswer("I have fallen and I am hurt")
        assertTrue(answer.contains("100"))
    }

    @Test
    fun `fallbackAnswer answers the time`() {
        assertTrue(fallbackAnswer("what time is it now").startsWith("It's "))
    }
}