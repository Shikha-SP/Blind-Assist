package io.github.shikhasp.netra.feature.assistant

import io.github.shikhasp.netra.feature.voice.VoiceIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GeminiHelpersTest {

    @Test
    fun `maps Gemini action names to intents`() {
        assertEquals(VoiceIntent.NAVIGATE, GeminiActions.toIntent("navigate"))
        assertEquals(VoiceIntent.CHAT, GeminiActions.toIntent("reply"))
        assertEquals(VoiceIntent.WHERE_AM_I, GeminiActions.toIntent(" Where_Am_I "))
        assertEquals(VoiceIntent.MONEY, GeminiActions.toIntent("money"))
        assertNull(GeminiActions.toIntent("dance"))
    }

    @Test
    fun `every action name maps to an intent`() {
        GeminiActions.NAMES.forEach { name ->
            assertEquals(name, true, GeminiActions.toIntent(name) != null)
        }
    }

    @Test
    fun `strips markdown so replies sound right`() {
        assertEquals(
            "An apple is a fruit. It grows on trees.",
            SpeechText.clean("**An apple** is a fruit.\n\nIt grows on *trees*.")
        )
        assertEquals("Red apples green apples", SpeechText.clean("- Red apples\n- green apples"))
        assertEquals("See Wikipedia for more.", SpeechText.clean("See [Wikipedia](https://en.wikipedia.org) for more."))
    }
}
