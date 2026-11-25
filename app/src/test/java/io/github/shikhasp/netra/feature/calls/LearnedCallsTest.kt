package io.github.shikhasp.netra.feature.calls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LearnedCallsTest {
    private var stored: String? = null
    private fun learned() = LearnedCalls(load = { stored }, save = { stored = it })

    private val mamu = PhoneContact("Mamu", "+977 984-1000007")
    private val arjunMama = PhoneContact("Arjun Mama", "9841000009")
    private val contacts = listOf(mamu, arjunMama)

    @Test
    fun `a confirmed contact is found again from the same mishearing`() {
        learned().remember(listOf(listOf("mama"), listOf("mamu")), mamu)
        // A fresh instance, as after restarting the app.
        assertEquals(mamu, learned().find(listOf(listOf("mama")), contacts))
        assertEquals(mamu, learned().find(listOf(listOf("Mamma")), contacts))
    }

    @Test
    fun `nothing is found for something never confirmed`() {
        learned().remember(listOf(listOf("mama")), mamu)
        assertNull(learned().find(listOf(listOf("arjun", "mama")), contacts))
    }

    @Test
    fun `a contact that was deleted is not called`() {
        learned().remember(listOf(listOf("mama")), mamu)
        assertNull(learned().find(listOf(listOf("mama")), listOf(arjunMama)))
    }

    @Test
    fun `the latest answer wins`() {
        val calls = learned()
        calls.remember(listOf(listOf("mama")), mamu)
        calls.remember(listOf(listOf("mama")), arjunMama)
        assertEquals(arjunMama, learned().find(listOf(listOf("mama")), contacts))
    }
}
