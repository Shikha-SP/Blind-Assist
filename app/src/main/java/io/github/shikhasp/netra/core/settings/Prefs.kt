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

    /** Places the user saved by name (SavedPlaces). */
    var savedPlaces: String?
        get() = sp.getString(KEY_SAVED_PLACES, null)
        set(value) = sp.edit().putString(KEY_SAVED_PLACES, value).apply()

    /** Short, normal or detailed answers in Ask Netra; see AnswerLength. */
    var answerLength: String?
        get() = sp.getString(KEY_ANSWER_LENGTH, null)
        set(value) = sp.edit().putString(KEY_ANSWER_LENGTH, value).apply()

    /** Netra Plus and today's count of online answers; see NetraPlus. */
    var netraPlus: String?
        get() = sp.getString(KEY_NETRA_PLUS, null)
        set(value) = sp.edit().putString(KEY_NETRA_PLUS, value).apply()

    /** Clean up background noise before the recognizer hears it (voice isolation). */
    var reduceNoise: Boolean
        get() = sp.getBoolean(KEY_REDUCE_NOISE, false)
        set(value) = sp.edit().putBoolean(KEY_REDUCE_NOISE, value).apply()

    /** The owner's voice print, from [io.github.shikhasp.netra.feature.ownervoice.VoicePrint.encode]. */
    var ownerVoicePrint: String?
        get() = sp.getString(KEY_OWNER_VOICE_PRINT, null)
        set(value) = sp.edit().putString(KEY_OWNER_VOICE_PRINT, value).apply()

    /** Only follow the owner's voice. */
    var ownerVoiceCheck: Boolean
        get() = sp.getBoolean(KEY_OWNER_VOICE_CHECK, false)
        set(value) = sp.edit().putBoolean(KEY_OWNER_VOICE_CHECK, value).apply()

    /** "Passing Sanima Bank, on your right" while walking a route. */
    var landmarkCallouts: Boolean
        get() = sp.getBoolean(KEY_LANDMARK_CALLOUTS, true)
        set(value) = sp.edit().putBoolean(KEY_LANDMARK_CALLOUTS, value).apply()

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

    /** One of [ThemeChoice.key]. */
    var theme: String
        get() = sp.getString(KEY_THEME, ThemeChoice.LIGHT.key) ?: ThemeChoice.LIGHT.key
        set(value) = sp.edit().putString(KEY_THEME, value).apply()

    /** Netra's own text scale, multiplied with the phone's font size. */
    var textScale: Float
        get() = sp.getFloat(KEY_TEXT_SCALE, 1.0f)
        set(value) = sp.edit().putFloat(KEY_TEXT_SCALE, value).apply()

    var boldText: Boolean
        get() = sp.getBoolean(KEY_BOLD_TEXT, false)
        set(value) = sp.edit().putBoolean(KEY_BOLD_TEXT, value).apply()

    /** Larger touch targets and more spacing. */
    var biggerTargets: Boolean
        get() = sp.getBoolean(KEY_BIGGER_TARGETS, false)
        set(value) = sp.edit().putBoolean(KEY_BIGGER_TARGETS, value).apply()

    /** How the user wants to use Netra: on screen, by sound, or both. */
    var useVisual: Boolean
        get() = sp.getBoolean(KEY_USE_VISUAL, true)
        set(value) = sp.edit().putBoolean(KEY_USE_VISUAL, value).apply()

    var useAudio: Boolean
        get() = sp.getBoolean(KEY_USE_AUDIO, true)
        set(value) = sp.edit().putBoolean(KEY_USE_AUDIO, value).apply()

    /** Show the live camera picture on What's Around Me. */
    var showCameraPicture: Boolean
        get() = sp.getBoolean(KEY_CAMERA_PICTURE, true)
        set(value) = sp.edit().putBoolean(KEY_CAMERA_PICTURE, value).apply()

    var soundCues: Boolean
        get() = sp.getBoolean(KEY_SOUND_CUES, true)
        set(value) = sp.edit().putBoolean(KEY_SOUND_CUES, value).apply()

    var vibration: Boolean
        get() = sp.getBoolean(KEY_VIBRATION, true)
        set(value) = sp.edit().putBoolean(KEY_VIBRATION, value).apply()

    /** Use Gemini for questions and unclear commands when online. */
    var useOnlineAi: Boolean
        get() = sp.getBoolean(KEY_ONLINE_AI, true)
        set(value) = sp.edit().putBoolean(KEY_ONLINE_AI, value).apply()

    /** Places confirmed after being misheard, as lines; see LearnedPlaces. */
    var learnedPlaces: String?
        get() = sp.getString(KEY_LEARNED_PLACES, null)
        set(value) = sp.edit().putString(KEY_LEARNED_PLACES, value).apply()

    /** Who "call ..." turned out to mean, by how the name was heard (LearnedCalls). */
    var learnedCalls: String?
        get() = sp.getString(KEY_LEARNED_CALLS, null)
        set(value) = sp.edit().putString(KEY_LEARNED_CALLS, value).apply()

    /** Who to text when the user asks for help. */
    var emergencyName: String?
        get() = sp.getString(KEY_EMERGENCY_NAME, null)
        set(value) = sp.edit().putString(KEY_EMERGENCY_NAME, value).apply()

    var emergencyNumber: String?
        get() = sp.getString(KEY_EMERGENCY_NUMBER, null)
        set(value) = sp.edit().putString(KEY_EMERGENCY_NUMBER, value).apply()

    /** True once first-run setup has been completed or skipped. */
    var onboardingDone: Boolean
        get() = sp.getBoolean(KEY_ONBOARDING_DONE, false)
        set(value) = sp.edit().putBoolean(KEY_ONBOARDING_DONE, value).apply()

    private companion object {
        const val KEY_VOICE_NAME = "voice_name"
        const val KEY_THEME = "theme"
        const val KEY_TEXT_SCALE = "text_scale"
        const val KEY_BOLD_TEXT = "bold_text"
        const val KEY_BIGGER_TARGETS = "bigger_targets"
        const val KEY_USE_VISUAL = "use_visual"
        const val KEY_USE_AUDIO = "use_audio"
        const val KEY_CAMERA_PICTURE = "camera_picture"
        const val KEY_SOUND_CUES = "sound_cues"
        const val KEY_VIBRATION = "vibration"
        const val KEY_ONBOARDING_DONE = "onboarding_done"
        const val KEY_ONLINE_AI = "online_ai"
        const val KEY_LEARNED_PLACES = "learned_places"

        // v2: what the first version learned may include wrong "yes" answers.
        const val KEY_LEARNED_CALLS = "learned_calls_v2"
        const val KEY_EMERGENCY_NAME = "emergency_name"
        const val KEY_EMERGENCY_NUMBER = "emergency_number"
        const val KEY_HEARD_MENU = "heard_menu"
        const val KEY_SPEECH_RATE = "speech_rate"
        const val KEY_USE_LLM = "use_llm"
        const val KEY_HEADING = "heading_guidance"
        const val KEY_SAVED_PLACES = "saved_places"
        const val KEY_LANDMARK_CALLOUTS = "landmark_callouts"
        const val KEY_REDUCE_NOISE = "reduce_noise"
        const val KEY_OWNER_VOICE_PRINT = "owner_voice_print"
        const val KEY_OWNER_VOICE_CHECK = "owner_voice_check"
        const val KEY_NETRA_PLUS = "netra_plus"
        const val KEY_ANSWER_LENGTH = "answer_length"
    }
}
