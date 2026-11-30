package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

private val StackStep = 16.dp
private const val ROTATE_MS = 3_200L
private const val ANIM_MS = 650

/**
 * Up to three covers fanned out to the left: the front one is opaque, the ones behind it are
 * smaller and see-through. Every few seconds the front cover slides to the back and fades while
 * the next one comes forward, so all of them get shown in turn.
 *
 * [phaseMs] offsets the first rotation so that neighbouring stacks don't all move at once.
 * While [paused] returns true (e.g. while the list scrolls) the stack holds still; it is read
 * from a snapshot, so pausing doesn't recompose the rows. The covers are decorative; the row
 * describes the tag.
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
    val currentPaused by rememberUpdatedState(paused)
    LaunchedEffect(covers) {
        if (count < 2) return@LaunchedEffect
        delay(ROTATE_MS + phaseMs)
        while (true) {
            // Hold still while paused; resume with a full pause after, not with a jump.
            if (currentPaused()) {
                snapshotFlow { currentPaused() }.first { !it }
                delay(ROTATE_MS / 2)
                continue
            }
            rotation++
            delay(ROTATE_MS)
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
            key(path) {
                val x by animateDpAsState(
                    targetValue = StackStep * (count - 1 - slot),
                    animationSpec = tween(ANIM_MS),
                    label = "coverX",
                )
                val alpha by animateFloatAsState(
                    targetValue = when (slot) {
                        0 -> 1f
                        1 -> 0.55f
                        else -> 0.28f
                    },
                    animationSpec = tween(ANIM_MS),
                    label = "coverAlpha",
                )
                val scale by animateFloatAsState(
                    targetValue = 1f - 0.1f * slot,
                    animationSpec = tween(ANIM_MS),
                    label = "coverScale",
                )
                CoverArt(
                    path = path,
                    corner = 8.dp,
                    decorative = true,
                    modifier = Modifier
                        .zIndex((count - slot).toFloat())
                        .offset { IntOffset(x.roundToPx(), 0) }
                        .graphicsLayer {
                            this.alpha = alpha
                            scaleX = scale
                            scaleY = scale
                        }
                        .then(if (slot == 0) Modifier.shadow(3.dp, RoundedCornerShape(8.dp)) else Modifier)
                        .size(coverSize),
                )
            }
        }
    }
}
