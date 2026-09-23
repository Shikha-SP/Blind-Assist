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

    /** False on devices with no speech recognition service at all. */
    val isAvailable: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    init {
        mainHandler.post { createRecognizer() }
    }

    private fun createRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Log.e("VoiceRecognizer", "Speech recognition not available on this device")
            return
        }
        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext).apply {
            setRecognitionListener(this@VoiceRecognizer)
        }
    }

    fun startListening() {
        mainHandler.post {
            if (isListening) return@post
            hasSpoken = false

            if (speechRecognizer == null) createRecognizer()
            if (speechRecognizer == null) {
                onError("unavailable", false)
                return@post
            }


            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, recognitionLanguage())
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 10)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                // Some recognizer implementations refuse to return results unless
                // they can attribute the request to a package.
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                // Blind users often pause mid-sentence while orienting themselves,
                // so give them noticeably longer than the platform default.
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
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

    /**
     * Which language to recognize in.
     *
     * The app is English-only (the menu, the prompts and the router prompt all
     * assume English), so following a non-English device locale just guarantees
     * failure. When the phone is not set to English we ask for Indian English,
     * whose acoustic model handles South Asian accents far better than en-US.
     */
    private fun recognitionLanguage(): String {
        val locale = Locale.getDefault()
        if (locale.language == "en") return locale.toLanguageTag()
        return if (locale.country in SOUTH_ASIA) "en-IN" else "en-US"
    }

    /** Aborts the current session without delivering a result. */
    fun cancel() {
        mainHandler.post {
            speechRecognizer?.cancel()
            isListening = false
        }
    }

    /**
     * Throws away the current session and listens again from scratch.
     *
     * Used when the user presses to talk while a prompt has already opened the
     * microphone: whatever that session captured is partial or empty, and the
     * user expects their press to be the start of their turn.
     *
     * cancel() is asynchronous, so the restart is posted after a short delay --
     * calling startListening() immediately after cancel() makes the recognizer
     * abort the new session along with the old one.
     */
    fun restart() {
        mainHandler.post {
            speechRecognizer?.cancel()
            isListening = false
            mainHandler.postDelayed({ startListening() }, RESTART_DELAY_MS)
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
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "network_error"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "busy"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "no_permission"
            else -> "error_$error"
        }
        Log.w("VoiceRecognizer", "onError: $message ($error) (hasSpoken=$hasSpoken)")
        mainHandler.post {
            // These leave the underlying service in a state where the next
            // startListening() would fail too, so rebuild it now.
            if (error == SpeechRecognizer.ERROR_CLIENT ||
                error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
            ) {
                createRecognizer()
            }
            onError(message, hasSpoken)
        }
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
        /** Gap between cancel() and the next startListening(); see [restart]. */
        private const val RESTART_DELAY_MS = 250L

        private val SOUTH_ASIA = setOf("NP", "IN", "BD", "LK", "PK", "BT")

        fun parseCommand(raw: String): MenuOption {
            val text = raw.lowercase(Locale.ROOT).trim()
            Log.d("VoiceRecognizer", "Parsing: '$text'")

            // ── HOME / MAIN MENU ──────────────────────────────────────────────
            if (
                text.containsAny(
                    "homepage", "home page", "home screen", "main menu", "go home", "go back to home",
                    "go back home", "back to homepage", "back to home page", "take me home", "go to homepage",
                    "go to home page", "take me to homepage", "take me to home page", "return home", "return to home"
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
