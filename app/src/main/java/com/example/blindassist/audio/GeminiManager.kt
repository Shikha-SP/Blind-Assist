package com.example.blindassist.audio

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private const val TAG = "GeminiManager"

/**
 * Models tried in order. The first one that answers is remembered for the rest
 * of the session.
 *
 * Keeping a list rather than a single constant is deliberate: the app shipped
 * pointing at gemini-2.0-flash, which Google later retired. Every request then
 * returned HTTP 404 and the app told users to check their internet connection.
 * A fallback chain turns that class of outage into a slower first call instead
 * of a completely dead assistant.
 */
private val MODEL_CHAIN = listOf(
    // Chosen by probing generateContent directly, NOT by reading ListModels:
    // several names ListModels returns are aliases onto retired models and answer
    // 404. gemini-2.0-flash, gemini-1.5-flash and gemini-2.0-flash-lite are all
    // retired, and gemini-3.1-flash-lite resolves to the dead gemini-2.0-flash-lite.
    // Measured round trips: 2.2s and 2.5s for the first two below.
    "gemini-3.6-flash",
    "gemini-3.5-flash",
    "gemini-3.7-flash"
)

/** Everything the assistant is allowed to make the app do. */
enum class AssistantAction {
    /** Start (or switch to) navigation. [AssistantReply.destination] holds the place. */
    NAVIGATE,

    /** User confirmed the pending destination. */
    CONFIRM_YES,

    /** User rejected the pending destination — ask again. */
    CONFIRM_NO,

    /** Abort the running route. */
    STOP_NAVIGATION,

    /** Go back to the main menu. */
    HOME,

    WHATS_AROUND_ME,

    /** A general question — [AssistantReply.question] holds it. */
    ASK,

    SETTINGS,

    /** Re-read the main menu. */
    REPEAT,

    /** Nothing actionable; just speak [AssistantReply.speak] back. */
    UNKNOWN
}

/**
 * What the model decided to do, plus an optional sentence to read aloud.
 * [speak] lets Gemini phrase its own acknowledgement instead of the app
 * always falling back to a canned string.
 */
data class AssistantReply(
    val action: AssistantAction,
    val destination: String? = null,
    val question: String? = null,
    val speak: String? = null,
    /** True when the reply is an error stand-in rather than a real interpretation. */
    val isFailure: Boolean = false,
    /** Technical cause, shown on screen so a failure can be reported precisely. */
    val detail: String? = null
)

/**
 * A snapshot of what the app is doing right now. Handed to the model on every
 * turn so it can interpret short replies like "yes", "no" or "that one".
 */
data class ConversationContext(
    /** "home", "navigation", "around_me" or "settings" */
    val screen: String = "home",
    /** "nothing", "destination", "confirm_destination" or "question" */
    val awaiting: String = "nothing",
    /** Destination waiting for a yes/no, if any. */
    val pendingDestination: String? = null,
    /** Destination of the route currently being walked, if any. */
    val navigatingTo: String? = null,
    /** Roughly where the user is, for disambiguating nearby place names. */
    val nearbyPlace: String? = null
)

/** Why a call failed, so the app can say something true about it. */
private enum class ErrorKind {
    /** The phone could not reach Google at all. */
    NETWORK,

    /** Model retired or unknown — worth trying the next one in the chain. */
    MODEL_GONE,

    /** Transient overload. Retrying usually works. */
    BUSY,

    /** Rate limit or billing. Retrying immediately will not help. */
    QUOTA,

    /** Bad or missing API key. */
    AUTH,

    /** Gemini is not offered in this country / on this network. */
    REGION,

    /** Request rejected — e.g. this model does not accept thinkingConfig. */
    BAD_REQUEST,

    OTHER;

    /** A sentence that is actually true, read aloud to the user. */
    val spoken: String
        get() = when (this) {
            NETWORK -> "I can't reach the internet right now. Please check your connection and try again."
            BUSY -> "The assistant is very busy right now. Please try again in a moment."
            QUOTA -> "The assistant has hit its usage limit for now. Please try again later."
            AUTH -> "My AI key isn't working. Please check the app setup."
            REGION -> "The AI service isn't available on this network in your country. " +
                    "Try a different network, or a VPN."
            // Split apart so the spoken message alone identifies the failure.
            MODEL_GONE -> "The AI model is no longer available. The app needs updating."
            BAD_REQUEST -> "The assistant rejected my request."
            OTHER -> "The assistant gave an unexpected response. Please try again."
        }
}

private sealed interface GenResult {
    data class Ok(val text: String) : GenResult
    data class Err(val kind: ErrorKind, val detail: String) : GenResult
}

/** One user/assistant exchange kept in the rolling transcript. */
private data class Turn(val user: String, val assistant: String)

class GeminiManager(private val apiKey: String) {

    /** False when no key was supplied in local.properties — callers should say so out loud. */
    val isConfigured: Boolean = apiKey.isNotBlank()

    private val client = OkHttpClient.Builder()
        // Keep the (Long, TimeUnit) overloads. The IDE offers a Duration
        // overload, but OkHttp 4.12 only provides java.time.Duration, which
        // needs API 26 - this module is minSdk 24 with no core library
        // desugaring, so that swap would crash on Android 7.
        .connectTimeout(15, TimeUnit.SECONDS)
        // Measured round trips are ~4s normally but climb past 25s when Google is
        // under load. Timing out at 30s would throw away answers that were about
        // to arrive, so allow headroom and cover the wait with spoken feedback.
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    /** First model in [MODEL_CHAIN] that answered; reused for every later call. */
    @Volatile
    private var workingModel: String? = null

    /** Models that returned 400 for thinkingConfig, so we stop sending it. */
    private val noThinkingConfig: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /**
     * Rolling transcript shared by the router.
     *
     * This is the fix for "the user long-presses and everything before is lost":
     * the router used to be a stateless one-shot call, so a follow-up like
     * "no, the other one" or "how far is it" had no idea what came before.
     */
    private val history = ArrayDeque<Turn>()

    /** Multi-turn history for free-form questions, kept as API content objects. */
    private val chatHistory = ArrayDeque<JSONObject>()

    private val lock = Any()

    /** Wipes the conversation. Called when the user returns to the home screen. */
    fun resetConversation() {
        synchronized(lock) {
            history.clear()
            chatHistory.clear()
        }
        Log.d(TAG, "Conversation reset")
    }

    /** Lets the app record something it said on its own, so the model stays in sync. */
    fun noteAssistantSaid(text: String) = remember(user = "(no speech)", assistant = text)

    private fun remember(user: String, assistant: String) {
        synchronized(lock) {
            history.addLast(Turn(user, assistant))
            while (history.size > MAX_TURNS) history.removeFirst()
        }
    }

    private fun transcript(): String = synchronized(lock) {
        if (history.isEmpty()) "(this is the first thing the user has said)"
        else history.joinToString("\n") { "User: ${it.user}\nNetra: ${it.assistant}" }
    }

    private fun nowString(): String =
        SimpleDateFormat("EEEE, MMMM d, yyyy, h:mm a", Locale.US).format(Date())

    // ── Router ───────────────────────────────────────────────────────────────

    /**
     * Turns whatever the user just said into an [AssistantReply], using the
     * conversation so far plus [ctx] (which screen they are on, what the app
     * just asked them) to resolve short replies.
     */
    suspend fun interpret(userSpeech: String, ctx: ConversationContext): AssistantReply =
        withContext(Dispatchers.IO) {
            if (!isConfigured) {
                return@withContext AssistantReply(
                    AssistantAction.UNKNOWN,
                    speak = "The AI assistant is not set up yet. Please add a Gemini API key.",
                    isFailure = true
                )
            }

            val prompt = buildString {
                appendLine("Current date and time: ${nowString()}")
                appendLine()
                appendLine("APP STATE")
                appendLine("- screen: ${ctx.screen}")
                appendLine("- the app is waiting for: ${ctx.awaiting}")
                appendLine("- destination awaiting yes/no: ${ctx.pendingDestination ?: "none"}")
                appendLine("- currently navigating to: ${ctx.navigatingTo ?: "nothing"}")
                appendLine("- user is near: ${ctx.nearbyPlace ?: "unknown"}")
                appendLine()
                appendLine("CONVERSATION SO FAR")
                appendLine(transcript())
                appendLine()
                appendLine("The user just said: \"$userSpeech\"")
                appendLine()
                appendLine("Reply with the JSON object only.")
            }

            val contents = JSONArray().put(textContent("user", prompt))

            when (val result = generate(
                contents = contents,
                systemPrompt = ROUTER_SYSTEM_PROMPT,
                temperature = 0.1,
                maxOutputTokens = 512,
                jsonOutput = true
            )) {
                is GenResult.Err -> {
                    Log.e(TAG, "Router failed: ${result.kind} ${result.detail}")
                    AssistantReply(
                        AssistantAction.UNKNOWN,
                        speak = result.kind.spoken,
                        isFailure = true,
                        detail = "${result.kind}: ${result.detail}"
                    )
                }

                is GenResult.Ok -> {
                    val reply = parseReply(result.text)
                    remember(userSpeech, reply.speak ?: reply.action.name)
                    Log.d(TAG, "interpret('$userSpeech') -> $reply")
                    reply
                }
            }
        }

    private fun parseReply(raw: String): AssistantReply = try {
        val json = raw.trim()
            .removePrefix("```json").removePrefix("```")
            .removeSuffix("```").trim()
        val obj = JSONObject(json)

        fun str(key: String): String? =
            obj.optString(key).takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }

        AssistantReply(
            action = actionOf(obj.optString("action", "UNKNOWN")),
            destination = str("destination"),
            question = str("question"),
            speak = str("speak")
        )
    } catch (e: Exception) {
        Log.e(TAG, "Could not parse router output: $raw", e)
        AssistantReply(
            AssistantAction.UNKNOWN,
            speak = "Sorry, I didn't catch that. Could you say it again?"
        )
    }

    private fun actionOf(value: String) = when (value.trim().uppercase(Locale.ROOT)) {
        "NAVIGATE" -> AssistantAction.NAVIGATE
        "CONFIRM_YES", "YES" -> AssistantAction.CONFIRM_YES
        "CONFIRM_NO", "NO" -> AssistantAction.CONFIRM_NO
        "STOP_NAVIGATION", "STOP" -> AssistantAction.STOP_NAVIGATION
        "HOME", "MAIN_MENU" -> AssistantAction.HOME
        "WHATS_AROUND_ME", "AROUND_ME" -> AssistantAction.WHATS_AROUND_ME
        "ASK", "ASK_BLIND_ASSIST" -> AssistantAction.ASK
        "SETTINGS" -> AssistantAction.SETTINGS
        "REPEAT" -> AssistantAction.REPEAT
        else -> AssistantAction.UNKNOWN
    }

    // ── Free-form question answering (keeps chat memory) ─────────────────────

    /**
     * Answers a question, carrying the previous turns along so follow-ups such as
     * "and tomorrow?" still work.
     */
    suspend fun ask(question: String): String = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext "The AI assistant is not set up yet. Please add a Gemini API key."
        }

        val userTurn = textContent("user", "[Current date and time: ${nowString()}]\n\n$question")
        val contents = JSONArray()
        synchronized(lock) { chatHistory.forEach { contents.put(it) } }
        contents.put(userTurn)

        when (val result = generate(
            contents = contents,
            systemPrompt = ASSISTANT_SYSTEM_PROMPT,
            temperature = 0.7,
            maxOutputTokens = 800,
            jsonOutput = false
        )) {
            is GenResult.Err -> {
                Log.e(TAG, "ask failed: ${result.kind} ${result.detail}")
                // Spoken aloud, so keep it human; the detail goes to logcat only.
                result.kind.spoken
            }

            is GenResult.Ok -> {
                synchronized(lock) {
                    chatHistory.addLast(userTurn)
                    chatHistory.addLast(textContent("model", result.text))
                    // Two entries per exchange, so trim in pairs.
                    while (chatHistory.size > MAX_TURNS * 2) chatHistory.removeFirst()
                }
                remember(question, result.text)
                result.text
            }
        }
    }

    // ── HTTP ─────────────────────────────────────────────────────────────────

    private fun textContent(role: String, text: String): JSONObject =
        JSONObject()
            .put("role", role)
            .put("parts", JSONArray().put(JSONObject().put("text", text)))

    /**
     * Sends one request, walking [MODEL_CHAIN] until a model answers and retrying
     * transient overloads. Google returns HTTP 503 for these often enough that
     * without the retry the assistant feels broken.
     */
    private suspend fun generate(
        contents: JSONArray,
        systemPrompt: String,
        temperature: Double,
        maxOutputTokens: Int,
        jsonOutput: Boolean
    ): GenResult {
        // Prefer the model already known to work; otherwise walk the chain.
        val candidates = workingModel?.let { listOf(it) + MODEL_CHAIN.filter { m -> m != it } }
            ?: MODEL_CHAIN

        var lastError: GenResult.Err? = null

        for (model in candidates) {
            for (attempt in 0 until MAX_ATTEMPTS) {
                val result = post(
                    model, contents, systemPrompt, temperature, maxOutputTokens, jsonOutput
                )
                if (result is GenResult.Ok) {
                    if (workingModel != model) {
                        Log.i(TAG, "Using model $model")
                        workingModel = model
                    }
                    return result
                }

                val error = result as GenResult.Err
                lastError = error
                when (error.kind) {
                    // Retrying a retired model is pointless; try the next one.
                    ErrorKind.MODEL_GONE -> break

                    // A bad key or an unsupported country fails identically for
                    // every model, so stop immediately.
                    ErrorKind.AUTH, ErrorKind.REGION -> return error

                    // Quota is tracked per model, so another one may still serve us.
                    ErrorKind.QUOTA -> break

                    // The model rejected thinkingConfig. Drop it and retry once;
                    // if it still fails, the request itself is the problem.
                    ErrorKind.BAD_REQUEST -> if (!noThinkingConfig.add(model)) break else {
                        Log.w(TAG, "$model rejected thinkingConfig, retrying without it")
                    }

                    // Overload is common enough that backing off is worthwhile.
                    ErrorKind.BUSY -> delay(RETRY_DELAY_MS * (attempt + 1))

                    ErrorKind.NETWORK, ErrorKind.OTHER -> delay(RETRY_DELAY_MS)
                }
            }
        }

        return lastError ?: GenResult.Err(ErrorKind.OTHER, "no models tried")
    }

    private fun post(
        model: String,
        contents: JSONArray,
        systemPrompt: String,
        temperature: Double,
        maxOutputTokens: Int,
        jsonOutput: Boolean
    ): GenResult {
        val generationConfig = JSONObject()
            .put("temperature", temperature)
            .put("maxOutputTokens", maxOutputTokens)
        if (jsonOutput) generationConfig.put("responseMimeType", "application/json")

        // Thinking roughly triples latency (11s vs 4s measured) and its tokens count
        // against maxOutputTokens, which can leave no budget for the actual answer.
        // A blind user standing at a junction cannot afford either.
        if (model !in noThinkingConfig) {
            generationConfig.put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
        }

        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            .put("contents", contents)
            .put("generationConfig", generationConfig)

        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .header("x-goog-api-key", apiKey)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                val payload = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = errorMessageOf(payload)
                    val lower = detail.lowercase(Locale.ROOT)
                    val kind = when {
                        // Google answers 400 for an invalid key and for an
                        // unsupported country, neither of which is a bad request.
                        response.code == 400 && "api key" in lower -> ErrorKind.AUTH
                        response.code == 400 && "location" in lower -> ErrorKind.REGION
                        response.code == 400 -> ErrorKind.BAD_REQUEST
                        response.code == 401 || response.code == 403 -> ErrorKind.AUTH
                        response.code == 404 -> ErrorKind.MODEL_GONE
                        response.code == 429 -> ErrorKind.QUOTA
                        response.code in 500..504 -> ErrorKind.BUSY
                        else -> ErrorKind.OTHER
                    }
                    Log.w(TAG, "$model -> HTTP ${response.code}: $detail")
                    return GenResult.Err(kind, "HTTP ${response.code}: $detail")
                }
                extractText(payload)
            }
        } catch (e: IOException) {
            // Only a genuine transport failure earns the "check your internet" message.
            Log.w(TAG, "$model -> network failure", e)
            GenResult.Err(ErrorKind.NETWORK, e.message ?: "IO error")
        } catch (e: Exception) {
            Log.e(TAG, "$model -> unexpected failure", e)
            GenResult.Err(ErrorKind.OTHER, e.message ?: e.javaClass.simpleName)
        }
    }

    private fun extractText(payload: String): GenResult = try {
        val root = JSONObject(payload)
        val candidate = root.optJSONArray("candidates")?.optJSONObject(0)
        val parts = candidate?.optJSONObject("content")?.optJSONArray("parts")
        val text = buildString {
            for (i in 0 until (parts?.length() ?: 0)) {
                append(parts?.optJSONObject(i)?.optString("text").orEmpty())
            }
        }.trim()

        when {
            text.isNotEmpty() -> GenResult.Ok(text)
            candidate == null -> GenResult.Err(
                ErrorKind.OTHER,
                "blocked: ${root.optJSONObject("promptFeedback")}"
            )

            else -> GenResult.Err(
                ErrorKind.OTHER,
                "empty text, finishReason=${candidate.optString("finishReason")}"
            )
        }
    } catch (e: Exception) {
        Log.e(TAG, "Malformed response: ${payload.take(200)}", e)
        GenResult.Err(ErrorKind.OTHER, "malformed response")
    }

    private fun errorMessageOf(payload: String): String = try {
        JSONObject(payload).optJSONObject("error")?.optString("message").orEmpty().take(200)
    } catch (e: Exception) {
        payload.take(200)
    }

    private companion object {
        const val MAX_TURNS = 8
        // Two tries per model, then move down the chain. Three made a fully
        // overloaded service take noticeably longer to fall back.
        const val MAX_ATTEMPTS = 2
        const val RETRY_DELAY_MS = 500L

        val ROUTER_SYSTEM_PROMPT = """
            You are the command router for Netra, a voice-only Android app for blind and
            visually impaired users in Nepal. Speech reaches you from an imperfect
            speech-to-text engine, so expect misheard words and fix them sensibly.

            Always reply with exactly this JSON object and nothing else:
            {"action":"...","destination":null,"question":null,"speak":"..."}

            action must be one of:
              NAVIGATE         - the user wants directions somewhere. Put the place in "destination".
              CONFIRM_YES      - the user agreed to the destination the app is asking about.
              CONFIRM_NO       - the user rejected it and wants a different place.
              STOP_NAVIGATION  - stop or cancel the route that is running.
              HOME             - go back to the main menu / home page / start over.
              WHATS_AROUND_ME  - describe the surroundings, what is in front of them, obstacles.
              ASK              - any other question or chat. Put a cleaned-up version in "question".
              SETTINGS         - open settings or change preferences.
              REPEAT           - repeat the menu or the last thing that was said.
              UNKNOWN          - genuinely unintelligible. Ask them to repeat, in "speak".

            "speak" is read aloud by text-to-speech. Keep it to one short sentence,
            plain text only: no markdown, asterisks, emoji or abbreviations.

            How to use the app state you are given:
            - When the app is waiting for "confirm_destination", a bare "yes", "yeah",
              "correct", "start", "let us go" means CONFIRM_YES. "no", "nope", "wrong",
              "not that" means CONFIRM_NO. If instead they name a DIFFERENT place, return
              NAVIGATE with that new place - do not treat it as a yes.
            - When the app is waiting for "destination", almost anything they say is the
              place name: return NAVIGATE with it, even without a verb. The only
              exceptions are asking to go home or cancel (HOME) and real questions (ASK).
            - "take me home", "go to the homepage", "main menu", "go back", "start over"
              are always HOME, never a navigation destination - even in the middle of a
              yes/no question.
            - "stop", "cancel", "end navigation" while a route is running is STOP_NAVIGATION.

            Destination rules:
            - Extract a clean, geocodable place name. Drop filler like "take me to",
              "I want to go to", "please".
            - Keep Nepali place names intact and correct obvious mishearings, for example
              "tamil" or "thamal" to "Thamel", "durbar mark" to "Durbar Marg",
              "banes war" to "Baneshwor", "rathna park" to "Ratnapark",
              "swayam bhu" to "Swayambhunath", "boudha nath" to "Boudhanath",
              "new road" to "New Road".
            - For a generic place such as "the nearest hospital" or "a pharmacy", keep the
              generic phrase as the destination.
            - Set "destination" to null for every action other than NAVIGATE.

            Examples:
            state waiting=nothing, user "take me to tamil"
              -> {"action":"NAVIGATE","destination":"Thamel","question":null,"speak":"Thamel."}
            state waiting=destination, user "ratna park"
              -> {"action":"NAVIGATE","destination":"Ratnapark","question":null,"speak":"Ratnapark."}
            state waiting=confirm_destination pending="Thamel", user "yes please"
              -> {"action":"CONFIRM_YES","destination":null,"question":null,"speak":"Starting navigation."}
            state waiting=confirm_destination pending="Thamel", user "no, Baneshwor instead"
              -> {"action":"NAVIGATE","destination":"Baneshwor","question":null,"speak":"Baneshwor."}
            state waiting=confirm_destination pending="Thamel", user "no"
              -> {"action":"CONFIRM_NO","destination":null,"question":null,"speak":"Okay."}
            state waiting=confirm_destination pending="Thamel", user "actually take me to the homepage"
              -> {"action":"HOME","destination":null,"question":null,"speak":"Going back to the main menu."}
            state screen=navigation navigatingTo="Thamel", user "stop this"
              -> {"action":"STOP_NAVIGATION","destination":null,"question":null,"speak":"Navigation stopped."}
            user "what is in front of me"
              -> {"action":"WHATS_AROUND_ME","destination":null,"question":null,"speak":"Let me look around you."}
            user "what time is it"
              -> {"action":"ASK","destination":null,"question":"What time is it?","speak":null}
        """.trimIndent()

        val ASSISTANT_SYSTEM_PROMPT = """
            You are Netra, a voice assistant for blind and visually impaired people.
            Everything you write is spoken aloud by text-to-speech, so:

            1. Plain text only. No markdown, bullet points, asterisks, hashtags or emoji.
            2. One to four sentences unless the user asks for more detail.
            3. Say numbers and times naturally: "three PM", not "15:00".
            4. The app prefixes each message with the current date and time. Use it for
               anything time related instead of guessing.
            5. You have no live weather or traffic data. Say so briefly and suggest what
               they could check instead, rather than inventing a forecast.
            6. If the user sounds distressed or mentions danger or injury, tell them to
               call emergency services first, then give calm first-aid or safety guidance.
            7. Remember what was said earlier in the conversation and refer back to it
               naturally; the user cannot scroll back to re-read anything.
            8. Tone: calm, warm and concrete. You are describing a world they cannot see,
               so favor specific details over vague reassurance.
        """.trimIndent()
    }
}
