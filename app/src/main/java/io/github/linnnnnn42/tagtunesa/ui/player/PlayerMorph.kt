package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt

/**
 * Where the moving parts of the player sit on each page, relative to the player. Measured from
 * invisible stand-ins laid out on both pages; the real cover, title and play button are drawn
 * on top and glide between the two as the pages are swiped.
 */
@Stable
internal class MorphAnchors {
    var root: LayoutCoordinates? = null
    var mainCover by mutableStateOf<Rect?>(null)
    var mainTitle by mutableStateOf<Rect?>(null)
    var mainPlay by mutableStateOf<Rect?>(null)
    var tagsCover by mutableStateOf<Rect?>(null)
    var tagsTitle by mutableStateOf<Rect?>(null)
    var tagsPlay by mutableStateOf<Rect?>(null)
}

/** Reports this element's bounds within the player to [store]. */
internal fun Modifier.anchor(anchors: MorphAnchors, store: (Rect) -> Unit): Modifier =
    onGloballyPositioned { coordinates ->
        val root = anchors.root ?: return@onGloballyPositioned
        if (root.isAttached && coordinates.isAttached) store(root.localBoundingBoxOf(coordinates, clipBounds = false))
    }

/**
 * Lays the element out over the whole player at the bounds between [from] (progress 0) and
 * [to] (progress 1). Reads the progress only while placing, so a swipe never recomposes.
 * When [scaleContent] is set the content keeps its [from] size and is scaled down instead of
 * relaid out (for text, which should shrink, not rewrap).
 */
internal fun Modifier.morph(
    from: () -> Rect?,
    to: () -> Rect?,
    progress: () -> Float,
    scaleContent: Boolean = false,
): Modifier = layout { measurable, constraints ->
    val b = to()
    val a = from() ?: b
    if (a == null || b == null) {
        val placeable = measurable.measure(Constraints.fixed(0, 0))
        return@layout layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
    }
    val p = progress()
    val r = lerp(a, b, p)
    if (scaleContent && a.height > 0f) {
        val scale = lerp(1f, b.height / a.height, p)
        val placeable = measurable.measure(
            Constraints.fixed((r.width / scale).roundToInt().coerceAtLeast(1), a.height.roundToInt().coerceAtLeast(1)),
        )
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.placeWithLayer(0, 0) {
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = scale
                scaleY = scale
                translationX = r.left
                translationY = r.top
            }
        }
    } else {
        val placeable = measurable.measure(
            Constraints.fixed(r.width.roundToInt().coerceAtLeast(1), r.height.roundToInt().coerceAtLeast(1)),
        )
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.placeWithLayer(0, 0) {
                translationX = r.left
                translationY = r.top
            }
        }
    }
}

/** How visible something of the main page still is as another page has come in by [progress]. */
internal fun leavingAlpha(progress: Float): Float = (1f - progress * 1.6f).coerceIn(0f, 1f)

/** How visible another page is once it has come in by [progress]: only when the main page's things are mostly gone. */
internal fun comingAlpha(progress: Float): Float = ((progress - 0.3f) / 0.7f).coerceIn(0f, 1f)

/** How far the main page's things move ahead of a page that comes in. */
internal val LeavingShift = 48.dp

/** How far a page that comes in glides to its place. */
internal val ComingShift = 64.dp

/**
 * Fades out as another page comes in, sliding on ahead of it: left as the tags come in from the
 * right, right as the queue comes in from the left, up as the comments come in from below.
 */
internal fun Modifier.mainFade(pager: PlayerPager): Modifier = graphicsLayer {
    alpha = leavingAlpha(pager.progress)
    translationX = -pager.sideways * LeavingShift.toPx()
    translationY = -pager.up * LeavingShift.toPx()
}

/** Comes in from the right as the tags page comes in. */
internal fun Modifier.tagsFade(pager: PlayerPager): Modifier = graphicsLayer {
    val p = pager.sideways.coerceAtLeast(0f)
    alpha = comingAlpha(p)
    translationX = (1f - p) * ComingShift.toPx()
}

/** Comes in from the left as the queue page comes in. */
internal fun Modifier.queueFade(pager: PlayerPager): Modifier = graphicsLayer {
    val p = (-pager.sideways).coerceAtLeast(0f)
    alpha = comingAlpha(p)
    translationX = -(1f - p) * ComingShift.toPx()
}
