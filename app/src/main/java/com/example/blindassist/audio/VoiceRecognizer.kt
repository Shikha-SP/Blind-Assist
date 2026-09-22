package com.example.blindassist.audio

import android.content.Context
import android.content.Intent
import android.os.Bundle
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
    UNKNOWN
}

class VoiceRecognizer(
    private val context: Context,
    private val onResult: (MenuOption, String) -> Unit,
    private val onError: (String) -> Unit
) : RecognitionListener {

    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false

    init {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(this@VoiceRecognizer)
            }
        }
    }

    fun startListening() {
        if (isListening) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        try {
            speechRecognizer?.startListening(intent)
            isListening = true
        } catch (e: Exception) {
            Log.e("VoiceRecognizer", "Failed to start listening", e)
            isListening = false
            onError("Failed to start voice input.")
        }
    }

    fun stopListening() {
        if (isListening) {
            speechRecognizer?.stopListening()
            isListening = false
        }
    }

    fun destroy() {
        speechRecognizer?.destroy()
        speechRecognizer = null
        isListening = false
    }

    override fun onReadyForSpeech(params: Bundle?) {}

    override fun onBeginningOfSpeech() {}

    override fun onRmsChanged(rmsdB: Float) {}

    override fun onBufferReceived(buffer: ByteArray?) {}

    override fun onEndOfSpeech() {
        isListening = false
    }

    override fun onError(error: Int) {
        isListening = false
        val message = when (error) {
            SpeechRecognizer.ERROR_NO_MATCH -> "No match found"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Speech timeout"
            else -> "Speech error: $error"
        }
        Log.w("VoiceRecognizer", message)
        onError(message)
    }

    override fun onResults(results: Bundle?) {
        isListening = false
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        if (!matches.isNullOrEmpty()) {
            val spokenText = matches[0]
            val option = parseCommand(spokenText)
            onResult(option, spokenText)
        } else {
            onResult(MenuOption.UNKNOWN, "")
        }
    }

    override fun onPartialResults(partialResults: Bundle?) {}

    override fun onEvent(eventType: Int, params: Bundle?) {}

    companion object {
        fun parseCommand(text: String): MenuOption {
            val cleaned = text.lowercase(Locale.ROOT).trim()

            // Check Option 1: Navigate
            if (cleaned.contains("1") || cleaned.contains("one") || cleaned.contains("navigate") || 
                cleaned.contains("navigation") || cleaned.contains("help me get somewhere") || cleaned.contains("get somewhere")) {
                return MenuOption.NAVIGATE
            }

            // Check Option 2: What's Around Me?
            if (cleaned.contains("2") || cleaned.contains("two") || cleaned.contains("what's around me") || 
                cleaned.contains("whats around me") || cleaned.contains("what is around me") || 
                cleaned.contains("around me") || cleaned.contains("tell me what is around me")) {
                return MenuOption.WHATS_AROUND_ME
            }

            // Check Option 3: Ask Blind Assist
            if (cleaned.contains("3") || cleaned.contains("three") || cleaned.contains("ask blind assist") || 
                cleaned.contains("ask me a question") || cleaned.contains("ask")) {
                return MenuOption.ASK_BLIND_ASSIST
            }

            // Check Option 4: Settings
            if (cleaned.contains("4") || cleaned.contains("four") || cleaned.contains("setting") || 
                cleaned.contains("settings")) {
                return MenuOption.SETTINGS
            }

            return MenuOption.UNKNOWN
        }
    }
}
