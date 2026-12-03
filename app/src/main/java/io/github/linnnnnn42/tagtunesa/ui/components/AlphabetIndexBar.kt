package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import kotlin.math.exp
import kotlin.math.roundToInt

/** How far the letter under the finger moves out to the left. */
private val BulgeWidth = 44.dp
private val BarWidth = 28.dp
private val BubbleSize = 60.dp
private val MaxLetterHeight = 20.dp

/**
 * A column of letters along the edge to jump through a sorted list. Pressing it bends the
 * letters near the finger out to the left in an arc, with a bubble showing the letter under the
 * finger; sliding along it jumps on each letter, with a tick. Letters without entries
 * ([available]) are dimmed but still go to the next entry. Entries of [icons] are drawn as
 * that icon instead of their text, like a star for favorites.
 *
 * The finger's position is read while drawing only, so sliding recomposes once per letter.
 */
@Composable
fun AlphabetIndexBar(
    letters: List<String>,
    available: Set<String>,
    onLetter: (String) -> Unit,
    description: String,
    actionLabel: (String) -> String,
    modifier: Modifier = Modifier,
    icons: Map<String, ImageVector> = emptyMap(),
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val currentOnLetter by rememberUpdatedState(onLetter)
    // Finger position along the bar, in px; how far the arc is out (0 = flat, 1 = pressed).
    var touchY by remember { mutableFloatStateOf(0f) }
    val press = remember { Animatable(0f) }
    var selected by remember { mutableStateOf<String?>(null) }
    // Stays after the finger lifts, so the bubble fades out with the arc.
    var bubbleLetter by remember { mutableStateOf<String?>(null) }

    BoxWithConstraints(modifier.width(BarWidth)) {
        val letterHeight = minOf(MaxLetterHeight, maxHeight / letters.size)
        val letterPx = with(density) { letterHeight.toPx() }
        val barHeight = letterHeight * letters.size
        val bulgePx = with(density) { BulgeWidth.toPx() }
        // Letters within about four of the finger bend out.
        val spread = letterPx * 3.2f

        fun letterAt(y: Float) = letters[(y / letterPx).toInt().coerceIn(0, letters.lastIndex)]
        fun select(y: Float) {
            touchY = y.coerceIn(0f, letterPx * letters.size - 1f)
            val letter = letterAt(touchY)
            if (letter != selected) {
                selected = letter
                bubbleLetter = letter
                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                currentOnLetter(letter)
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .height(barHeight)
                .fillMaxWidth()
                .semantics {
                    contentDescription = description
                    customActions = letters.filter { it in available }.map { letter ->
                        CustomAccessibilityAction(actionLabel(letter)) {
                            currentOnLetter(letter)
                            true
                        }
                    }
                }
                .pointerInput(letters) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        scope.launch { press.animateTo(1f, tween(120)) }
                        select(down.position.y)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                            select(change.position.y)
                        }
                        selected = null
                        scope.launch {
                            press.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
                        }
                    }
                },
        ) {
            letters.forEachIndexed { index, letter ->
                val enabled = letter in available
                val isSelected = letter == selected
                val color = when {
                    isSelected -> MaterialTheme.colorScheme.primary
                    enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(letterHeight)
                        .fillMaxWidth()
                        .graphicsLayer {
                            val center = (index + 0.5f) * letterPx
                            val distance = (center - touchY) / spread
                            val bend = exp(-distance * distance) * press.value
                            translationX = -bulgePx * bend
                            val scale = 1f + 0.35f * bend
                            scaleX = scale
                            scaleY = scale
                        },
                ) {
                    val icon = icons[letter]
                    if (icon != null) {
                        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(letterHeight * 0.7f))
                    } else {
                        Text(
                            text = letter,
                            textAlign = TextAlign.Center,
                            fontSize = (letterHeight.value * 0.62f).sp,
                            lineHeight = (letterHeight.value * 0.62f).sp,
                            fontWeight = if (isSelected) FontWeight.Black else FontWeight.Bold,
                            color = color,
                        )
                    }
                }
            }
        }

        // The bubble, beside the arc at the finger.
        bubbleLetter?.let { letter ->
            val bubblePx = with(density) { BubbleSize.toPx() }
            val top = (maxHeight - barHeight) / 2
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .zIndex(1f)
                    .offset {
                        IntOffset(
                            x = (-bulgePx - bubblePx - 12.dp.toPx()).roundToInt(),
                            y = (top.toPx() + touchY - bubblePx / 2).roundToInt(),
                        )
                    }
                    .size(BubbleSize)
                    .graphicsLayer {
                        alpha = press.value
                        scaleX = 0.6f + 0.4f * press.value
                        scaleY = scaleX
                    }
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
            ) {
                val icon = icons[letter]
                if (icon != null) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(30.dp))
                } else {
                    Text(
                        text = letter,
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
