package com.example.blindassist

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.blindassist.audio.FunctionGemmaManager
import com.example.blindassist.settings.Prefs
import com.example.blindassist.voice.Awaiting
import com.example.blindassist.voice.CommandProcessor
import com.example.blindassist.voice.RouterContext
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device latency for the command path. Run with:
 *   adb shell am instrument -w -e class com.example.blindassist.RouterLatencyBenchmark \
 *     com.example.blindassist.test/androidx.test.runner.AndroidJUnitRunner
 *
 * Do NOT run via `gradlew connectedAndroidTest`: that uninstalls the app
 * afterwards, which deletes the pushed model weights from filesDir.
 */
@RunWith(AndroidJUnit4::class)
class RouterLatencyBenchmark {

    @Test
    fun measureCommandLatency() {
        runBlocking {
            val ctx = InstrumentationRegistry.getInstrumentation().targetContext
            val llm = FunctionGemmaManager(ctx)
            val processor = CommandProcessor(llm, Prefs(ctx))

            val cases = listOf(
                "take me to thamel" to RouterContext(),
                "yes" to RouterContext(awaiting = Awaiting.CONFIRM_DESTINATION, pendingDestination = "Thamel"),
                "what is around me" to RouterContext(),
                "go home" to RouterContext(),
                "where am i" to RouterContext(isNavigating = true),
                "how much further" to RouterContext(isNavigating = true),
                "what time is it" to RouterContext(),
                "speak faster" to RouterContext(),
                "say that again" to RouterContext(),
                // Deliberately odd phrasing the rules should NOT match, so the
                // language-model fallback timing shows up too.
                "i would quite like to end up somewhere with momos" to RouterContext()
            )

            for ((utterance, context) in cases) {
                val start = System.currentTimeMillis()
                val routed = processor.process(listOf(utterance), context)
                val ms = System.currentTimeMillis() - start
                Log.e(
                    "BENCH",
                    "'%s' -> %s dest=%s in %dms (llm=%s)".format(
                        utterance, routed.intent, routed.destination, ms, processor.lastUsedModel
                    )
                )
            }
        }
    }
}
