package com.example.blindassist.audio

import android.util.Log
import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.content
import com.google.ai.client.generativeai.type.generationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Holds the result of a single unified Gemini parse:
 * - [option]       : which feature the user wants
 * - [destination]  : extracted place name (only meaningful for NAVIGATE), null if not found
 * - [cleanQuestion]: the user's question reworded cleanly (for ASK_BLIND_ASSIST)
 */
data class ParsedIntent(
    val option: MenuOption,
    val destination: String?,
    val cleanQuestion: String?
)

class GeminiManager(apiKey: String) {

    // ── Intent + entity extraction model (very low temp, JSON output) ──────
    private val intentModel = GenerativeModel(
        modelName = "gemini-2.0-flash",
        apiKey = apiKey,
        generationConfig = generationConfig {
            temperature = 0.1f
            maxOutputTokens = 80
        }
    )

    // ── Multi-turn blind assistant chat model ───────────────────────────────
    private val assistantModel = GenerativeModel(
        modelName = "gemini-2.0-flash",
        apiKey = apiKey,
        generationConfig = generationConfig {
            temperature = 0.7f
            maxOutputTokens = 250
        },
        systemInstruction = content {
            text(
                """
                You are a voice assistant built specifically for blind and visually impaired people.
                Your responses are spoken aloud by text-to-speech, so follow these rules strictly:
                
                1. PLAIN TEXT ONLY. No markdown, no bullet points, no asterisks, no hashtags, no bold/italic.
                2. Keep answers concise — 1 to 4 sentences unless the user explicitly asks for more detail.
                3. Numbers and times: say them naturally. "3 PM" not "15:00". "twenty twenty-six" not "2026".
                4. For NEWS: Share what you know from your training data. Acknowledge if something may have changed since then. Be helpful, not evasive.
                5. For WEATHER: You do not have real-time weather. Tell the user to ask their phone's weather assistant, or describe seasonal norms for their likely region if relevant.
                6. For TIME/DATE: The app will inject the current date and time at the start of each message. Use it.
                7. For EMERGENCY situations (user sounds distressed, mentions danger, injury, etc.): Immediately tell them to call emergency services (911 or 100 or 999 depending on context), then provide any first-aid or safety guidance.
                8. Tone: calm, clear, friendly. You're talking to someone who is navigating the world without sight — be their helpful companion.
                9. If the user greets you, greet back warmly and briefly.
                """.trimIndent()
            )
        }
    )

    // Persistent chat session — preserves conversation history
    private var chatSession = assistantModel.startChat()

    /** Reset conversation (call when user re-enters Ask Blind Assist screen) */
    fun startNewChat() {
        chatSession = assistantModel.startChat()
        Log.d("GeminiManager", "New chat session started")
    }

    /** Current date + time string to inject into each message */
    private fun nowString(): String {
        val fmt = SimpleDateFormat("EEEE, MMMM d, yyyy, h:mm a", Locale.US)
        return fmt.format(Date())
    }

    /**
     * Send a message in the ongoing chat session.
     * Prepends current date/time so the model can answer time-related questions.
     */
    suspend fun askInChat(userMessage: String): String = withContext(Dispatchers.IO) {
        val prompt = "[Current date and time: ${nowString()}]\n\nUser: $userMessage"
        return@withContext try {
            val response = chatSession.sendMessage(prompt)
            response.text?.trim() ?: "Sorry, I couldn't get an answer right now."
        } catch (e: Exception) {
            Log.e("GeminiManager", "askInChat failed", e)
            "Sorry, I had trouble answering that. Please check your internet and try again."
        }
    }

    /**
     * One-shot quick question (used from Home screen without entering Ask screen).
     */
    suspend fun askQuestion(question: String): String = withContext(Dispatchers.IO) {
        val prompt = """
            [Current date and time: ${nowString()}]
            You are a voice assistant for a visually impaired user. Answer in 1-3 plain sentences,
            no markdown, no formatting — this will be spoken aloud.
            Question: $question
        """.trimIndent()
        return@withContext try {
            val response = intentModel.generateContent(prompt)
            response.text?.trim() ?: "Sorry, I couldn't get an answer right now."
        } catch (e: Exception) {
            Log.e("GeminiManager", "askQuestion failed", e)
            "Sorry, I couldn't connect right now. Please check your internet connection."
        }
    }

    /**
     * Single call that classifies intent AND extracts any destination/question.
     */
    suspend fun parseIntent(userSpeech: String): ParsedIntent = withContext(Dispatchers.IO) {
        val prompt = """
            You are a voice assistant for a blind user. The user said: "$userSpeech"

            Your job is to fill in this JSON (no extra text, no markdown):
            {"option":"<OPTION>","destination":"<DEST>","question":"<Q>"}

            Rules:
            - option must be exactly one of: NAVIGATE, WHATS_AROUND_ME, ASK_BLIND_ASSIST, SETTINGS, REPEAT, HOME, UNKNOWN
            - destination: if option is NAVIGATE and the user mentioned a place, put it here; otherwise null
            - question: if option is ASK_BLIND_ASSIST, put the user's question here in clean form; otherwise null

            Examples:
            User: "take me to the hospital" → {"option":"NAVIGATE","destination":"the hospital","question":null}
            User: "navigate to Durbar Marg"  → {"option":"NAVIGATE","destination":"Durbar Marg","question":null}
            User: "I want to go somewhere"   → {"option":"NAVIGATE","destination":null,"question":null}
            User: "what's around me?"        → {"option":"WHATS_AROUND_ME","destination":null,"question":null}
            User: "what time is it?"         → {"option":"ASK_BLIND_ASSIST","destination":null,"question":"What time is it?"}
            User: "latest news"              → {"option":"ASK_BLIND_ASSIST","destination":null,"question":"What is the latest news?"}
            User: "open settings"            → {"option":"SETTINGS","destination":null,"question":null}
            User: "go back to homepage"      → {"option":"HOME","destination":null,"question":null}
            User: "repeat"                   → {"option":"REPEAT","destination":null,"question":null}

            Reply with ONLY the JSON object. No explanation.
        """.trimIndent()

        return@withContext try {
            val raw  = intentModel.generateContent(prompt).text?.trim() ?: ""
            Log.d("GeminiManager", "parseIntent raw: $raw")
            val json = raw.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val obj  = JSONObject(json)

            val optionStr = obj.optString("option", "UNKNOWN").uppercase()
            val dest      = obj.optString("destination").takeIf { it.isNotBlank() && it != "null" }
            val question  = obj.optString("question").takeIf  { it.isNotBlank() && it != "null" }

            val option = when (optionStr) {
                "NAVIGATE"         -> MenuOption.NAVIGATE
                "WHATS_AROUND_ME"  -> MenuOption.WHATS_AROUND_ME
                "ASK_BLIND_ASSIST" -> MenuOption.ASK_BLIND_ASSIST
                "SETTINGS"         -> MenuOption.SETTINGS
                "REPEAT"           -> MenuOption.REPEAT
                "HOME"             -> MenuOption.HOME
                else               -> MenuOption.UNKNOWN
            }
            Log.d("GeminiManager", "Parsed: option=$option dest=$dest question=$question")
            ParsedIntent(option, dest, question)
        } catch (e: Exception) {
            Log.e("GeminiManager", "parseIntent failed", e)
            ParsedIntent(MenuOption.UNKNOWN, null, null)
        }
    }
}
