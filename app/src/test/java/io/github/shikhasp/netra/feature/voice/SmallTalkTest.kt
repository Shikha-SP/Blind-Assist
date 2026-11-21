package io.github.shikhasp.netra.feature.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SmallTalkTest {

    @Test
    fun `answers greetings`() {
        listOf("hello", "Hello Netra", "hi there", "hey", "namaste", "good morning").forEach {
            assertNotNull(it, SmallTalk.reply(it))
        }
        assertEquals("Namaste! How can I help you?", SmallTalk.reply("namaste"))
        assertEquals("Good morning! How can I help you?", SmallTalk.reply("good morning Netra"))
    }

    @Test
    fun `answers how are you, with or without a greeting first`() {
        assertEquals("I'm doing well, thank you. How can I help you?", SmallTalk.reply("how are you"))
        assertEquals("I'm doing well, thank you. How can I help you?", SmallTalk.reply("hi, how are you?"))
    }

    @Test
    fun `answers thanks and goodbye`() {
        assertEquals("You're welcome.", SmallTalk.reply("thank you so much"))
        assertEquals("You're welcome.", SmallTalk.reply("dhanyabad"))
        assertNotNull(SmallTalk.reply("bye"))
        assertNotNull(SmallTalk.reply("good night"))
    }

    @Test
    fun `answers questions about Netra`() {
        assertNotNull(SmallTalk.reply("who are you"))
        assertNotNull(SmallTalk.reply("what's your name"))
        assertNotNull(SmallTalk.reply("who made you"))
    }

    @Test
    fun `leaves real commands and questions alone`() {
        listOf(
            "hello take me to Thamel",
            "thank you, where am I",
            "what is an apple",
            "good",
            "okay",
            "what can you do",
        ).forEach { assertNull(it, SmallTalk.reply(it)) }
    }
}
