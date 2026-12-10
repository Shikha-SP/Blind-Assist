package io.github.shikhasp.netra.feature.ownervoice

import kotlin.math.sqrt

/**
 * The owner's voice, as a few speaker embeddings: lists of numbers a speaker
 * model gives for a stretch of speech. Two recordings of the same person
 * point in nearly the same direction; two different people don't.
 *
 * Several are kept, one per setup sentence, and compared through their
 * average, which is steadier than any single one.
 *
 * Pure Kotlin, so it is tested on the JVM.
 */
class VoicePrint(val embeddings: List<FloatArray>) {

    init {
        require(embeddings.isNotEmpty()) { "A voice print needs at least one recording" }
        require(embeddings.all { it.size == embeddings[0].size }) { "Embeddings differ in size" }
    }

    /** The average direction of all the recordings, unit length. */
    private val centre: FloatArray = unit(
        FloatArray(embeddings[0].size) { i -> embeddings.sumOf { unit(it)[i].toDouble() }.toFloat() }
    )

    /** How alike [embedding] is to the owner, from -1 to 1; above about 0.5 is the same person. */
    fun similarity(embedding: FloatArray): Float = cosine(centre, embedding)

    /**
     * How alike the setup recordings are to each other: the lowest score
     * between any two. Low means one was noisy or someone else spoke.
     */
    fun consistency(): Float {
        if (embeddings.size < 2) return 1f
        var lowest = 1f
        for (i in embeddings.indices) {
            for (j in i + 1 until embeddings.size) lowest = minOf(lowest, cosine(embeddings[i], embeddings[j]))
        }
        return lowest
    }

    /** For saving in preferences. */
    fun encode(): String = VERSION + embeddings.joinToString("|") { e -> e.joinToString(",") }

    companion object {
        private const val VERSION = "v1:"

        fun decode(text: String?): VoicePrint? {
            if (text == null || !text.startsWith(VERSION)) return null
            return try {
                val list = text.removePrefix(VERSION).split("|").map { part ->
                    part.split(",").map { it.toFloat() }.toFloatArray()
                }
                VoicePrint(list)
            } catch (e: IllegalArgumentException) {
                null
            }
        }

        fun cosine(a: FloatArray, b: FloatArray): Float {
            if (a.size != b.size) return 0f
            var dot = 0.0
            var na = 0.0
            var nb = 0.0
            for (i in a.indices) {
                dot += a[i] * b[i]
                na += a[i] * a[i]
                nb += b[i] * b[i]
            }
            if (na == 0.0 || nb == 0.0) return 0f
            return (dot / sqrt(na * nb)).toFloat()
        }

        private fun unit(v: FloatArray): FloatArray {
            val n = sqrt(v.sumOf { it.toDouble() * it }).toFloat()
            return if (n == 0f) v.copyOf() else FloatArray(v.size) { v[it] / n }
        }
    }
}
