package io.github.shikhasp.netra.feature.assistant

import android.content.Context
import android.util.Log
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.InputData
import com.google.ai.edge.litertlm.ResponseCallback
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.SessionConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

private const val TAG = "FunctionGemmaManager"

/** Everything the assistant is allowed to make the app do. */
enum class AssistantAction {
    /** Start (or switch to) navigation. [AssistantReply.destination] holds the place. */
    NAVIGATE,

    /** User confirmed the pending destination. */
    CONFIRM_YES,

    /** User rejected the pending destination — ask again. */
    CONFIRM_NO,

    /** Abort the running route. */
    STOP_NAVIGATION,

    /** Go back to the main menu. */
    HOME,

    WHATS_AROUND_ME,

    /** A general question — [AssistantReply.question] holds it. */
    ASK,

    SETTINGS,

    /** Re-read the main menu. */
    REPEAT,

    /** Nothing actionable; just speak [AssistantReply.speak] back. */
    UNKNOWN
}

/**
 * What the model decided to do, plus an optional sentence to read aloud.
 * [speak] lets the model phrase its own acknowledgement instead of the app
 * always falling back to a canned string.
 */
data class AssistantReply(
    val action: AssistantAction,
    val destination: String? = null,
    val question: String? = null,
    val speak: String? = null,
    /** True when the reply is an error stand-in rather than a real interpretation. */
    val isFailure: Boolean = false,
    /** Technical cause, shown on screen so a failure can be reported precisely. */
    val detail: String? = null
)

/**
 * A snapshot of what the app is doing right now. Handed to the model on every
 * turn so it can interpret short replies like "yes", "no" or "that one".
 */
data class ConversationContext(
    /** "home", "navigation", "around_me" or "settings" */
    val screen: String = "home",
    /** "nothing", "destination", "confirm_destination" or "question" */
    val awaiting: String = "nothing",
    /** Destination waiting for a yes/no, if any. */
    val pendingDestination: String? = null,
    /** Destination of the route currently being walked, if any. */
    val navigatingTo: String? = null,
    /** Roughly where the user is, for disambiguating nearby place names. */
    val nearbyPlace: String? = null
)

/** One user/assistant exchange kept in the rolling transcript. */
private data class Turn(val user: String, val assistant: String)

/** A parsed `<start_function_call>call:NAME{...}<end_function_call>` block. */
data class FunctionCall(val name: String, val arguments: Map<String, String>)

/**
 * Fully offline replacement for the old Gemini REST manager.
 *
 * Runs the FunctionGemma 270M function-calling model locally through
 * LiteRT-LM engine (.litertlm bundle) for both command routing and free-form
 * questions, with deterministic rule-based fallbacks so the app never goes
 * silent even when the model weights are missing or the model fails.
 *
 * Model loading rules (user decision): look for the weights the developer
 * pushed to the device first (`context.filesDir`), and only fall back to
 * copying them out of `assets/models/llm/` when the developer placed them
 * there. Build scripts must never embed the gigabytes of weights.
 */
class FunctionGemmaManager(context: Context) {

    private val appContext = context.applicationContext

    /** True once the .litertlm engine has been loaded and initialized. */
    val isConfigured: Boolean
        get() = engineReady.get()

    private val history = ArrayDeque<Turn>()
    private val transcriptLock = Any()

    private var engine: Engine? = null
    private val engineReady = AtomicBoolean(false)

    private val initScope = CoroutineScope(Dispatchers.IO)
    private val initResult: Deferred<Boolean> = initScope.async { loadEngine() }

    // FunctionGemma is deterministic for a given input; static sampling stops
    // the small model from drifting into creative replies.
    private val sessionConfig = SessionConfig(
        SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0, seed = 0)
    )

    /**
     * Releases the 297 MB engine.
     *
     * [Engine] is AutoCloseable and was never closed, so every activity
     * recreation (a rotation, a theme change, a font-size change) leaked a
     * whole copy of the model.
     */
    fun shutdown() {
        initScope.cancel()
        try {
            engine?.close()
        } catch (t: Throwable) {
            Log.w(TAG, "Engine close failed", t)
        }
        engine = null
        engineReady.set(false)
    }

    /** Wipes the conversation. Called when the user returns to the home screen. */
    fun resetConversation() {
        synchronized(transcriptLock) {
            history.clear()
        }
        Log.d(TAG, "Conversation reset")
    }

    /** Lets the app record something it said on its own, so the model stays in sync. */
    fun noteAssistantSaid(text: String) = remember(user = "(no speech)", assistant = text)

    private fun remember(user: String, assistant: String) {
        synchronized(transcriptLock) {
            history.addLast(Turn(user, assistant))
            while (history.size > MAX_TURNS) history.removeFirst()
        }
    }

    private fun transcript(): String = synchronized(transcriptLock) {
        if (history.isEmpty()) "(this is the first thing the user has said)"
        else history.joinToString("\n") { "User: ${it.user}\nNetra: ${it.assistant}" }
    }

    private fun nowString(): String =
        SimpleDateFormat("EEEE, MMMM d, yyyy, h:mm a", Locale.US).format(Date())

    // ── Model loading ─────────────────────────────────────────────────────────

    private fun loadEngine(): Boolean {
        if (engine != null) return true

        val modelPath = locateModel() ?: run {
            Log.e(TAG, "No FunctionGemma .litertlm bundle found on device")
            return false
        }

        return try {
            val e = Engine(
                EngineConfig(
                    modelPath = modelPath.absolutePath,
                    cacheDir = appContext.cacheDir.absolutePath
                )
            )
            e.initialize()
            engine = e
            engineReady.set(true)
            Log.i(TAG, "FunctionGemma loaded: ${modelPath.name}")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to initialize the FunctionGemma engine", t)
            false
        }
    }

    /**
     * Locates the .litertlm bundle. Privileged path (adb push / Play-managed
     * download): any `.litertlm` file under `filesDir/models`. Developer path:
     * copied from `assets/models/llm/` if present. Files never live in the APK
     * by default, so release builds stay small.
     */
    private fun locateModel(): File? {
        val pushed = appContext.filesDir.resolve("models").listFiles()
            ?.firstOrNull { it.isFile && it.extension.equals("litertlm", ignoreCase = true) }
        if (pushed != null) {
            Log.i(TAG, "Using pushed LLM bundle ${pushed.name}")
            return pushed
        }

        return copyFromAssets()
    }

    private fun copyFromAssets(): File? {
        val assetManager = appContext.assets
        return try {
            val listing = assetManager.list("models/llm") ?: return null
            listing.firstOrNull { it.endsWith(".litertlm", ignoreCase = true) }
        } catch (e: Exception) {
            Log.w(TAG, "No models/llm assets present", e)
            null
        }?.let { name ->
            val dest = File(appContext.filesDir, "models").apply { mkdirs() }
            val target = File(dest, name)
            if (!target.exists()) {
                Log.i(TAG, "Copying $name out of assets to ${target.absolutePath}")
                assetManager.open("models/llm/$name").use { input ->
                    target.outputStream().use { input.copyTo(it) }
                }
            }
            target
        }
    }

    private suspend fun ensureReady(): Boolean = withContext(Dispatchers.IO) {
        initResult.await()
    }

    // ── Small-model optimized fallbacks (the app must never go silent) ───────

    /**
     * Shared router post-processing:
     * - model never loaded -> [missingReply] (isFailure = true, spoken cause)
     * - generation failed or emitted no usable call -> deterministic [ruleFallback]
     * - a usable call -> decoded into an [AssistantReply]
     */
    private suspend fun routerReply(
        missingReply: AssistantReply,
        userSpeech: String,
        ctx: ConversationContext,
        generation: suspend () -> String?
    ): AssistantReply {
        // The engine loads in the background at construction; wait for it so
        // the first spoken command is not mistaken for a missing model.
        ensureReady()
        if (!isConfigured) {
            remember(userSpeech, missingReply.speak.orEmpty())
            return missingReply
        }

        val raw = try {
            generation()
        } catch (t: Throwable) {
            Log.e(TAG, "LLM call failed; falling back", t)
            null
        }

        val reply = if (raw == null) {
            AssistantReply(AssistantAction.UNKNOWN)
        } else {
            val call = parseFunctionCalls(raw).firstOrNull()
            when {
                call == null -> {
                    Log.w(TAG, "No function call in model output: $raw")
                    AssistantReply(AssistantAction.UNKNOWN)
                }

                call.name == HANDLE_COMMAND -> replyFromHandleCommand(call.arguments)

                else -> {
                    Log.w(TAG, "Unexpected function call ${call.name}")
                    AssistantReply(AssistantAction.UNKNOWN)
                }
            }
        }

        remember(userSpeech, reply.speak ?: reply.action.name)
        Log.d(TAG, "interpret('$userSpeech') -> $reply")
        return reply
    }

    private fun replyFromHandleCommand(args: Map<String, String>): AssistantReply {
        val action = actionOf(args["action"] ?: "UNKNOWN")
        val destination = args["destination"]?.takeIf { it.isNotBlank() }
        val question = args["question"]?.takeIf { it.isNotBlank() }
        val speak = args["speak"]?.takeIf { it.isNotBlank() }

        return AssistantReply(action, destination, question, speak)
    }

    // ── Router ───────────────────────────────────────────────────────────────

    /**
     * Turns whatever the user just said into an [AssistantReply], using the
     * conversation so far plus [ctx] (which screen they are on, what the app
     * just asked them) to resolve short replies.
     */
    suspend fun interpret(userSpeech: String, ctx: ConversationContext): AssistantReply =
        withContext(Dispatchers.IO) {
            val prompt = buildRouterPrompt(userSpeech, ctx)
            val missing = AssistantReply(
                AssistantAction.UNKNOWN,
                speak = MODEL_MISSING_SPEECH,
                isFailure = true,
                detail = "model-unavailable"
            )
            routerReply(missing, userSpeech, ctx) { generate(prompt) }
        }

    private fun buildRouterPrompt(userSpeech: String, ctx: ConversationContext): String = buildString {
        append(START_OF_TURN).append("\ndeveloper\n")
        append("You are a model that can do function calling with the following functions")
        append(HANDLE_COMMAND_DECLARATION)
        append("\n").append(ROUTER_GUIDANCE).append("\n")
        append(END_OF_TURN).append("\n")
        append(START_OF_TURN).append("\nuser\n")
        append("Current date and time: ").append(nowString()).append("\n\n")
        append("APP STATE\n")
        append("- screen: ").append(ctx.screen).append("\n")
        append("- the app is waiting for: ").append(ctx.awaiting).append("\n")
        append("- destination awaiting yes/no: ").append(ctx.pendingDestination ?: "none").append("\n")
        append("- currently navigating to: ").append(ctx.navigatingTo ?: "nothing").append("\n")
        append("- user is near: ").append(ctx.nearbyPlace ?: "unknown").append("\n\n")
        append("CONVERSATION SO FAR\n")
        append(transcript())
        append("\n\nThe user just said: \"").append(userSpeech).append("\"\n")
        append(END_OF_TURN).append("\n")
        append(START_OF_TURN).append("\nmodel\n")
    }

    // ── Free-form question answering ────────────────────────────────────────

    /**
     * Answers a question via the answer_netra function call, carrying the
     * previous turns in the prompt so follow-ups such as "and tomorrow?" still
     * work. Falls back to deterministic responses because FunctionGemma's
     * bible is function calling, not general chat.
     */
    /**
     * The model's answer, or null when it produced none (model missing, failed,
     * or no usable function call) so the caller can try something better than
     * a canned apology.
     */
    suspend fun ask(question: String): String? = withContext(Dispatchers.IO) {
        val prompt = buildAnswerPrompt(question)
        val raw = try {
            if (ensureReady()) generate(prompt) else null
        } catch (t: Throwable) {
            Log.e(TAG, "LLM call failed; falling back", t)
            null
        }

        val answer = raw
            ?.let { parseFunctionCalls(it).firstOrNull { c -> c.name == ANSWER_NETRA } }
            ?.arguments?.get("response")
            ?.takeIf { it.isNotBlank() }

        answer?.let { remember(question, it) }
        answer
    }

    /** Records an answer that came from somewhere other than the model. */
    fun noteAnswer(question: String, answer: String) = remember(question, answer)

    private fun buildAnswerPrompt(question: String): String = buildString {
        append(START_OF_TURN).append("\ndeveloper\n")
        append("You are a model that can do function calling with the following functions")
        append(ANSWER_NETRA_DECLARATION)
        append("\n").append(ASSISTANT_GUIDANCE).append("\n")
        append(END_OF_TURN).append("\n")
        append(START_OF_TURN).append("\nuser\n")
        append("[Current date and time: ").append(nowString()).append("]\n\n")
        append(transcript())
        append("\n\nThe user asks: \"").append(question).append("\"\n")
        append(END_OF_TURN).append("\n")
        append(START_OF_TURN).append("\nmodel\n")
    }

    // ── LiteRT-LM generate ────────────────────────────────────────────────────

    /**
     * Runs one greedy generation and streams the whole output back.
     * Returns null on any engine failure so callers can use fallbacks.
     */
    private suspend fun generate(prompt: String): String? = withContext(Dispatchers.IO) {
        if (!ensureReady()) {
            Log.w(TAG, "generate() called before the engine was ready")
            return@withContext null
        }
        val e = engine ?: return@withContext null

        val output = StringBuilder()
        try {
            val session = e.createSession(sessionConfig)
            try {
                suspendCancellableCoroutine<Unit> { cont ->
                    cont.invokeOnCancellation {
                        try {
                            session.cancelProcess()
                        } catch (t: Throwable) {
                            Log.w(TAG, "cancelProcess failed", t)
                        }
                    }
                    session.generateContentStream(
                        listOf(InputData.Text(prompt)),
                        object : ResponseCallback {
                            override fun onNext(response: String) {
                                output.append(response)
                            }

                            override fun onDone() {
                                if (cont.isActive) cont.resume(Unit)
                            }

                            override fun onError(throwable: Throwable) {
                                if (cont.isActive) cont.resume(Unit)
                            }
                        }
                    )
                }
            } finally {
                try {
                    session.close()
                } catch (t: Throwable) {
                    Log.w(TAG, "session.close() failed: ${t.message}")
                }
            }
            val text = output.toString().trim()
            if (text.isEmpty()) {
                Log.w(TAG, "generate() produced empty output")
                null
            } else {
                text
            }
        } catch (t: Throwable) {
            Log.e(TAG, "generate() failed", t)
            null
        }
    }

    private companion object {
        const val MAX_TURNS = 4

        // FunctionGemma 270M requires this exact developer turn wording, then
        // the special-token-wrapped function declarations. Everything below is
        // plain text instruction and is read greedily.
        const val TOKEN_BOS = "<bos>"
        const val START_OF_TURN = "<start_of_turn>"
        const val END_OF_TURN = "<end_of_turn>"

        const val HANDLE_COMMAND = "handle_command"
        const val ANSWER_NETRA = "answer_netra"

        const val MODEL_MISSING_SPEECH =
            "Netra's offline language model isn't installed yet. Please add the " +
                    "FunctionGemma model file to the device."

        val ROUTER_GUIDANCE = """
            Route the user's utterance to an app action by calling handle_command once.
            You are Netra, a voice-only assistant for blind users in Nepal; speech input
            is imperfect, so fix misheard words sensibly.

            Actions:
            - NAVIGATE: user wants directions somewhere. Put the cleaned place name in destination.
            - CONFIRM_YES: user agreed to the destination the app is asking about.
            - CONFIRM_NO: user rejected it and wants a different place.
            - STOP_NAVIGATION: stop or cancel the route that is running.
            - HOME: go back to the main menu / home page / start over.
            - WHATS_AROUND_ME: describe surroundings or what is in front of them.
            - ASK: any other question. Put a cleaned-up version in question, speak may be empty.
            - SETTINGS: open settings.
            - REPEAT: repeat the menu or the last thing said.
            - UNKNOWN: genuinely unintelligible; ask them to repeat in speak.

            speak is read aloud by text-to-speech: one short plain sentence, no punctuation
            marks, no markdown and no emoji.

            Use the APP STATE:
            - awaiting confirm_destination: bare "yes", "yeah", "okay", "start" is CONFIRM_YES;
              "no", "nope", "wrong" is CONFIRM_NO; naming a DIFFERENT place is NAVIGATE with
              that new place. "go back" or "main menu" is always HOME.
            - awaiting destination: almost any utterance is the place name, so NAVIGATE with it.
            - screen navigation, route running: "stop", "cancel", "end navigation" is STOP_NAVIGATION.

            Destination rules: drop filler like "take me to"; fix common mishearings
            ("tamil"/"thamal" -> Thamel, "durbar mark" -> Durbar Marg, "banes war" -> Baneshwor,
            "rathna park" -> Ratnapark, "swayam bhu" -> Swayambhunath, "boudha nath" -> Boudhanath,
            "new road" -> New Road); for generic places like "the nearest hospital" keep the
            generic phrase; destination is only ever set for NAVIGATE.

            Examples:
            The user just said: "take me to tamil" -> call handle_command with
            action NAVIGATE, destination Thamel, speak "Thamel."
            The user just said: "yes please" (awaiting confirm_destination) -> CONFIRM_YES,
            speak "Starting navigation."
            The user just said: "what is in front of me" -> WHATS_AROUND_ME,
            speak "Let me look around you."
            The user just said: "what time is it" -> ASK, question "What time is it?", speak "".
        """.trimIndent()

        val ASSISTANT_GUIDANCE = """
            You are Netra, a voice assistant for blind and visually impaired people.
            Answer the user's question by calling answer_netra with a response that will
            be spoken aloud, so: plain text only, no markdown and no emoji; one to four
            short sentences; say numbers and times naturally ("three PM" not "15:00").
            The app prefixes the current date and time, use that for time questions.
            You have no live weather or traffic data: say that honestly instead of inventing
            a forecast. If the user mentions danger or injury, tell them to call emergency
            services (100) first, then give calm safety guidance. Never answer with plain
            text outside a function call.
        """.trimIndent()

        // Declarations follow the documented FunctionGemma format exactly:
        // literal "You are a model that can do function calling..." line, then
        // <start_function_declaration>declaration:NAME{json}<end_function_declaration>.
        const val HANDLE_COMMAND_DECLARATION =
            "<start_function_declaration>declaration:handle_command{" +
                "description:<escape>Route the user's utterance to one app action.<escape>," +
                "parameters:{properties:{" +
                "action:{description:<escape>NAVIGATE, CONFIRM_YES, CONFIRM_NO, STOP_NAVIGATION, HOME, WHATS_AROUND_ME, ASK, SETTINGS, REPEAT or UNKNOWN.<escape>,type:<escape>STRING<escape>}," +
                "destination:{description:<escape>The cleaned place name for NAVIGATE, otherwise empty.<escape>,type:<escape>STRING<escape>}," +
                "question:{description:<escape>The cleaned question text for ASK, otherwise empty.<escape>,type:<escape>STRING<escape>}," +
                "speak:{description:<escape>One short plain sentence to read aloud.<escape>,type:<escape>STRING<escape>}" +
                "},required:[<escape>action<escape>],type:<escape>OBJECT<escape>}}" +
                "<end_function_declaration>"

        const val ANSWER_NETRA_DECLARATION =
            "<start_function_declaration>declaration:answer_netra{" +
                "description:<escape>Answer a general knowledge question in short spoken form.<escape>," +
                "parameters:{properties:{" +
                "response:{description:<escape>The complete spoken answer, one to four short plain sentences with no markdown or emoji.<escape>,type:<escape>STRING<escape>}" +
                "},required:[<escape>response<escape>],type:<escape>OBJECT<escape>}}" +
                "<end_function_declaration>"
    }
}

// ── Pure helper functions (unit-testable on the JVM, no Android state) ─────

/** Parses every function call a generation emitted, in order. */
internal fun parseFunctionCalls(raw: String): List<FunctionCall> {
    val calls = mutableListOf<FunctionCall>()
    CALL_PATTERN.findAll(raw).forEach { m ->
        val name = m.groupValues[1]
        val args = PARAM_PATTERN.findAll(m.groupValues[2]).associate { p ->
            val escaped = p.groupValues[3]
            p.groupValues[1] to escaped.ifEmpty { p.groupValues[4] }
        }
        calls.add(FunctionCall(name, args))
    }
    return calls
}

internal fun actionOf(value: String) = when (value.trim().uppercase(Locale.ROOT)) {
    "NAVIGATE" -> AssistantAction.NAVIGATE
    "CONFIRM_YES", "YES" -> AssistantAction.CONFIRM_YES
    "CONFIRM_NO", "NO" -> AssistantAction.CONFIRM_NO
    "STOP_NAVIGATION", "STOP" -> AssistantAction.STOP_NAVIGATION
    "HOME", "MAIN_MENU" -> AssistantAction.HOME
    "WHATS_AROUND_ME", "AROUND_ME" -> AssistantAction.WHATS_AROUND_ME
    "ASK", "ASK_NETRA" -> AssistantAction.ASK
    "SETTINGS" -> AssistantAction.SETTINGS
    "REPEAT" -> AssistantAction.REPEAT
    else -> AssistantAction.UNKNOWN
}

/** Deterministic spoken answers, used when the on-device model is unavailable. */
internal fun fallbackAnswer(question: String): String {
    val q = question.lowercase(Locale.ROOT)

    if (q.contains("time") && (q.contains("what") || q.contains("current") || q.contains("now"))) {
        return SimpleDateFormat("h:mm a", Locale.US).format(Date()).let { "It's $it." }
    }
    if (q.contains("date") || q.contains("day") || q.contains("today")) {
        return SimpleDateFormat("EEEE, MMMM d", Locale.US).format(Date()).let { "Today is $it." }
    }

    val words = q.split(Regex("[^a-z]+")).filter { it.isNotEmpty() }
    if (words.any { it in DANGER_WORDS }) {
        return "That sounds serious. Please call the emergency services on 100 right " +
                "now, and tell them where you are. Call 100 now, then I can help you " +
                "with what to do next."
    }
    if (words.any { it in WEATHER_WORDS }) {
        return "I don't have live weather data on this phone. Please check the weather " +
                "app on your phone or ask someone nearby."
    }

    return "Sorry, I couldn't find an answer to that. I'm best with questions like, " +
            "what is something, or who is someone, when the phone is online."
}

private val CALL_PATTERN = Regex(
    "<start_function_call>call:(\\w+)\\{(.*?)\\}<end_function_call>",
    RegexOption.DOT_MATCHES_ALL
)
private val PARAM_PATTERN = Regex("(\\w+):(<escape>(.*?)<escape>|([^,}]*))")

private val DANGER_WORDS = setOf(
    "danger", "dangerous", "emergency", "hurt", "injury", "injured", "bleeding", "fall", "fallen", "accident"
)
private val WEATHER_WORDS = setOf("weather", "temperature", "forecast", "rain", "sunny", "windy")
