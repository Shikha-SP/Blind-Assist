package io.github.shikhasp.netra.core.speech

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import io.github.shikhasp.netra.core.settings.Prefs
import java.util.Calendar
import java.util.Locale

/**
 * Speaks text aloud with the phone's own text-to-speech engine.
 *
 * Netra uses whichever engine the user has picked in Android's settings
 * (usually Google's or Samsung's), so it sounds like the voice they already
 * know from TalkBack. Within that engine the user can step through the
 * installed English voices from Settings or by saying "change your voice",
 * and the choice is remembered.
 *
 * Speech goes through a small queue so callers can chain prompts, replace a
 * stale navigation callout, and find out when an utterance has finished: the
 * microphone opens on that signal.
 */
class TtsManager(
    context: Context,
    /** True when the user has turned Audio off in Settings. */
    private val isMuted: () -> Boolean = { false },
) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs = Prefs(context)

    /** True between the first speak() and the moment the queue drains. */
    @Volatile
    var isSpeaking: Boolean = false
        private set

    private var engine: SpeechEngine? = null

    /** Bumped on every (re)load so an engine that finishes starting late is discarded. */
    private var generation = 0

    /**
     * How fast to talk, 0.5–2.0. Experienced screen-reader users listen far
     * faster than the default; this is persisted and voice-adjustable.
     */
    var speechRate: Float
        get() = prefs.speechRate
        set(value) {
            val clamped = value.coerceIn(MIN_RATE, MAX_RATE)
            prefs.speechRate = clamped
            engine?.setRate(clamped)
        }

    /** The last thing actually spoken, so "repeat that" needs no state elsewhere. */
    @Volatile
    var lastSpoken: String? = null
        private set

    /**
     * The last few things said, newest last. The controller checks what the
     * microphone heard against these, so Netra hearing its own voice through
     * the speaker is not taken for a command.
     */
    val recentlySpoken: List<String>
        get() = synchronized(recent) { recent.toList() }
    private val recent = ArrayDeque<String>()

    private data class PendingItem(
        val text: String,
        val onComplete: (() -> Unit)?,
        /**
         * Queueing a tagged item drops any *queued* item carrying the same tag.
         * Navigation uses this so a fresh distance callout replaces a stale one
         * instead of the user hearing "in 200 meters" long after passing it.
         */
        val tag: String?,
    )

    // Queue of pending utterances; also holds items arriving before the engine is ready.
    private val pendingQueue = ArrayDeque<PendingItem>()

    private var playing = false

    /** Callbacks waiting for the engine to become ready. */
    private val readyWaiters = mutableListOf<() -> Unit>()

    /** Human-readable description of the voice in use, for the settings screen. */
    @Volatile
    var voiceName: String = LOADING
        private set

    init {
        loadEngine()
    }

    /**
     * Runs [block] once the engine can talk: immediately if it already can,
     * otherwise as soon as it is ready.
     *
     * A plain "on ready" callback property was racy: if the voice finished
     * loading before the screen registered the callback, the greeting never
     * played at all.
     */
    fun whenReady(block: () -> Unit) {
        if (engine != null) {
            mainHandler.post(block)
        } else {
            readyWaiters += block
        }
    }

    /**
     * Switches to the next installed English voice and remembers it.
     *
     * @return the new voice's description, or null when there is no other voice.
     */
    fun nextVoice(): String? {
        val active = engine ?: return null
        stop()
        val label = active.nextVoice() ?: return null
        voiceName = label
        return label
    }

    /**
     * Starts the engine again. Used after the user has been to the phone's
     * voice settings, so a different preferred engine or newly installed
     * voices take effect.
     */
    fun reload() {
        stop()
        engine?.shutdown()
        engine = null
        voiceName = LOADING
        loadEngine()
    }

    private fun loadEngine(enginePackage: String? = null) {
        val gen = ++generation
        SystemSpeechEngine(appContext, mainHandler, prefs, speechRate, enginePackage) { ready ->
            when {
                gen != generation -> ready?.shutdown()

                ready != null -> adopt(ready)

                enginePackage == null && isInstalled(GOOGLE_TTS) -> {
                    Log.w(TAG, "The phone's speech engine failed to start; trying Google's")
                    loadEngine(GOOGLE_TTS)
                }

                else -> Log.e(TAG, "No speech engine became ready; the app will be silent")
            }
        }
    }

    private fun isInstalled(pkg: String): Boolean = runCatching {
        appContext.packageManager.getPackageInfo(pkg, 0)
    }.isSuccess

    /** Hands a running engine to this manager and flushes any queued speech. */
    private fun adopt(ready: SpeechEngine) {
        engine = ready
        voiceName = ready.voiceLabel
        pumpQueue()
        val waiters = readyWaiters.toList()
        readyWaiters.clear()
        waiters.forEach { it() }
    }

    fun speak(
        text: String,
        flush: Boolean = true,
        tag: String? = null,
        onComplete: (() -> Unit)? = null,
        /** Speak even with Audio off, because the user asked to hear this. */
        force: Boolean = false,
    ) {
        if (text.isBlank()) {
            onComplete?.let { mainHandler.post(it) }
            return
        }
        if (isMuted() && !force) {
            // Audio is off, so the text is only shown on screen. It is still
            // remembered for Repeat, and the follow-up still runs so the
            // conversation carries on as if it had been spoken.
            if (flush) stop()
            lastSpoken = text
            onComplete?.let { mainHandler.post(it) }
            return
        }
        val active = engine
        if (active == null) {
            if (flush) pendingQueue.clear()
            pendingQueue.addLast(PendingItem(text, onComplete, tag))
            return
        }
        if (flush) {
            playing = false
            active.stop()
            pendingQueue.clear()
        }
        if (tag != null) pendingQueue.removeAll { it.tag == tag }
        pendingQueue.addLast(PendingItem(text, onComplete, tag))
        pumpQueue()
    }

    private fun pumpQueue() {
        if (playing) return
        val active = engine ?: return

        val item = pendingQueue.removeFirstOrNull() ?: run {
            isSpeaking = false
            return
        }
        playing = true
        isSpeaking = true
        lastSpoken = item.text
        Log.d(TAG, "say: ${item.text}")
        synchronized(recent) {
            recent.addLast(item.text)
            while (recent.size > RECENT_KEPT) recent.removeFirst()
        }
        active.speak(item.text) {
            mainHandler.post {
                playing = false
                item.onComplete?.invoke()
                pumpQueue()
            }
        }
    }

    /**
     * The launch greeting.
     *
     * Returning users get one warm line and are straight into the conversation.
     * First-time users also hear the option list.
     *
     * @param talkHint how to start talking in the current mode — the prompt must
     *   not name a gesture TalkBack users do not have.
     */
    fun speakGreeting(talkHint: String, onComplete: (() -> Unit)? = null) {
        val hello = timeOfDayGreeting()
        if (prefs.hasHeardMenu) {
            speak("$hello. Welcome back to Netra. How can I help you?", flush = true, onComplete = onComplete)
        } else {
            prefs.hasHeardMenu = true
            speak(
                "$hello, and welcome to Netra. I can guide you on foot, and answer your questions.",
                flush = true
            )
            // flush = false: this queues behind the welcome. It used to flush,
            // which cut the welcome off before the user heard a word of it.
            speakMenu(talkHint = talkHint, flush = false, onComplete = onComplete)
        }
    }

    /** Reads the option list. Only on request, or on the very first launch. */
    fun speakMenu(talkHint: String, flush: Boolean = true, onComplete: (() -> Unit)? = null) {
        speak(
            "You can say navigate, what's around me, ask Netra, or settings. " +
                "Or just ask me anything, like, what is an apple.",
            flush = flush
        )
        speak("What would you like to do? $talkHint", flush = false, onComplete = onComplete)
    }

    private fun timeOfDayGreeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 4..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }

    /**
     * Stops playback immediately. Pending completion callbacks are dropped: they would
     * otherwise fire later and, for example, re-open the microphone after the user moved on.
     */
    fun stop() {
        pendingQueue.clear()
        playing = false
        isSpeaking = false
        engine?.stop()
    }

    fun shutdown() {
        stop()
        generation++
        engine?.shutdown()
        engine = null
    }

    // ── Engine ────────────────────────────────────────────────────────────────

    /**
     * What [TtsManager] needs from a voice. Only the phone's TextToSpeech
     * implements it today; a better on-device voice can be added later without
     * touching the queue logic above.
     */
    private interface SpeechEngine {
        /** Shown in Settings and read out when the voice changes. */
        val voiceLabel: String

        /**
         * Starts speaking; [onComplete] fires (always) once this utterance has
         * finished, or failed. The microphone opens on this signal.
         */
        fun speak(text: String, onComplete: () -> Unit)

        /** Aborts current speech; the pending onComplete is dropped. */
        fun stop()

        fun setRate(rate: Float)

        /** Moves to the next available voice; returns its label, or null if there is none. */
        fun nextVoice(): String?

        fun shutdown()
    }

    /**
     * The phone's TextToSpeech. [onReady] is called on the main thread with
     * the engine once it can speak, or with null if it failed to start.
     */
    private class SystemSpeechEngine(
        context: Context,
        private val mainHandler: Handler,
        private val prefs: Prefs,
        private val initialRate: Float,
        enginePackage: String?,
        private val onReady: (SpeechEngine?) -> Unit,
    ) : SpeechEngine,
        TextToSpeech.OnInitListener {

        @Volatile
        override var voiceLabel: String = "Phone voice"
            private set

        // Declared before init: TextToSpeech can report a failure from inside
        // its own constructor, before the rest of this class is set up.
        private var tts: TextToSpeech? = null
        private var activeId: String? = null
        private var completion: (() -> Unit)? = null

        init {
            tts = if (enginePackage != null) {
                TextToSpeech(context.applicationContext, this, enginePackage)
            } else {
                TextToSpeech(context.applicationContext, this)
            }
        }

        override fun onInit(status: Int) {
            val engine = tts
            if (status != TextToSpeech.SUCCESS || engine == null) {
                Log.e(TAG, "Speech engine failed to start: $status")
                mainHandler.post { onReady(null) }
                return
            }
            chooseVoice(engine)
            engine.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            setRate(initialRate)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}

                override fun onDone(utteranceId: String?) {
                    fireCompletion(utteranceId)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) = fireCompletion(utteranceId)

                // A failed announcement must not strand the conversation waiting
                // for a microphone that never opens.
                override fun onError(utteranceId: String?, errorCode: Int) = fireCompletion(utteranceId)

                private fun fireCompletion(utteranceId: String?) {
                    if (utteranceId != activeId) return
                    mainHandler.post {
                        val idle = activeId
                        activeId = null
                        if (utteranceId == idle) {
                            val cb = completion
                            completion = null
                            cb?.invoke()
                        }
                    }
                }
            })
            Log.i(TAG, "Speech engine ${engine.defaultEngine} ready: $voiceLabel")
            mainHandler.post { onReady(this) }
        }

        /**
         * Installed, offline English voices, the most suitable first. Indian
         * English leads when the phone is in South Asia: it pronounces Nepali
         * place names far more recognisably than a US voice does.
         */
        private fun englishVoices(engine: TextToSpeech): List<Voice> {
            val preferred = if (Locale.getDefault().country in SOUTH_ASIA) {
                listOf("IN", "GB", "US")
            } else {
                listOf("US", "GB", "IN")
            }
            return runCatching { engine.voices }.getOrNull().orEmpty()
                .filter { it.locale.language == "en" && !it.isNetworkConnectionRequired }
                .filter { TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() }
                .sortedWith(
                    compareBy<Voice> { v ->
                        preferred.indexOf(v.locale.country).let { if (it < 0) preferred.size else it }
                    }
                        .thenByDescending { it.quality }
                        .thenBy { it.name }
                )
        }

        /**
         * The voice the user picked last time, else the phone's default voice
         * if it is English, else the most suitable English voice.
         */
        private fun chooseVoice(engine: TextToSpeech) {
            val voices = englishVoices(engine)
            val saved = prefs.voiceName?.let { name -> voices.firstOrNull { it.name == name } }
            val default = runCatching { engine.defaultVoice }.getOrNull()
                ?.let { d -> voices.firstOrNull { it.name == d.name } }
            val pick = saved ?: default ?: voices.firstOrNull()
            if (pick != null && engine.setVoice(pick) == TextToSpeech.SUCCESS) {
                describe(pick, voices)
                return
            }
            // Some engines report no voice list; fall back to asking for a language.
            val result = engine.setLanguage(Locale.US)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.w(TAG, "en-US not supported, using the device default")
                engine.setLanguage(Locale.getDefault())
            }
            voiceLabel = "Phone voice"
        }

        override fun nextVoice(): String? {
            val engine = tts ?: return null
            val voices = englishVoices(engine)
            if (voices.size < 2) return null
            val current = runCatching { engine.voice }.getOrNull()
            val index = voices.indexOfFirst { it.name == current?.name }
            val next = voices[(index + 1) % voices.size]
            if (engine.setVoice(next) != TextToSpeech.SUCCESS) return null
            prefs.voiceName = next.name
            describe(next, voices)
            return voiceLabel
        }

        /** "English (India), voice 2 of 4" — engine voice names mean nothing to a listener. */
        private fun describe(voice: Voice, voices: List<Voice>) {
            val sameLanguage = voices.filter { it.locale == voice.locale }
            val number = sameLanguage.indexOfFirst { it.name == voice.name } + 1
            val language = voice.locale.getDisplayName(Locale.ENGLISH)
            voiceLabel = if (sameLanguage.size > 1) {
                "$language, voice $number of ${sameLanguage.size}"
            } else {
                language
            }
            Log.i(TAG, "Voice: ${voice.name} (quality ${voice.quality})")
        }

        override fun speak(text: String, onComplete: () -> Unit) {
            val uid = "utt_${SystemClock.uptimeMillis()}_${(0..9999).random()}"
            activeId = uid
            completion = onComplete
            val result = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, uid) ?: TextToSpeech.ERROR
            if (result != TextToSpeech.SUCCESS) {
                Log.e(TAG, "speak() failed for: $text")
                activeId = null
                completion = null
                onComplete()
            }
        }

        override fun stop() {
            activeId = null
            completion = null
            tts?.stop()
        }

        override fun setRate(rate: Float) {
            tts?.setSpeechRate(rate.coerceIn(MIN_RATE, MAX_RATE))
        }

        override fun shutdown() {
            stop()
            tts?.shutdown()
            tts = null
        }
    }

    companion object {
        private const val TAG = "TtsManager"

        const val MIN_RATE = 0.5f
        const val MAX_RATE = 2.0f

        /** Tag for route callouts, so a stale one is replaced rather than queued. */
        const val TAG_NAV = "nav"

        private const val RECENT_KEPT = 3
        private const val LOADING = "Loading"
        private const val GOOGLE_TTS = "com.google.android.tts"

        private val SOUTH_ASIA = setOf("NP", "IN", "BD", "LK", "PK", "BT")
    }
}
