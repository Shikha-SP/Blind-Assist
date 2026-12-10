package io.github.shikhasp.netra.feature.ownervoice

import io.github.shikhasp.netra.feature.ownervoice.OwnerCheck.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePrintTest {

    private val owner = listOf(
        floatArrayOf(1f, 0.1f, 0f),
        floatArrayOf(0.9f, 0.2f, 0.1f),
        floatArrayOf(1f, 0f, 0.1f)
    )

    @Test
    fun `the owner scores high and someone else low`() {
        val print = VoicePrint(owner)
        assertTrue(print.similarity(floatArrayOf(0.95f, 0.1f, 0.05f)) > 0.9f)
        assertTrue(print.similarity(floatArrayOf(0f, 1f, 0f)) < 0.3f)
    }

    @Test
    fun `loudness does not matter, only direction`() {
        val print = VoicePrint(owner)
        assertEquals(
            print.similarity(floatArrayOf(1f, 0.1f, 0f)),
            print.similarity(floatArrayOf(10f, 1f, 0f)),
            0.0001f
        )
    }

    @Test
    fun `a print survives being saved`() {
        val print = VoicePrint(owner)
        val back = VoicePrint.decode(print.encode())!!
        assertEquals(3, back.embeddings.size)
        val probe = floatArrayOf(0.3f, 0.5f, 0.2f)
        assertEquals(print.similarity(probe), back.similarity(probe), 0.0001f)
    }

    @Test
    fun `nothing saved or a broken save gives no print`() {
        assertNull(VoicePrint.decode(null))
        assertNull(VoicePrint.decode(""))
        assertNull(VoicePrint.decode("v1:1,2,x"))
        assertNull(VoicePrint.decode("v1:1,2|1,2,3"))
    }

    @Test
    fun `recordings of different people are not consistent`() {
        assertTrue(VoicePrint(owner).consistency() > 0.9f)
        val mixed = VoicePrint(listOf(floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 1f, 0f)))
        assertTrue(mixed.consistency() < OwnerCheck.MIN_CONSISTENCY)
    }

    @Test
    fun `the verdict needs enough speech`() {
        assertEquals(Verdict.UNSURE, OwnerCheck.decide(0.1f, 0.3f))
        assertEquals(Verdict.STRANGER, OwnerCheck.decide(0.2f, 1.5f))
        assertEquals(Verdict.OWNER, OwnerCheck.decide(0.7f, 1.5f))
    }

    /** [silence] seconds of near-silence, then [speech] seconds of a loud tone, then silence again. */
    private fun recording(silence: Float, speech: Float): ShortArray {
        val rate = 16_000
        val quiet = (silence * rate).toInt()
        val loud = (speech * rate).toInt()
        return ShortArray(quiet * 2 + loud) { i ->
            if (i in quiet until quiet + loud) {
                (8000 * kotlin.math.sin(i * 0.1)).toInt().toShort()
            } else {
                (if (i % 2 == 0) 20 else -20).toShort()
            }
        }
    }

    @Test
    fun `speech is measured and trimmed`() {
        val audio = recording(silence = 1f, speech = 1.5f)
        assertEquals(1.5f, OwnerCheck.speechSeconds(audio), 0.05f)
        val part = OwnerCheck.speechPart(audio)
        // The speech plus a fifth of a second either side.
        assertEquals(1.9f, part.size / 16_000f, 0.05f)
    }

    @Test
    fun `silence or steady noise has no speech`() {
        assertEquals(0f, OwnerCheck.speechSeconds(ShortArray(32_000) { (if (it % 2 == 0) 3000 else -3000).toShort() }), 0f)
        assertEquals(0f, OwnerCheck.speechSeconds(ShortArray(100)), 0f)
    }
}
