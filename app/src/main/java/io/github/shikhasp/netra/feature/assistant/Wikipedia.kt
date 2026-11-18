package io.github.shikhasp.netra.feature.assistant

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Short spoken answers to "what is / who is" questions, from Wikipedia.
 *
 * The on-device FunctionGemma model is a 270M function-calling model with close
 * to no world knowledge: asked "what is an apple" it could only apologise.
 * Wikipedia's summary endpoint answers that class of question accurately, needs
 * no API key, and replies in a few hundred milliseconds — faster than the
 * model, which takes four to eight seconds on a mid-range phone.
 */
object Wikipedia {

    private const val TAG = "Wikipedia"

    // Wikimedia asks API clients to identify themselves.
    private const val USER_AGENT = "Netra/1.0 (io.github.shikhasp.netra; assistive navigation app)"

    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    /** A spoken summary of [topic], or null when there is none or no network. */
    suspend fun summary(topic: String): String? = withContext(Dispatchers.IO) {
        try {
            val title = bestTitle(topic) ?: return@withContext null
            val json = get(
                "https://en.wikipedia.org/api/rest_v1/page/summary/" +
                        URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("+", "%20")
            ) ?: return@withContext null
            if (json.optString("type") == "disambiguation") {
                Log.d(TAG, "'$title' is a disambiguation page")
                return@withContext null
            }
            json.optString("extract").takeIf { it.isNotBlank() }?.let { spokenExtract(it) }
        } catch (e: Exception) {
            Log.w(TAG, "Lookup failed for '$topic'", e)
            null
        }
    }

    /**
     * Resolves spoken words to an article title. Full-text search, not title
     * search: title search is prefix matching, so "gautam buddha" found
     * "Gautam Buddha University" rather than the Buddha.
     */
    private fun bestTitle(topic: String): String? {
        val json = get(
            "https://en.wikipedia.org/w/rest.php/v1/search/page?limit=1&q=" +
                    URLEncoder.encode(topic, "UTF-8")
        ) ?: return null
        val pages = json.optJSONArray("pages") ?: return null
        if (pages.length() == 0) return null
        return pages.getJSONObject(0).optString("title").takeIf { it.isNotBlank() }
    }

    private fun get(url: String): JSONObject? {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.w(TAG, "HTTP ${response.code} for $url")
                return null
            }
            response.body?.string()?.let { JSONObject(it) }
        }
    }
}

/**
 * Trims an encyclopedia extract to something pleasant to hear: bracketed
 * asides (pronunciations, Latin names, dates) removed, at most two sentences,
 * and no mid-sentence cut.
 */
internal fun spokenExtract(extract: String, maxSentences: Int = 2, maxChars: Int = 320): String {
    var text = extract
    // Nested brackets appear in some extracts; strip innermost first.
    repeat(3) { text = text.replace(Regex("\\s*[(\\[][^()\\[\\]]*[)\\]]"), "") }
    // Some extracts open a bracket and never close it; drop the stray mark.
    text = text.replace("(", "").replace("[", "")
    text = text.replace(Regex("\\s+"), " ").replace(" ,", ",").trim()

    val sentences = Regex("(?<=[.!?])\\s+(?=[A-Z])").split(text)
    val out = StringBuilder()
    for (sentence in sentences.take(maxSentences)) {
        if (out.isNotEmpty() && out.length + sentence.length > maxChars) break
        if (out.isNotEmpty()) out.append(' ')
        out.append(sentence.trim())
    }
    return out.toString()
}
