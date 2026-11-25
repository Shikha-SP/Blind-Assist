package io.github.shikhasp.netra.feature.calls

import io.github.shikhasp.netra.feature.navigation.Gazetteer
import java.util.Locale
import kotlin.math.max

/**
 * The numbers the name model looks at for one (heard, name) pair: how alike
 * the two sound, in several ways.
 *
 * A line-for-line copy of ml/name_matching/features.py, which the model was
 * trained on. The two must agree exactly; NameModelTest checks them against
 * vectors written by the Python side.
 */
internal object NameFeatures {
    /** Letters a recognizer swaps for each other at the start of a name. */
    private val SOUND_CLASSES = listOf("bpvf", "kgqc", "dt", "sj", "mn", "lr", "aeiou")

    const val COUNT = 12

    fun of(heard: String, name: String): DoubleArray {
        val hl = letters(heard)
        val nl = letters(name)
        val hk = Gazetteer.phoneticKey(heard)
        val nk = Gazetteer.phoneticKey(name)
        val (shorter, longer) = if (hk.length <= nk.length) hk to nk else nk to hk
        val bothSaid = hk.isNotEmpty() && nk.isNotEmpty()
        return doubleArrayOf(
            Gazetteer.jaroWinkler(hl, nl),
            Gazetteer.jaroWinkler(hk, nk),
            editSimilarity(hl, nl),
            editSimilarity(hk, nk),
            editSimilarity(consonants(hk), consonants(nk)),
            bigramOverlap(hk, nk),
            flag(bothSaid && hk[0] == nk[0]),
            flag(bothSaid && soundClass(hk[0]) == soundClass(nk[0])),
            flag(bothSaid && hk.last() == nk.last()),
            if (longer.isEmpty()) 0.0 else shorter.length / longer.length.toDouble(),
            flag(hk == nk),
            flag(shorter.length >= 3 && longer.startsWith(shorter))
        )
    }

    fun letters(raw: String): String = raw.lowercase(Locale.ROOT).filter { it in 'a'..'z' }

    private fun consonants(key: String) = key.filter { it !in "aeiou" }

    fun levenshtein(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
            }
            previous = current
        }
        return previous[b.length]
    }

    fun editSimilarity(a: String, b: String): Double {
        val longest = max(a.length, b.length)
        if (longest == 0) return 1.0
        return 1.0 - levenshtein(a, b) / longest.toDouble()
    }

    /** Dice coefficient of the letter pairs, with the word ends marked. */
    private fun bigramOverlap(a: String, b: String): Double {
        val pa = pairs(a)
        val pb = pairs(b)
        return 2.0 * pa.count { it in pb } / (pa.size + pb.size).toDouble()
    }

    private fun pairs(s: String): Set<String> {
        val padded = "^$s$"
        return (0 until padded.length - 1).map { padded.substring(it, it + 2) }.toSet()
    }

    private fun soundClass(c: Char): Int {
        val group = SOUND_CLASSES.indexOfFirst { c in it }
        return if (group >= 0) group else -1 - c.code
    }

    private fun flag(condition: Boolean) = if (condition) 1.0 else 0.0
}
