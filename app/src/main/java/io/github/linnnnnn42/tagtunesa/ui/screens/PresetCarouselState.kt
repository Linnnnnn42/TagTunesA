package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/**
 * Which preset is shown, and the move to another one. While moving, [page] leaves and [target]
 * comes in, [progress] of the way (0 to 1). Moves are driven by a swipe or animated (a jump from
 * the A to Z bar goes straight to its preset, whatever lies between).
 */
@Stable
class PresetCarouselState {
    var page by mutableIntStateOf(0)
        private set
    var target by mutableIntStateOf(0)
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    private var job: Job? = null

    /** The presets [page] counts in, to follow the one shown when they change; not state. */
    private var pagesOf: List<PresetCard>? = null

    /**
     * Called while composing with the presets as they are now: when their order changed (one was
     * pinned, say), the preset shown stays shown, without a frame of whatever took its place.
     */
    fun follow(presets: List<PresetCard>) {
        val before = pagesOf
        if (presets === before) return
        pagesOf = presets
        if (before == null || target != page) return
        val id = before.getOrNull(page)?.id ?: return
        val index = presets.indexOfFirst { it.id == id }
        if (index >= 0 && index != page) {
            page = index
            target = index
        }
    }

    /** Forgets the presets [page] was counted in, as it means nothing while the list is shown. */
    fun forget() {
        pagesOf = null
    }

    /** The preset mostly in view. */
    val shownPage: Int get() = if (progress >= 0.5f) target else page

    /**
     * How far preset [index] is out of view: 0 shown, toward 1 leaving upward (or gone up),
     * toward -1 below (coming up, or leaving downward when going back).
     */
    fun offsetOf(index: Int): Float {
        if (target == page) return if (index == page) 0f else 1f
        val direction = sign((target - page).toFloat())
        return when (index) {
            page -> progress * direction
            target -> (progress - 1f) * direction
            else -> 1f
        }
    }

    fun snapTo(index: Int) {
        job?.cancel()
        page = index
        target = index
        progress = 0f
    }

    /** Runs a move, stopping the one under way. */
    fun launch(scope: CoroutineScope, move: suspend PresetCarouselState.() -> Unit) {
        job?.cancel()
        job = scope.launch { move() }
    }

    fun stop() {
        job?.cancel()
    }

    suspend fun animateTo(index: Int) {
        if (target != page) {
            if (progress >= 0.5f) {
                // The arriving preset is mostly in: let it land, quickly, and go on from it.
                animateProgress(1f, tween(((1f - progress) * 260).toInt().coerceAtLeast(1)))
                settle()
            } else if (index != page) {
                // It's barely in view yet: the new one takes its place.
                target = index
            }
        }
        if (index == page) {
            animateProgress(0f, tween((progress * 320).toInt().coerceAtLeast(1)))
            target = page
            return
        }
        target = index
        animateProgress(1f, tween(560, easing = FastOutSlowInEasing))
        settle()
    }

    /** A swipe moved by [pages] (positive toward the next preset) of [count] presets. */
    fun dragBy(pages: Float, count: Int) {
        val direction = if (target == page) 0f else sign((target - page).toFloat())
        val position = progress * direction + pages
        val newDirection = sign(position).toInt()
        if (newDirection == 0) {
            target = page
            progress = 0f
            return
        }
        val next = if (newDirection != direction.toInt()) page + newDirection else target
        if (next !in 0 until count) {
            target = page
            progress = 0f
            return
        }
        target = next
        progress = abs(position).coerceAtMost(1f)
        if (progress >= 1f) settle()
    }

    /** The swipe ended at [velocity] presets a second (positive toward the next one). */
    suspend fun fling(velocity: Float) {
        if (target == page) return
        val direction = sign((target - page).toFloat())
        val toward = velocity * direction
        val completes = if (abs(velocity) > 1.2f) toward > 0 else progress > 0.4f
        val spec = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
        if (completes) {
            animateProgress(1f, spec, toward)
            settle()
        } else {
            animateProgress(0f, spec, toward)
            target = page
        }
    }

    private suspend fun animateProgress(
        to: Float,
        spec: androidx.compose.animation.core.AnimationSpec<Float>,
        velocity: Float = 0f,
    ) {
        animate(progress, to, velocity, spec) { value, _ -> progress = value }
    }

    private fun settle() {
        page = target
        progress = 0f
    }
}
