package io.github.linnnnnn42.tagtunesa.ui.components

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val IDLE_MS = 3_000L
private const val FADE_OUT_MS = 600
private const val FADE_IN_MS = 150

/**
 * Something that fades away when left alone, like the full player's page lines: it shows when it
 * first appears and on every touch, and fades out [IDLE_MS] after the last finger lifts. Touches
 * come from [idleFadeTouches] on the area that counts; draw with [alpha].
 */
@Stable
internal class IdleFade {
    val alpha: Animatable<Float, AnimationVector1D> = Animatable(1f)

    /**
     * Whether the touch going on began while hidden (or all but): such a tap only brings it back,
     * so a control under it should ignore that tap.
     */
    var pressedWhileHidden = false
        private set

    private var held = false
    private val touches = Channel<Unit>(Channel.CONFLATED)

    internal fun onTouch(pressed: Boolean, newPress: Boolean) {
        if (newPress) pressedWhileHidden = alpha.value < 0.5f
        held = pressed
        touches.trySend(Unit)
    }

    /** Shows it again and restarts the wait, as a touch would, for something that comes back without one. */
    internal fun wake() {
        touches.trySend(Unit)
    }

    internal suspend fun run(alwaysShown: Boolean): Unit = coroutineScope {
        pressedWhileHidden = false
        alpha.snapTo(1f)
        if (alwaysShown) return@coroutineScope
        while (true) {
            // A finger resting on the screen keeps it shown; the wait starts when it lifts.
            val touched = if (held) touches.receive() else withTimeoutOrNull(IDLE_MS) { touches.receive() }
            if (touched == null) {
                launch { alpha.animateTo(0f, tween(FADE_OUT_MS)) }
                touches.receive()
            }
            if (alpha.targetValue != 1f) launch { alpha.animateTo(1f, tween(FADE_IN_MS)) }
        }
    }
}

/** An [IdleFade] that never fades while [alwaysShown], restarting shown whenever that changes. */
@Composable
internal fun rememberIdleFade(alwaysShown: Boolean): IdleFade {
    val fade = remember { IdleFade() }
    LaunchedEffect(fade, alwaysShown) { fade.run(alwaysShown) }
    return fade
}

/**
 * Counts every touch on this area (taps, drags, scrolls, whatever is under the finger) as a touch
 * for [fade]. It only watches, on the way down to the children, and consumes nothing, so the
 * gestures in the area work as before.
 */
internal fun Modifier.idleFadeTouches(fade: IdleFade): Modifier = pointerInput(fade) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val pressed = event.changes.any { it.pressed }
            if (pressed || event.changes.any { it.previousPressed } || event.type == PointerEventType.Scroll) {
                // Seen here first, before the control under the finger: a tap that brings it back
                // is known as such by the time that control takes it.
                fade.onTouch(pressed, newPress = event.changes.any { it.changedToDownIgnoreConsumed() })
            }
        }
    }
}

/** Whether a screen reader explores the screen by touch (TalkBack and the like). */
@Composable
internal fun rememberTouchExplorationEnabled(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var enabled by remember(manager) { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { enabled = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        enabled = manager?.isTouchExplorationEnabled == true
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return enabled
}
