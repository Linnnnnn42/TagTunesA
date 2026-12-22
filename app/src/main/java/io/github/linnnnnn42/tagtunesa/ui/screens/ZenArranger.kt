package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.domain.ZenItem
import io.github.linnnnnn42.tagtunesa.domain.ZenRow
import io.github.linnnnnn42.tagtunesa.domain.ZenRows
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * The rows of a flow being put in order by hand: a row (or a loop, whole) follows the finger that
 * holds its handle, the others make room for it as it passes them, and what is under a finger near
 * the top or bottom scrolls. Rows that change places slide there, whatever moved them.
 *
 * While one is dragged the rows show the order it would leave behind; [onArranged] hears of it only
 * as it is let go, with the order it was dragged out of. A flow that changes meanwhile ends the drag,
 * which leaves nothing behind. All positions are pixels from the top of the rows.
 */
@Stable
internal class ZenArranger(
    private val scroll: ScrollState,
    private val scope: CoroutineScope,
    private val haptics: HapticFeedback,
    private val edge: Float,
    private val onArranged: (from: List<ZenItem>, to: List<ZenItem>) -> Unit,
) {
    data class Place(val top: Int, val height: Int)

    /** How far a row is from its place, on its way there. */
    private class Shift {
        var value by mutableFloatStateOf(0f)

        /** It was let go and settles in its place, over the rows it passes. */
        var settling by mutableStateOf(false)
        var job: Job? = null
    }

    /** The key of the row being dragged. */
    var dragged by mutableStateOf<String?>(null)
        private set

    /** The rows while one is dragged, and then until the flow has taken their order over from [heldFrom]. */
    private var held by mutableStateOf<List<ZenRow>?>(null)
    private var heldFrom: List<ZenRow> = emptyList()

    /** The keys that move with the dragged one, its own included. */
    private var span by mutableStateOf<Set<String>>(emptySet())

    /** The top of what is dragged, less what is scrolled away: it stays under the finger as the page scrolls. */
    private var hold by mutableFloatStateOf(0f)

    /** [hold] as the drag began: the page scrolls only towards where it has gone since. */
    private var holdFrom = 0f

    /** Where each row lies, at rest. */
    private var places by mutableStateOf<Map<String, Place>>(emptyMap())
    private var order: List<String>? = null
    private val shifts = HashMap<String, Shift>()

    private fun shift(key: String) = shifts.getOrPut(key) { Shift() }

    /** The rows to show for a flow whose own are [own]. */
    fun shown(own: List<ZenRow>): List<ZenRow> = held?.takeIf { dragged != null || own == heldFrom } ?: own

    /** The flow's own rows are [own] now: an order it has taken over is let go, and so is one it has changed under. */
    fun sync(own: List<ZenRow>) {
        if (held == null || own == heldFrom) return
        dragged?.let(::cancel)
        held = null
    }

    fun place(key: String): Place? = places[key]

    /** How far from its place the row of [key] shows. */
    fun offset(key: String): Float {
        val first = dragged
        return if (first != null && key in span) hold + scroll.value - (places[first]?.top ?: 0) else shift(key).value
    }

    /** Whether the row of [key] shows over the others: it is dragged, or settling after it. */
    fun raised(key: String): Boolean = key in span || shift(key).settling

    fun start(key: String, own: List<ZenRow>) {
        val place = places[key]
        if (dragged != null || place == null) return
        val rows = shown(own)
        hold = place.top + shift(key).value - scroll.value
        holdFrom = hold
        span = rows.slice(ZenRows.span(rows, key)).map { it.key }.toSet()
        span.forEach { settle(it, 0f) }
        heldFrom = own
        held = rows
        dragged = key
        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
    }

    fun drag(key: String, by: Float) {
        if (dragged != key) return
        hold += by
        arrange()
    }

    fun drop(key: String) {
        if (dragged != key) return
        letGo(key)
        haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
        val from = ZenRows.items(heldFrom)
        val items = held?.let(ZenRows::items)
        if (items == null || items == from) held = null else onArranged(from, items)
    }

    /** Ends the drag with the rows as they were before it. */
    fun cancel(key: String) {
        if (dragged != key) return
        letGo(key)
        held = null
    }

    /** What is dragged isn't any more, and settles in its place from where it is. */
    private fun letGo(key: String) {
        val from = offset(key)
        val keys = span
        dragged = null
        span = emptySet()
        keys.forEach { settle(it, from) }
    }

    /** Puts what is dragged where it would lie nearest to where it is held. */
    private fun arrange() {
        val key = dragged ?: return
        val rows = held ?: return
        val top = hold + scroll.value
        val tops = rows.filter { it.key !in span }.runningFold(0) { sum, row -> sum + (places[row.key]?.height ?: 0) }
        val slot = ZenRows.slots(rows, key).minByOrNull { abs(tops[it] - top) } ?: return
        val next = ZenRows.move(rows, key, slot)
        if (next == rows) return
        held = next
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }

    /** Scrolls on, for a frame, while what is dragged is held near an edge of the page: the nearer, the faster. */
    fun scrollAtEdge() {
        val row = places[dragged ?: return] ?: return
        val above = edge - hold
        val below = hold + row.height - (scroll.viewportSize - edge)
        val by = if (above > 0f && hold < holdFrom) -above else if (below > 0f && hold > holdFrom) below else return
        scroll.dispatchRawDelta(by.coerceIn(-edge, edge) * EDGE_SPEED)
        arrange()
    }

    /** The rows of [keys], in this order, are [heights] tall: those that lie elsewhere now slide there. */
    fun laidOut(keys: List<String>, heights: List<Int>): List<Int> {
        val tops = heights.runningFold(0, Int::plus)
        val before = order
        if (before != null && before != keys) {
            keys.forEachIndexed { index, key ->
                val moved = (places[key]?.top ?: return@forEachIndexed) - tops[index]
                if (moved != 0 && key !in span) slide(key, shift(key).value + moved)
            }
            shifts.keys.retainAll(keys.toSet())
        }
        order = keys
        places = keys.indices.associate { keys[it] to Place(tops[it], heights[it]) }
        return tops
    }

    private fun settle(key: String, from: Float) {
        shift(key).settling = from != 0f
        slide(key, from)
    }

    private fun slide(key: String, from: Float) {
        val shift = shift(key)
        shift.job?.cancel()
        shift.value = from
        if (from == 0f) {
            shift.settling = false
            return
        }
        shift.job = scope.launch {
            animate(from, 0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { value, _ -> shift.value = value }
            shift.settling = false
        }
    }

    private companion object {
        /** The share of the distance into the edge that is scrolled each frame. */
        const val EDGE_SPEED = 0.2f
    }
}

@Composable
internal fun rememberZenArranger(scroll: ScrollState, onArranged: (from: List<ZenItem>, to: List<ZenItem>) -> Unit): ZenArranger {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val edge = with(LocalDensity.current) { 56.dp.toPx() }
    val current by rememberUpdatedState(onArranged)
    return remember(scroll, scope, haptics, edge) { ZenArranger(scroll, scope, haptics, edge) { from, to -> current(from, to) } }
}

/** What a finger drags the row of [key] by. */
@Composable
internal fun Modifier.zenHandle(arranger: ZenArranger, key: String, own: List<ZenRow>, onStart: () -> Unit): Modifier {
    val rows by rememberUpdatedState(own)
    val started by rememberUpdatedState(onStart)
    return pointerInput(arranger, key) {
        detectVerticalDragGestures(
            onDragStart = {
                arranger.start(key, rows)
                started()
            },
            onDragEnd = { arranger.drop(key) },
            onDragCancel = { arranger.cancel(key) },
        ) { change, by ->
            change.consume()
            arranger.drag(key, by)
        }
    }
}

/** The space under each row, kept clear by the row itself. */
internal val ZEN_ROW_GAP = 8.dp

/** From the page's side to the line through the rows' dots, and from a row's top to its dot's middle. */
internal val ZEN_LINE_X = 34.dp
internal val ZEN_DOT_Y = 30.dp

/** From the page's side to a loop's frame, which lies around the rows as they are. */
private val FRAME_INSET = 6.dp
private val FRAME_CORNER = 26.dp

/**
 * The flow's own rows [own], as [arranger] has them now, one under the other over the line that runs
 * through them, with a frame around each loop.
 */
@Composable
internal fun ZenArrangement(
    arranger: ZenArranger,
    own: List<ZenRow>,
    modifier: Modifier = Modifier,
    content: @Composable (ZenRow) -> Unit,
) {
    val rows = arranger.shown(own)
    SideEffect { arranger.sync(own) }
    LaunchedEffect(arranger, arranger.dragged) {
        while (arranger.dragged != null) {
            withFrameNanos { }
            arranger.scrollAtEdge()
        }
    }
    val heads = rows.filterIsInstance<ZenRow.LoopHead>()
    val line = MaterialTheme.colorScheme.outlineVariant
    Layout(
        modifier = modifier,
        content = {
            rows.forEach { row -> key(row.key) { Box { content(row) } } }
            heads.forEach { head -> key("frame ${head.id}") { LoopFrame(arranger, head) } }
            // Between the frames and the rows.
            Spacer(
                Modifier.drawBehind {
                    val x = ZEN_LINE_X.toPx()
                    if (rows.isNotEmpty()) drawLine(line, Offset(x, ZEN_DOT_Y.toPx()), Offset(x, size.height), LINE_WIDTH.toPx())
                },
            )
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val placed = measurables.take(rows.size).map { it.measure(Constraints(minWidth = width, maxWidth = width)) }
        val tops = arranger.laidOut(rows.map { it.key }, placed.map { it.height })
        val behind = measurables.drop(rows.size).map { it.measure(Constraints.fixed(width, tops.last())) }
        layout(width, tops.last()) {
            behind.forEachIndexed { index, frame ->
                val head = heads.getOrNull(index)
                frame.place(0, 0, zIndex = if (head == null) 1f else if (arranger.raised(head.key)) 3f else 0f)
            }
            placed.forEachIndexed { index, row ->
                val key = rows[index].key
                row.placeWithLayer(0, tops[index], zIndex = if (arranger.raised(key)) 4f else 2f) {
                    translationY = arranger.offset(key)
                }
            }
        }
    }
}

private val LINE_WIDTH = 2.dp

/** The frame around the loop of [head], from its head to its foot wherever the two are now. */
@Composable
private fun LoopFrame(arranger: ZenArranger, head: ZenRow.LoopHead) {
    val fill = MaterialTheme.colorScheme.surfaceContainerLow
    val outline = MaterialTheme.colorScheme.outline
    val line = MaterialTheme.colorScheme.outlineVariant
    val footKey = ZenRow.LoopFoot(head.id).key
    Spacer(
        Modifier.drawBehind {
            val from = arranger.place(head.key) ?: return@drawBehind
            val to = arranger.place(footKey) ?: return@drawBehind
            val top = from.top + arranger.offset(head.key)
            val bottom = to.top + to.height + arranger.offset(footKey) - ZEN_ROW_GAP.toPx()
            val inset = FRAME_INSET.toPx()
            val area = Size(size.width - 2 * inset, (bottom - top).coerceAtLeast(0f))
            val corner = CornerRadius(FRAME_CORNER.toPx())
            drawRoundRect(fill, Offset(inset, top), area, corner)
            // Raised, it hides the line through all the rows, and has a piece of its own.
            if (arranger.raised(head.key)) {
                val x = ZEN_LINE_X.toPx()
                drawLine(line, Offset(x, top + ZEN_DOT_Y.toPx()), Offset(x, bottom), LINE_WIDTH.toPx())
            }
            drawRoundRect(outline, Offset(inset, top), area, corner, style = Stroke(1.dp.toPx()))
        },
    )
}
