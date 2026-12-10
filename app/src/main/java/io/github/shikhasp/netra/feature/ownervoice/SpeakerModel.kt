package io.github.shikhasp.netra.feature.ownervoice

import android.content.Context
import android.util.Log
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig

/**
 * Turns a stretch of speech into a speaker embedding, using CAM++ from
 * 3D-Speaker (Alibaba DAMO, Apache 2.0), trained on English and Chinese
 * speakers, run through sherpa-onnx. The model is `assets/speaker.onnx`.
 *
 * The model only describes the voice, not the words, and everything runs on
 * the phone: no audio leaves it.
 */
class SpeakerModel(private val context: Context) {

    private var extractor: SpeakerEmbeddingExtractor? = null
    private var failed = false

    /** False if the model file or the native library is missing on this build or phone. */
    val isAvailable: Boolean
        get() = !failed && (extractor != null || modelInAssets())

    private fun modelInAssets(): Boolean = try {
        context.assets.open(MODEL).close()
        true
    } catch (e: Exception) {
        false
    }

    @Synchronized
    private fun load(): SpeakerEmbeddingExtractor? {
        if (extractor != null || failed) return extractor
        extractor = try {
            SpeakerEmbeddingExtractor(
                assetManager = context.assets,
                config = SpeakerEmbeddingExtractorConfig(model = MODEL, numThreads = 2)
            ).also { Log.d(TAG, "Speaker model loaded, ${it.dim()} numbers per voice") }
        } catch (e: Throwable) {
            // UnsatisfiedLinkError on a phone without the native library, or a missing file.
            Log.w(TAG, "Speaker model unavailable", e)
            failed = true
            null
        }
        return extractor
    }

    /** The embedding of [samples], 16 kHz mono, or null if the model can't be used. Slow: call off the main thread. */
    @Synchronized
    fun embed(samples: ShortArray): FloatArray? {
        val model = load() ?: return null
        val audio = FloatArray(samples.size) { samples[it] / 32768f }
        val stream = model.createStream()
        return try {
            stream.acceptWaveform(audio, SAMPLE_RATE)
            stream.inputFinished()
            if (model.isReady(stream)) model.compute(stream) else null
        } finally {
            stream.release()
        }
    }

    @Synchronized
    fun close() {
        extractor?.release()
        extractor = null
    }

    private companion object {
        const val TAG = "SpeakerModel"
        const val MODEL = "speaker.onnx"
        const val SAMPLE_RATE = 16_000
    }
}
