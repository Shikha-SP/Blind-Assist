package io.github.shikhasp.netra.feature.emergency

import io.github.shikhasp.netra.feature.navigation.Gazetteer
import io.github.shikhasp.netra.feature.voice.IntentRouter

/**
 * Decides whether something the user said means "phone my emergency
 * contact". Checked before anything else, so a call is never sent to Gemini
 * to be talked about instead of made. Pure Kotlin so it can be unit-tested.
 */
object CallRequest {
    private val CALL_WORDS = setOf("call", "phone", "ring", "dial")
    private const val MAX_WORDS = 6
    private const val NAME_MATCH = 0.85

    /**
     * @param contactName the emergency contact, or null when none is chosen.
     * @param afterHelp true just after a help message, when Netra has asked
     *   "say call to phone them", so a plain "call" or "yes" is enough.
     */
    fun matches(candidates: List<String>, contactName: String?, afterHelp: Boolean): Boolean {
        val nameKeys = contactName?.let { name ->
            IntentRouter.tokenize(name).filter { it.length > 1 }.map(Gazetteer::phoneticKey)
        }.orEmpty()
        return candidates.any { matchesOne(IntentRouter.tokenize(it), contactName != null, nameKeys, afterHelp) }
    }

    private fun matchesOne(words: List<String>, hasContact: Boolean, nameKeys: List<String>, afterHelp: Boolean): Boolean {
        val asksToCall = words.any { it in CALL_WORDS }
        return when {
            afterHelp -> asksToCall || words == listOf("yes") || words == listOf("yes", "please")

            !asksToCall || words.size > MAX_WORDS -> false

            // "Call", "call my emergency contact", "make a call": the contact is the
            // only person Netra can call, so these mean them. With no contact
            // chosen they still count, so the user is told how to add one.
            words.size == 1 || "emergency" in words || "contact" in words || words.containsAll(listOf("make", "call")) -> true

            // "Call Biru" before a contact is chosen. Not "phone ...", which is
            // more often "phone battery" than a call.
            !hasContact -> words.first() in CALL_WORDS && words.first() != "phone"

            // "Call Biru", heard as "call Viru" or "call Biru dai": names are
            // compared by how they sound, since the recognizer rarely spells a
            // Nepali name the way it was saved.
            else -> words.filter { it.length > 2 && it !in CALL_WORDS }.any { word ->
                val key = Gazetteer.phoneticKey(word)
                nameKeys.any { name -> soundsLike(key, name) }
            }
        }
    }

    private fun soundsLike(heard: String, name: String): Boolean = heard == name ||
        Gazetteer.jaroWinkler(heard, name) >= NAME_MATCH ||
        // Only the first sound misheard: Biru as Viru.
        (heard.length >= 4 && heard.drop(1) == name.drop(1))
}
