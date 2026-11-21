package io.github.shikhasp.netra.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long the user has to hold before the microphone opens. */
private const val HOLD_MS = 500L

/**
 * "Hold anywhere on the screen to talk."
 *
 * Holding still for [HOLD_MS] calls [onHoldStart]; lifting the finger calls
 * [onHoldEnd]. Moving past the touch slop first counts as a scroll or a drag,
 * not a hold. Once a hold has started the touch is consumed, so the button
 * under the finger isn't tapped as well.
 *
 * Leave it off under TalkBack: touch exploration takes the touches before the
 * app sees them, so the gesture could never fire.
 *
 * The callbacks are captured once, so they should not change between
 * recompositions (method references on a long-lived object are fine).
 */
fun Modifier.holdToTalk(
    enabled: Boolean,
    scope: CoroutineScope,
    onHoldStart: () -> Unit,
    onHoldEnd: () -> Unit,
): Modifier = if (!enabled) {
    this
} else {
    pointerInput(Unit) {
        awaitEachGesture {
            // The Initial pass sees touches before the buttons underneath.
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var holding = false
            val hold = scope.launch {
                delay(HOLD_MS)
                holding = true
                onHoldStart()
            }
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (holding) {
                    event.changes.forEach { it.consume() }
                } else if (event.changes.any { (it.position - down.position).getDistance() > viewConfiguration.touchSlop }) {
                    hold.cancel()
                }
                if (event.changes.all { !it.pressed }) {
                    hold.cancel()
                    if (holding) onHoldEnd()
                    break
                }
            }
        }
    }
}
