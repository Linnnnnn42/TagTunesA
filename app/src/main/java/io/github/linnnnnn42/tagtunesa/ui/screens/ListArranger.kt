package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Some rows of a lazy list being put in order by hand, with the feel of [ZenArranger]: a row follows
 * the finger that holds its handle, the others make room, and near an edge of the list it scrolls.
 * [onArranged] hears of the order once the row is let go. Rows are known by their keys in the list.
 */
@Stable
internal class ListArranger(
    private val list: LazyListState,
    private val scope: CoroutineScope,
    private val haptics: HapticFeedback,
    private val edge: Float,
    private val onArranged: (List<String>) -> Unit,
) {
    var dragged by mutableStateOf<String?>(null)
        private set

    /** The row that was let go, on its way to its place. */
    var settling by mutableStateOf<String?>(null)
        private set
    private var settled by mutableFloatStateOf(0f)
    private var settle: Job? = null

    /** The order while a row is dragged, and until the list has taken it over from [heldFrom]. */
    private var held by mutableStateOf<List<String>?>(null)
    private var heldFrom: List<String> = emptyList()

    /** The top of the dragged row, from the top of the list as it shows. */
    private var top by mutableFloatStateOf(0f)
    private var topFrom = 0f

    fun shown(own: List<String>): List<String> = held?.takeIf { own == heldFrom } ?: own

    private fun row(key: String): LazyListItemInfo? = list.layoutInfo.visibleItemsInfo.find { it.key == key }

    /** How far from its place the row shows. */
    fun offset(key: String): Float = when (key) {
        dragged -> row(key)?.let { top - it.offset } ?: 0f
        settling -> settled
        else -> 0f
    }

    fun start(key: String, own: List<String>) {
        val row = row(key) ?: return
        if (dragged != null) return
        settle?.cancel()
        settling = null
        held = shown(own)
        heldFrom = own
        top = row.offset.toFloat()
        topFrom = top
        dragged = key
        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
    }

    fun drag(key: String, by: Float) {
        if (dragged != key) return
        top += by
        arrange()
    }

    fun drop(key: String) {
        if (dragged != key) return
        letGo(key)
        haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
        val order = held
        if (order == null || order == heldFrom) {
            held = null
            return
        }
        onArranged(order)
        scope.launch {
            // Long after it's stored; if it couldn't be, the list shows what is.
            delay(HELD_MS)
            if (dragged == null && held == order) held = null
        }
    }

    fun cancel(key: String) {
        if (dragged != key) return
        letGo(key)
        held = null
    }

    private fun letGo(key: String) {
        settled = offset(key)
        settling = key
        dragged = null
        settle = scope.launch {
            animate(settled, 0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { value, _ -> settled = value }
            settling = null
        }
    }

    /** Changes places with the row whose middle the dragged one has passed. */
    private fun arrange() {
        val key = dragged ?: return
        val order = held ?: return
        val row = row(key) ?: return
        val from = order.indexOf(key)
        val rows = list.layoutInfo.visibleItemsInfo.filter { it.key in order && it.key != key }
        val over = rows.filter { other ->
            val middle = other.offset + other.size / 2f
            if (other.offset < row.offset) top < middle else top + row.size > middle
        }
        // The one farthest away, as a quick finger passes several at once.
        val target = over.maxByOrNull { abs(it.offset - row.offset) } ?: return
        val to = order.indexOf(target.key)
        if (from < 0 || to < 0) return
        // A lazy list keeps its first row where it is, and would scroll along with it.
        val first = list.firstVisibleItemIndex
        if (row.index == first || target.index == first) list.requestScrollToItem(first, list.firstVisibleItemScrollOffset)
        held = order.toMutableList().apply { add(to, removeAt(from)) }
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }

    /** Scrolls on, for a frame, while the row is held near an edge it was moved towards. */
    fun scrollAtEdge() {
        val row = row(dragged ?: return) ?: return
        val info = list.layoutInfo
        val above = info.viewportStartOffset + edge - top
        val below = top + row.size - (info.viewportEndOffset - edge)
        val by = if (above > 0f && top < topFrom) -above else if (below > 0f && top > topFrom) below else return
        list.dispatchRawDelta(by.coerceIn(-edge, edge) * EDGE_SPEED)
        arrange()
    }

    private companion object {
        const val EDGE_SPEED = 0.2f
        const val HELD_MS = 3_000L
    }
}

@Composable
internal fun rememberListArranger(list: LazyListState, onArranged: (List<String>) -> Unit): ListArranger {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val edge = with(LocalDensity.current) { 56.dp.toPx() }
    val current by rememberUpdatedState(onArranged)
    val arranger = remember(list, scope, haptics, edge) { ListArranger(list, scope, haptics, edge) { current(it) } }
    LaunchedEffect(arranger, arranger.dragged) {
        while (arranger.dragged != null) {
            withFrameNanos { }
            arranger.scrollAtEdge()
        }
    }
    return arranger
}

/** For the row of [key], an item of the list in [scope]: it shows where it is dragged to, or slides to its place. */
@Composable
internal fun Modifier.arranged(scope: LazyItemScope, arranger: ListArranger, key: String): Modifier =
    if (key == arranger.dragged || key == arranger.settling) {
        zIndex(1f).graphicsLayer { translationY = arranger.offset(key) }
    } else {
        with(scope) { animateItem() }
    }

/** What a finger drags the row of [key] by. */
@Composable
internal fun Modifier.arrangingHandle(arranger: ListArranger, key: String, own: List<String>): Modifier {
    val order by rememberUpdatedState(own)
    return pointerInput(arranger, key) {
        detectVerticalDragGestures(
            onDragStart = { arranger.start(key, order) },
            onDragEnd = { arranger.drop(key) },
            onDragCancel = { arranger.cancel(key) },
        ) { change, by ->
            change.consume()
            arranger.drag(key, by)
        }
    }
}
