package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * This close to the top the sheet looks at rest: the springs that bring it there take a while longer for
 * the last few pixels.
 */
private val AtTop = 8.dp

/** Up to the top. It is over as soon as less than half a pixel is left: the sheet is drawn at the top from then on. */
private fun rise(stiffness: Float) =
    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = stiffness, visibilityThreshold = 0.5f)

/** Something on a [RisingSheet] that is itself pulled up and down, such as a page that comes in from below. */
internal interface SheetPull {
    /**
     * A drag begins, [up] or down, with the sheet at the top. True when it is for this: then all of the
     * drag is, whichever way it goes on. Otherwise it is for the sheet.
     */
    fun begin(up: Boolean): Boolean

    /** The finger has gone [by] pixels down. */
    fun drag(by: Float)

    /** The finger has let go, at [velocity] pixels a second downwards. */
    fun end(velocity: Float)
}

/**
 * A full-screen page that rises over the app from the bottom, like the full player. Drag it down
 * (or press back) to close it: it follows the finger, and settles back when let go early. A swipe
 * up on it shows more ([onMoreChange]), a pull down folds that away again; or both are for its [pull].
 *
 * [modifier] goes on the page as it moves: its background, say.
 */
@Composable
internal fun RisingSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /** Whether its "more" is shown now. */
    moreShown: Boolean = false,
    onMoreChange: (Boolean) -> Unit = {},
    /** Asked first whether a drag is for it. */
    pull: SheetPull? = null,
    /** Whether [onDismiss] has to wait for something: the page stays up until [visible] changes. */
    dismissWaits: () -> Boolean = { false },
    /**
     * With "more" shown, Back and any pull down only fold it away; otherwise Back and a long or
     * fast pull close the page.
     */
    foldsFirst: Boolean = false,
    /** Up from the start when it is [visible] then, rather than rising. */
    startsUp: Boolean = false,
    /** When it stops being [visible], it fades away where it is rather than sliding down. */
    fadesOut: Boolean = false,
    /** Drags that start this close to the screen's top aren't for the page: they pull the hidden status bar in. */
    ignoredTop: Dp = 0.dp,
    /** It has gone out of sight. */
    onAway: () -> Unit = {},
    /** It has come to rest at the top, covering the app. */
    onUp: () -> Unit = {},
    /** Given how far down the page is, in pixels: to be read as something is placed or drawn, since it may change in every frame. */
    content: @Composable BoxScope.(below: () -> Float) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val heightPx = with(LocalDensity.current) { maxHeight.toPx() }
        // Never let the sheet travel above the top edge: that would uncover the screen underneath
        // along the bottom.
        val offset = remember {
            Animatable(if (startsUp && visible) 0f else heightPx).apply { updateBounds(lowerBound = 0f) }
        }
        val fade = remember { Animatable(1f) }
        val scope = rememberCoroutineScope()
        // How far the current drag went upwards while the sheet was fully open.
        var upDrag by remember { mutableFloatStateOf(0f) }
        // Whether the current drag is for [pull]; null until its first move tells.
        var pulled by remember { mutableStateOf<Boolean?>(null) }
        val revealPx = with(LocalDensity.current) { 48.dp.toPx() }
        val atTopPx = with(LocalDensity.current) { AtTop.toPx() }
        // Whether the finger went down in [ignoredTop]: where the drag is told to start is past the slop.
        var fromTop by remember { mutableStateOf(false) }
        // Closed and out of sight. Not told from the offset, which falls short of the bottom for a
        // moment when the screen has just turned upright.
        var away by remember { mutableStateOf(true) }

        suspend fun leave() {
            offset.animateTo(heightPx, tween(260))
            away = true
            onAway()
        }
        suspend fun settle() {
            offset.animateTo(0f, rise(stiffness = 600f))
            onUp()
        }

        LaunchedEffect(visible, heightPx) {
            when {
                visible -> {
                    away = false
                    fade.snapTo(1f)
                    offset.animateTo(0f, rise(stiffness = 500f))
                    onUp()
                }
                away -> offset.snapTo(heightPx)
                fadesOut -> {
                    fade.animateTo(0f, tween(300))
                    away = true
                    onAway()
                    offset.snapTo(heightPx)
                }
                else -> leave()
            }
        }
        BackHandler(enabled = visible) { if (foldsFirst && moreShown) onMoreChange(false) else onDismiss() }

        if (!visible && away) return@BoxWithConstraints

        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(0, offset.value.roundToInt()) }
                .graphicsLayer { alpha = fade.value }
                .then(modifier)
                // Swallow touches so they don't reach the screen underneath.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .then(
                    if (ignoredTop <= 0.dp) {
                        Modifier
                    } else {
                        Modifier.pointerInput(ignoredTop) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                fromTop = down.position.y + offset.value < ignoredTop.toPx()
                            }
                        }
                    },
                )
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { delta ->
                        if (fromTop) return@rememberDraggableState
                        if (pull != null && delta != 0f) {
                            val isPulled = pulled ?: (visible && offset.value <= atTopPx && pull.begin(up = delta < 0f))
                            pulled = isPulled
                            if (isPulled) {
                                if (offset.value > 0f) {
                                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                        offset.snapTo(0f)
                                        onUp()
                                    }
                                }
                                pull.drag(delta)
                                return@rememberDraggableState
                            }
                        }
                        if (delta < 0 && offset.value <= 0f) upDrag -= delta
                        // Undispatched: the move lands at once, so a move still queued when the finger lifts
                        // can't cancel the settling animation and leave it stuck halfway.
                        scope.launch(start = CoroutineStart.UNDISPATCHED) { offset.snapTo((offset.value + delta).coerceAtLeast(0f)) }
                    },
                    onDragStarted = {
                        upDrag = 0f
                        pulled = null
                    },
                    onDragStopped = { velocity ->
                        when {
                            fromTop -> Unit
                            pulled == true -> pull?.end(velocity)
                            // Caught on its way out: it goes on once let go.
                            !visible -> if (!fadesOut) leave()
                            foldsFirst && moreShown && (offset.value > revealPx || velocity > 1200f) -> {
                                onMoreChange(false)
                                settle()
                            }
                            offset.value > heightPx * 0.22f || velocity > 2200f -> {
                                onDismiss()
                                if (dismissWaits()) settle()
                            }
                            else -> {
                                // Where there is a "more", a swipe up opens it and a short pull down closes it.
                                if (upDrag > revealPx || velocity < -1200f) {
                                    onMoreChange(true)
                                } else if (moreShown && (offset.value > revealPx || velocity > 1200f)) {
                                    onMoreChange(false)
                                }
                                settle()
                            }
                        }
                    },
                ),
        ) {
            content { offset.value }
        }
    }
}
