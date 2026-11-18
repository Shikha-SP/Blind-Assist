package io.github.shikhasp.netra.core.speech

import android.content.Context
import android.content.res.AssetManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import io.github.shikhasp.netra.core.settings.Prefs
import java.io.File
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.min

/**
 * Speaks text aloud.
 *
 * Two engines:
 *   1. Piper (sherpa-onnx) — a local VITS voice, the default. The best-quality
 *      voice installed under `filesDir/piper/` is used, so upgrading from a
 *      `-low` voice to a `-medium` one is just a matter of pushing it.
 *   2. The phone's own TextToSpeech — used when the user picks it in Settings,
 *      or when no Piper voice is installed.
 *
 * Piper audio is streamed straight into an [AudioTrack] as sherpa-onnx produces
 * it, a sentence at a time, so speech starts after the first sentence rather
 * than after the whole answer.
 */
class TtsManager(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs = Prefs(context)

    /** True between the first speak() and the moment the queue drains. */
    @Volatile
    var isSpeaking: Boolean = false
        private set

    private var engine: SpeechEngine? = null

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

    // Queue of pending utterances; also holds items arriving before an engine is ready.
    private val pendingQueue = ArrayDeque<PendingItem>()

    private var playing = false

    /** Callbacks waiting for the first engine to become ready. */
    private val readyWaiters = mutableListOf<() -> Unit>()

    /** Human-readable name of the voice in use, for the settings screen. */
    @Volatile
    var voiceName: String = "loading"
        private set

    init {
        loadEngine()
    }

    /**
     * Runs [block] once a speech engine can talk: immediately if one already
     * can, otherwise as soon as one is ready.
     *
     * A plain "on ready" callback property was racy: if the voice finished
     * loading before the screen registered the callback, the greeting never
     * played at all.
     */
    fun whenReady(block: () -> Unit) {
        if (engine?.isReady == true) {
            mainHandler.post(block)
        } else {
            readyWaiters += block
        }
    }

    /** Switches between Piper and the phone's own voice. */
    fun setUsePhoneVoice(enabled: Boolean) {
        if (prefs.usePhoneVoice == enabled && engine != null) return
        prefs.usePhoneVoice = enabled
        stop()
        val old = engine
        engine = null
        old?.shutdown()
        loadEngine()
    }

    private fun loadEngine() {
        val wantPhoneVoice = prefs.usePhoneVoice
        // Engine loading involves I/O and native model init; never do it on the
        // main thread. Only the eventual hand-over to [engine] is posted to main.
        Thread {
            if (!wantPhoneVoice) {
                val piper = PiperSynth(appContext)
                if (piper.start()) {
                    Log.i(TAG, "Piper TTS ready with ${piper.voiceDir}")
                    val name = piper.voiceDir?.name ?: "Piper"
                    mainHandler.post {
                        adopt(PiperSpeechEngine(piper, mainHandler, speechRate), "Netra voice ($name)")
                    }
                    return@Thread
                }
                Log.w(TAG, "No Piper voice installed; falling back to the phone's voice")
            }
            val system = SystemSpeechEngine(appContext, mainHandler, speechRate)
            system.readiness = { readyEngine ->
                mainHandler.post { adopt(readyEngine, "Phone voice (${system.voiceLabel})") }
            }
        }.start()
    }

    /** Hands a running engine to this manager and flushes any queued speech. */
    private fun adopt(readyEngine: SpeechEngine?, name: String) {
        if (readyEngine == null) {
            Log.e(TAG, "No speech engine became ready; the app will be silent")
            return
        }
        engine = readyEngine
        voiceName = name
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
    ) {
        if (text.isBlank()) {
            onComplete?.let { mainHandler.post(it) }
            return
        }
        val active = engine
        if (active == null || !active.isReady) {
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
        if (!active.isReady) return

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
        engine?.shutdown()
        engine = null
    }

    // ── Engines ───────────────────────────────────────────────────────────────

    private interface SpeechEngine {
        /** False until the engine can actually speak. */
        val isReady: Boolean

        /**
         * Starts speaking; [onComplete] fires (always) once this utterance has
         * actually finished coming out of the speaker — not merely once it has
         * been handed to the audio system. The microphone opens on this signal.
         */
        fun speak(text: String, onComplete: (() -> Unit)?)

        /** Aborts current speech; the pending onComplete is dropped by the caller. */
        fun stop()

        fun setRate(rate: Float)

        fun shutdown()
    }

    // ── Piper (sherpa-onnx) engine ────────────────────────────────────────────

    /** Loads the Piper voice and renders text to PCM float samples. */
    private class PiperSynth(context: Context) {

        private val appContext = context.applicationContext
        val synthExecutor: ExecutorService = Executors.newSingleThreadExecutor()
        private var tts: OfflineTts? = null

        /** The voice directory in use, once [start] has succeeded. */
        var voiceDir: File? = null
            private set

        val sampleRate: Int get() = tts?.sampleRate() ?: 22050

        /** Finds the best installed voice and builds the engine. */
        fun start(): Boolean {
            val dir = findVoice() ?: run {
                Log.e(TAG, "Piper voice files unavailable")
                return false
            }
            val model = modelFile(dir) ?: return false
            return try {
                val vits = OfflineTtsVitsModelConfig(
                    model = model.absolutePath,
                    tokens = File(dir, TOKENS_FILE).absolutePath,
                    dataDir = File(dir, DATA_DIR).absolutePath
                )
                val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
                val config = OfflineTtsModelConfig(vits = vits, numThreads = threads, debug = false, provider = "cpu")
                tts = OfflineTts(null, OfflineTtsConfig(config))
                voiceDir = dir
                true
            } catch (t: Throwable) {
                Log.e(TAG, "Piper init failed", t)
                false
            }
        }

        /**
         * Renders one chunk of text to raw samples.
         *
         * Deliberately *not* sherpa-onnx's `generateWithCallback`. Its JNI looks
         * up the callback by the exact signature `invoke([F)Ljava/lang/Integer;`,
         * which a Kotlin lambda does not produce — the compiler emits an
         * invokedynamic lambda carrying only the erased `invoke(Object)`, and
         * the native side aborts the process with a JNI NoSuchMethodError.
         * Chunking the text and calling the plain blocking API keeps the
         * latency benefit without depending on that contract.
         */
        fun synthesize(text: String, speed: Float): FloatArray? {
            val engine = tts ?: return null
            return try {
                engine.generate(text, 0, speed).samples
            } catch (t: Throwable) {
                Log.e(TAG, "Piper generation failed", t)
                null
            }
        }

        fun shutdown() {
            // Release on the synth thread, after any generation in flight, so
            // native memory is not freed underneath it.
            try {
                synthExecutor.execute {
                    tts?.release()
                    tts = null
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Piper release rejected", t)
            }
            synthExecutor.shutdown()
        }

        /**
         * Voice files live on the device, one directory per voice under
         * `filesDir/piper/`, pushed by `scripts/push-models.sh`. When several are
         * installed the highest-quality one wins, so pushing a `-medium` voice
         * next to the old `-low` one upgrades it with no code change. Falls back
         * to copying a voice out of `assets/models/piper/` when one was bundled.
         */
        private fun findVoice(): File? {
            val root = File(appContext.filesDir, PIPER_ROOT)
            bestVoice(root.listFiles()?.filter { it.isDirectory && voiceFilesComplete(it) }.orEmpty())
                ?.let { return it }

            val bundled = try {
                appContext.assets.list(ASSET_ROOT)?.toList().orEmpty()
            } catch (e: Exception) {
                emptyList()
            }
            val pick = bundled.maxByOrNull { voiceQuality(it) } ?: return null
            val dest = File(root, pick)
            val ok = copyAssetTree(appContext.assets, "$ASSET_ROOT/$pick", dest)
            return if (ok && voiceFilesComplete(dest)) dest else null
        }

        private fun bestVoice(dirs: List<File>): File? = dirs.maxByOrNull { voiceQuality(it.name) }

        private fun modelFile(dir: File): File? = dir.listFiles()?.firstOrNull { it.isFile && it.extension == "onnx" }

        private fun voiceFilesComplete(dir: File): Boolean {
            val dataDir = File(dir, DATA_DIR)
            return modelFile(dir) != null &&
                File(dir, TOKENS_FILE).isFile &&
                dataDir.isDirectory &&
                (dataDir.listFiles()?.isNotEmpty() == true)
        }

        private fun copyAssetTree(aa: AssetManager, prefix: String, dest: File): Boolean {
            val names = try {
                aa.list(prefix) ?: return false
            } catch (e: Exception) {
                Log.w(TAG, "No Piper assets at $prefix", e)
                return false
            }
            dest.mkdirs()
            var ok = true
            for (name in names) {
                val child = "$prefix/$name"
                val target = File(dest, name)
                ok = if (aa.list(child)?.isNotEmpty() == true) {
                    ok && copyAssetTree(aa, child, target)
                } else {
                    ok && runCatching {
                        dest.mkdirs()
                        aa.open(child).use { input -> target.outputStream().use { input.copyTo(it) } }
                        true
                    }.getOrDefault(false)
                }
            }
            return ok && dest.exists()
        }

        private companion object {
            const val PIPER_ROOT = "piper"
            const val ASSET_ROOT = "models/piper"
            const val TOKENS_FILE = "tokens.txt"
            const val DATA_DIR = "espeak-ng-data"
        }
    }

    /**
     * Streams Piper output through a single long-lived [AudioTrack].
     *
     * Completion is reported only once the speaker has actually played the last
     * sample. The previous version called `AudioTrack.stop()` and then waited
     * for the play state to leave PLAYING — but for a normal streaming track
     * `stop()` flips that state *immediately*, while up to a second of buffered
     * audio is still to come. So "done speaking" fired early, the microphone
     * opened over the tail of the sentence and heard Netra's own voice, and the
     * `tts.stop()` that opening the microphone performs cut the sentence off
     * halfway.
     */
    private class PiperSpeechEngine(
        private val synth: PiperSynth,
        private val mainHandler: Handler,
        initialRate: Float,
    ) : SpeechEngine {

        override val isReady: Boolean get() = true

        @Volatile
        private var rate: Float = initialRate

        /** Bumped on every stop() so a generation still in flight knows to quit. */
        @Volatile
        private var generation: Int = 0

        private val sampleRate = synth.sampleRate
        private val bufferFrames: Int
        private val track: AudioTrack

        init {
            val minBytes = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            // About half a second: enough headroom that writes rarely block,
            // small enough that a stop() is heard promptly.
            val bytes = maxOf(minBytes * 2, sampleRate)
            bufferFrames = bytes / 2
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            setRate(initialRate)
        }

        override fun speak(text: String, onComplete: (() -> Unit)?) {
            val myGeneration = ++generation
            val finished = AtomicBoolean(false)
            fun finishOnce() {
                if (finished.compareAndSet(false, true)) mainHandler.post { onComplete?.invoke() }
            }

            synth.synthExecutor.execute {
                try {
                    if (myGeneration != generation) return@execute
                    track.play()
                    val startHead = head()
                    var framesWritten = 0L
                    var buffer = ShortArray(0)

                    // Synthesize a sentence at a time so speech starts after the
                    // first one instead of after the whole answer.
                    for (chunk in splitForSynthesis(text)) {
                        if (myGeneration != generation) break
                        val started = SystemClock.elapsedRealtime()
                        val samples = synth.synthesize(chunk, rate) ?: continue
                        if (myGeneration != generation) break
                        val tookMs = SystemClock.elapsedRealtime() - started
                        Log.d(TAG, "Piper: ${samples.size * 1000L / sampleRate} ms of audio in $tookMs ms")

                        if (buffer.size < samples.size) buffer = ShortArray(samples.size)
                        toPcm(samples, buffer)
                        // Blocking write: back-pressure from the track paces the
                        // loop, so memory stays flat on a long answer.
                        val written = track.write(buffer, 0, samples.size)
                        if (written > 0) framesWritten += written
                    }

                    if (myGeneration == generation && framesWritten > 0) {
                        awaitPlayedOut(startHead + framesWritten, myGeneration)
                    }
                } catch (t: Throwable) {
                    Log.e(TAG, "Piper playback failed", t)
                } finally {
                    finishOnce()
                }
            }
        }

        /**
         * Blocks until the playback head passes [target].
         *
         * Keeps feeding short slices of silence meanwhile. A streaming track does
         * not start until its buffer is full, so without the padding a short
         * phrase like "Yes." would never start at all; with it the head keeps
         * moving and can be trusted. The trailing silence is thrown away with a
         * flush once the real audio has been heard.
         */
        private fun awaitPlayedOut(target: Long, myGeneration: Int) {
            val silence = ShortArray(sampleRate / 50) // 20 ms
            val bufferMs = bufferFrames * 1000L / sampleRate
            val began = SystemClock.elapsedRealtime()
            val deadline = began + bufferMs + DRAIN_SLACK_MS
            while (myGeneration == generation && head() < target &&
                SystemClock.elapsedRealtime() < deadline
            ) {
                track.write(silence, 0, silence.size)
            }
            Log.d(
                TAG,
                "Piper drain: ${SystemClock.elapsedRealtime() - began} ms, " +
                    if (head() >= target) "played out" else "gave up at the deadline"
            )
            // The head is where the mixer is, not what the speaker is playing;
            // allow for the output latency so the last word is not clipped and
            // the microphone does not open over it.
            if (myGeneration == generation) {
                Thread.sleep(OUTPUT_LATENCY_MS)
            }
            if (myGeneration == generation) {
                try {
                    track.pause()
                    track.flush()
                } catch (t: Throwable) {
                    Log.w(TAG, "AudioTrack drain failed", t)
                }
            }
        }

        private fun head(): Long = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL

        override fun stop() {
            generation++
            try {
                track.pause()
                track.flush()
            } catch (t: Throwable) {
                Log.w(TAG, "AudioTrack stop failed", t)
            }
        }

        override fun setRate(rate: Float) {
            // sherpa-onnx takes `speed` as a plain multiplier: larger is faster.
            this.rate = rate.coerceIn(MIN_RATE, MAX_RATE)
        }

        override fun shutdown() {
            stop()
            // Queued behind any playback still unwinding on the synth thread,
            // which would otherwise write to a released track.
            try {
                synth.synthExecutor.execute {
                    try {
                        track.release()
                    } catch (t: Throwable) {
                        Log.w(TAG, "AudioTrack release failed", t)
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "AudioTrack release rejected", t)
            }
            synth.shutdown()
        }
    }

    // ── Phone TextToSpeech engine ─────────────────────────────────────────────

    /**
     * The phone's own text-to-speech. Prefers Google's engine and, within it,
     * the best-quality English voice that works offline — the device default
     * voice is often a low-quality one, which is part of why the old fallback
     * sounded so poor.
     */
    private class SystemSpeechEngine(
        context: Context,
        private val mainHandler: Handler,
        private val initialRate: Float,
    ) : SpeechEngine,
        TextToSpeech.OnInitListener {

        @Volatile
        override var isReady: Boolean = false
            private set

        /** Called from the TTS thread with the ready engine, or null on failure. */
        lateinit var readiness: (SpeechEngine?) -> Unit

        @Volatile
        var voiceLabel: String = "default"
            private set

        private var tts: TextToSpeech? = null
        private var activeId: String? = null

        init {
            val google = "com.google.android.tts"
            val hasGoogle = runCatching {
                context.packageManager.getPackageInfo(google, 0)
            }.isSuccess
            tts = if (hasGoogle) {
                TextToSpeech(context.applicationContext, this, google)
            } else {
                TextToSpeech(context.applicationContext, this)
            }
        }

        override fun onInit(status: Int) {
            if (status != TextToSpeech.SUCCESS) {
                Log.e(TAG, "System TTS init failed: $status")
                mainHandler.post { if (::readiness.isInitialized) readiness(null) }
                return
            }
            chooseVoice()
            tts?.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            setRate(initialRate)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}

                override fun onDone(utteranceId: String?) {
                    fireCompletion(utteranceId)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) = fail(utteranceId)

                override fun onError(utteranceId: String?, errorCode: Int) = fail(utteranceId)

                private fun fail(utteranceId: String?) {
                    // A failed announcement must not strand the conversation waiting
                    // for a microphone that never opens.
                    fireCompletion(utteranceId)
                }

                private fun fireCompletion(utteranceId: String?) {
                    if (utteranceId != activeId) return
                    mainHandler.post {
                        val idle = activeId
                        activeId = null
                        if (utteranceId == idle) completion?.invoke()
                    }
                }
            })
            isReady = true
            mainHandler.post { if (::readiness.isInitialized) readiness(this) }
        }

        /**
         * Picks an installed, offline English voice, best quality first. Indian
         * English is preferred when the phone is in South Asia: it pronounces
         * Nepali place names far more recognisably than a US voice does.
         */
        private fun chooseVoice() {
            val engine = tts ?: return
            val preferredCountries = if (isSouthAsia()) listOf("IN", "GB", "US") else listOf("US", "GB", "IN")
            val voices: Set<Voice> = runCatching { engine.voices }.getOrNull().orEmpty()
            val best = voices
                .filter { it.locale.language == "en" && !it.isNetworkConnectionRequired }
                .filter { TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() }
                .maxWithOrNull(
                    compareBy<Voice> { it.quality }
                        .thenBy { v ->
                            val i = preferredCountries.indexOf(v.locale.country)
                            if (i < 0) 0 else preferredCountries.size - i
                        }
                        .thenBy { v -> if (v.latency <= Voice.LATENCY_NORMAL) 1 else 0 }
                )
            if (best != null && engine.setVoice(best) == TextToSpeech.SUCCESS) {
                voiceLabel = best.name
                Log.i(TAG, "Phone voice: ${best.name} (quality ${best.quality})")
                return
            }
            val result = engine.setLanguage(Locale.US)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.w(TAG, "en-US not supported, using the device default")
                engine.setLanguage(Locale.getDefault())
            }
        }

        private fun isSouthAsia(): Boolean = Locale.getDefault().country in SOUTH_ASIA

        private var completion: (() -> Unit)? = null

        override fun speak(text: String, onComplete: (() -> Unit)?) {
            val uid = "utt_${System.currentTimeMillis()}_${(0..9999).random()}"
            activeId = uid
            completion = onComplete
            val result = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, uid)
            if (result != TextToSpeech.SUCCESS) {
                Log.e(TAG, "speak() failed for: $text")
                activeId = null
                val cb = completion
                completion = null
                cb?.invoke()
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

        /** Extra wait past the buffer length before giving up on the play head. */
        private const val DRAIN_SLACK_MS = 800L

        /** Mixer-to-speaker delay on a typical phone. */
        private const val OUTPUT_LATENCY_MS = 120L

        private val SOUTH_ASIA = setOf("NP", "IN", "BD", "LK", "PK", "BT")
    }
}

/** Ranks a Piper voice by the quality tier in its name. */
internal fun voiceQuality(name: String): Int = when {
    name.endsWith("-high") -> 3
    name.endsWith("-medium") -> 2
    name.endsWith("-low") -> 1
    else -> 0 // x_low and unknown
}

/**
 * Converts Piper's float output to 16-bit PCM, raising quiet output towards a
 * consistent level. Piper voices render noticeably quieter than the rest of
 * the phone's audio, so at a volume where notifications are comfortable
 * Netra was hard to hear outdoors. Gain is capped so near-silence is not
 * amplified into hiss.
 */
internal fun toPcm(samples: FloatArray, out: ShortArray) {
    var peak = 0f
    for (s in samples) peak = maxOf(peak, abs(s))
    val gain = if (peak > 0.01f) min(TARGET_PEAK / peak, MAX_GAIN) else 1f
    for (i in samples.indices) {
        out[i] = ((samples[i] * gain).coerceIn(-1f, 1f) * 32767f).toInt().toShort()
    }
}

private const val TARGET_PEAK = 0.9f
private const val MAX_GAIN = 2.5f

/**
 * Splits text into chunks small enough that the first one is synthesized
 * quickly, so speech starts promptly on a long answer.
 *
 * Splits on sentence ends first; a sentence longer than [maxChars] is split
 * again at a comma or conjunction, and only as a last resort mid-phrase, since
 * a break in the wrong place is audible.
 */
internal fun splitForSynthesis(text: String, maxChars: Int = 140): List<String> {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return emptyList()
    // Always split at sentence ends, even for short text: speech starts once
    // the first sentence is rendered, and any gap while the next renders falls
    // where a pause sounds natural. The greeting rendered as one piece took
    // over a second before the first sound.

    val sentences = SENTENCE_END.split(trimmed)
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    val chunks = mutableListOf<String>()
    for (sentence in sentences) {
        if (sentence.length <= maxChars) {
            chunks += sentence
            continue
        }
        var rest = sentence
        while (rest.length > maxChars) {
            val window = rest.take(maxChars)
            // Prefer a clause boundary, then any space, before cutting blind.
            val cut = window.lastIndexOf(", ").takeIf { it > maxChars / 3 }
                ?: -1
            val at = if (cut > 0) cut + 1 else window.lastIndexOf(' ').takeIf { it > 0 } ?: maxChars
            chunks += rest.take(at).trim()
            rest = rest.drop(at).trim()
        }
        if (rest.isNotEmpty()) chunks += rest
    }
    return chunks.filter { it.isNotEmpty() }
}

/** Keeps the terminator with the sentence it ends. */
private val SENTENCE_END = Regex("(?<=[.!?])\\s+")
