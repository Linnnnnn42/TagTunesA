package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

private val StackStep = 16.dp
private val CoverShape = RoundedCornerShape(8.dp)
private const val ROTATE_MS = 3_200L
private const val ANIM_MS = 650

/** Opacity of the covers by depth: the front one is opaque, the ones behind fade out. */
private val SlotAlpha = floatArrayOf(1f, 0.55f, 0.28f)

/**
 * Up to three covers fanned out to the left: the front one is opaque, the ones behind it are
 * smaller and see-through. Every few seconds the front cover slides to the back and fades while
 * the next one comes forward, so all of them get shown in turn.
 *
 * [phaseMs] offsets the first rotation so that neighbouring stacks don't all move at once.
 * While [paused] returns true (e.g. while the list scrolls) the stack holds still; it is read
 * from a snapshot, so pausing doesn't recompose the rows. The covers are decorative; the row
 * describes the tag.
 *
 * Kept light because a list shows many stacks at once: one animated value drives all covers,
 * and their position, opacity and scale are only computed while drawing.
 */
@Composable
fun CoverStack(
    covers: List<String>,
    modifier: Modifier = Modifier,
    coverSize: Dp = 40.dp,
    phaseMs: Long = 0,
    paused: () -> Boolean = { false },
) {
    if (covers.isEmpty()) return
    val count = covers.size
    var rotation by remember(covers) { mutableIntStateOf(0) }
    // 0 → 1 while the covers move from their previous slots to the current ones.
    val progress = remember(covers) { Animatable(1f) }
    val currentPaused by rememberUpdatedState(paused)
    LaunchedEffect(covers) {
        if (count < 2) return@LaunchedEffect
        delay(ROTATE_MS + phaseMs)
        while (true) {
            // Hold still while paused; resume after a short rest, not with a jump.
            if (currentPaused()) {
                snapshotFlow { currentPaused() }.first { !it }
                delay(ROTATE_MS / 2)
                continue
            }
            rotation++
            progress.snapTo(0f)
            progress.animateTo(1f, tween(ANIM_MS))
            delay(ROTATE_MS - ANIM_MS)
        }
    }

    Box(
        modifier = modifier
            .width(coverSize + StackStep * (count - 1))
            .height(coverSize),
    ) {
        covers.forEachIndexed { index, path ->
            // Slot 0 is the front (rightmost) cover, higher slots sit further back.
            val slot = Math.floorMod(index - rotation, count)
            val previousSlot = Math.floorMod(index - rotation + 1, count)
            key(path) {
                CoverArt(
                    path = path,
                    corner = 8.dp,
                    decorative = true,
                    modifier = Modifier
                        .zIndex((count - slot).toFloat())
                        .graphicsLayer {
                            val depth = lerp(previousSlot.toFloat(), slot.toFloat(), progress.value)
                            translationX = (StackStep * (count - 1)).toPx() - StackStep.toPx() * depth
                            alpha = alphaAt(depth)
                            scaleX = 1f - 0.1f * depth
                            scaleY = scaleX
                            shape = CoverShape
                            shadowElevation = if (slot == 0) 3.dp.toPx() else 0f
                        }
                        .size(coverSize),
                )
            }
        }
    }
}

/** Opacity at a (fractional) depth, interpolated between the slots' opacities. */
private fun alphaAt(depth: Float): Float {
    val low = depth.toInt().coerceIn(0, SlotAlpha.lastIndex)
    val high = (low + 1).coerceAtMost(SlotAlpha.lastIndex)
    return lerp(SlotAlpha[low], SlotAlpha[high], depth - low)
}
