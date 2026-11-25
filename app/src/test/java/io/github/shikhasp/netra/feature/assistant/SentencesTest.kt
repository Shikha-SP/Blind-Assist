package io.github.shikhasp.netra.feature.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class SentencesTest {

    @Test
    fun `splits off finished sentences and keeps the rest`() {
        val (done, rest) = Sentences.take("An apple is a round fruit. It grows on trees. Apples can be")
        assertEquals(listOf("An apple is a round fruit.", "It grows on trees."), done)
        assertEquals(" Apples can be", rest)
    }

    @Test
    fun `a sentence is only finished once a space follows`() {
        val (done, rest) = Sentences.take("Mount Everest is 8,848.86 metres tall.")
        assertEquals(emptyList<String>(), done)
        assertEquals("Mount Everest is 8,848.86 metres tall.", rest)
    }

    @Test
    fun `very short pieces are joined to the next sentence`() {
        val (done, _) = Sentences.take("Yes. Kathmandu is the capital of Nepal. ")
        assertEquals(listOf("Yes. Kathmandu is the capital of Nepal."), done)
    }
}
