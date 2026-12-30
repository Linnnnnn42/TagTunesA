package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** How far to the left a row has to be swiped to open something once it is let go. */
internal val SwipeOpenDistance = 72.dp

/** How much of the way the row still goes along with the finger from there on. */
private const val RESISTANCE = 0.25f

/**
 * A list row that opens something ([onOpen]) when it is swiped left far enough and let go there. A "⋯"
 * comes out behind it, which lights up as soon as that is far enough, with a short vibration. The row
 * always goes back to its place. Let go before, pulled back, or with the finger taken away by something
 * else, it opens nothing.
 *
 * Screen readers can't swipe like that and aren't told of the "⋯": give the row an action of its own.
 */
@Composable
internal fun SwipeToOpen(
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    /** Without it the row stays where it is. */
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val offset = remember { Animatable(0f) }
    var isFarEnough by remember { mutableStateOf(false) }
    val isAway by remember { derivedStateOf { offset.value != 0f } }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val open by rememberUpdatedState(onOpen)

    LaunchedEffect(enabled) {
        // Switched off in the middle of a swipe, whose end nothing hears of then.
        if (!enabled && offset.value != 0f) {
            isFarEnough = false
            offset.animateTo(0f)
        }
    }

    Box(
        modifier
            .fillMaxWidth()
            .pointerInput(haptics, enabled) {
                if (!enabled) return@pointerInput
                val distance = SwipeOpenDistance.toPx()
                // How far the finger has gone to the left, which the row doesn't quite follow.
                var swiped = 0f
                var hasVibrated = false

                fun letGo(opens: Boolean) {
                    isFarEnough = false
                    scope.launch { offset.animateTo(0f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)) }
                    if (opens) open()
                }

                // Not draggable(), which doesn't tell a finger that was lifted from one that was taken away.
                detectHorizontalDragGestures(
                    onDragStart = {
                        // Caught on its way back, the row goes on from there.
                        swiped = -offset.value
                        hasVibrated = false
                    },
                    onDragEnd = { letGo(opens = isFarEnough) },
                    onDragCancel = { letGo(opens = false) },
                ) { _, by ->
                    swiped = (swiped - by).coerceAtLeast(0f)
                    val shown = if (swiped <= distance) swiped else distance + (swiped - distance) * RESISTANCE
                    // Undispatched: the move lands at once, so a move still queued when the finger lifts
                    // can't cancel the way back and leave the row halfway.
                    scope.launch(start = CoroutineStart.UNDISPATCHED) { offset.snapTo(-shown) }
                    isFarEnough = swiped >= distance
                    // Once a swipe, however often the finger goes to and fro.
                    if (isFarEnough && !hasVibrated) {
                        hasVibrated = true
                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                    }
                }
            },
    ) {
        if (isAway) {
            val distance = with(LocalDensity.current) { SwipeOpenDistance.toPx() }
            MoreHint(
                isFarEnough,
                Modifier
                    .align(Alignment.CenterEnd)
                    .graphicsLayer { alpha = (-offset.value / distance).coerceIn(0f, 1f) },
            )
        }
        Box(Modifier.offset { IntOffset(offset.value.roundToInt(), 0) }) { content() }
    }
}

@Composable
private fun MoreHint(isLit: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(if (isLit) colors.primaryContainer else colors.surfaceContainerHigh, label = "hint")
    val tint by animateColorAsState(if (isLit) colors.onPrimaryContainer else colors.onSurfaceVariant, label = "hint icon")
    Box(
        modifier
            .padding(horizontal = 12.dp)
            .size(48.dp)
            .background(background, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.MoreHoriz, contentDescription = null, tint = tint)
    }
}
