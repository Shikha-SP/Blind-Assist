package io.github.shikhasp.netra.feature.calls

import kotlin.math.exp

/** One fully connected layer: out[j] = bias[j] + sum(weights[j][i] * in[i]). */
internal class DenseLayer(val weights: Array<DoubleArray>, val bias: DoubleArray, val relu: Boolean) {
    fun apply(input: DoubleArray): DoubleArray = DoubleArray(bias.size) { j ->
        var z = bias[j]
        val row = weights[j]
        for (i in input.indices) z += row[i] * input[i]
        if (relu) maxOf(z, 0.0) else sigmoid(z)
    }

    private fun sigmoid(z: Double) = if (z >= 0) 1.0 / (1.0 + exp(-z)) else exp(z) / (1.0 + exp(z))
}

/**
 * The trained name model: the probability that [heard] is the recognizer's
 * version of the one-word name [name] ("viru" for "biru"). Trained in
 * Python with scikit-learn (ml/name_matching/train.py); the weights live in
 * [NameModelWeights] and this is all it takes to run them.
 */
internal object NameModel {
    fun probability(heard: String, name: String): Double {
        val raw = NameFeatures.of(heard, name)
        var v = DoubleArray(raw.size) { (raw[it] - NameModelWeights.MEAN[it]) / NameModelWeights.SCALE[it] }
        for (layer in NameModelWeights.LAYERS) v = layer.apply(v)
        return v[0]
    }
}
