package io.github.shikhasp.netra.core.speech

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.NoiseSuppressor
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import java.io.IOException
import kotlin.math.sqrt

/**
 * Netra's own microphone, for voice isolation.
 *
 * Normally the speech recognizer opens the microphone itself and Netra never
 * touches the audio. Since Android 13 an app can hand the recognizer an audio
 * stream instead (`RecognizerIntent.EXTRA_AUDIO_SOURCE`). This records the
 * microphone, turns on Android's own noise suppressor where the phone has
 * one, runs every 20 ms through [NoiseCleaner], and writes the result into a
 * pipe whose other end goes to the recognizer.
 *
 * It also keeps a copy of what it heard, before any cleaning, so Netra can
 * check whose voice it was ([recording]; see feature/ownervoice). With
 * `clean` off it does only that, and the recognizer hears the plain
 * microphone.
 *
 * A recognizer given a stream may wait for it to end rather than notice the
 * user has stopped talking, so the stream is ended once they pause (see
 * [Endpointer]), as the recognizer would do with its own microphone.
 *
 * Not every recognizer reads from a stream it is given. If it doesn't, the
 * pipe fills up and writing stalls; [readerStalled] reports that so
 * [VoiceRecognizer] can go back to the normal microphone.
 */
class CleanMic {

    @Volatile private var running = false
    private var thread: Thread? = null

    /** True when the recognizer stopped reading the audio it was given. */
    @Volatile var readerStalled = false
        private set

    /** This turn's audio as the microphone gave it, before cleaning. */
    private val heard = ShortArray(SAMPLE_RATE * (MAX_MS / 1000).toInt())

    @Volatile private var heardCount = 0

    /** Whether the phone's own noise suppressor was on, for the log. */
    @Volatile var phoneSuppressor = false
        private set

    /**
     * Starts recording and returns the end of the pipe the recognizer reads,
     * or null if the microphone couldn't be opened.
     *
     * @param clean run the noise suppressor and [NoiseCleaner] on what the
     *   recognizer hears; otherwise it gets the microphone as it is.
     */
    @SuppressLint("MissingPermission") // Netra only listens once RECORD_AUDIO is granted.
    fun start(clean: Boolean = true): ParcelFileDescriptor? {
        stop()
        readerStalled = false
        heardCount = 0
        val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL, ENCODING)
        if (minBuffer <= 0) return null
        val record = try {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE, CHANNEL, ENCODING, maxOf(minBuffer, SAMPLE_RATE))
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't open the microphone", e)
            return null
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return null
        }
        val suppressor = if (clean && NoiseSuppressor.isAvailable()) NoiseSuppressor.create(record.audioSessionId) else null
        suppressor?.enabled = true
        phoneSuppressor = suppressor?.enabled == true

        val (readEnd, writeEnd) = try {
            ParcelFileDescriptor.createPipe()
        } catch (e: IOException) {
            suppressor?.release()
            record.release()
            return null
        }
        try {
            record.startRecording()
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't start recording", e)
            suppressor?.release()
            record.release()
            readEnd.close()
            writeEnd.close()
            return null
        }
        running = true
        thread = Thread({ pump(record, suppressor, writeEnd, clean) }, "CleanMic").apply {
            isDaemon = true
            start()
        }
        Log.d(TAG, "Recording (cleaning: $clean, phone noise suppressor: $phoneSuppressor)")
        return readEnd
    }

    /** What this turn has heard so far, before cleaning, 16 kHz mono. */
    fun recording(): ShortArray = heard.copyOf(heardCount)

    /** Stops recording. The recognizer sees the end of the stream. */
    fun stop() {
        running = false
        thread = null
    }

    private fun pump(record: AudioRecord, suppressor: NoiseSuppressor?, writeEnd: ParcelFileDescriptor, clean: Boolean) {
        val cleaner = NoiseCleaner(SAMPLE_RATE)
        // A little longer than the recognizer's own pause (see VoiceRecognizer), so nobody is cut off.
        val endpointer = Endpointer(waitMs = WAIT_MS, endSilenceMs = 1_800, maxMs = MAX_MS.toInt())
        val samples = ShortArray(SAMPLE_RATE / 50)
        val bytes = ByteArray(samples.size * 2)
        val started = SystemClock.elapsedRealtime()
        var written = 0L
        try {
            ParcelFileDescriptor.AutoCloseOutputStream(writeEnd).use { out ->
                while (running && SystemClock.elapsedRealtime() - started < MAX_MS) {
                    val n = record.read(samples, 0, samples.size)
                    if (n <= 0) break
                    val room = minOf(n, heard.size - heardCount)
                    if (room > 0) {
                        System.arraycopy(samples, 0, heard, heardCount, room)
                        heardCount += room
                    }
                    var sum = 0.0
                    for (i in 0 until n) sum += samples[i].toDouble() * samples[i]
                    val state = endpointer.offer(sqrt(sum / n).toFloat())
                    if (clean) cleaner.process(samples, n)
                    for (i in 0 until n) {
                        val s = samples[i].toInt()
                        bytes[2 * i] = s.toByte()
                        bytes[2 * i + 1] = (s shr 8).toByte()
                    }
                    val before = SystemClock.elapsedRealtime()
                    out.write(bytes, 0, n * 2)
                    // A pipe holds a couple of seconds of audio; a write that
                    // waits this long means nobody is reading.
                    if (SystemClock.elapsedRealtime() - before > STALL_MS) {
                        readerStalled = true
                        Log.w(TAG, "The recognizer isn't reading the cleaned audio")
                        break
                    }
                    written += n * 2
                    if (state == Endpointer.State.DONE || state == Endpointer.State.NO_SPEECH) {
                        Log.d(TAG, "Ending the stream: $state")
                        break
                    }
                }
            }
        } catch (e: IOException) {
            // The recognizer closed its end: it has heard enough.
        } finally {
            try {
                record.stop()
            } catch (e: IllegalStateException) {
                // Already stopped.
            }
            record.release()
            suppressor?.release()
            Log.d(TAG, "Stopped after ${written / 2 / SAMPLE_RATE.toFloat()} s, background level ${cleaner.noiseFloor.toInt()}")
        }
    }

    companion object {
        private const val TAG = "CleanMic"
        const val SAMPLE_RATE = 16_000
        const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        const val ENCODING = AudioFormat.ENCODING_PCM_16BIT

        /** Longest a single turn is recorded, in case the recognizer never stops. */
        private const val MAX_MS = 15_000L
        private const val STALL_MS = 1_000L

        /** Ends the stream if nobody has started talking by then. */
        private const val WAIT_MS = 8_000
    }
}
