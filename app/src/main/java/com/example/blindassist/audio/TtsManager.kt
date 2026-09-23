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

    /** Utterance id of the last thing queued, used to detect "is anything still playing". */
    private var lastUtteranceId: String? = null

    /** True between the first speak() and the moment the queue drains. */
    @Volatile
    var isSpeaking: Boolean = false
        private set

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
            override fun onStart(utteranceId: String?) {
                isSpeaking = true
            }

            override fun onDone(utteranceId: String?) {
                if (utteranceId == lastUtteranceId) isSpeaking = false
                utteranceId?.let { id ->
                    val cb = completionCallbacks.remove(id)
                    if (cb != null) mainHandler.post(cb)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = handleError(utteranceId)

            override fun onError(utteranceId: String?, errorCode: Int) = handleError(utteranceId)

            private fun handleError(utteranceId: String?) {
                if (utteranceId == lastUtteranceId) isSpeaking = false
                // Still run the callback: a failed announcement must not strand the
                // conversation waiting for a microphone that never opens.
                utteranceId?.let { id ->
                    val cb = completionCallbacks.remove(id)
                    if (cb != null) mainHandler.post(cb)
                }
            }
        })
    }

    fun speak(text: String, flush: Boolean = true, onComplete: (() -> Unit)? = null) {
        if (text.isBlank()) {
            onComplete?.let { mainHandler.post(it) }
            return
        }
        if (!isInitialized) {
            if (flush) pendingQueue.clear()
            pendingQueue.add(PendingItem(text, flush, onComplete))
            return
        }
        speakInternal(text, onComplete, flush)
    }

    private fun speakInternal(text: String, onComplete: (() -> Unit)?, flush: Boolean) {
        val uid = "utt_${System.currentTimeMillis()}_${(0..9999).random()}"
        if (flush) {
            // A flush cancels everything already queued, so their completion
            // callbacks will never fire — drop them instead of leaking.
            completionCallbacks.clear()
        }
        if (onComplete != null) completionCallbacks[uid] = onComplete
        lastUtteranceId = uid
        isSpeaking = true
        val mode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val result = tts?.speak(text, mode, null, uid)
        if (result != TextToSpeech.SUCCESS) {
            Log.e("TtsManager", "speak() failed for: $text")
            isSpeaking = false
            completionCallbacks.remove(uid)
            onComplete?.let { mainHandler.post(it) }
        }
    }

    /**
     * Speaks the full welcome greeting and menu, then calls [onComplete] when the last
     * sentence finishes. Safe to call before TTS is ready — will queue automatically.
     */
    fun speakGreetingAndMenu(isRepeat: Boolean = false, onComplete: (() -> Unit)? = null) {
        if (!isRepeat) {
            speak("Welcome to Netra.", flush = true)
            speak("What would you like to do today?", flush = false)
        } else {
            speak("Here are the options again.", flush = true)
        }
        speak("First option. Navigate. Get directions to a destination.", flush = false)
        speak("Second option. What's Around Me? Discover nearby places and objects.", flush = false)
        speak("Third option. Ask Netra. Ask any question or get help.", flush = false)
        speak("Fourth option. Settings. Adjust app preferences.", flush = false)
        speak("Press and hold anywhere on the screen to speak, then release when done.", flush = false, onComplete = onComplete)
    }

    /**
     * Stops playback immediately.
     *
     * Pending completion callbacks are dropped: they would otherwise fire later and,
     * for example, re-open the microphone long after the user moved on.
     */
    fun stop() {
        pendingQueue.clear()
        completionCallbacks.clear()
        lastUtteranceId = null
        isSpeaking = false
        tts?.stop()
    }

    fun shutdown() {
        stop()
        tts?.shutdown()
        isInitialized = false
    }
}
