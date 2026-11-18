package com.example.blindassist.voice

import android.util.Log
import com.example.blindassist.audio.AssistantAction
import com.example.blindassist.audio.ConversationContext
import com.example.blindassist.audio.FunctionGemmaManager
import com.example.blindassist.audio.fallbackAnswer
import com.example.blindassist.knowledge.Wikipedia
import com.example.blindassist.settings.Prefs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "CommandProcessor"

/**
 * Decides what the user meant, and how much it is worth paying to find out.
 *
 * The old design sent *every* utterance to the on-device FunctionGemma 270M
 * model and only used deterministic rules when the model failed. Measured on a
 * Galaxy A24 that is 4.2–7.6 seconds of silence per command — for "yes".
 *
 * Here it is the other way round: [IntentRouter] answers in microseconds and
 * handles the overwhelming majority of what people actually say, and the model
 * is consulted only for utterances the rules genuinely cannot place.
 */
class CommandProcessor(
    private val llm: FunctionGemmaManager,
    private val prefs: Prefs
) {

    /** True when the last [process] call had to wait on the language model. */
    @Volatile
    var lastUsedModel: Boolean = false
        private set

    /**
     * Resolves what the user said.
     *
     * [candidates] is the recognizer's full n-best list, best first.
     */
    suspend fun process(candidates: List<String>, ctx: RouterContext): RoutedIntent {
        lastUsedModel = false
        if (candidates.isEmpty()) return RoutedIntent(Intent.UNKNOWN)

        val routed = IntentRouter.routeBest(candidates, ctx)
        if (routed.confidence >= IntentRouter.ACT_THRESHOLD) {
            Log.d(TAG, "rules: '${routed.transcript}' -> ${routed.intent} (${routed.confidence})")
            return routed
        }

        if (!prefs.useLlmFallback) {
            Log.d(TAG, "rules unsure and the model is switched off; giving up")
            return routed
        }

        val spoken = candidates.first()
        Log.d(TAG, "rules unsure about '$spoken'; asking the model")
        lastUsedModel = true

        val reply = llm.interpret(spoken, ctx.toConversationContext())
        val fromModel = reply.action.toIntent()
        if (fromModel == Intent.UNKNOWN) return routed

        return RoutedIntent(
            intent = fromModel,
            // The model is prone to echoing filler back as a place name, so its
            // destination still goes through the same cleanup as a spoken one.
            destination = reply.destination?.let { IntentRouter.correctPlace(it) },
            question = reply.question ?: spoken,
            confidence = 0.7f,
            transcript = spoken
        )
    }

    /**
     * Free-form question answering, cheapest and most reliable source first:
     *
     *  1. Things the phone knows itself (time, date).
     *  2. "What is / who is" questions: a Wikipedia summary. Accurate and
     *     sub-second, where the 270M model knows almost nothing about the world.
     *  3. The on-device model, for anything else — when it is switched on.
     *  4. A Wikipedia search on the question's key words, which usually says
     *     something useful about "how tall is Mount Everest".
     *  5. Only then an honest "I don't know".
     *
     * [question] is what the user said; [prompt] may carry extra context for
     * the model, such as the route being walked.
     */
    suspend fun answer(question: String, prompt: String = question): String {
        localAnswer(question)?.let { return it }

        QuestionParser.definitionTopic(question)?.let { topic ->
            Wikipedia.summary(topic)?.let {
                llm.noteAnswer(question, it)
                return it
            }
        }

        if (prefs.useLlmFallback) {
            llm.ask(prompt)?.let { return it }
        }

        // Only for something that is plainly a question, with a short subject:
        // run on anything else, it looked up "speak hundred percent" and read
        // out the encyclopedia entry for Percentage.
        val tokens = IntentRouter.tokenize(question)
        val keywords = tokens.filter { it !in QUESTION_NOISE }
        val isQuestion = tokens.firstOrNull() in setOf("what", "who", "where", "when", "why", "how", "which")
        if (isQuestion && keywords.size in 1..4) {
            Wikipedia.summary(keywords.joinToString(" "))?.let {
                llm.noteAnswer(question, it)
                return "Here's what I found. $it"
            }
        }
        return fallbackAnswer(question)
    }

    /**
     * Things worth answering without waking the model at all.
     *
     * A 270M function-calling model has close to no world knowledge, so making
     * the user wait five seconds to be told the time is the worst of both.
     */
    fun localAnswer(question: String): String? {
        return when (IntentRouter.route(question).intent) {
            Intent.TIME -> spokenTime()
            Intent.DATE -> spokenDate()
            else -> null
        }
    }

    fun spokenTime(): String =
        "It's ${SimpleDateFormat("h:mm a", Locale.US).format(Date())}."

    fun spokenDate(): String =
        "Today is ${SimpleDateFormat("EEEE, MMMM d", Locale.US).format(Date())}."

    private val QUESTION_NOISE = setOf(
        "what", "who", "why", "when", "where", "which", "how", "is", "are", "was", "were",
        "do", "does", "did", "can", "could", "would", "will", "should", "the", "a", "an",
        "of", "to", "in", "on", "me", "tell", "about", "please", "you", "i", "much", "many"
    )

    private fun RouterContext.toConversationContext() = ConversationContext(
        awaiting = when (awaiting) {
            Awaiting.NOTHING -> "nothing"
            Awaiting.DESTINATION -> "destination"
            Awaiting.CONFIRM_DESTINATION -> "confirm_destination"
            Awaiting.QUESTION -> "question"
        },
        pendingDestination = pendingDestination,
        navigatingTo = if (isNavigating) "a destination" else null,
        screen = if (isNavigating) "navigation" else "home"
    )

    private fun AssistantAction.toIntent(): Intent = when (this) {
        AssistantAction.NAVIGATE -> Intent.NAVIGATE
        AssistantAction.CONFIRM_YES -> Intent.CONFIRM_YES
        AssistantAction.CONFIRM_NO -> Intent.CONFIRM_NO
        AssistantAction.STOP_NAVIGATION -> Intent.STOP_NAVIGATION
        AssistantAction.HOME -> Intent.HOME
        AssistantAction.WHATS_AROUND_ME -> Intent.WHATS_AROUND_ME
        AssistantAction.ASK -> Intent.ASK
        AssistantAction.SETTINGS -> Intent.SETTINGS
        AssistantAction.REPEAT -> Intent.REPEAT_MENU
        AssistantAction.UNKNOWN -> Intent.UNKNOWN
    }
}
