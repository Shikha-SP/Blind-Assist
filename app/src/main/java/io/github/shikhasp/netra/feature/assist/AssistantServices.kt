package io.github.shikhasp.netra.feature.assist

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import io.github.shikhasp.netra.MainActivity

/*
 * These let Netra be chosen as the phone's digital assistant app, in place
 * of Gemini (Android settings: Apps, Default apps, Digital assistant app).
 * Then holding the power button, or whatever the phone's assist gesture is,
 * opens Netra already listening. Switching back to Gemini is the same
 * setting. "Hey Google" itself can't be borrowed: its detector is built
 * into the Google app.
 */

/** Android's entry point for an assistant app. Nothing to do until a session starts. */
class NetraAssistService : VoiceInteractionService()

class NetraAssistSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = NetraAssistSession(this)
}

/** The assist gesture: open Netra listening, then get out of the way. */
class NetraAssistSession(context: Context) : VoiceInteractionSession(context) {
    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_ASSIST, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) startAssistantActivity(intent) else context.startActivity(intent)
        hide()
    }
}

/**
 * Android requires an assistant app to name a speech recognition service.
 * Netra doesn't provide one of its own; it uses the phone's (see
 * VoiceRecognizer), so this one only says it isn't available.
 */
class NetraRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        listener?.error(SpeechRecognizer.ERROR_CLIENT)
    }

    override fun onCancel(listener: Callback?) = Unit

    override fun onStopListening(listener: Callback?) = Unit
}
