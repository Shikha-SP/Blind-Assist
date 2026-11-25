package io.github.shikhasp.netra.core.device

import io.github.shikhasp.netra.feature.voice.IntentRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneAnswersTest {

    private fun match(text: String) = PhoneAnswers.match(IntentRouter.tokenize(text))

    @Test
    fun `recognises questions about this phone`() {
        assertEquals(PhoneQuestion.BATTERY, match("how much battery do I have"))
        assertEquals(PhoneQuestion.BATTERY, match("battery"))
        assertEquals(PhoneQuestion.INTERNET, match("am I connected to the internet"))
        assertEquals(PhoneQuestion.INTERNET, match("is wifi on"))
        assertEquals(PhoneQuestion.LOCATION, match("is my location on"))
    }

    @Test
    fun `leaves general knowledge questions alone`() {
        assertNull(match("what is the internet"))
        assertNull(match("who invented the battery"))
        assertNull(match("what is my location"))
    }

    @Test
    fun `battery wording warns when low`() {
        assertEquals("Your battery is at 64 percent, and charging.", PhoneAnswers.battery(64, charging = true))
        assertTrue(PhoneAnswers.battery(12, charging = false).contains("low"))
    }
}
