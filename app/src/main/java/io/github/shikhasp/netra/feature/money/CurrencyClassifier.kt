package io.github.shikhasp.netra.feature.money

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import java.io.Closeable
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.min
import org.tensorflow.lite.Interpreter

/**
 * The banknote classifier: a MobileNetV3-Small fine-tuned on Nepali notes in
 * ml/currency, run with LiteRT (TensorFlow Lite).
 *
 * The model is not in git. It is trained on Colab and copied to
 * app/src/main/assets/currency.tflite, with currency_labels.txt next to it;
 * until then [load] returns null and the Money screen says it isn't ready.
 *
 * Frames are prepared exactly as in training: the centre square, scaled to
 * 224 by 224, RGB from 0 to 255 (the model rescales them itself). They aren't
 * turned upright first. Training rotated notes all the way round, so the
 * model doesn't care which way up the phone is, and the centre square is the
 * same picture whichever way it faces.
 */
class CurrencyClassifier private constructor(private val interpreter: Interpreter, val labels: List<String>) : Closeable {

    /** The most likely label, how sure the model is, and the mean brightness from 0 to 255. */
    data class Reading(val label: String, val confidence: Float, val brightness: Float)

    private val input: ByteBuffer = ByteBuffer.allocateDirect(4 * SIZE * SIZE * 3).order(ByteOrder.nativeOrder())
    private val output = Array(1) { FloatArray(labels.size) }
    private val pixels = IntArray(SIZE * SIZE)

    /**
     * Classifies one camera frame. Synchronized: an [Interpreter] is not safe
     * to share between threads.
     *
     * @param seen given the exact 224 x 224 picture the model looked at,
     *   before it is thrown away; see [FrameSaver].
     */
    @Synchronized
    fun read(frame: Bitmap, seen: ((Bitmap) -> Unit)? = null): Reading {
        val side = min(frame.width, frame.height)
        val square = Bitmap.createBitmap(frame, (frame.width - side) / 2, (frame.height - side) / 2, side, side)
        val scaled = Bitmap.createScaledBitmap(square, SIZE, SIZE, true)
        scaled.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
        seen?.invoke(scaled)
        if (scaled !== square && scaled !== frame) scaled.recycle()
        if (square !== frame) square.recycle()

        input.rewind()
        var luma = 0L
        for (p in pixels) {
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            input.putFloat(r.toFloat())
            input.putFloat(g.toFloat())
            input.putFloat(b.toFloat())
            luma += 299L * r + 587L * g + 114L * b
        }
        input.rewind()
        interpreter.run(input, output)

        val scores = output[0]
        var best = 0
        for (i in scores.indices) if (scores[i] > scores[best]) best = i
        return Reading(labels[best], scores[best], luma / 1000f / pixels.size)
    }

    @Synchronized
    override fun close() = interpreter.close()

    companion object {
        private const val TAG = "CurrencyClassifier"
        const val MODEL_FILE = "currency.tflite"
        const val LABELS_FILE = "currency_labels.txt"
        const val SIZE = 224

        /** Whether the trained model has been copied into the app's assets. */
        fun isInstalled(context: Context): Boolean = try {
            context.assets.list("")?.contains(MODEL_FILE) == true
        } catch (e: Exception) {
            false
        }

        /** Loads the model, or returns null if it is missing or broken. Slow-ish: call off the main thread. */
        fun load(context: Context): CurrencyClassifier? = try {
            // Memory-mapped rather than read into the heap; needs the file
            // stored uncompressed (noCompress "tflite" in build.gradle.kts).
            val model = context.assets.openFd(MODEL_FILE).use { fd ->
                FileInputStream(fd.fileDescriptor).use { stream ->
                    stream.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
                }
            }
            val labels = try {
                context.assets.open(LABELS_FILE).bufferedReader().use { reader ->
                    reader.readLines().map { it.trim() }.filter { it.isNotEmpty() }
                }
            } catch (e: Exception) {
                Log.w(TAG, "No $LABELS_FILE, using the built-in label order")
                Rupees.LABELS
            }
            val interpreter = Interpreter(model, Interpreter.Options().setNumThreads(2))
            val outputs = interpreter.getOutputTensor(0).shape().last()
            if (outputs != labels.size) {
                interpreter.close()
                error("The model gives $outputs scores but there are ${labels.size} labels")
            }
            Log.i(TAG, "Loaded the note model: ${labels.joinToString()}")
            CurrencyClassifier(interpreter, labels)
        } catch (e: Exception) {
            Log.e(TAG, "Could not load the note model", e)
            null
        }
    }
}
