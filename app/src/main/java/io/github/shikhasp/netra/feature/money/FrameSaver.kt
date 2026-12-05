package io.github.shikhasp.netra.feature.money

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Debug builds only: saves some of the pictures the note model is shown,
 * exactly as the model sees them (the centre square, 224 x 224), so they can
 * be added to the training data.
 *
 * Photos from a separate video don't look quite like what the app's camera
 * sees: a wider view, a lower resolution, different colours. Training on the
 * app's own frames removes that difference. Pull them with
 * `adb pull /sdcard/Android/data/io.github.shikhasp.netra/files/money_frames`.
 */
class FrameSaver(private val folder: File) {

    private var lastSavedAt = 0L
    private var saved = 0

    /** Saves [picture] if enough time has passed since the last one. Called on the camera thread. */
    fun offer(picture: Bitmap, nowMs: Long) {
        if (saved >= MAX_PER_VISIT || nowMs - lastSavedAt < GAP_MS) return
        lastSavedAt = nowMs
        try {
            folder.mkdirs()
            val name = "frame_${SimpleDateFormat("HHmmss_SSS", Locale.US).format(Date())}.jpg"
            FileOutputStream(File(folder, name)).use { picture.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
            saved++
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't save a frame", e)
        }
    }

    companion object {
        private const val TAG = "FrameSaver"
        private const val GAP_MS = 500L
        private const val MAX_PER_VISIT = 2_000
        private const val QUALITY = 92

        /** A folder per day, in the app's own storage on the phone. */
        fun forToday(context: Context): FrameSaver? {
            val root = context.getExternalFilesDir("money_frames") ?: return null
            val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            return FrameSaver(File(root, day))
        }
    }
}
