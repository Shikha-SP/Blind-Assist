package io.github.shikhasp.netra.core.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The user's display and feedback preferences, as Compose state backed by [Prefs].
 *
 * Sight is a spectrum, so none of this assumes what the user can or can't see:
 * every option is independent and can be changed at any time. Each change is
 * saved straight away and described through [onChanged], so the controller can
 * confirm it out loud for someone who isn't looking at the screen.
 */
class NetraSettings(private val prefs: Prefs) {

    /** Receives a short spoken confirmation after each change. */
    var onChanged: ((String) -> Unit)? = null

    var theme by mutableStateOf(ThemeChoice.fromKey(prefs.theme))
        private set
    var textSize by mutableStateOf(TextSize.fromScale(prefs.textScale))
        private set
    var boldText by mutableStateOf(prefs.boldText)
        private set
    var biggerTargets by mutableStateOf(prefs.biggerTargets)
        private set
    var useVisual by mutableStateOf(prefs.useVisual)
        private set
    var useAudio by mutableStateOf(prefs.useAudio)
        private set
    var showCameraPicture by mutableStateOf(prefs.showCameraPicture)
        private set
    var soundCues by mutableStateOf(prefs.soundCues)
        private set
    var vibration by mutableStateOf(prefs.vibration)
        private set

    /** False until first-run setup has been finished or skipped. */
    var onboardingDone by mutableStateOf(prefs.onboardingDone)
        private set

    /** Audio only: the screen is reduced to one large talk area plus a few big buttons. */
    val audioOnly: Boolean get() = useAudio && !useVisual

    fun updateTheme(value: ThemeChoice) {
        prefs.theme = value.key
        theme = value
        onChanged?.invoke("${value.label} theme.")
    }

    fun updateTextSize(value: TextSize) {
        prefs.textScale = value.scale
        textSize = value
        onChanged?.invoke("Text size ${value.label}.")
    }

    fun updateBoldText(on: Boolean) {
        prefs.boldText = on
        boldText = on
        onChanged?.invoke(if (on) "Bold text on." else "Bold text off.")
    }

    fun updateBiggerTargets(on: Boolean) {
        prefs.biggerTargets = on
        biggerTargets = on
        onChanged?.invoke(if (on) "Bigger buttons on." else "Bigger buttons off.")
    }

    /** Visual and audio can't both be off; turning one off keeps the other on. */
    fun updateUseVisual(on: Boolean) {
        prefs.useVisual = on
        useVisual = on
        if (!on && !useAudio) setAudio(true)
        onChanged?.invoke(if (on) "Visual on." else "Visual off. Netra will keep the screen simple.")
    }

    fun updateUseAudio(on: Boolean) {
        prefs.useAudio = on
        useAudio = on
        if (!on && !useVisual) {
            prefs.useVisual = true
            useVisual = true
        }
        onChanged?.invoke(if (on) "Audio on." else "Audio off.")
    }

    fun updateShowCameraPicture(on: Boolean) {
        prefs.showCameraPicture = on
        showCameraPicture = on
        onChanged?.invoke(if (on) "Camera picture on." else "Camera picture off.")
    }

    fun updateSoundCues(on: Boolean) {
        prefs.soundCues = on
        soundCues = on
        onChanged?.invoke(if (on) "Sound cues on." else "Sound cues off.")
    }

    fun updateVibration(on: Boolean) {
        prefs.vibration = on
        vibration = on
        onChanged?.invoke(if (on) "Vibration on." else "Vibration off.")
    }

    fun updateOnboardingDone(done: Boolean) {
        prefs.onboardingDone = done
        onboardingDone = done
    }

    private fun setAudio(on: Boolean) {
        prefs.useAudio = on
        useAudio = on
    }
}
