package io.github.shikhasp.netra.feature.calls

import io.github.shikhasp.netra.feature.navigation.Gazetteer

/**
 * Who the user meant, keyed by how the recognizer heard the name.
 *
 * The recognizer is consistent about how it gets each person's voice wrong:
 * if "call Mamu" comes out as "call mama" once, it will again. So once the
 * user has said "yes" to "did you mean Mamu?", hearing the same thing again
 * calls Mamu straight away, ahead of the model. The same idea as
 * LearnedPlaces, and pure Kotlin for the same reason.
 */
class LearnedCalls(
    private val load: () -> String?,
    private val save: (String) -> Unit,
) {
    private val entries: MutableMap<String, PhoneContact> by lazy { parse(load().orEmpty()) }

    /** The confirmed contact for any of [alternatives], if they are still in [contacts]. */
    fun find(alternatives: List<List<String>>, contacts: List<PhoneContact>): PhoneContact? {
        for (heard in alternatives) {
            val learned = entries[key(heard)] ?: continue
            contacts.firstOrNull { digits(it.number) == digits(learned.number) }?.let { return it }
        }
        return null
    }

    /** Links every way [alternatives] heard the name to [contact]. */
    fun remember(alternatives: List<List<String>>, contact: PhoneContact) {
        alternatives.map(::key).filter { it.isNotBlank() }.forEach {
            entries.remove(it)
            entries[it] = contact
        }
        // Oldest first in insertion order, so the cap drops the oldest.
        while (entries.size > MAX_ENTRIES) entries.remove(entries.keys.first())
        save(entries.entries.joinToString("\n") { (k, c) -> listOf(k, clean(c.name), clean(c.number)).joinToString("\t") })
    }

    fun forgetAll() {
        entries.clear()
        save("")
    }

    private fun parse(text: String): MutableMap<String, PhoneContact> {
        val map = LinkedHashMap<String, PhoneContact>()
        for (line in text.lines()) {
            val parts = line.split('\t')
            if (parts.size == 3 && parts[0].isNotBlank()) map[parts[0]] = PhoneContact(parts[1], parts[2])
        }
        return map
    }

    private fun key(words: List<String>) = Gazetteer.phoneticKey(words.joinToString(""))

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ')

    private fun digits(number: String) = number.filter { it.isDigit() }.takeLast(10)

    private companion object {
        const val MAX_ENTRIES = 100
    }
}
