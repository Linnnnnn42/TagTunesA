package io.github.linnnnnn42.tagtunesa.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.domain.ZenProgress
import io.github.linnnnnn42.tagtunesa.domain.ZenWall
import io.github.linnnnnn42.tagtunesa.playback.ZenState
import kotlinx.coroutines.delay

/*
 * The running Zen page's styles that draw a picture of the phase. Each is a composable taking the
 * phase's progress (0 to 1) and kind, and nothing else that changes with time: the same progress
 * draws the same picture. [rememberZenProgress] gives the progress.
 */

/**
 * How many redraws a phase gets at most, whatever its length: enough for any style's units to
 * deepen smoothly, never more often than about a frame nor less than once a second (see
 * [ZenProgress.tickMs]).
 */
private const val PROGRESS_STEPS = 8_192

/**
 * The progress of a session's phase, from 0 to 1, moving on while the phase runs and the app is on
 * screen; it stands still while paused and between phases.
 */
@Composable
internal fun rememberZenProgress(state: ZenState): Float {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state, lifecycle) {
        now = SystemClock.elapsedRealtime()
        if (state.paused || state.ending || state.changing) return@LaunchedEffect
        val tick = ZenProgress.tickMs(state.phaseMs, PROGRESS_STEPS)
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = SystemClock.elapsedRealtime()
                val left = state.remainingAt(now)
                if (left <= 0L) break
                // On the next step of the phase.
                delay(tick - (state.phaseMs - left) % tick)
            }
        }
    }
    return ZenProgress.of(state.phaseMs, state.remainingAt(now))
}

/**
 * The colour a style fills with in a phase of [kind]: the theme's own in focus, its third colour
 * in a rest, so the two look apart in light and dark alike.
 */
@Composable
internal fun zenStyleColor(kind: ZenPhaseKind): Color =
    if (kind == ZenPhaseKind.Focus) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary

/** The colour of what is still to fill: a faint tone of the page. */
@Composable
internal fun zenStyleEmptyColor(): Color = MaterialTheme.colorScheme.surfaceContainerHighest

private val WALL_MIN_CELL = 10.dp
private val WALL_MAX_CELL = 16.dp
private val WALL_GAP = 4.dp

/** A square's corners, as a share of its side. */
private const val WALL_CORNER = 0.2f

/**
 * The contribution wall: seven rows of small rounded squares, as many columns as the width takes,
 * filled down each column and then the next to the right. Squares already filled are the phase's
 * colour, the one filling deepens to it, the rest are faint; the wall is full as the phase ends.
 */
@Composable
internal fun ZenWallStyle(progress: Float, kind: ZenPhaseKind, modifier: Modifier = Modifier) {
    val full = zenStyleColor(kind)
    val empty = zenStyleEmptyColor()
    val description = stringResource(R.string.zen_wall_description)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val layout = with(density) {
            ZenWall.layout(
                width = constraints.maxWidth.toFloat(),
                height = constraints.maxHeight.toFloat(),
                minCell = WALL_MIN_CELL.toPx(),
                maxCell = WALL_MAX_CELL.toPx(),
                gap = WALL_GAP.roundToPx().toFloat(),
            )
        }
        val cells = layout.cells
        Canvas(
            Modifier
                .size(with(density) { layout.width.toDp() }, with(density) { layout.height.toDp() })
                .semantics {
                    contentDescription = description
                    // In whole percent: a screen reader needn't hear of every redraw.
                    progressBarRangeInfo = ProgressBarRangeInfo((progress * 100).toInt() / 100f, 0f..1f)
                },
        ) {
            val step = layout.cell + layout.gap
            val corner = CornerRadius(layout.cell * WALL_CORNER)
            val cellSize = Size(layout.cell, layout.cell)
            for (index in 0 until cells) {
                val (column, row) = ZenWall.place(index)
                val fill = ZenProgress.unitFill(progress, cells, index)
                drawRoundRect(
                    color = if (fill >= 1f) full else if (fill <= 0f) empty else lerp(empty, full, fill),
                    topLeft = Offset(column * step, row * step),
                    size = cellSize,
                    cornerRadius = corner,
                )
            }
        }
    }
}
