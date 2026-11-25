package io.github.shikhasp.netra.core.speech

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.telephony.TelephonyManager
import android.util.Log
import java.util.Locale

/**
 * Wraps the platform [SpeechRecognizer].
 *
 * Two things changed from the original:
 *
 *  - [onResult] hands back the recognizer's **whole** n-best list rather than
 *    just the top hit. Android ranks alternatives acoustically, and for accented
 *    English the intended phrase very often is not first; letting
 *    [io.github.shikhasp.netra.feature.voice.IntentRouter] score all of them recovers a
 *    lot of utterances that used to come back as "I didn't understand".
 *  - A network failure retries once with `EXTRA_PREFER_OFFLINE`, so the app
 *    still responds on a weak connection if a language pack is installed.
 */
class VoiceRecognizer(
    private val context: Context,
    /** Called with every candidate transcription, best first. */
    private val onResult: (List<String>) -> Unit,
    private val onError: (String, Boolean) -> Unit,
    /** Live text while the user is still speaking, for the on-screen display. */
    private val onPartial: (String) -> Unit = {},
) : RecognitionListener {

    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false
    private var hasSpoken = false

    /** The latest partial result, in case the final one comes back empty. */
    private var lastPartial: String? = null

    /** True while the current attempt is the offline retry of a failed one. */
    private var retryingOffline = false

    /** One silent retry per turn for errors that are the service's fault, not the user's. */
    private var retriedAfterError = false

    /** Set once the preferred language turns out to be unavailable on this phone. */
    private var languageOverride: String? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    /** False on devices with no speech recognition service at all. */
    val isAvailable: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    init {
        mainHandler.post { createRecognizer() }
    }

    private fun createRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Log.e(TAG, "Speech recognition not available on this device")
            return
        }
        speechRecognizer?.destroy()
        val service = recognitionService()
        Log.d(TAG, "Recognition service: ${service?.flattenToShortString() ?: "default"}")
        speechRecognizer = (
            service?.let { SpeechRecognizer.createSpeechRecognizer(context.applicationContext, it) }
                ?: SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
            ).apply {
            setRecognitionListener(this@VoiceRecognizer)
        }
    }

    /**
     * The phone's speech recognizer. Asked for explicitly because, with Netra
     * chosen as the phone's assistant, Android makes Netra's own placeholder
     * the default (see feature/assist), and it recognizes nothing.
     */
    private fun recognitionService(): ComponentName? {
        val services = context.packageManager
            .queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
            .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
            .filter { it.packageName != context.packageName }
        if (services.isEmpty()) return null
        val default = try {
            Settings.Secure.getString(context.contentResolver, "voice_recognition_service")
                ?.let(ComponentName::unflattenFromString)
        } catch (e: SecurityException) {
            null
        }
        return services.firstOrNull { it == default }
            ?: services.firstOrNull { it.packageName == GOOGLE_APP }
            ?: services.first()
    }

    /** Phrases the current session should favour; see [startListening]. */
    private var bias: List<String> = emptyList()

    /**
     * @param hints words the recognizer should lean towards, such as Kathmandu
     *   place names while the app is waiting for a destination. Honoured on
     *   Android 13 and later by recognizers that support biasing; ignored
     *   elsewhere.
     */
    fun startListening(hints: List<String> = emptyList()) {
        bias = hints
        retriedAfterError = false
        startListening(preferOffline = false)
    }

    private fun startListening(preferOffline: Boolean) {
        mainHandler.post {
            if (isListening) return@post
            hasSpoken = false
            lastPartial = null

            if (speechRecognizer == null) createRecognizer()
            if (speechRecognizer == null) {
                onError("unavailable", false)
                return@post
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageOverride ?: recognitionLanguage())
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, MAX_RESULTS)
                // Partial results drive the on-screen text while talking, which
                // is what a sighted helper watches over the user's shoulder.
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                // Some recognizer implementations refuse to return results unless
                // they can attribute the request to a package.
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                // Blind users often pause mid-sentence while orienting themselves,
                // so give them noticeably longer than the platform default.
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
                if (preferOffline && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }
                if (bias.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(bias))
                }
            }
            try {
                speechRecognizer?.startListening(intent)
                isListening = true
                Log.d(TAG, "Started listening (offline=$preferOffline)")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start listening", e)
                isListening = false
                onError("client_error", false)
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
     * The app is English-only (the menu, the prompts and the router table all
     * assume English), so following a non-English device locale just guarantees
     * failure. When the phone is not set to English we ask for Indian English,
     * whose acoustic model handles South Asian accents far better than en-US.
     */
    private fun recognitionLanguage(): String {
        val locale = Locale.getDefault()
        // Many phones in Nepal are simply left on English (United States). The
        // network country says where the user actually is, and Indian English
        // copes far better with Nepali names and accents than US English does.
        val inSouthAsia = locale.country in SOUTH_ASIA || networkCountry() in SOUTH_ASIA
        if (inSouthAsia) return "en-IN"
        if (locale.language == "en") return locale.toLanguageTag()
        return "en-US"
    }

    private fun networkCountry(): String? = try {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        (tm?.networkCountryIso?.takeIf { it.isNotBlank() } ?: tm?.simCountryIso)
            ?.uppercase(Locale.ROOT)
    } catch (e: Exception) {
        null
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
            mainHandler.postDelayed({ startListening(preferOffline = false) }, RESTART_DELAY_MS)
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
        Log.d(TAG, "Ready for speech")
    }

    override fun onBeginningOfSpeech() {
        hasSpoken = true
    }

    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}

    override fun onEndOfSpeech() {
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
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            -> "network_error"

            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "busy"

            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "no_permission"

            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
            -> "language_unavailable"

            SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS,
            -> "service_error"

            else -> "error_$error"
        }
        Log.w(TAG, "onError: $message ($error) (hasSpoken=$hasSpoken, partial=$lastPartial)")

        // Short answers like "yes" are often shown as a partial result and then
        // reported as no match. What was shown is what the user said.
        val partial = lastPartial
        if (error == SpeechRecognizer.ERROR_NO_MATCH && !partial.isNullOrBlank()) {
            lastPartial = null
            mainHandler.post { onResult(listOf(partial)) }
            return
        }

        mainHandler.post {
            // These leave the underlying service in a state where the next
            // startListening() would fail too, so rebuild it now.
            if (error == SpeechRecognizer.ERROR_CLIENT ||
                error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED
            ) {
                createRecognizer()
            }

            // The speech service hiccuped before the user said anything: try
            // once more quietly rather than reporting a fault they can't fix.
            if (error in TRANSIENT_ERRORS && !hasSpoken && !retriedAfterError) {
                retriedAfterError = true
                Log.i(TAG, "Transient recognizer error $error; retrying")
                mainHandler.postDelayed({ startListening(preferOffline = false) }, RESTART_DELAY_MS)
                return@post
            }

            // Indian English isn't installed or offered on every phone; plain
            // English is better than not listening at all.
            if (message == "language_unavailable" && languageOverride == null) {
                languageOverride = "en-US"
                Log.i(TAG, "Language unavailable; falling back to en-US")
                mainHandler.postDelayed({ startListening(preferOffline = false) }, RESTART_DELAY_MS)
                return@post
            }

            // One silent retry on a dead connection, using whatever offline
            // language pack the phone has. Far better than telling someone
            // standing in the street to go and check their internet.
            if (message == "network_error" && !retryingOffline) {
                retryingOffline = true
                Log.i(TAG, "Network recognition failed; retrying offline")
                mainHandler.postDelayed({ startListening(preferOffline = true) }, RESTART_DELAY_MS)
                return@post
            }
            retryingOffline = false
            onError(message, hasSpoken)
        }
    }

    override fun onResults(results: Bundle?) {
        isListening = false
        retryingOffline = false
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        Log.d(TAG, "onResults: $matches (hasSpoken=$hasSpoken)")
        val candidates = matches?.filter { it.isNotBlank() }.orEmpty()
        mainHandler.post { onResult(candidates) }
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val text = partialResults
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: return
        lastPartial = text
        mainHandler.post { onPartial(text) }
    }

    override fun onEvent(eventType: Int, params: Bundle?) {}

    private companion object {
        const val TAG = "VoiceRecognizer"
        const val GOOGLE_APP = "com.google.android.googlequicksearchbox"

        /** Gap between cancel() and the next startListening(); see [restart]. */
        const val RESTART_DELAY_MS = 250L

        val TRANSIENT_ERRORS = setOf(
            SpeechRecognizer.ERROR_CLIENT,
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS,
            SpeechRecognizer.ERROR_AUDIO
        )

        /** Alternatives to ask for; all of them get scored by the intent router. */
        const val MAX_RESULTS = 10

        val SOUTH_ASIA = setOf("NP", "IN", "BD", "LK", "PK", "BT")
    }
}
