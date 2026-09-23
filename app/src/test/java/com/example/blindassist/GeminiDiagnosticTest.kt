package com.example.blindassist

import com.example.blindassist.audio.ConversationContext
import com.example.blindassist.audio.GeminiManager
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Ignore
import org.junit.Test

/**
 * Diagnostics for the live Gemini endpoint. These hit the network on purpose:
 * they exist to tell a device-side failure apart from a bug in the request we
 * build, which logs alone could not settle.
 */
class GeminiDiagnosticTest {

    /**
     * The model path contains a colon (`models/NAME:generateContent`). If OkHttp
     * percent-encoded it the request would 404 for every model, which is exactly
     * the symptom being investigated.
     */
    @Test
    fun `model path keeps its colon unencoded`() {
        val url = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.1-flash-lite:generateContent")
            .build()
            .url
        println("ENCODED PATH = ${url.encodedPath}")
        println("FULL URL     = $url")
        assertEquals("/v1beta/models/gemini-3.1-flash-lite:generateContent", url.encodedPath)
    }

    /**
     * Runs the real production code path against the real key and prints the reply.
     *
     * Ignored by default because it needs the network and a configured key. Run it
     * whenever the assistant starts failing, especially with "model no longer
     * available": Google retires models and some names in ListModels are aliases
     * onto dead ones, so this is the quickest way to find a chain that still works.
     *
     *   gradlew :app:testDebugUnitTest --tests "*GeminiDiagnosticTest*" --rerun -i
     */
    @Ignore("Hits the live Gemini API; run manually when diagnosing the assistant")
    @Test
    fun `interpret reaches Gemini`() = runBlocking {
        val key = BuildConfig.GEMINI_API_KEY
        println("key length = ${key.length}, configured = ${key.isNotBlank()}")

        val reply = GeminiManager(key).interpret(
            "take me to tamil",
            ConversationContext(awaiting = "destination")
        )
        println("REPLY   = $reply")
        println("DETAIL  = ${reply.detail}")
    }
}
