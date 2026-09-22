package com.example.blindassist.audio

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

class TtsManager(context: Context) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private val completionCallbacks = mutableMapOf<String, () -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())

    // Queue of (text, isFlush, onComplete) held until TTS is ready
    private data class PendingItem(val text: String, val flush: Boolean, val onComplete: (() -> Unit)?)
    private val pendingQueue = mutableListOf<PendingItem>()

    // Called once TTS is initialized — we then replay any queued speech
    var onReadyCallback: (() -> Unit)? = null

    init {
        tts = TextToSpeech(context.applicationContext, this)
    }

    override fun onInit(status: Int) {
        mainHandler.post {
            if (status == TextToSpeech.SUCCESS) {
                val result = tts?.setLanguage(Locale.US)
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Log.e("TtsManager", "Language not supported, trying device default")
                    tts?.setLanguage(Locale.getDefault())
                }
                isInitialized = true
                setupUtteranceListener()
                // Flush all pending speech in order
                for (item in pendingQueue) {
                    speakInternal(item.text, item.onComplete, item.flush)
                }
                pendingQueue.clear()
                // Notify caller that TTS is ready
                onReadyCallback?.invoke()
            } else {
                Log.e("TtsManager", "TTS init failed: $status")
            }
        }
    }

    private fun setupUtteranceListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}

            override fun onDone(utteranceId: String?) {
                utteranceId?.let { id ->
                    val cb = completionCallbacks.remove(id)
                    if (cb != null) mainHandler.post(cb)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                utteranceId?.let { completionCallbacks.remove(it) }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                utteranceId?.let { completionCallbacks.remove(it) }
            }
        })
    }

    fun speak(text: String, flush: Boolean = true, onComplete: (() -> Unit)? = null) {
        if (!isInitialized) {
            if (flush) pendingQueue.clear()
            pendingQueue.add(PendingItem(text, flush, onComplete))
            return
        }
        speakInternal(text, onComplete, flush)
    }

    private fun speakInternal(text: String, onComplete: (() -> Unit)?, flush: Boolean) {
        val uid = "utt_${System.currentTimeMillis()}_${(0..9999).random()}"
        if (onComplete != null) completionCallbacks[uid] = onComplete
        val mode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        tts?.speak(text, mode, null, uid)
    }

    /**
     * Speaks the full welcome greeting and menu, then calls [onComplete] when the last
     * sentence finishes. Safe to call before TTS is ready — will queue automatically.
     */
    fun speakGreetingAndMenu(isRepeat: Boolean = false, onComplete: (() -> Unit)? = null) {
        if (!isRepeat) {
            speak("Welcome to Blind Assist.", flush = true)
            speak("What would you like to do today?", flush = false)
        } else {
            speak("Here are the options again.", flush = true)
        }
        speak("First option. Navigate. Get directions to a destination.", flush = false)
        speak("Second option. What's Around Me? Discover nearby places and objects.", flush = false)
        speak("Third option. Ask Blind Assist. Ask any question or get help.", flush = false)
        speak("Fourth option. Settings. Adjust app preferences.", flush = false)
        speak("Press and hold anywhere on the screen to speak, then release when done.", flush = false, onComplete = onComplete)
    }

    fun stop() {
        tts?.stop()
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        isInitialized = false
    }
}
