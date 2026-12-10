package io.github.shikhasp.netra.core.speech

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Records one sentence from the microphone: waits for the user to start,
 * stops after they pause (see [Endpointer]). For recordings Netra keeps
 * itself rather than sending to the speech recognizer.
 */
object MicRecorder {

    private const val TAG = "MicRecorder"
    private const val SAMPLE_RATE = 16_000

    /** 16 kHz mono samples, or null if nobody spoke or the microphone couldn't be opened. */
    @SuppressLint("MissingPermission") // Only called once RECORD_AUDIO is granted.
    suspend fun recordSentence(): ShortArray? = withContext(Dispatchers.IO) {
        val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuffer <= 0) return@withContext null
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer, SAMPLE_RATE)
            )
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't open the microphone", e)
            return@withContext null
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return@withContext null
        }
        val endpointer = Endpointer()
        val frame = ShortArray(SAMPLE_RATE / 50)
        val out = ShortArray(SAMPLE_RATE * 11)
        var count = 0
        try {
            record.startRecording()
            while (true) {
                ensureActive()
                val n = record.read(frame, 0, frame.size)
                if (n <= 0) break
                val room = minOf(n, out.size - count)
                System.arraycopy(frame, 0, out, count, room)
                count += room
                var sum = 0.0
                for (i in 0 until n) sum += frame[i].toDouble() * frame[i]
                val state = endpointer.offer(sqrt(sum / n).toFloat())
                if (state == Endpointer.State.DONE || state == Endpointer.State.NO_SPEECH || room < n) break
            }
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Recording failed", e)
            return@withContext null
        } finally {
            try {
                record.stop()
            } catch (e: IllegalStateException) {
                // Never started.
            }
            record.release()
        }
        Log.d(TAG, "Recorded ${count / SAMPLE_RATE.toFloat()} s, ${endpointer.state}")
        if (endpointer.state == Endpointer.State.NO_SPEECH || endpointer.state == Endpointer.State.WAITING) null else out.copyOf(count)
    }
}
