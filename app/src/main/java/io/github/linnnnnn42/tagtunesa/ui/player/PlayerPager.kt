package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * The full player's pages. The others lie around the main one, each on the way ([axis]) and at the
 * [place] a finger brings it in from: the queue on the left, the tags on the right, the comments below.
 */
internal enum class PlayerPage(val axis: Orientation, val place: Int) {
    Queue(Orientation.Horizontal, -1),
    Main(Orientation.Horizontal, 0),
    Tags(Orientation.Horizontal, 1),
    Comments(Orientation.Vertical, 1);

    companion object {
        fun at(axis: Orientation, place: Int): PlayerPage =
            if (place == 0) Main else entries.first { it.axis == axis && it.place == place }
    }
}

/**
 * Where the full player is: on one of its pages, or on the way between the main page and one other.
 * There is only one value for that, [axis] saying which way it goes, so the player can't be drawn on
 * two of the other pages at once. A drag ([start], [drag], [release]) moves it with the finger, by at
 * most one page from the one it started on.
 *
 * [value] changes with every frame of a turn: read it while drawing or placing, not while composing.
 */
@Stable
internal class PlayerPager(private val scope: CoroutineScope, start: PlayerPage = PlayerPage.Main) {
    private val at = Animatable(start.place.toFloat())

    /** The way it is off the main page. It only changes on the main page. */
    var axis by mutableStateOf(start.axis)
        private set

    /** From -1 to 1, see [PlayerPage.place]. */
    val value: Float get() = at.value

    /** How far it is from the main page, 0 through 1, whichever way. */
    val progress: Float get() = abs(at.value)

    /** From the queue (-1) by way of the main page to the tags (1). */
    val sideways: Float get() = if (axis == Orientation.Horizontal) at.value else 0f

    /** How far the comments have come in, 0 through 1. */
    val up: Float get() = if (axis == Orientation.Vertical) at.value else 0f

    /** The page it is on, or nearer to. */
    val current: PlayerPage by derivedStateOf { PlayerPage.at(axis, at.value.roundToInt()) }

    val isQueueShown: Boolean by derivedStateOf { sideways < 0f }
    val areTagsShown: Boolean by derivedStateOf { sideways > 0f }

    /** From the moment they come in until it is back at rest on the main page. */
    val areCommentsShown: Boolean get() = axis == Orientation.Vertical

    /** Between [start] and [release], or until it is sent somewhere, should a drag end without a word. */
    private var isHeld by mutableStateOf(false)

    /** The comments are all the way in, and no finger is about to take them back. */
    val areCommentsAtRest: Boolean by derivedStateOf { !isHeld && up >= 1f }

    /** The player's size, which says how far a finger has to go for a page. */
    var size = IntSize.Zero

    private var from = start

    fun goTo(page: PlayerPage) {
        isHeld = false
        scope.launch {
            if (page != PlayerPage.Main && page.axis != axis) {
                if (at.value != 0f) at.animateTo(0f, TURN)
                axis = page.axis
            }
            at.animateTo(page.place.toFloat(), TURN)
            if (page == PlayerPage.Main) axis = page.axis
        }
    }

    /** At once, as when the player opens. */
    suspend fun jumpTo(page: PlayerPage) {
        isHeld = false
        at.snapTo(page.place.toFloat())
        axis = page.axis
    }

    /** A drag begins on the page that is shown. */
    fun start() {
        from = current
        isHeld = true
    }

    /** The finger has gone [by] pixels along [along]. From a page beside the main one there is only the way back. */
    fun drag(by: Float, along: Orientation) {
        val extent = extent(along)
        if (!canTurn(along) || extent <= 0f) return
        val turned = -by / extent
        var value = at.value
        if (axis != along) {
            // Not all the way back yet from a page the other way: that comes first.
            val left = abs(value) - abs(turned)
            if (left > 0f) return snap(value.sign * left)
            axis = along
            value = 0f
        }
        val low = if (along == Orientation.Vertical || from == PlayerPage.Tags) 0f else -1f
        val high = if (from == PlayerPage.Queue) 0f else 1f
        snap((value + turned).coerceIn(low, high))
    }

    /** The finger has let go, at [velocity] in pixels a second: on to the page it was flung to, or else to the nearer one. */
    fun release(velocity: Float, along: Orientation) {
        isHeld = false
        if (!canTurn(along)) return
        val value = at.value
        val place = when {
            axis != along -> 0f
            velocity < -FLING -> ceil(value)
            velocity > FLING -> floor(value)
            else -> value.roundToInt().toFloat()
        }
        goTo(PlayerPage.at(axis, place.toInt()))
    }

    private fun canTurn(along: Orientation) = from == PlayerPage.Main || from.axis == along

    private fun extent(along: Orientation): Float =
        if (along == Orientation.Horizontal) size.width.toFloat() else size.height * TURN_HEIGHT

    private fun snap(value: Float) {
        // Undispatched: the move lands at once, so a move still queued when the finger lifts can't
        // cancel the settling animation and leave it stuck halfway.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { at.snapTo(value) }
    }

    private companion object {
        val TURN = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 500f)

        /** In pixels a second. */
        const val FLING = 800f

        /** The part of the player's height a finger goes for the comments: about as far as its width is upright. */
        const val TURN_HEIGHT = 0.5f
    }
}

/** On the page it was on when the activity was recreated. */
@Composable
internal fun rememberPlayerPager(): PlayerPager {
    val scope = rememberCoroutineScope()
    val saver = remember(scope) {
        Saver<PlayerPager, String>(save = { it.current.name }, restore = { PlayerPager(scope, PlayerPage.valueOf(it)) })
    }
    return rememberSaveable(saver = saver) { PlayerPager(scope) }
}
