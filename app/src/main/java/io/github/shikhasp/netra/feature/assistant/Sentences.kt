package io.github.shikhasp.netra.feature.assistant

/**
 * Cuts streamed text into sentences that are ready to speak, so Netra can
 * start talking while the rest of the answer is still arriving.
 */
object Sentences {

    /** Splits off complete sentences; returns them and the unfinished rest. */
    fun take(buffer: String): Pair<List<String>, String> {
        val sentences = mutableListOf<String>()
        var start = 0
        var i = 0
        while (i < buffer.length) {
            val c = buffer[i]
            val atEnd = c == '.' || c == '!' || c == '?'
            // Only at a space after the mark: "3.5" and "e.g." stay whole until then.
            if (atEnd && i + 1 < buffer.length && buffer[i + 1].isWhitespace()) {
                val sentence = buffer.substring(start, i + 1).trim()
                // Very short pieces ("Yes.", "Mt.") are joined to what follows.
                if (sentence.length >= MIN_LENGTH) {
                    sentences += sentence
                    start = i + 1
                }
            }
            i++
        }
        return sentences to buffer.substring(start)
    }

    private const val MIN_LENGTH = 12
}
