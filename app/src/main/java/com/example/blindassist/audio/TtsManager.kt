package com.example.blindassist.audio

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

class TtsManager(context: Context) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var isInitialized = false
    private val pendingSpeechQueue = mutableListOf<Pair<String, (() -> Unit)?>>()
    private val completionCallbacks = mutableMapOf<String, () -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale.US)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.e("TtsManager", "Language US is not supported or missing data")
            } else {
                isInitialized = true
                setupUtteranceListener()
                // Flush pending speech requests
                for ((text, callback) in pendingSpeechQueue) {
                    speakInternal(text, callback)
                }
                pendingSpeechQueue.clear()
            }
        } else {
            Log.e("TtsManager", "TTS Initialization failed with status: $status")
        }
    }

    private fun setupUtteranceListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}

            override fun onDone(utteranceId: String?) {
                utteranceId?.let { id ->
                    val cb = completionCallbacks.remove(id)
                    cb?.let { mainHandler.post(it) }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                utteranceId?.let { id ->
                    completionCallbacks.remove(id)
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                utteranceId?.let { id ->
                    completionCallbacks.remove(id)
                }
            }
        })
    }

    fun speak(text: String, flush: Boolean = true, onComplete: (() -> Unit)? = null) {
        if (!isInitialized) {
            if (flush) pendingSpeechQueue.clear()
            pendingSpeechQueue.add(Pair(text, onComplete))
            return
        }
        speakInternal(text, onComplete, flush)
    }

    private fun speakInternal(text: String, onComplete: (() -> Unit)?, flush: Boolean = true) {
        val utteranceId = "utt_${System.currentTimeMillis()}_${(0..1000).random()}"
        if (onComplete != null) {
            completionCallbacks[utteranceId] = onComplete
        }
        val queueMode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        tts?.speak(text, queueMode, null, utteranceId)
    }

    fun speakGreetingAndMenu(onComplete: (() -> Unit)? = null) {
        speak("Welcome to Blind Assist. What would you like to do today?", flush = true)
        speak("Option 1. Navigate. Help me get somewhere.", flush = false)
        speak("Option 2. What's Around Me? Tell me what is around me.", flush = false)
        speak("Option 3. Ask Blind Assist. Ask me a question.", flush = false)
        speak("Option 4. Settings.", flush = false)
        speak("Say 1, 2, 3, or 4 to choose an option, or say repeat to hear the options again.", flush = false, onComplete = onComplete)
    }

    fun stop() {
        if (isInitialized) {
            tts?.stop()
        }
    }

    fun shutdown() {
        if (isInitialized) {
            tts?.stop()
            tts?.shutdown()
            isInitialized = false
        }
    }
}
