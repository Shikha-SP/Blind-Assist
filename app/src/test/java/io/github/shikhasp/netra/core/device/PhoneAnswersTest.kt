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
    fun `long battery questions are still about the battery`() {
        val asked = "how much battery do I have and how long do you think it'll take to charge full"
        assertEquals(PhoneQuestion.BATTERY, match(asked))
        assertTrue(PhoneAnswers.asksHowLong(IntentRouter.tokenize(asked)))
        assertEquals(PhoneQuestion.BATTERY, match("how long will my phone take to charge"))
        assertEquals(PhoneQuestion.BATTERY, match("when will it be fully charged"))
    }

    @Test
    fun `says how long charging will take`() {
        assertEquals(
            "Your battery is at 64 percent, and charging. It should be full in about 1 hour and 10 minutes.",
            PhoneAnswers.battery(64, charging = true, msToFull = 70 * 60_000L)
        )
        assertEquals(
            "Your battery is at 64 percent. It isn't charging right now.",
            PhoneAnswers.battery(64, charging = false, askedHowLong = true)
        )
        assertTrue(PhoneAnswers.battery(64, charging = true, askedHowLong = true).contains("doesn't say"))
        assertEquals("Your battery is full.", PhoneAnswers.battery(100, charging = true))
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
