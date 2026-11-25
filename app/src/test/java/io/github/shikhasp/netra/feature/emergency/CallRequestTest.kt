package io.github.shikhasp.netra.feature.emergency

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallRequestTest {

    private fun calls(said: String, contact: String? = "Biru", afterHelp: Boolean = false) =
        CallRequest.matches(listOf(said), contact, afterHelp)

    @Test
    fun `calls the contact by name`() {
        assertTrue(calls("call Biru"))
        assertTrue(calls("can you call Biru"))
        assertTrue(calls("phone Biru dai"))
        assertTrue(calls("call Shrestha", contact = "Biru Shrestha"))
    }

    @Test
    fun `still calls when the recognizer misspells the name`() {
        assertTrue(calls("call Viru"))
        assertTrue(calls("call Billu"))
        assertTrue(calls("call Bheeru"))
        assertTrue(calls("call ama", contact = "Aama"))
    }

    @Test
    fun `any of the recognizer's guesses can be the call`() {
        assertTrue(CallRequest.matches(listOf("all the roof", "call Biru"), "Biru", afterHelp = false))
    }

    @Test
    fun `generic requests mean the emergency contact`() {
        assertTrue(calls("call"))
        assertTrue(calls("call my emergency contact"))
        assertTrue(calls("make a phone call"))
    }

    @Test
    fun `leaves other people and phone questions alone`() {
        assertFalse(calls("call mom"))
        assertFalse(calls("what's my phone battery"))
        assertFalse(calls("is my phone connected to the internet"))
        assertFalse(calls("call him", contact = "Tim"))
        assertFalse(calls("take me to Biru's house please and then call"))
    }

    @Test
    fun `with no contact a call request is still caught, to explain how to add one`() {
        assertTrue(calls("call Biru", contact = null))
        assertTrue(calls("call my emergency contact", contact = null))
        assertFalse(calls("phone battery", contact = null))
        assertFalse(calls("what's the weather", contact = null))
    }

    @Test
    fun `after a help message a plain yes or call is enough`() {
        assertTrue(calls("yes", afterHelp = true))
        assertTrue(calls("call them", afterHelp = true))
        assertFalse(calls("yes", afterHelp = false))
    }
}
