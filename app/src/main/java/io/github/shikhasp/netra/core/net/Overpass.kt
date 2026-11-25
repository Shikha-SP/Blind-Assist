package io.github.shikhasp.netra.core.net

import android.util.Log
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Runs Overpass (OpenStreetMap search) queries against several public
 * servers. The main one is often "at capacity" and the others are slow, so
 * the first is tried straight away and each next one a couple of seconds
 * later; whichever answers first wins and the rest are cut off.
 */
class OverpassClient(
    private val servers: List<String> = SERVERS,
    private val staggerMs: Long = STAGGER_MS,
    /** Does one request; null on any failure. Replaceable for tests. */
    private val fetch: (server: String, query: String, track: (HttpURLConnection) -> Unit) -> String? = ::httpFetch,
) {
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The JSON answer to [query], or null if no server answered within [timeoutMs]. */
    suspend fun query(query: String, timeoutMs: Long): String? {
        val answer = CompletableDeferred<String?>()
        val open = ConcurrentLinkedQueue<HttpURLConnection>()
        val failed = AtomicInteger(0)
        val jobs = servers.mapIndexed { i, server ->
            io.launch {
                delay(i * staggerMs)
                if (answer.isCompleted) return@launch
                val body = fetch(server, query) { open += it }
                if (body != null) {
                    if (answer.complete(body)) Log.d(TAG, "Answered by $server")
                } else if (failed.incrementAndGet() == servers.size) {
                    answer.complete(null)
                }
            }
        }
        return try {
            withTimeoutOrNull(timeoutMs) { answer.await() }
        } finally {
            jobs.forEach { it.cancel() }
            // Blocking reads ignore cancellation; closing the socket ends them.
            open.forEach { runCatching { it.disconnect() } }
        }
    }

    companion object {
        private const val TAG = "Overpass"
        private const val USER_AGENT = "Netra/1.0 (io.github.shikhasp.netra)"
        private const val STAGGER_MS = 2_000L

        val SERVERS = listOf(
            "https://overpass-api.de/api/interpreter",
            "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
            "https://overpass.private.coffee/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter"
        )

        /** Shared by every feature, so the servers' fair-use limits are respected together. */
        val shared by lazy { OverpassClient() }

        private fun httpFetch(server: String, query: String, track: (HttpURLConnection) -> Unit): String? {
            val url = URL("$server?data=" + URLEncoder.encode(query, "UTF-8"))
            val connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 6_000
                readTimeout = 20_000
                setRequestProperty("User-Agent", USER_AGENT)
            }
            track(connection)
            return try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    Log.w(TAG, "$server: HTTP ${connection.responseCode}")
                    return null
                }
                connection.inputStream.bufferedReader().use { it.readText() }.takeIf { "\"elements\"" in it }
            } catch (e: IOException) {
                Log.w(TAG, "$server: ${e.message}")
                null
            } finally {
                connection.disconnect()
            }
        }
    }
}
