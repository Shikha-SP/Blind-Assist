package io.github.shikhasp.netra.feature.money

import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageProxy
import io.github.shikhasp.netra.feature.camera.FrameAnalyzer

/**
 * Reads banknotes from the camera: classifies a few frames a second and
 * passes on whatever [NoteVoter] thinks is worth saying.
 *
 * [onEvent] is called on the camera's background thread.
 */
class MoneyReader(
    private val classifier: CurrencyClassifier,
    private val onEvent: (NoteVoter.Event) -> Unit,
    /** Keeps some of what the model sees, for training; null in release builds. */
    private val saver: FrameSaver? = null,
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
) : FrameAnalyzer {

    private val voter = NoteVoter()
    private var lastFrameAt = 0L

    override fun analyze(image: ImageProxy) {
        val now = clock()
        // Five frames a second is plenty to hear a note within a second, and
        // saves the battery the full thirty would cost.
        if (now - lastFrameAt < FRAME_GAP_MS) return
        lastFrameAt = now

        val frame = image.toBitmap()
        val reading = try {
            classifier.read(frame) { seen -> saver?.offer(seen, now) }
        } finally {
            frame.recycle()
        }
        if (reading.label != Rupees.NONE && reading.confidence >= LOG_FROM) {
            Log.d(TAG, "frame: ${reading.label} %.2f, light %.0f".format(reading.confidence, reading.brightness))
        }
        voter.offer(reading.label, reading.confidence, reading.brightness, now)?.let(onEvent)
    }

    private companion object {
        const val TAG = "MoneyReader"
        const val FRAME_GAP_MS = 200L
        const val LOG_FROM = 0.5f
    }
}
