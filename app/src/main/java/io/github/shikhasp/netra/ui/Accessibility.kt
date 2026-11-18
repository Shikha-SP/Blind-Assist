package io.github.shikhasp.netra.ui

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * True while a screen reader with touch exploration (TalkBack) is running.
 *
 * This has to change the interface, not just decorate it. With TalkBack on, the
 * system consumes touch events for exploration, so Netra's
 * "press and hold anywhere to talk" gesture never reaches the app at all — a
 * blind user with their phone set up the way blind users normally set it up
 * could not open the microphone. When this is true the UI offers a real
 * focusable button instead, and stops self-voicing things TalkBack will read.
 */
@Composable
fun rememberScreenReaderEnabled(): State<Boolean> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(isScreenReaderOn(context)) }

    DisposableEffect(context) {
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE)
                as? AccessibilityManager

        // Users turn TalkBack on and off with a shortcut mid-session, so this
        // cannot be read once at startup.
        val touchListener = AccessibilityManager.TouchExplorationStateChangeListener { enabled ->
            state.value = enabled
        }
        val stateListener = AccessibilityManager.AccessibilityStateChangeListener {
            state.value = isScreenReaderOn(context)
        }
        manager?.addTouchExplorationStateChangeListener(touchListener)
        manager?.addAccessibilityStateChangeListener(stateListener)

        onDispose {
            manager?.removeTouchExplorationStateChangeListener(touchListener)
            manager?.removeAccessibilityStateChangeListener(stateListener)
        }
    }
    return state
}

fun isScreenReaderOn(context: Context): Boolean {
    val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE)
            as? AccessibilityManager ?: return false
    return manager.isEnabled && manager.isTouchExplorationEnabled
}
