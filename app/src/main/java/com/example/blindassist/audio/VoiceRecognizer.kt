package com.example.blindassist.audio

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import java.util.Locale

enum class MenuOption {
    NAVIGATE,
    WHATS_AROUND_ME,
    ASK_BLIND_ASSIST,
    SETTINGS,
    REPEAT,
    HOME,
    UNKNOWN
}

class VoiceRecognizer(
    private val context: Context,
    private val onResult: (MenuOption, String, Boolean) -> Unit,
    private val onError: (String, Boolean) -> Unit
) : RecognitionListener {

    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false
    private var hasSpoken = false
    private val mainHandler = Handler(Looper.getMainLooper())

    init {
        mainHandler.post {
            if (SpeechRecognizer.isRecognitionAvailable(context)) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext).apply {
                    setRecognitionListener(this@VoiceRecognizer)
                }
            } else {
                Log.e("VoiceRecognizer", "Speech recognition not available on this device")
            }
        }
    }

    fun startListening() {
        mainHandler.post {
            if (isListening) return@post
            hasSpoken = false

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-US")
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 10)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1000L)
            }
            try {
                speechRecognizer?.startListening(intent)
                isListening = true
                Log.d("VoiceRecognizer", "Started listening")
            } catch (e: Exception) {
                Log.e("VoiceRecognizer", "Failed to start listening", e)
                isListening = false
                onError("Failed to start voice input.", false)
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            if (isListening) {
                speechRecognizer?.stopListening()
                isListening = false
            }
        }
    }

    fun destroy() {
        mainHandler.post {
            speechRecognizer?.destroy()
            speechRecognizer = null
            isListening = false
            hasSpoken = false
        }
    }

    override fun onReadyForSpeech(params: Bundle?) {
        Log.d("VoiceRecognizer", "Ready for speech")
    }

    override fun onBeginningOfSpeech() {
        Log.d("VoiceRecognizer", "User began speaking")
        hasSpoken = true
    }

    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}

    override fun onEndOfSpeech() {
        Log.d("VoiceRecognizer", "End of speech")
        isListening = false
    }

    override fun onError(error: Int) {
        isListening = false
        val message = when (error) {
            SpeechRecognizer.ERROR_NO_MATCH -> "no_match"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "timeout"
            SpeechRecognizer.ERROR_AUDIO -> "audio_error"
            SpeechRecognizer.ERROR_CLIENT -> "client_error"
            SpeechRecognizer.ERROR_NETWORK -> "network_error"
            else -> "error_$error"
        }
        Log.w("VoiceRecognizer", "onError: $message ($error) (hasSpoken=$hasSpoken)")
        mainHandler.post { onError(message, hasSpoken) }
    }

    override fun onResults(results: Bundle?) {
        isListening = false
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        Log.d("VoiceRecognizer", "onResults: $matches (hasSpoken=$hasSpoken)")
        if (!matches.isNullOrEmpty()) {
            // Try all candidates in order of confidence — return first clear match
            var bestOption = MenuOption.UNKNOWN
            var bestText = matches[0]
            for (text in matches) {
                val opt = parseCommand(text)
                Log.d("VoiceRecognizer", "Trying candidate: '$text' -> $opt")
                if (opt != MenuOption.UNKNOWN) {
                    bestOption = opt
                    bestText = text
                    break
                }
            }
            mainHandler.post { onResult(bestOption, bestText, hasSpoken) }
        } else {
            mainHandler.post { onResult(MenuOption.UNKNOWN, "", hasSpoken) }
        }
    }

    override fun onPartialResults(partialResults: Bundle?) {}
    override fun onEvent(eventType: Int, params: Bundle?) {}

    companion object {
        fun parseCommand(raw: String): MenuOption {
            val text = raw.lowercase(Locale.ROOT).trim()
            Log.d("VoiceRecognizer", "Parsing: '$text'")

            // ── HOME / MAIN MENU ──────────────────────────────────────────────
            if (
                text.containsAny(
                    "homepage", "home screen", "main menu", "go home", "go back to home",
                    "go back home", "back to homepage", "take me home", "go to homepage",
                    "take me to homepage", "return home", "return to home"
                ) ||
                text == "home" || text == "back" || text == "go back"
            ) {
                return MenuOption.HOME
            }

            // ── REPEAT ──────────────────────────────────────────────────────
            if (text.containsAny("repeat", "again", "say options", "read options", "options again")) {
                return MenuOption.REPEAT
            }

            // ── OPTION 1: NAVIGATE ───────────────────────────────────────────
            if (
                text.containsAny(
                    "navigate", "navigation", "go somewhere", "get somewhere",
                    "help me get", "take me", "directions", "guide me"
                ) ||
                text.matchesNumber(listOf("1", "one", "first"), listOf("won", "wun"))
            ) {
                return MenuOption.NAVIGATE
            }

            // ── OPTION 2: WHAT'S AROUND ME ───────────────────────────────────
            if (
                text.containsAny(
                    "around me", "what's around", "whats around", "what is around",
                    "surroundings", "environment", "nearby", "surround", "what can"
                ) ||
                text.matchesNumber(listOf("2", "two", "second"), listOf("to", "too", "tu"))
            ) {
                return MenuOption.WHATS_AROUND_ME
            }

            // ── OPTION 3: ASK BLIND ASSIST ───────────────────────────────────
            if (
                text.containsAny(
                    "ask blind", "blind assist", "ask me a question", "ask a question",
                    "question", "query", "i have a question"
                ) ||
                text.matchesNumber(listOf("3", "three", "third"), listOf("tree", "free", "thr", "sri"))
            ) {
                return MenuOption.ASK_BLIND_ASSIST
            }

            // ── OPTION 4: SETTINGS ───────────────────────────────────────────
            if (
                text.containsAny("setting", "preference", "configure", "config") ||
                text.matchesNumber(listOf("4", "four", "fourth"), listOf("for", "fore", "far"))
            ) {
                return MenuOption.SETTINGS
            }

            return MenuOption.UNKNOWN
        }

        /**
         * Returns true if the text contains any of the given substrings.
         */
        private fun String.containsAny(vararg terms: String): Boolean =
            terms.any { this.contains(it) }

        private fun String.matchesNumber(strictVariants: List<String>, homophones: List<String> = emptyList()): Boolean {
            val tokens = this.split(Regex("\\s+|[^a-z0-9]")).filter { it.isNotBlank() }
            
            // 1. If any strict variant matches, return true
            if (tokens.any { strictVariants.contains(it) }) return true
            
            // 2. Safely check homophones
            if (homophones.isNotEmpty()) {
                // If it's a single word (e.g. they just said "to" meaning 2)
                if (tokens.size == 1 && homophones.contains(tokens[0])) return true
                
                // If it's explicitly preceded by option/number/choose (e.g. "option to")
                val hasOptionOrNumber = tokens.zipWithNext().any { (a, b) ->
                    (a == "option" || a == "number" || a == "choose") && homophones.contains(b)
                }
                if (hasOptionOrNumber) return true
            }

            return false
        }
    }
}
