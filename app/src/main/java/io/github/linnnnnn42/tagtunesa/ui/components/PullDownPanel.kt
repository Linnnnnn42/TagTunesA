package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * How far a [PullDownPanel] is pulled out, driven by drags on the list below it
 * ([listConnection]) and on the panel itself.
 */
@Stable
class PullDownPanelState internal constructor(private val scope: CoroutineScope) {
    /** Visible height of the panel in px; 0 when hidden. */
    var reveal by mutableFloatStateOf(0f)
        private set

    /** Height of the whole panel in px. */
    private var fullHeight by mutableIntStateOf(0)

    private var settleJob: Job? = null

    val isOpen: Boolean get() = reveal > 0f

    internal fun updateFullHeight(height: Int) {
        if (height == fullHeight) return
        // A fully open panel stays fully open when its content grows or shrinks.
        val wasFull = fullHeight > 0 && reveal >= fullHeight
        fullHeight = height
        reveal = if (wasFull) height.toFloat() else reveal.coerceAtMost(height.toFloat())
    }

    fun toggle() = animateTo(open = reveal < fullHeight / 2f)

    fun open() = animateTo(open = true)

    fun close() = animateTo(open = false)

    /** Moves the panel edge by [dy] px and returns how much of it was used. */
    private fun dragBy(dy: Float): Float {
        settleJob?.cancel()
        val old = reveal
        reveal = (reveal + dy).coerceIn(0f, fullHeight.toFloat())
        return reveal - old
    }

    private fun animateTo(open: Boolean) {
        settleJob?.cancel()
        val target = if (open) fullHeight.toFloat() else 0f
        settleJob = scope.launch { animate(reveal, target) { value, _ -> reveal = value } }
    }

    /** After a drag, snaps a half-open panel open or shut, following a fast enough fling. */
    private fun settle(velocity: Velocity): Velocity {
        if (reveal <= 0f || reveal >= fullHeight) return Velocity.Zero
        animateTo(
            open = when {
                velocity.y > 1000f -> true
                velocity.y < -1000f -> false
                else -> reveal > fullHeight / 2f
            },
        )
        return velocity
    }

    /** On the list: pulling down at its top reveals the panel; scrolling up first hides it. */
    val listConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            if (available.y < 0f && reveal > 0f) Offset(0f, dragBy(available.y)) else Offset.Zero

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            if (available.y > 0f && source == NestedScrollSource.UserInput) Offset(0f, dragBy(available.y)) else Offset.Zero

        override suspend fun onPreFling(available: Velocity): Velocity = settle(available)
    }

    /** On the panel: once its own content can't scroll any further, a drag moves the panel. */
    internal val panelConnection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            if (source == NestedScrollSource.UserInput) Offset(0f, dragBy(available.y)) else Offset.Zero

        override suspend fun onPreFling(available: Velocity): Velocity = settle(available)
    }
}

@Composable
fun rememberPullDownPanelState(): PullDownPanelState {
    val scope = rememberCoroutineScope()
    return remember(scope) { PullDownPanelState(scope) }
}

/**
 * A rounded panel hidden above a list and pulled down like a drawer: its visible part grows
 * from its bottom edge, as if pulled out from under the header. Give the list below
 * `Modifier.nestedScroll(state.listConnection)`.
 */
@Composable
fun PullDownPanel(
    state: PullDownPanelState,
    modifier: Modifier = Modifier,
    // Must stay finite: the panel is measured with an unbounded height and scrolls its content.
    maxContentHeight: Dp = 320.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier
            .fillMaxWidth()
            .clipToBounds()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                val height = state.reveal.roundToInt().coerceIn(0, placeable.height)
                layout(placeable.width, height) { placeable.place(0, height - placeable.height) }
            },
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .onSizeChanged { state.updateFullHeight(it.height) } // margins included
                .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp)
                .fillMaxWidth(),
        ) {
            Column(
                Modifier
                    .heightIn(max = maxContentHeight)
                    .nestedScroll(state.panelConnection)
                    .verticalScroll(rememberScrollState()),
                content = content,
            )
        }
    }
}
