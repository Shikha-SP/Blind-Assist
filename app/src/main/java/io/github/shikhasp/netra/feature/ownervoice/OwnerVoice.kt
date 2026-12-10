package io.github.shikhasp.netra.feature.ownervoice

import android.content.Context
import android.util.Log
import io.github.shikhasp.netra.core.settings.Prefs
import io.github.shikhasp.netra.feature.ownervoice.OwnerCheck.Verdict

/**
 * "Only answer my voice": the owner records a few sentences once, and from
 * then on every turn is compared with them, so a shopkeeper or someone on
 * the bus talking near the phone isn't taken as a command.
 *
 * It works for whoever sets it up: the model isn't trained on anyone, it
 * only compares voices. Everything stays on the phone.
 */
class OwnerVoice(context: Context, private val prefs: Prefs) {

    private val model = SpeakerModel(context)

    var print: VoicePrint? = VoicePrint.decode(prefs.ownerVoicePrint)
        private set

    val isSetUp: Boolean get() = print != null

    /** False if this phone or build can't run the speaker model. */
    val isAvailable: Boolean get() = model.isAvailable

    /** Whether turns are being checked: switched on, and a voice is set up. */
    val isChecking: Boolean get() = prefs.ownerVoiceCheck && isSetUp

    /** The embedding of one setup sentence, or null if it had too little speech or the model is missing. Slow. */
    fun setupEmbedding(audio: ShortArray): FloatArray? {
        val speech = OwnerCheck.speechPart(audio)
        val seconds = OwnerCheck.speechSeconds(audio)
        if (seconds < OwnerCheck.MIN_SETUP_SPEECH_S) {
            Log.d(TAG, "Setup sentence too short: $seconds s of speech")
            return null
        }
        return model.embed(speech)
    }

    /** Saves a new voice print and turns checking on. */
    fun save(newPrint: VoicePrint) {
        print = newPrint
        prefs.ownerVoicePrint = newPrint.encode()
        prefs.ownerVoiceCheck = true
    }

    /** Forgets the voice and stops checking. */
    fun forget() {
        print = null
        prefs.ownerVoicePrint = null
        prefs.ownerVoiceCheck = false
    }

    /** Whether one turn's audio was the owner. Slow: call off the main thread. */
    fun check(audio: ShortArray): Verdict {
        val owner = print ?: return Verdict.UNSURE
        val seconds = OwnerCheck.speechSeconds(audio)
        if (seconds < OwnerCheck.MIN_SPEECH_S) {
            Log.d(TAG, "Only $seconds s of speech: not checked")
            return Verdict.UNSURE
        }
        val embedding = model.embed(OwnerCheck.speechPart(audio)) ?: return Verdict.UNSURE
        val similarity = owner.similarity(embedding)
        val verdict = OwnerCheck.decide(similarity, seconds)
        Log.d(TAG, "Voice check: similarity ${"%.2f".format(similarity)}, $seconds s of speech: $verdict")
        return verdict
    }

    fun close() = model.close()

    private companion object {
        const val TAG = "OwnerVoice"
    }
}
