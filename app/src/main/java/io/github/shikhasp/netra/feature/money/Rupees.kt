package io.github.shikhasp.netra.feature.money

/**
 * The notes the classifier knows and how Netra says them. Keep in step with
 * ml/currency/labels.py, which the model was trained from.
 */
object Rupees {
    /** The classifier's label for "there is no note in the picture". */
    const val NONE = "none"

    /** The model's output order, used if currency_labels.txt is missing. */
    val LABELS = listOf("5", "10", "20", "50", "100", "500", "1000", NONE)

    private val NAMES = mapOf(
        "5" to "Five rupees",
        "10" to "Ten rupees",
        "20" to "Twenty rupees",
        "50" to "Fifty rupees",
        "100" to "One hundred rupees",
        "500" to "Five hundred rupees",
        "1000" to "One thousand rupees"
    )

    /** "1000" becomes "One thousand rupees". Null for [NONE] or a label that isn't a number. */
    fun spoken(label: String): String? {
        if (label == NONE) return null
        return NAMES[label] ?: label.toIntOrNull()?.let { "$it rupees" }
    }
}
