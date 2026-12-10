package io.github.shikhasp.netra.feature.assistant

import android.os.SystemClock
import android.util.Log
import io.github.shikhasp.netra.BuildConfig
import io.github.shikhasp.netra.feature.voice.RoutedIntent
import io.github.shikhasp.netra.feature.voice.VoiceIntent
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private const val TAG = "GeminiAssistant"

/** A place Gemini thinks the user meant. [search] is what to look up on OpenStreetMap. */
data class GeminiPlace(val name: String, val area: String?, val search: String)

/**
 * Google Gemini, used when the phone is online: to answer questions, and to
 * make sense of anything the on-device rules couldn't.
 *
 * Only text is sent, the words the speech recognizer heard, never audio.
 * Every failure (no key, no internet, free quota used up, a bad reply)
 * returns null, and the caller carries on with what works offline. The key
 * comes from local.properties at build time, see docs/setup.md.
 */
class GeminiAssistant(
    private val apiKey: String = BuildConfig.GEMINI_API_KEY,
    private val model: String = BuildConfig.GEMINI_MODEL,
) {
    val isConfigured: Boolean get() = apiKey.isNotBlank()

    /** Who "call my emergency contact" means, if the user has chosen someone. */
    @Volatile
    var emergencyContactName: String? = null

    /** How long answers should be; chosen in Settings. */
    @Volatile
    var answerLength: AnswerLength = AnswerLength.NORMAL

    /** Recent exchanges, so follow-ups like "how tall is it?" make sense. */
    private val history = ArrayDeque<Pair<String, String>>()

    /** After a 429 (too many requests) calls are skipped for a while. */
    @Volatile
    private var pausedUntil = 0L

    /** Forgets the conversation, e.g. when the user goes back to the main menu. */
    fun reset() = synchronized(history) { history.clear() }

    /** A short spoken answer to [question], or null to fall back. */
    suspend fun answer(
        question: String,
        situation: String? = null,
        /**
         * Given each sentence as soon as it has arrived, so Netra can start
         * speaking while the rest is still being written. Null for the whole
         * answer at once.
         */
        onSentence: (suspend (String) -> Unit)? = null,
    ): String? {
        val text = if (situation != null) "$question\n\n(Situation: $situation)" else question
        val body = request(
            system = ANSWER_PROMPT,
            user = text,
            config = JSONObject().put("temperature", 0.5)
        )
        val full = if (onSentence == null) {
            generate(body)
        } else {
            var pending = ""
            val streamed = generate(body) { delta ->
                val (sentences, rest) = Sentences.take(pending + delta)
                pending = rest
                sentences.map(SpeechText::clean).filter { it.isNotBlank() }.forEach { onSentence(it) }
            }
            // Whatever is left once the stream ends is the last sentence.
            SpeechText.clean(pending).takeIf { streamed != null && it.isNotBlank() }?.let { onSentence(it) }
            streamed
        }
        val reply = full?.let(SpeechText::clean)?.takeIf { it.isNotBlank() } ?: return null
        remember(question, reply)
        return reply
    }

    /**
     * Works out what [utterance] means as a Netra command, or answers it when
     * it's a question or a chat ([VoiceIntent.CHAT] with a reply).
     */
    suspend fun interpret(
        utterance: String,
        ctx: ConversationContext,
        alternatives: List<String> = emptyList(),
    ): RoutedIntent? {
        val situation = buildString {
            append("The user said: \"").append(utterance).append("\"\n")
            val others = alternatives.filter { it != utterance }.take(MAX_ALTERNATIVES)
            if (others.isNotEmpty()) {
                // A place name is often only right in one of these.
                append("The speech recognizer's other guesses: ")
                append(others.joinToString("; ") { "\"$it\"" }).append('\n')
            }
            append("Screen: ").append(ctx.screen).append(". Netra is waiting for: ").append(ctx.awaiting).append('.')
            ctx.pendingDestination?.let { append(" Netra asked whether to go to ").append(it).append('.') }
            ctx.navigatingTo?.let { append(" The user is walking to ").append(it).append('.') }
            ctx.nearbyPlace?.let { append(" The user is near ").append(it).append('.') }
            append(" Netra can phone anyone in the user's contacts by name.")
            emergencyContactName?.let { append(" Their emergency contact is ").append(it).append('.') }
        }
        val body = request(
            system = INTERPRET_PROMPT,
            user = situation,
            config = JSONObject()
                .put("temperature", 0.2)
                .put("responseMimeType", "application/json")
                .put("responseSchema", JSONObject(INTERPRET_SCHEMA))
        )
        val raw = generate(body) ?: return null
        val json = try {
            JSONObject(raw)
        } catch (e: JSONException) {
            Log.w(TAG, "Reply wasn't JSON: ${raw.take(200)}")
            return null
        }
        val intent = GeminiActions.toIntent(json.optString("action")) ?: return null
        val reply = json.optString("reply").let(SpeechText::clean).takeIf { it.isNotBlank() }
        val destination = json.optString("destination").trim().takeIf { it.isNotBlank() }
        if (intent == VoiceIntent.CHAT) {
            if (reply == null) return null
            remember(utterance, reply)
        }
        return RoutedIntent(
            intent = intent,
            destination = destination,
            question = utterance,
            confidence = 0.8f,
            transcript = utterance,
            reply = reply
        )
    }

    /**
     * Works out which Kathmandu place a misheard destination was, from every
     * alternative the recognizer offered, best first. Not part of the
     * conversation history: it's a lookup, not a turn.
     */
    suspend fun suggestPlaces(alternatives: List<String>, nearby: String?): List<GeminiPlace>? {
        val user = buildString {
            append("The speech recognizer heard these alternatives, most likely first:\n")
            alternatives.take(MAX_ALTERNATIVES).forEachIndexed { i, alt -> append(i + 1).append(". ").append(alt).append('\n') }
            if (nearby != null) append("The user is near ").append(nearby).append(".\n")
        }
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", PLACE_PROMPT))))
            .put("contents", JSONArray().put(turn("user", user)))
            .put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.1)
                    .put("responseMimeType", "application/json")
                    .put("responseSchema", JSONObject(PLACE_SCHEMA))
                    .put("maxOutputTokens", MAX_OUTPUT_TOKENS)
            )
        val raw = generate(body) ?: return null
        val places = try {
            JSONObject(raw).optJSONArray("places") ?: return null
        } catch (e: JSONException) {
            Log.w(TAG, "Place reply wasn't JSON: ${raw.take(200)}")
            return null
        }
        val result = (0 until places.length()).mapNotNull { i ->
            val obj = places.optJSONObject(i) ?: return@mapNotNull null
            val name = obj.optString("name").trim()
            if (name.isEmpty()) return@mapNotNull null
            GeminiPlace(
                name = name,
                area = obj.optString("area").trim().takeIf { it.isNotEmpty() },
                search = obj.optString("search").trim().ifEmpty { name }
            )
        }
        Log.d(TAG, "Places for $alternatives: $result")
        return result
    }

    private fun remember(user: String, reply: String) = synchronized(history) {
        history.addLast(user to reply)
        while (history.size > HISTORY_TURNS) history.removeFirst()
    }

    private fun request(system: String, user: String, config: JSONObject): JSONObject {
        val contents = JSONArray()
        synchronized(history) {
            history.forEach { (asked, answered) ->
                contents.put(turn("user", asked))
                contents.put(turn("model", answered))
            }
        }
        contents.put(turn("user", user))
        return JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system + " " + answerLength.rule + now()))))
            .put("contents", contents)
            .put("generationConfig", config.put("maxOutputTokens", MAX_OUTPUT_TOKENS))
    }

    private fun turn(role: String, text: String) = JSONObject()
        .put("role", role)
        .put("parts", JSONArray().put(JSONObject().put("text", text)))

    /** The model doesn't know the date, and "what day is it tomorrow" needs it. */
    private fun now(): String {
        val format = SimpleDateFormat("EEEE d MMMM yyyy, h:mm a", Locale.US)
        format.timeZone = TimeZone.getTimeZone("Asia/Kathmandu")
        return "\n\nIt is now ${format.format(Date())} in Kathmandu."
    }

    /**
     * Sends [body] to Gemini. With [onDelta] the reply is streamed (server-sent
     * events) and each new piece of text is passed on as it arrives; the
     * whole text is still returned at the end. A stream cut off part way
     * returns what arrived, since that much has already been spoken.
     */
    private suspend fun generate(
        body: JSONObject,
        onDelta: (suspend (String) -> Unit)? = null,
    ): String? = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext null
        if (SystemClock.elapsedRealtime() < pausedUntil) {
            Log.d(TAG, "Paused after a rate limit; skipping")
            return@withContext null
        }
        // If the pinned model is ever retired, the alias always points at the
        // current Flash-Lite.
        for (name in listOf(model, FALLBACK_MODEL).distinct()) {
            val method = if (onDelta == null) "generateContent" else "streamGenerateContent?alt=sse"
            val received = StringBuilder()
            val connection = (URL("$BASE_URL/$name:$method").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("x-goog-api-key", apiKey)
            }
            try {
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                when (val code = connection.responseCode) {
                    HttpURLConnection.HTTP_OK -> {
                        if (onDelta == null) {
                            val text = connection.inputStream.bufferedReader().use { it.readText() }
                            return@withContext textOf(JSONObject(text))
                        }
                        connection.inputStream.bufferedReader().use { reader ->
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (!line.startsWith("data:")) continue
                                // Not trimmed: a piece often starts with the space
                                // between two words ("is" + " a country").
                                val delta = textOf(JSONObject(line.removePrefix("data:").trim()), trim = false) ?: continue
                                received.append(delta)
                                onDelta(delta)
                            }
                        }
                        return@withContext received.toString().trim().takeIf { it.isNotEmpty() }
                    }

                    HttpURLConnection.HTTP_NOT_FOUND -> Log.w(TAG, "Model $name not found")

                    HTTP_TOO_MANY_REQUESTS -> {
                        Log.w(TAG, "Rate limited (free quota); pausing")
                        pausedUntil = SystemClock.elapsedRealtime() + RATE_LIMIT_PAUSE_MS
                        return@withContext null
                    }

                    else -> {
                        val error = connection.errorStream?.bufferedReader()?.use { it.readText() }
                        Log.w(TAG, "HTTP $code: ${error?.take(300)}")
                        return@withContext null
                    }
                }
            } catch (e: IOException) {
                // Offline, or the request timed out.
                Log.w(TAG, "Request failed: ${e.message}")
                return@withContext received.toString().trim().takeIf { it.isNotEmpty() }
            } catch (e: JSONException) {
                Log.w(TAG, "Unreadable response", e)
                return@withContext null
            } finally {
                connection.disconnect()
            }
        }
        null
    }

    /** The reply text, leaving out any "thought" parts. */
    private fun textOf(response: JSONObject, trim: Boolean = true): String? {
        val parts = response.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts") ?: return null
        val text = buildString {
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (part.optBoolean("thought")) continue
                append(part.optString("text"))
            }
        }
        return (if (trim) text.trim() else text).takeIf { it.isNotEmpty() }
    }

    private companion object {
        const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
        const val FALLBACK_MODEL = "gemini-flash-lite-latest"
        const val HTTP_TOO_MANY_REQUESTS = 429
        const val CONNECT_TIMEOUT_MS = 5_000
        const val READ_TIMEOUT_MS = 12_000
        const val RATE_LIMIT_PAUSE_MS = 60_000L
        const val MAX_OUTPUT_TOKENS = 1024
        const val HISTORY_TURNS = 6
        const val MAX_ALTERNATIVES = 6

        const val PLACE_PROMPT = "A blind person in the Kathmandu Valley, Nepal asked for walking directions. " +
            "The phone's English speech recognizer often mishears Nepali place names, so the alternatives " +
            "below may be garbled versions of the real name (for example \"naxal bhatai\" for Bhatbhateni " +
            "supermarket in Naxal). Work out which real places they most likely meant. Give up to three " +
            "candidates, most likely first. For each, name is the place's usual name, area is the " +
            "neighbourhood it is in (or empty), and search is a short OpenStreetMap search for it, the name " +
            "only, without the city. If the alternatives don't sound like any real place, return no places."

        val PLACE_SCHEMA = """
            {
              "type": "OBJECT",
              "properties": {
                "places": {
                  "type": "ARRAY",
                  "items": {
                    "type": "OBJECT",
                    "properties": {
                      "name": {"type": "STRING"},
                      "area": {"type": "STRING"},
                      "search": {"type": "STRING"}
                    },
                    "required": ["name", "search"]
                  }
                }
              },
              "required": ["places"]
            }
        """.trimIndent()

        const val VOICE_RULES = "Your replies are read aloud by text-to-speech to someone who may not see " +
            "the screen: use plain spoken English, with no lists, markdown, " +
            "emoji or links. Be warm and direct. You cannot see anything: you have no access to a camera, " +
            "so never describe the user's surroundings."

        const val ANSWER_PROMPT = "You are Netra, a voice assistant for blind and low-vision people in " +
            "Kathmandu, Nepal. Answer the user's question. Netra can phone anyone in the user's contacts " +
            "when asked (\"call Biru\"), and text the emergency contact the user's location if they need " +
            "help, so never say you can't make calls. Netra can also learn its owner's voice and ignore " +
            "other people (\"learn my voice\"). " + VOICE_RULES + " If you don't know, say so briefly."

        const val INTERPRET_PROMPT = "You are the command interpreter for Netra, a voice assistant for blind " +
            "and low-vision people in Kathmandu, Nepal. Speech recognition often mishears words, especially " +
            "Nepali place names, so read what was said generously. Choose the one action that matches what " +
            "the user wants: navigate (walking directions; put the whole place in destination with its usual " +
            "spelling, both the place and its area, like Bhatbhateni, Naxal, and use the recognizer's other " +
            "guesses to work out a name the first guess got wrong), confirm_yes or confirm_no (only when Netra asked to confirm " +
            "a destination), stop_navigation, home (the main menu), whats_around_me (the camera), " +
            "nearby_landmarks (named places around the user), save_place (save where the user is standing: " +
            "put the name in destination), saved_places (list the user's saved places), money (tell which rupee note the user " +
            "is holding, with the camera), settings, " +
            "where_am_i, how_far, next_turn, repeat (say the last thing again), speak_faster, speak_slower, " +
            "change_voice, time, date, weather, call_contact (phone someone: put the person's name in " +
            "destination as said, or leave it empty for the emergency contact), new_conversation (forget the conversation so far and start " +
            "again), find_nearby (the nearest kind of place, such as a pharmacy, ATM or " +
            "toilet: put the kind of place in destination), emergency (the user says they are in danger or needs help: Netra texts " +
            "their location to the emergency contact), reply (anything else, such as a question, a greeting or a chat: put the " +
            "answer in reply), or unknown (background noise, a fragment, or speech not meant for Netra). " +
            VOICE_RULES

        val INTERPRET_SCHEMA = """
            {
              "type": "OBJECT",
              "properties": {
                "action": {"type": "STRING", "enum": [${GeminiActions.NAMES.joinToString { "\"$it\"" }}]},
                "destination": {"type": "STRING"},
                "reply": {"type": "STRING"}
              },
              "required": ["action"]
            }
        """.trimIndent()
    }
}

/** Gemini's action names, mapped to Netra's intents. Pure Kotlin so it can be unit-tested. */
object GeminiActions {
    private val MAP = linkedMapOf(
        "navigate" to VoiceIntent.NAVIGATE,
        "confirm_yes" to VoiceIntent.CONFIRM_YES,
        "confirm_no" to VoiceIntent.CONFIRM_NO,
        "stop_navigation" to VoiceIntent.STOP_NAVIGATION,
        "home" to VoiceIntent.HOME,
        "whats_around_me" to VoiceIntent.WHATS_AROUND_ME,
        "settings" to VoiceIntent.SETTINGS,
        "where_am_i" to VoiceIntent.WHERE_AM_I,
        "how_far" to VoiceIntent.HOW_FAR,
        "next_turn" to VoiceIntent.NEXT_TURN,
        "repeat" to VoiceIntent.REPEAT_LAST,
        "speak_faster" to VoiceIntent.SPEAK_FASTER,
        "speak_slower" to VoiceIntent.SPEAK_SLOWER,
        "change_voice" to VoiceIntent.CHANGE_VOICE,
        "time" to VoiceIntent.TIME,
        "date" to VoiceIntent.DATE,
        "emergency" to VoiceIntent.EMERGENCY,
        "find_nearby" to VoiceIntent.FIND_NEARBY,
        "weather" to VoiceIntent.WEATHER,
        "new_conversation" to VoiceIntent.NEW_CONVERSATION,
        "call_contact" to VoiceIntent.CALL_CONTACT,
        "nearby_landmarks" to VoiceIntent.NEARBY_LANDMARKS,
        "save_place" to VoiceIntent.SAVE_PLACE,
        "saved_places" to VoiceIntent.SAVED_PLACES,
        "money" to VoiceIntent.MONEY,
        "reply" to VoiceIntent.CHAT,
        "unknown" to VoiceIntent.UNKNOWN
    )

    val NAMES: List<String> get() = MAP.keys.toList()

    fun toIntent(name: String): VoiceIntent? = MAP[name.trim().lowercase(Locale.ROOT)]
}

/** Turns model output into something that sounds right read aloud. */
object SpeechText {
    fun clean(text: String): String = text
        .replace(Regex("""\[([^\]]+)]\([^)]*\)"""), "$1") // [link](url) -> link
        .replace(Regex("""https?://\S+"""), "")
        .replace(Regex("""^\s*([-*•]|\d+\.)\s+""", RegexOption.MULTILINE), "")
        .replace(Regex("""[*_#`>]+"""), "")
        .replace(Regex("""\s+"""), " ")
        .trim()
}
