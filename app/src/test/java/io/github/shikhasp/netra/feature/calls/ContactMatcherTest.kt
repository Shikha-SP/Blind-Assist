package io.github.shikhasp.netra.feature.calls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactMatcherTest {
    private val biruShrestha = PhoneContact("Biru Shrestha", "9841000001")
    private val biruThapa = PhoneContact("Biru Thapa", "9841000002")
    private val aama = PhoneContact("Aama", "9841000003")
    private val gitaDidi = PhoneContact("Gita Didi", "9841000004")
    private val shyam = PhoneContact("Shyam", "9841000005")
    private val sita = PhoneContact("Sita Gurung", "9841000006")
    private val book = listOf(biruShrestha, biruThapa, aama, gitaDidi, shyam, sita)

    private fun match(vararg heard: String, contacts: List<PhoneContact> = book) = ContactMatcher.match(listOf(heard.toList()), contacts)

    @Test
    fun `calls straight away when one contact clearly matches`() {
        assertEquals(CallMatch.Call(biruThapa), match("biru", "thapa"))
        assertEquals(CallMatch.Call(aama), match("aama"))
        assertEquals(CallMatch.Call(sita), match("sita", "didi"))
    }

    @Test
    fun `a misheard name still finds the contact`() {
        assertEquals(CallMatch.Call(gitaDidi), match("geeta"))
        val onlyOneBiru = listOf(biruShrestha, aama, shyam)
        assertEquals(CallMatch.Call(biruShrestha), match("viru", contacts = onlyOneBiru))
        assertEquals(CallMatch.Call(biruShrestha), match("bheeru", contacts = onlyOneBiru))
    }

    @Test
    fun `asks when two contacts share the name`() {
        val result = match("biru")
        assertTrue(result is CallMatch.Ask)
        assertEquals(setOf(biruShrestha, biruThapa), (result as CallMatch.Ask).choices.toSet())
    }

    @Test
    fun `relation words find the contact saved under another one`() {
        val result = match("mom")
        assertTrue(result is CallMatch.Call || result is CallMatch.Ask)
        val first = if (result is CallMatch.Call) result.contact else (result as CallMatch.Ask).choices.first()
        assertEquals(aama, first)
    }

    @Test
    fun `the exact name said beats a relation word for it`() {
        val mamu = PhoneContact("Mamu", "9841000007")
        val mummy = PhoneContact("Mummy", "9841000008")
        assertEquals(CallMatch.Call(mamu), match("mamu", contacts = listOf(mamu, mummy, shyam)))
        assertEquals(CallMatch.Call(aama), match("mom", contacts = listOf(aama, shyam)))
    }

    @Test
    fun `the exact name heard is called even when another sounds close`() {
        val mamu = PhoneContact("Mamu", "9841000007")
        val arjunMama = PhoneContact("Arjun Mama", "9841000009")
        assertEquals(CallMatch.Call(mamu), match("mamu", contacts = listOf(mamu, arjunMama, shyam)))
    }

    @Test
    fun `a relation word alone asks which one`() {
        val mamu = PhoneContact("Mamu", "9841000007")
        val arjunMama = PhoneContact("Arjun Mama", "9841000009")
        val result = match("mama", contacts = listOf(mamu, arjunMama, shyam))
        assertTrue(result is CallMatch.Ask)
        assertEquals(setOf(mamu, arjunMama), (result as CallMatch.Ask).choices.toSet())
        assertEquals(CallMatch.Call(arjunMama), match("arjun", "mama", contacts = listOf(mamu, arjunMama, shyam)))
    }

    @Test
    fun `someone who isn't saved is not found`() {
        assertEquals(CallMatch.NotFound, match("battery"))
        assertEquals(CallMatch.NotFound, match("road"))
    }

    @Test
    fun `the same number saved twice is one choice`() {
        val twice = listOf(biruShrestha, PhoneContact("Biru S", "+977 984-1000001"))
        assertEquals(1, ContactMatcher.rank(listOf(listOf("biru")), twice).size)
    }

    @Test
    fun `any recognizer guess can find the name`() {
        val result = ContactMatcher.match(listOf(listOf("all"), listOf("shyam")), book)
        assertEquals(CallMatch.Call(shyam), result)
    }

    @Test
    fun `contact names become words`() {
        assertEquals(listOf("biru", "dai"), ContactMatcher.nameTokens("Biru Dai 2 🙂"))
    }
}
