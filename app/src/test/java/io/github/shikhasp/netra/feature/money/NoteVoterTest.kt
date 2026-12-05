package io.github.shikhasp.netra.feature.money

import io.github.shikhasp.netra.feature.money.NoteVoter.Event
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NoteVoterTest {

    private val voter = NoteVoter()
    private var now = 0L

    /** Feeds one frame 200 ms after the last, like MoneyReader. */
    private fun frame(label: String, confidence: Float = 0.95f, light: Float = 120f): Event? {
        now += 200
        return voter.offer(label, confidence, light, now)
    }

    /** Feeds [count] frames and returns every event they caused. */
    private fun frames(count: Int, label: String, confidence: Float = 0.95f, light: Float = 120f): List<Event> = (1..count).mapNotNull { frame(label, confidence, light) }

    @Test
    fun `a note is said after four agreeing frames, once`() {
        assertNull(frame("100"))
        assertNull(frame("100"))
        assertNull(frame("100"))
        assertEquals(Event.Note("100"), frame("100"))
        assertEquals(emptyList<Event>(), frames(10, "100"))
    }

    @Test
    fun `unsure frames are never said`() {
        assertEquals(emptyList<Event>(), frames(10, "500", confidence = 0.6f))
    }

    @Test
    fun `a disagreeing frame starts the count again`() {
        frame("50")
        frame("50")
        frame("50")
        frame("20")
        assertNull(frame("50"))
        assertNull(frame("50"))
        assertNull(frame("50"))
        assertEquals(Event.Note("50"), frame("50"))
    }

    @Test
    fun `a different note is said straight away`() {
        frames(4, "100")
        assertEquals(listOf<Event>(Event.Note("1000", correction = true)), frames(6, "1000"))
    }

    @Test
    fun `the 500 and 1000 need six agreeing frames`() {
        assertEquals(emptyList<Event>(), frames(5, "500"))
        assertEquals(Event.Note("500"), frame("500"))
    }

    @Test
    fun `a few frames of 500 in a 1000 are not said`() {
        frames(6, "1000")
        frames(20, Rupees.NONE)
        assertEquals(emptyList<Event>(), frames(4, "500"))
        assertEquals(listOf<Event>(Event.Note("1000")), frames(6, "1000"))
    }

    @Test
    fun `a blurry frame or two does not repeat the same note`() {
        frames(4, "100")
        frame("100", confidence = 0.4f)
        frame(Rupees.NONE)
        assertEquals(emptyList<Event>(), frames(5, "100"))
    }

    @Test
    fun `the same note is said again after it was taken away`() {
        frames(4, "100")
        frames(10, Rupees.NONE)
        assertEquals(listOf<Event>(Event.Note("100")), frames(4, "100"))
    }

    @Test
    fun `a note held still is repeated now and then`() {
        frames(6, "500")
        val events = frames(60, "500")
        assertEquals(listOf<Event>(Event.Note("500")), events)
    }

    @Test
    fun `darkness is reported once, after a moment`() {
        val events = frames(20, Rupees.NONE, light = 10f)
        assertEquals(listOf<Event>(Event.Dark), events)
        assertEquals(emptyList<Event>(), frames(50, Rupees.NONE, light = 10f))
    }

    @Test
    fun `dark again after it was light is reported again`() {
        frames(10, Rupees.NONE, light = 10f)
        frames(2, Rupees.NONE, light = 150f)
        assertEquals(listOf<Event>(Event.Dark), frames(10, Rupees.NONE, light = 10f))
    }

    @Test
    fun `no note for a while gives a hint, and only a few`() {
        assertEquals(emptyList<Event>(), frames(25, Rupees.NONE))
        assertEquals(listOf<Event>(Event.Hint), frames(10, Rupees.NONE))
        assertEquals(listOf<Event>(Event.Hint), frames(100, Rupees.NONE))
        val rest = frames(1000, Rupees.NONE)
        assertEquals(listOf<Event>(Event.Hint), rest)
    }

    @Test
    fun `reading a note puts off the hint`() {
        frames(20, Rupees.NONE)
        frames(4, "10")
        assertEquals(emptyList<Event>(), frames(20, Rupees.NONE))
    }

    @Test
    fun `spoken names`() {
        assertEquals("One thousand rupees", Rupees.spoken("1000"))
        assertEquals("Five rupees", Rupees.spoken("5"))
        assertEquals("2000 rupees", Rupees.spoken("2000"))
        assertNull(Rupees.spoken(Rupees.NONE))
        assertNull(Rupees.spoken("coin"))
    }

    @Test
    fun `a different note after a gap is not a correction`() {
        frames(4, "100")
        frames(10, Rupees.NONE)
        assertEquals(listOf<Event>(Event.Note("500")), frames(6, "500"))
    }
}
