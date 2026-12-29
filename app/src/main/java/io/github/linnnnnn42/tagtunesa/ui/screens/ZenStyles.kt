package io.github.linnnnnn42.tagtunesa.ui.screens

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.domain.ZenContributions
import io.github.linnnnnn42.tagtunesa.domain.ZenPhase
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.domain.ZenProgress
import io.github.linnnnnn42.tagtunesa.domain.ZenProgressHold
import io.github.linnnnnn42.tagtunesa.domain.ZenWall
import io.github.linnnnnn42.tagtunesa.playback.ZenService
import io.github.linnnnnn42.tagtunesa.playback.ZenState
import kotlinx.coroutines.delay
import kotlin.math.ceil

/*
 * The running Zen page's styles that draw a picture of the phase. Each is a composable taking the
 * phase's progress (0 to 1, read as it draws, so that a tick only redraws) and kind, and nothing
 * else that changes with time: the same progress draws the same picture. It tells how many units
 * it draws (squares, say), and [rememberZenShown] moves the progress on often enough for them,
 * see [ZenProgress.tickMsForUnits].
 *
 * A style's page takes all it shows of the session from [rememberZenShown], its state included (the
 * kind, the round, the focus minutes, what screen readers hear), never from the session's own state:
 * that may be a phase ahead while the style still clears the one left.
 */

/**
 * The change from a phase to the next, or to the session's end, as a style shows it: the phase it
 * leaves, the progress it was left at, whether it clears for a next phase, the frame time it began
 * on screen (null until its first frame), and how far into it the last frame was.
 */
private class ZenChangeShown(val phase: ZenPhase, val from: Float, val clears: Boolean) {
    var start: Long? = null
    var elapsed = 0L

    /** Whether it is still filling the phase it leaves, at the system's animation [scale]. */
    fun filling(scale: Float): Boolean = elapsed < ZenProgress.changeMs(from, clears = false, scale = scale)
}

/** The last change a style showed, kept across the states of the change, and its catching up after one. */
private class ZenChangeSlot {
    var change: ZenChangeShown? = null
    var catchUp: ZenCatchUp? = null
}

/**
 * The styles on screen that fill with the phase, for the page to stay until they are full once the
 * session is over: with no bell and no music to end, it is over before they could fill. Each joins
 * by itself (see [rememberZenShown]).
 */
@Stable
internal class ZenFilling {
    private val styles = mutableStateListOf<State<Float>>()

    /** Whether one of them isn't full yet. */
    val unfinished: Boolean by derivedStateOf { styles.any { it.value < 1f } }

    fun join(progress: State<Float>) {
        styles += progress
    }

    fun leave(progress: State<Float>) {
        styles -= progress
    }
}

/** The page's [ZenFilling], if anyone waits for its styles. */
internal val LocalZenFilling = staticCompositionLocalOf<ZenFilling?> { null }

/**
 * Keeps a style on the phase it is leaving when the session is already in the next one: with no bell
 * and no music to fade between them, the session changes phase at once, before the style could fill
 * and clear. The session goes on meanwhile; the style then shows whatever phase it is in.
 */
internal class ZenLeaving {
    /** The state the style showed last, and whether the session was a phase ahead of it. */
    private var last: ZenState? = null
    private var behind = false

    /** The phase whose change was shown to its end, or given up: it is kept no longer. */
    private var gone by mutableStateOf<ZenPhase?>(null)

    /** Whether the style has just cleared a phase it kept, so the one it shows next begins empty. */
    var cleared = false

    /** What the style shows while the session is in [state]: that, or the phase left, changing. */
    fun shownFor(state: ZenState): ZenState {
        val left = last ?: return state
        // A change the session takes its time over (a bell, a fade) is shown as it goes.
        val keeps = left.phase != state.phase && (behind || !left.changing) &&
            // Not into the next session.
            (state.ending || !left.ending) && left.phase != gone
        if (!keeps) return state
        return left.copy(
            remainingMs = 0L,
            focusMs = state.focusMs,
            atElapsed = state.atElapsed,
            paused = false,
            changing = true,
            ending = state.ending,
        )
    }

    /** The style shows [shown] while the session is in [state]. */
    fun show(state: ZenState, shown: ZenState) {
        last = shown
        behind = shown.phase != state.phase
    }

    /** The change from [phase] has been shown to its end. */
    fun finish(phase: ZenPhase) {
        if (!behind || last?.phase != phase) return
        cleared = true
        gone = phase
    }

    /** Out of sight: the next look is at the session as it is. */
    fun forget() {
        if (behind) gone = last?.phase
        last = null
        behind = false
        cleared = false
    }
}

/** A style catching up with [phase], which was [gap] through when it began to show it, at [start]. */
private class ZenCatchUp(val phase: ZenPhase, val gap: Float, val start: Long, val lengthMs: Float)

/**
 * What a style shows of the session: its [state], maybe a phase behind the session's own, and the phase's [progress].
 * While that goes back to 0 for the next phase, [isClearing].
 */
internal class ZenShown(val state: ZenState, val progress: State<Float>, val isClearing: State<Boolean>)

/**
 * What a style of [units] units shows of a session in [state]: see [rememberZenProgress] for its
 * progress. The state to show is the session's, except when the session changes phase at once, with
 * no bell and no music to fade: then the phase left stays, its colour and all, until it has filled up
 * and cleared as in any other change, and the style goes over to the session's phase in one moment
 * (see [ZenLeaving]). That is skipped when the page is covered (not [running]) or off screen, and
 * with the system's animations off. It is looked at no less often than every [mostTickMs].
 */
@Composable
internal fun rememberZenShown(
    state: ZenState,
    units: Int,
    running: Boolean,
    mostTickMs: Long = ZenProgress.MAX_TICK_MS,
): ZenShown {
    val context = LocalContext.current
    val leaving = remember { ZenLeaving() }
    val shown = if (running && context.animationScale() > 0f) leaving.shownFor(state) else state
    SideEffect { leaving.show(state, shown) }
    LifecycleStartEffect(leaving) { onStopOrDispose { leaving.forget() } }
    val isClearing = remember { mutableStateOf(false) }
    return ZenShown(shown, rememberZenProgress(shown, units, running, mostTickMs, leaving, isClearing), isClearing)
}

/** The system's setting for how long animations take: 1 as designed, 0 for none. */
internal fun Context.animationScale(): Float =
    Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)

/**
 * The progress of a session's phase, from 0 to 1, for a style of [units] units: moving on while the
 * phase runs, the app is on screen and [running] (nothing covers the page), on every frame when a
 * unit fills in a few seconds and in steps too small to see otherwise (see [ZenProgress.everyFrame]),
 * and never back within a running phase (see [ZenProgressHold]). It stands still while paused.
 *
 * Between two phases the phase left fills up quickly if it was cut short and then clears down for
 * the next (see [ZenProgress.change]), so the next phase begins on an empty style in its own colour,
 * catching up smoothly if it had begun meanwhile ([leaving] hears when a phase has cleared). When
 * the session ends, early or not, the phase fills up the same way and stays full; a change of phase
 * under way then goes on filling, or fills up again from as far as it had cleared. It jumps instead
 * while covered, for a phase it wasn't showing, and with the system's animations off.
 */
@Composable
private fun rememberZenProgress(
    state: ZenState,
    units: Int,
    running: Boolean,
    mostTickMs: Long,
    leaving: ZenLeaving,
    isClearing: MutableState<Boolean>,
): State<Float> {
    val context = LocalContext.current
    val hold = remember { ZenProgressHold() }
    val shown = remember { mutableFloatStateOf(0f) }
    val changes = remember { ZenChangeSlot() }
    fun animationScale(): Float = context.animationScale()
    // An ending phase is over, however much of it is left.
    fun left(): Long = if (state.ending) 0L else state.remainingAt(SystemClock.elapsedRealtime())
    fun look(): Long {
        val left = left()
        val progress = ZenProgress.of(state.phaseMs, left)
        val now = SystemClock.elapsedRealtime()
        if (leaving.cleared) {
            leaving.cleared = false
            changes.catchUp = ZenCatchUp(state.phase, progress, now, ZenProgress.CATCH_UP_MS * animationScale())
        }
        val catchUp = changes.catchUp
            ?.takeIf { running && !state.ending && it.phase == state.phase && now - it.start < it.lengthMs }
        changes.catchUp = catchUp
        isClearing.value = false
        shown.floatValue = hold.show(
            state.phase,
            if (catchUp == null) progress
            else ZenProgress.catchUp(progress, catchUp.gap, (now - catchUp.start) / catchUp.lengthMs),
        )
        return left
    }

    /** The change shown now, starting it if this state is one to show; null when it jumps. */
    fun change(): ZenChangeShown? {
        if (!running || !(state.changing || state.ending)) return null
        val scale = animationScale()
        if (scale <= 0f) return null
        val clears = !state.ending
        val last = changes.change?.takeIf { it.phase == state.phase }
        if (last != null && last.clears == clears) return last
        // Only a phase left (the next one, waiting at the start, is at 0), and one it was showing.
        if (left() > 0L) return null
        // One that ends before its first look, right after the phase before it cleared, is at 0.
        val shownNow = hold.shownIn(state.phase) ?: if (leaving.cleared) 0f else return null
        val change = if (last != null && last.filling(scale)) {
            // Ended while it was filling: it goes on at the same pace, and stays full.
            ZenChangeShown(state.phase, last.from, clears).also { it.start = last.start }
        } else {
            ZenChangeShown(state.phase, shownNow, clears)
        }
        return change.also { changes.change = it }
    }
    // A new state shows in the frame it arrives in, before any tick; a change animates instead.
    SideEffect { if (change() == null) look() }
    val filling = LocalZenFilling.current
    DisposableEffect(filling) {
        filling?.join(shown)
        onDispose { filling?.leave(shown) }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state, lifecycle, units, running) {
        val change = change()
        if (change != null) {
            val scale = animationScale()
            val length = ZenProgress.changeMs(change.from, change.clears, scale)
            // Carries on from where it was if the app was away meanwhile.
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    val frame = withFrameMillis { it }
                    val elapsed = frame - (change.start ?: frame.also { change.start = it })
                    change.elapsed = elapsed
                    val progress = ZenProgress.change(change.from, elapsed, change.clears, scale)
                    // Ended meanwhile, it fills again from what is left of it.
                    if (change.clears) isClearing.value = elapsed >= ZenProgress.changeMs(change.from, clears = false, scale = scale)
                    // Only clearing goes back: once ended, full (covered for a moment, say) stays full.
                    shown.floatValue =
                        if (change.clears) hold.place(change.phase, progress) else hold.show(change.phase, progress)
                    if (elapsed >= length) break
                }
                if (change.clears) leaving.finish(change.phase)
            }
            return@LaunchedEffect
        }
        // A phase left that can't be animated after all isn't waited for.
        if (state.changing && !state.ending) leaving.finish(state.phase)
        val still = state.paused || state.ending || state.changing
        if (!running || (still && changes.catchUp == null)) return@LaunchedEffect
        val everyFrame = ZenProgress.everyFrame(state.phaseMs, units)
        val tick = ZenProgress.tickMsForUnits(state.phaseMs, units, mostTickMs)
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val left = look()
                val catchingUp = changes.catchUp != null
                if (!catchingUp && (still || left <= 0L)) break
                // In step with the screen, or on the next step of the phase.
                if (everyFrame || catchingUp) withFrameMillis { } else delay(tick - (state.phaseMs - left) % tick)
            }
        }
    }
    return shown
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

/**
 * The session's focus so far in whole minutes (see [ZenContributions]), moving on a minute at a
 * time while a focus phase runs, the app is on screen and [running] (nothing covers the page).
 */
@Composable
internal fun rememberZenFocusMinutes(state: ZenState, running: Boolean): Long {
    val now = remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state, lifecycle, running) {
        now.longValue = SystemClock.elapsedRealtime()
        if (!running || !state.focusCounting) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now.longValue = SystemClock.elapsedRealtime()
                if (state.remainingAt(now.longValue) <= 0L) break
                // On the next whole minute of focus.
                delay(MINUTE_MS - state.focusAt(now.longValue) % MINUTE_MS)
            }
        }
    }
    val minutes by remember(state) { derivedStateOf { ZenContributions.of(state.focusAt(now.longValue)) } }
    return minutes
}

private const val MINUTE_MS = 60_000L

// The wall is the page's whole subject: large squares, as many as the page takes.
private val WALL_MIN_CELL = 26.dp
private val WALL_MAX_CELL = 32.dp
private val WALL_GAP = 4.dp

/** A square's corners, as a share of its side. */
private const val WALL_CORNER = 0.2f

/** The space between the wall and the caption over it, and the legend under it. */
private val WALL_SPACE = 8.dp

/** The legend's squares and their gap. */
private val LEGEND_SWATCH = 12.dp
private val LEGEND_GAP = 3.dp

/** The depths the legend shows, from empty to full, as on a contribution graph. */
private val LEGEND_FILLS = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)

/**
 * The wall style's page: only the wall, filling the page, with a contribution graph's caption over
 * it (the session's focus minutes) and the phase and round and a legend under it, written in English
 * whatever the app's language, as on a contribution graph. Screen readers hear the same in the
 * app's language with the wall.
 */
@Composable
internal fun ZenWallPage(session: ZenState, covered: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // Redrawn often enough for its squares, as many as fit, to deepen smoothly.
    var squares by remember { mutableIntStateOf(0) }
    val shown = rememberZenShown(session, units = squares, running = !covered)
    val state = shown.state
    val minutes = rememberZenFocusMinutes(state, running = !covered)
    val caption = if (minutes == 1L) {
        stringResource(R.string.zen_wall_caption_one)
    } else {
        stringResource(R.string.zen_wall_caption, ZenContributions.format(minutes))
    }
    val phase = stringResource(
        if (state.phase.kind == ZenPhaseKind.Focus) R.string.zen_wall_phase_focus else R.string.zen_wall_phase_rest,
        state.phase.round,
    )
    val description = stringResource(
        R.string.zen_wall_description,
        ZenService.statusLine(context, state),
        pluralStringResource(R.plurals.zen_wall_focus_minutes, minutes.toInt(), minutes.toInt()),
    )
    ZenWallStyle(
        progress = { shown.progress.value },
        kind = state.phase.kind,
        caption = caption,
        phase = phase,
        description = description,
        onUnits = { squares = it },
        modifier = modifier,
    )
}

/** The parts of the wall style, laid out together. */
private enum class WallPart { Caption, Phase, Legend, Wall }

/**
 * The contribution wall: rows of large rounded squares filling the space, filled along each row,
 * then the next row down; [caption] over it, [phase] under its left end and a "Less ... More" legend
 * under its right end, on one line where they fit side by side and the legend first otherwise. Squares already filled are the phase's colour, the one filling deepens to it, the rest are
 * faint; the wall is full as the phase ends. [onUnits] hears how many squares it has.
 *
 * The caption, the phase and the legend are measured first, at whatever size the text is set to,
 * and the wall takes the height they leave.
 */
@Composable
internal fun ZenWallStyle(
    progress: () -> Float,
    kind: ZenPhaseKind,
    caption: String,
    phase: String,
    description: String,
    onUnits: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val full = zenStyleColor(kind)
    val empty = zenStyleEmptyColor()
    // In whole percent: a screen reader needn't hear of every redraw, nor the wall recompose for it.
    val percent by remember(progress) { derivedStateOf { (progress() * 100).toInt() } }
    val currentOnUnits by rememberUpdatedState(onUnits)
    SubcomposeLayout(modifier) { constraints ->
        val gap = WALL_SPACE.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val captionPart = subcompose(WallPart.Caption) { ZenWallCaption(caption) }.single()
        // One line, whatever its width: its height is known before the wall's width is.
        val captionHeight = captionPart.maxIntrinsicHeight(constraints.maxWidth)
        val label = subcompose(WallPart.Phase) { ZenWallPhase(phase) }.single().measure(loose)
        val legend = subcompose(WallPart.Legend) { ZenWallLegend(empty, full) }.single().measure(loose)
        fun wallFor(bottom: Int) = ZenWall.layout(
            width = constraints.maxWidth.toFloat(),
            height = (constraints.maxHeight - captionHeight - bottom - 2 * gap).toFloat().coerceAtLeast(0f),
            minCell = WALL_MIN_CELL.toPx(),
            maxCell = WALL_MAX_CELL.toPx(),
            gap = WALL_GAP.roundToPx().toFloat(),
        )
        // The phase and the legend side by side under the wall, or, where they don't fit beside
        // each other (large text, a narrow wall), the legend and then the phase under it.
        val besideGap = LABEL_GAP.roundToPx()
        var wallLayout = wallFor(maxOf(label.height, legend.height))
        val beside = label.width + besideGap + legend.width <= ceil(wallLayout.width).toInt()
        if (!beside) wallLayout = wallFor(legend.height + besideGap + label.height)
        val wallWidth = ceil(wallLayout.width).toInt()
        val wallHeight = ceil(wallLayout.height).toInt()
        val wall = subcompose(WallPart.Wall) {
            val cells = wallLayout.cells
            LaunchedEffect(cells) { currentOnUnits(cells) }
            val shownPercent = percent
            Canvas(
                Modifier
                    .clipToBounds()
                    .semantics {
                        contentDescription = description
                        progressBarRangeInfo = ProgressBarRangeInfo(shownPercent / 100f, 0f..1f)
                    },
            ) {
                val shown = progress()
                val step = wallLayout.cell + wallLayout.gap
                val corner = CornerRadius(wallLayout.cell * WALL_CORNER)
                val cellSize = Size(wallLayout.cell, wallLayout.cell)
                for (index in 0 until cells) {
                    val (column, row) = wallLayout.place(index)
                    val fill = ZenProgress.unitFill(shown, cells, index)
                    drawRoundRect(
                        color = if (fill >= 1f) full else if (fill <= 0f) empty else lerp(empty, full, fill),
                        topLeft = Offset(column * step, row * step),
                        size = cellSize,
                        cornerRadius = corner,
                    )
                }
            }
        }.single().measure(Constraints.fixed(wallWidth, wallHeight))
        val top = captionPart.measure(Constraints(minWidth = wallWidth, maxWidth = wallWidth))
        val bottom = if (beside) maxOf(label.height, legend.height) else legend.height + besideGap + label.height
        val total = top.height + gap + wall.height + gap + bottom
        layout(constraints.maxWidth, constraints.maxHeight) {
            // The whole of it in the middle of the space: the phase under the wall's left end, the
            // legend under its right end.
            val x = (constraints.maxWidth - wallWidth) / 2
            var y = ((constraints.maxHeight - total) / 2).coerceAtLeast(0)
            top.place(x, y)
            y += top.height + gap
            wall.place(x, y)
            y += wall.height + gap
            val legendX = x + wallWidth - legend.width
            if (beside) {
                legend.place(legendX, y + (bottom - legend.height) / 2)
                label.place(x, y + (bottom - label.height) / 2)
            } else {
                legend.place(legendX, y)
                label.place(x, y + legend.height + besideGap)
            }
        }
    }
}

/**
 * "25 contributions in this session", over the wall as over a contribution graph. Only for the eye:
 * the wall tells screen readers the same.
 */
@Composable
private fun ZenWallCaption(caption: String) {
    Text(
        caption,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {},
    )
}

/** The gap between the phase and the legend under the wall. */
private val LABEL_GAP = 8.dp

/**
 * "Focus / Round 2", small and grey under the wall's left end, where a contribution graph says how
 * it counts. Only for the eye: the wall tells screen readers the same.
 */
@Composable
private fun ZenWallPhase(phase: String) {
    Text(
        phase,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier.clearAndSetSemantics {},
    )
}

/** "Less ▢▢▢■ More": the depths a square goes through, from [empty] to [full]. Only for the eye. */
@Composable
private fun ZenWallLegend(empty: Color, full: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clearAndSetSemantics {},
    ) {
        val label = MaterialTheme.typography.bodySmall
        val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
        Text(stringResource(R.string.zen_wall_less), style = label, color = labelColor)
        Spacer(Modifier.width(6.dp))
        val shape = RoundedCornerShape(LEGEND_SWATCH * WALL_CORNER)
        Row(horizontalArrangement = Arrangement.spacedBy(LEGEND_GAP)) {
            LEGEND_FILLS.forEach { fill ->
                Box(
                    Modifier
                        .size(LEGEND_SWATCH)
                        .background(lerp(empty, full, fill), shape),
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.zen_wall_more), style = label, color = labelColor)
    }
}
