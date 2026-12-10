package io.github.shikhasp.netra.core.speech

import io.github.shikhasp.netra.core.speech.Endpointer.State
import org.junit.Assert.assertEquals
import org.junit.Test

class EndpointerTest {

    /** Feeds [frames] 20 ms frames at [level] and returns the last state. */
    private fun Endpointer.feed(frames: Int, level: Float): State {
        var state = state
        repeat(frames) { state = offer(level) }
        return state
    }

    @Test
    fun `a sentence ends after a pause`() {
        val e = Endpointer()
        assertEquals(State.WAITING, e.feed(25, 50f))
        assertEquals(State.SPEAKING, e.feed(100, 3000f))
        assertEquals(State.SPEAKING, e.feed(40, 60f))
        assertEquals(State.DONE, e.feed(25, 60f))
    }

    @Test
    fun `short gaps between words do not end it`() {
        val e = Endpointer()
        e.feed(10, 50f)
        e.feed(30, 3000f)
        e.feed(20, 60f) // 0.4 s between words
        assertEquals(State.SPEAKING, e.feed(30, 3000f))
    }

    @Test
    fun `nobody speaking gives up`() {
        assertEquals(State.NO_SPEECH, Endpointer().feed(400, 60f))
    }

    @Test
    fun `a click is not speech`() {
        val e = Endpointer()
        e.feed(10, 50f)
        e.feed(2, 5000f)
        assertEquals(State.WAITING, e.feed(10, 50f))
    }

    @Test
    fun `a sentence that never stops is cut off`() {
        val e = Endpointer()
        e.feed(10, 50f)
        assertEquals(State.DONE, e.feed(600, 3000f))
    }
}
