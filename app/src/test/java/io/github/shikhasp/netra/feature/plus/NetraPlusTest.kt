package io.github.shikhasp.netra.feature.plus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetraPlusTest {

    private var stored: String? = null
    private fun plan(free: Int = 3) = NetraPlus(load = { stored }, save = { stored = it }, dailyFree = free)

    @Test
    fun `free answers run out and the user is told once`() {
        val plus = plan()
        assertEquals(3, plus.remaining(100))
        assertFalse(plus.recordOnlineAnswer(100))
        assertFalse(plus.recordOnlineAnswer(100))
        assertTrue(plus.recordOnlineAnswer(100))
        assertFalse(plus.canAnswerOnline(100))
        assertFalse(plus.recordOnlineAnswer(100))
    }

    @Test
    fun `a new day brings the free answers back`() {
        val plus = plan()
        repeat(3) { plus.recordOnlineAnswer(100) }
        assertEquals(3, plus.remaining(101))
        assertTrue(plus.canAnswerOnline(101))
    }

    @Test
    fun `plus means no limit, until it ends`() {
        val plus = plan()
        plus.subscribe(100)
        assertTrue(plus.isPlus(100))
        assertEquals(129L, plus.plusUntil)
        repeat(50) { plus.recordOnlineAnswer(110) }
        assertTrue(plus.canAnswerOnline(110))
        assertFalse(plus.isPlus(130))
        assertEquals(3, plus.remaining(130))
    }

    @Test
    fun `cancelling keeps plus until the paid period ends`() {
        val plus = plan()
        plus.subscribe(100)
        plus.cancel()
        assertTrue(plus.cancelled)
        assertTrue(plus.isPlus(120))
        plus.subscribe(120)
        assertFalse(plus.cancelled)
        assertEquals(159L, plus.plusUntil)
    }

    @Test
    fun `remembers across restarts`() {
        val first = plan()
        first.subscribe(100)
        first.cancel()
        val second = plan()
        assertEquals(129L, second.plusUntil)
        assertTrue(second.cancelled)
        val free = NetraPlus(load = { "100|2||0|-1" }, save = {}, dailyFree = 3)
        assertEquals(1, free.remaining(100))
    }
}
