package io.github.shikhasp.netra.feature.calls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallRequestTest {
    private fun parse(vararg said: String, afterHelp: Boolean = false) = CallRequest.parse(said.toList(), afterHelp)

    private fun named(vararg words: String, verb: String = "call") = CallCommand.Named(listOf(words.toList()), verb)

    @Test
    fun `picks out the name`() {
        assertEquals(named("biru"), parse("call Biru"))
        assertEquals(named("biru"), parse("hey Netra can you please call Biru now"))
        assertEquals(named("biru", "dai"), parse("call Biru dai"))
        assertEquals(named("mom"), parse("call my mom"))
        assertEquals(named("biru"), parse("give Biru a call"))
        assertEquals(named("biru"), parse("make a phone call to Biru"))
        assertEquals(named("biru", verb = "phone"), parse("phone Biru"))
    }

    @Test
    fun `other recognizer guesses add spellings of the name`() {
        assertEquals(
            CallCommand.Named(listOf(listOf("viru"), listOf("biru")), "call"),
            parse("call Viru", "call Biru", "all Biru")
        )
    }

    @Test
    fun `only the best guess decides whether it is a call`() {
        assertNull(parse("take me to Thamel", "call Thamel"))
    }

    @Test
    fun `no name means the emergency contact`() {
        assertEquals(CallCommand.EmergencyContact, parse("call"))
        assertEquals(CallCommand.EmergencyContact, parse("call my emergency contact"))
        assertEquals(CallCommand.EmergencyContact, parse("make a phone call"))
    }

    @Test
    fun `after a help message a plain yes or call them is enough`() {
        assertEquals(CallCommand.EmergencyContact, parse("yes", afterHelp = true))
        assertEquals(CallCommand.EmergencyContact, parse("call them", afterHelp = true))
        assertNull(parse("yes"))
        assertNull(parse("call them"))
    }

    @Test
    fun `yes and call are heard however the recognizer spells them`() {
        assertEquals(true, CallRequest.confirmReply(listOf("yes")))
        assertEquals(true, CallRequest.confirmReply(listOf("yas")))
        assertEquals(true, CallRequest.confirmReply(listOf("kal")))
        assertEquals(true, CallRequest.confirmReply(listOf("ho")))
        assertEquals(true, CallRequest.confirmReply(listOf("the weather", "yes please")))
        assertEquals(false, CallRequest.confirmReply(listOf("no")))
        assertEquals(false, CallRequest.confirmReply(listOf("hoina")))
        assertEquals(null, CallRequest.confirmReply(listOf("take me to thamel please")))
        assertEquals(CallCommand.EmergencyContact, parse("kal", afterHelp = true))
        // After a help message, "I'm okay" doesn't phone anyone.
        assertNull(parse("I'm okay", afterHelp = true))
        assertEquals(true, CallRequest.confirmReply(listOf("okay")))
    }

    @Test
    fun `yes with the name asked about is a yes`() {
        assertEquals(true, CallRequest.confirmReply(listOf("yes Mamu"), name = "Mamu"))
        assertEquals(true, CallRequest.confirmReply(listOf("call Mamu"), name = "Mamu"))
        assertEquals(true, CallRequest.confirmReply(listOf("yes please call Mamu"), name = "Mamu"))
        assertNull(CallRequest.confirmReply(listOf("call Mamu"), name = "Arjun Mama"))
        // The name alone, perhaps the end of Netra's own question: never a yes.
        assertNull(CallRequest.confirmReply(listOf("Mamu"), name = "Mamu"))
        assertTrue(CallRequest.isOnlyName(listOf("Mamu"), "Mamu"))
        assertFalse(CallRequest.isOnlyName(listOf("call Biru"), "Mamu"))
    }

    @Test
    fun `a new name is not a yes`() {
        // "Did you mean Arjun Mama?" "Call Mamu": a new request, never a yes to Arjun.
        assertNull(CallRequest.confirmReply(listOf("call Mamu")))
        assertEquals(true, CallRequest.confirmReply(listOf("call her")))
        assertEquals(true, CallRequest.confirmReply(listOf("yes call")))
        assertNull(CallRequest.confirmReply(listOf("Mamu", "what", "hello", "yes")))
    }

    @Test
    fun `leaves everything else alone`() {
        assertNull(parse("what's my phone battery"))
        assertNull(parse("call for help"))
        assertNull(parse("let's call it a day"))
        assertNull(parse("what do you call a baby cat"))
        assertNull(parse("take me to Biru's house please and then call"))
    }
}
