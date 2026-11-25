package io.github.shikhasp.netra.core.net

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverpassClientTest {
    private val answer = """{"elements": []}"""

    @Test
    fun `a slow server loses to the next one`() = runBlocking {
        val client = OverpassClient(servers = listOf("slow", "fast"), staggerMs = 50) { server, _, _ ->
            if (server == "slow") Thread.sleep(3_000)
            "$answer from $server"
        }
        val started = System.currentTimeMillis()
        val result = client.query("q", timeoutMs = 5_000)
        assertEquals("$answer from fast", result)
        assertTrue(System.currentTimeMillis() - started < 2_000)
    }

    @Test
    fun `a server that fails is passed over`() = runBlocking {
        val client = OverpassClient(servers = listOf("busy", "ok"), staggerMs = 50) { server, _, _ ->
            if (server == "busy") null else answer
        }
        assertEquals(answer, client.query("q", timeoutMs = 2_000))
    }

    @Test
    fun `gives up when every server fails, without waiting for the timeout`() = runBlocking {
        val client = OverpassClient(servers = listOf("a", "b"), staggerMs = 50) { _, _, _ -> null }
        val started = System.currentTimeMillis()
        assertNull(client.query("q", timeoutMs = 10_000))
        assertTrue(System.currentTimeMillis() - started < 2_000)
    }

    @Test
    fun `gives up at the timeout`() = runBlocking {
        val client = OverpassClient(servers = listOf("a"), staggerMs = 50) { _, _, _ ->
            Thread.sleep(3_000)
            answer
        }
        assertNull(client.query("q", timeoutMs = 300))
    }
}
