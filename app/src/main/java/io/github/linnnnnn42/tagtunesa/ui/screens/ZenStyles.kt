package io.github.linnnnnn42.tagtunesa.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
 * phase's progress (0 to 1, read as it draws, so that a tick only redraws) and kind, and nothing
 * else that changes with time: the same progress draws the same picture. It tells how many units
 * it draws (squares, say), and [rememberZenProgress] moves the progress on often enough for them,
 * see [ZenProgress.tickMsForUnits].
 */

/**
 * The progress of a session's phase, from 0 to 1, moving on a step every [tickMs] while the phase
 * runs, the app is on screen and [running] (nothing covers the page); it stands still while paused
 * and between phases.
 */
@Composable
internal fun rememberZenProgress(state: ZenState, tickMs: Long, running: Boolean): State<Float> {
    val now = remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state, lifecycle, tickMs, running) {
        now.longValue = SystemClock.elapsedRealtime()
        if (!running || state.paused || state.ending || state.changing) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now.longValue = SystemClock.elapsedRealtime()
                val left = state.remainingAt(now.longValue)
                if (left <= 0L) break
                // On the next step of the phase.
                delay(tickMs - (state.phaseMs - left) % tickMs)
            }
        }
    }
    return remember(state) { derivedStateOf { ZenProgress.of(state.phaseMs, state.remainingAt(now.longValue)) } }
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
 * [onUnits] hears how many squares it has.
 */
@Composable
internal fun ZenWallStyle(
    progress: () -> Float,
    kind: ZenPhaseKind,
    onUnits: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val full = zenStyleColor(kind)
    val empty = zenStyleEmptyColor()
    val description = stringResource(R.string.zen_wall_description)
    // In whole percent: a screen reader needn't hear of every redraw, nor the wall recompose for it.
    val percent by remember(progress) { derivedStateOf { (progress() * 100).toInt() } }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val layout = remember(constraints, density) {
            with(density) {
                ZenWall.layout(
                    width = constraints.maxWidth.toFloat(),
                    height = constraints.maxHeight.toFloat(),
                    minCell = WALL_MIN_CELL.toPx(),
                    maxCell = WALL_MAX_CELL.toPx(),
                    gap = WALL_GAP.roundToPx().toFloat(),
                )
            }
        }
        val cells = layout.cells
        val currentOnUnits by rememberUpdatedState(onUnits)
        LaunchedEffect(cells) { currentOnUnits(cells) }
        val shownPercent = percent
        Canvas(
            Modifier
                .size(with(density) { layout.width.toDp() }, with(density) { layout.height.toDp() })
                .semantics {
                    contentDescription = description
                    progressBarRangeInfo = ProgressBarRangeInfo(shownPercent / 100f, 0f..1f)
                },
        ) {
            val shown = progress()
            val step = layout.cell + layout.gap
            val corner = CornerRadius(layout.cell * WALL_CORNER)
            val cellSize = Size(layout.cell, layout.cell)
            for (index in 0 until cells) {
                val (column, row) = ZenWall.place(index)
                val fill = ZenProgress.unitFill(shown, cells, index)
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
