package io.github.shikhasp.netra.core.settings

import android.content.Context

/**
 * Small persisted settings store.
 *
 * Deliberately plain SharedPreferences: every value here is a scalar read at
 * most a few times per session, and pulling in DataStore would add a coroutine
 * dependency to the speech path for no benefit.
 */
class Prefs(context: Context) {

    private val sp = context.applicationContext
        .getSharedPreferences("netra_prefs", Context.MODE_PRIVATE)

    /**
     * False until the user has heard the option list once.
     *
     * The full menu used to be read on every launch, which took 32 seconds on a
     * mid-range phone before the microphone would open. It is now a first-run
     * announcement plus an on-request one.
     */
    var hasHeardMenu: Boolean
        get() = sp.getBoolean(KEY_HEARD_MENU, false)
        set(value) = sp.edit().putBoolean(KEY_HEARD_MENU, value).apply()

    /** Speech rate multiplier, 0.5–2.0. Adjustable by voice. */
    var speechRate: Float
        get() = sp.getFloat(KEY_SPEECH_RATE, 1.1f)
        set(value) = sp.edit().putFloat(KEY_SPEECH_RATE, value).apply()

    /**
     * Whether to consult the on-device LLM when the fast rule router is unsure.
     *
     * The LLM costs 4–7 seconds per turn on a Galaxy A24, so it is worth having
     * a way to switch off without reinstalling.
     */
    var useLlmFallback: Boolean
        get() = sp.getBoolean(KEY_USE_LLM, true)
        set(value) = sp.edit().putBoolean(KEY_USE_LLM, value).apply()

    /** Spoken compass guidance while walking ("the turn is on your right"). */
    var headingGuidance: Boolean
        get() = sp.getBoolean(KEY_HEADING, true)
        set(value) = sp.edit().putBoolean(KEY_HEADING, value).apply()

    /**
     * The text-to-speech voice the user picked with "change your voice", by the
     * engine's voice name. Null means the phone's default voice.
     */
    var voiceName: String?
        get() = sp.getString(KEY_VOICE_NAME, null)
        set(value) = sp.edit().putString(KEY_VOICE_NAME, value).apply()

    private companion object {
        const val KEY_VOICE_NAME = "voice_name"
        const val KEY_HEARD_MENU = "heard_menu"
        const val KEY_SPEECH_RATE = "speech_rate"
        const val KEY_USE_LLM = "use_llm"
        const val KEY_HEADING = "heading_guidance"
    }
}
