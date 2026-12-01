package io.github.shikhasp.netra.feature.assistant

import android.util.Log
import io.github.shikhasp.netra.core.settings.Prefs
import io.github.shikhasp.netra.feature.voice.Awaiting
import io.github.shikhasp.netra.feature.voice.IntentRouter
import io.github.shikhasp.netra.feature.voice.QuestionParser
import io.github.shikhasp.netra.feature.voice.RoutedIntent
import io.github.shikhasp.netra.feature.voice.RouterContext
import io.github.shikhasp.netra.feature.voice.VoiceIntent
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
    private val prefs: Prefs,
    private val gemini: GeminiAssistant,
) {

    /**
     * False once the day's free online answers are used up; see NetraPlus.
     * Only answering questions is limited. Working out what a command meant
     * ("take me to ...") is never limited: that is part of getting around.
     */
    var onlineAllowed: () -> Boolean = { true }

    private val geminiOn: Boolean get() = prefs.useOnlineAi && gemini.isConfigured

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
        if (candidates.isEmpty()) return RoutedIntent(VoiceIntent.UNKNOWN)

        val routed = IntentRouter.routeBest(candidates, ctx)
        if (routed.confidence >= IntentRouter.ACT_THRESHOLD) {
            Log.d(TAG, "rules: '${routed.transcript}' -> ${routed.intent} (${routed.confidence})")
            return routed
        }

        val spoken = candidates.first()

        // Online, Gemini understands far more than the on-device model, and
        // answers a question in the same call.
        if (geminiOn) {
            Log.d(TAG, "rules unsure about '$spoken'; asking Gemini")
            lastUsedModel = true
            gemini.interpret(spoken, ctx.toConversationContext(), alternatives = candidates)?.let { fromGemini ->
                if (fromGemini.intent != VoiceIntent.UNKNOWN) {
                    return fromGemini.copy(
                        destination = fromGemini.destination?.let { IntentRouter.correctPlace(it) }
                    )
                }
            }
        }

        if (!prefs.useLlmFallback) {
            Log.d(TAG, "rules unsure and the model is switched off; giving up")
            return routed
        }

        Log.d(TAG, "rules unsure about '$spoken'; asking the model")
        lastUsedModel = true

        val reply = llm.interpret(spoken, ctx.toConversationContext())
        val fromModel = reply.action.toIntent()
        if (fromModel == VoiceIntent.UNKNOWN) return routed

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
    suspend fun answer(
        question: String,
        prompt: String = question,
        /** Gemini's answer sentence by sentence as it arrives; see [GeminiAssistant.answer]. */
        onSentence: (suspend (String) -> Unit)? = null,
    ): String {
        localAnswer(question)?.let { return it }

        if (geminiOn && onlineAllowed()) {
            gemini.answer(question, situation = prompt.takeIf { it != question }, onSentence = onSentence)?.let { return it }
        }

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
        val keywords = tokens.filter { it !in questionNoise }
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
    fun localAnswer(question: String): String? = when (IntentRouter.route(question).intent) {
        VoiceIntent.TIME -> spokenTime()
        VoiceIntent.DATE -> spokenDate()
        else -> null
    }

    fun spokenTime(): String = "It's ${SimpleDateFormat("h:mm a", Locale.US).format(Date())}."

    fun spokenDate(): String = "Today is ${SimpleDateFormat("EEEE, MMMM d", Locale.US).format(Date())}."

    private val questionNoise = setOf(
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
            Awaiting.PLACE_NAME -> "a name for the place to save"
        },
        pendingDestination = pendingDestination,
        navigatingTo = if (isNavigating) "a destination" else null,
        screen = if (isNavigating) "navigation" else "home"
    )

    private fun AssistantAction.toIntent(): VoiceIntent = when (this) {
        AssistantAction.NAVIGATE -> VoiceIntent.NAVIGATE
        AssistantAction.CONFIRM_YES -> VoiceIntent.CONFIRM_YES
        AssistantAction.CONFIRM_NO -> VoiceIntent.CONFIRM_NO
        AssistantAction.STOP_NAVIGATION -> VoiceIntent.STOP_NAVIGATION
        AssistantAction.HOME -> VoiceIntent.HOME
        AssistantAction.WHATS_AROUND_ME -> VoiceIntent.WHATS_AROUND_ME
        AssistantAction.ASK -> VoiceIntent.ASK
        AssistantAction.SETTINGS -> VoiceIntent.SETTINGS
        AssistantAction.REPEAT -> VoiceIntent.REPEAT_MENU
        AssistantAction.UNKNOWN -> VoiceIntent.UNKNOWN
    }
}
