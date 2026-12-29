package io.github.linnnnnn42.tagtunesa.ui.player

import android.view.Surface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.linnnnnn42.tagtunesa.domain.ZenRingStyle
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/*
 * Where a ring around the camera's hole goes: from what the system tells of the screen's cutout and the user's
 * [ZenRingStyle] to the ring's middle and size. All of it is worked out for the phone held the way it was made for,
 * and only the result is turned as the screen is.
 */

/** Between the hole and the ring's inner edge, in dp. */
private const val GAP = 1f

/** The stroke a hole has to have room for, in dp: the default one. */
private const val FIT_STROKE = 2f

/** Holes closer to each other than this, in dp, are one: a ring around the first would lie on the second. */
private const val APART = 6f

/**
 * In dp: where the system's strip ends with the hole, a ring may reach this much further. The player leaves more
 * than that free there in all its pages: the padding at the sides, and what is over the page lines.
 */
private const val SPARE = 4f

/** How far the ring can be moved from the hole, in dp, where there is room. */
private const val REACH = 12f

/** The smallest ring around a camera whose size is only guessed, in dp: the guess may be too large. */
private const val SMALLEST = 12f

/** How much larger than the hole a ring has to be to be seen around it, in dp. */
private const val SEEN = 2f

/** What can be touched around the ring, in dp. */
private const val TOUCH = 48f

/** What the system tells of the screen's cutout, in the pixels of the whole screen as it is turned now. */
internal data class ScreenCutout(
    val screen: Size,
    /** One of `Surface.ROTATION_…`. */
    val rotation: Int,
    /** The bounds of each shape in the cutout's outline; empty when the system doesn't tell the outline. */
    val outline: List<Rect>,
    /** The bounding rectangles, which often go on to the screen's edge, and may lie beside the hole. */
    val bounds: List<Rect>,
    /** How far the cutout reaches in from the left, top, right and bottom. */
    val insets: Rect,
)

/** A ring in pixels: [radius] is that of its outer edge. */
internal data class RingShape(val center: Offset, val radius: Float, val stroke: Float) {
    val bounds: Rect get() = Rect(center, radius)
}

/** A hole in the screen a ring fits around, in pixels, on the [screen] held the way it was made for. */
internal data class CameraHole(
    val screen: Size,
    val center: Offset,
    val radius: Float,
    /** Along the screen's edge, what the player leaves free for the camera: the ring never leaves it. */
    val strip: Rect,
    /** Known from the cutout's outline, not guessed from its bounding rectangle. */
    val isOutlined: Boolean,
) {
    /** The largest ring's outer diameter. */
    private val room: Float get() = min(strip.width, strip.height)

    /** In dp: the outer diameters to choose from, the smallest one to half a dp. */
    fun sizes(density: Float): ClosedFloatingPointRange<Float> {
        val most = min(room / density, TOUCH)
        val least = if (isOutlined) ceil(2f * (2f * radius / density + SEEN)) / 2f else SMALLEST
        return min(least, most)..most
    }

    /** In dp: the outer diameter that fits around the hole, with room for the [stroke]. */
    fun fittingSize(stroke: Float, density: Float): Float = ceil(2f * (2f * (radius / density + GAP + stroke))) / 2f

    /** In dp: the ring's outer diameter with [style]. */
    fun size(style: ZenRingStyle, density: Float): Float =
        (fittingSize(style.strokeInRange, density) + style.growth.orZero()).coerceIn(sizes(density))

    /** In dp: how far to the right and down a ring of [size] can be from the hole's middle, as the corners of a rectangle. */
    fun offsets(size: Float, density: Float): Rect {
        val radius = min(size * density, room) / 2f
        fun from(start: Float, end: Float): Pair<Float, Float> {
            val low = start / density
            val high = max(low, end / density)
            return max(low, min(-REACH, high)) to min(high, max(REACH, low))
        }
        val (left, right) = from(strip.left + radius - center.x, strip.right - radius - center.x)
        val (top, bottom) = from(strip.top + radius - center.y, strip.bottom - radius - center.y)
        return Rect(left, top, right, bottom)
    }

    /** In dp: how far to the right and down the ring is from the hole's middle with [style]. */
    fun offset(style: ZenRingStyle, density: Float): Offset {
        val offsets = offsets(size(style, density), density)
        return Offset(
            style.right.orZero().coerceIn(offsets.left, offsets.right),
            style.down.orZero().coerceIn(offsets.top, offsets.bottom),
        )
    }

    fun ring(style: ZenRingStyle, density: Float) = RingShape(
        center = center + offset(style, density) * density,
        radius = size(style, density) * density / 2f,
        stroke = style.strokeInRange * density,
    )

    /** What can be touched for [ring]: around it, but nothing of the player beside the strip. */
    fun touch(ring: RingShape, density: Float): Rect = Rect(ring.center, TOUCH * density / 2f).intersect(strip)
}

internal val ZenRingStyle.strokeInRange: Float get() = stroke.orZero().coerceIn(ZenRingStyle.STROKES)

internal val ZenRingStyle.cornerSizeInRange: Float get() = cornerSize.orZero().coerceIn(ZenRingStyle.CORNER_SIZES)

private fun Float.orZero() = if (isFinite()) this else 0f

/** The hole of this cutout, or null if there is none a ring makes sense around, such as a wide notch. */
internal fun ScreenCutout.cameraHole(density: Float): CameraHole? {
    // Back to how the phone was made to be held.
    val back = (4 - rotation) % 4
    val upright = screen.turned(back)
    val strips = listOf(
        Rect(0f, 0f, insets.left, screen.height),
        Rect(0f, 0f, screen.width, insets.top),
        Rect(screen.width - insets.right, 0f, screen.width, screen.height),
        Rect(0f, screen.height - insets.bottom, screen.width, screen.height),
    ).filter { it.width > 0f && it.height > 0f }.map { it.turned(back, screen) }
    val isOutlined = outline.isNotEmpty()
    val holes = if (isOutlined) outline.joined(APART * density) else bounds
    return holes.firstNotNullOfOrNull { found ->
        val shape = found.turned(back, screen)
        val strip = strips.firstOrNull { it.contains(shape.center) } ?: return@firstNotNullOfOrNull null
        val (center, radius) = circleIn(shape, upright, strip, isOutlined) ?: return@firstNotNullOfOrNull null
        CameraHole(upright, center, radius, strip, isOutlined).fitted(density)
    }
}

/** With as much room as the ring that fits needs, or null where there is none for it. */
private fun CameraHole.fitted(density: Float): CameraHole? {
    val ring = Rect(center, fittingSize(FIT_STROKE, density) * density / 2f)
    val spare = SPARE * density
    val wider = when {
        // Along the top or the bottom.
        strip.width >= strip.height && strip.top <= 0f -> strip.copy(bottom = ring.bottom.coerceIn(strip.bottom, strip.bottom + spare))
        strip.width >= strip.height -> strip.copy(top = ring.top.coerceIn(strip.top - spare, strip.top))
        strip.left <= 0f -> strip.copy(right = ring.right.coerceIn(strip.right, strip.right + spare))
        else -> strip.copy(left = ring.left.coerceIn(strip.left - spare, strip.left))
    }
    if (ring.width > min(wider.width, wider.height)) return null
    // Pushed in from the screen's edge it may use up the gap, but not lie on the hole.
    val push = Offset(
        ring.left.coerceIn(wider.left, wider.right - ring.width) - ring.left,
        ring.top.coerceIn(wider.top, wider.bottom - ring.height) - ring.top,
    )
    if (push.getDistance() > GAP * density) return null
    return copy(strip = wider)
}

/** The middle and radius of the hole in [shape], or null if it is a notch. */
private fun circleIn(shape: Rect, screen: Size, strip: Rect, isOutline: Boolean): Pair<Offset, Float>? {
    val isAcross = strip.width >= strip.height
    val along = if (isAcross) shape.width else shape.height
    val deep = if (isAcross) shape.height else shape.width
    if (along <= 0f || deep <= 0f) return null
    val reachesStart = if (isAcross) shape.top <= 1f else shape.left <= 1f
    val reachesEnd = if (isAcross) shape.bottom >= screen.height - 1f else shape.right >= screen.width - 1f
    if (!reachesStart && !reachesEnd) return shape.center to max(along, deep) / 2f
    // Drawn on to the screen's edge. A hole lies some way in from there; what is wider than deep is a notch.
    if (along > deep) return null
    if (!isOutline) {
        // A bounding rectangle has room around the hole, usually as much on either side.
        return shape.center to min(along, deep * 0.6f) / 2f
    }
    val radius = along / 2f
    val inward = when {
        reachesStart -> deep - radius
        isAcross -> screen.height - deep + radius
        else -> screen.width - deep + radius
    }
    return (if (isAcross) Offset(shape.center.x, inward) else Offset(inward, shape.center.y)) to radius
}

/** Those closer to each other than [apart] made one. */
private fun List<Rect>.joined(apart: Float): List<Rect> {
    val joined = mutableListOf<Rect>()
    for (rect in this) {
        var all = rect
        while (true) {
            val near = joined.firstOrNull { it.inflate(apart).overlaps(all) } ?: break
            joined -= near
            all = Rect(min(all.left, near.left), min(all.top, near.top), max(all.right, near.right), max(all.bottom, near.bottom))
        }
        joined += all
    }
    return joined
}

/** The size of a screen of this size once it is turned by [rotation], one of `Surface.ROTATION_…`. */
internal fun Size.turned(rotation: Int): Size =
    if (rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270) Size(height, width) else this

/** Where this point of a [screen] is once that is turned by [rotation], as the system turns the cutout. */
internal fun Offset.turned(rotation: Int, screen: Size): Offset = when (rotation) {
    Surface.ROTATION_90 -> Offset(y, screen.width - x)
    Surface.ROTATION_180 -> Offset(screen.width - x, screen.height - y)
    Surface.ROTATION_270 -> Offset(screen.height - y, x)
    else -> this
}

internal fun Rect.turned(rotation: Int, screen: Size): Rect {
    val a = topLeft.turned(rotation, screen)
    val b = bottomRight.turned(rotation, screen)
    return Rect(min(a.x, b.x), min(a.y, b.y), max(a.x, b.x), max(a.y, b.y))
}

/** The hole as the screen is turned now, for what is drawn in the app's window. */
internal data class CameraOnScreen(
    val hole: CameraHole,
    /** One of `Surface.ROTATION_…`. */
    val rotation: Int,
    /** The window's top left corner on the screen. */
    val window: Offset,
) {
    /** The ring in the window. */
    fun ring(style: ZenRingStyle, density: Float): RingShape =
        hole.ring(style, density).let { it.copy(center = it.center.turned(rotation, hole.screen) - window) }

    /** What can be touched for the ring, in the window. */
    fun touch(style: ZenRingStyle, density: Float): Rect =
        hole.touch(hole.ring(style, density), density).turned(rotation, hole.screen).translate(-window)

    /** As [CameraHole.offsets], to the right and down as the screen is turned now. */
    fun offsets(size: Float, density: Float): Rect = hole.offsets(size, density).turned(rotation, Size.Zero)

    /** As [CameraHole.offset], to the right and down as the screen is turned now. */
    fun offset(style: ZenRingStyle, density: Float): Offset = hole.offset(style, density).turned(rotation, Size.Zero)

    /** [style] with the ring this far from the hole's middle, in dp, to the right and down as the screen is turned now. */
    fun moved(style: ZenRingStyle, offset: Offset): ZenRingStyle {
        val upright = offset.turned((4 - rotation) % 4, Size.Zero)
        // Not -0, which isn't 0 to a data class.
        return style.copy(right = upright.x + 0f, down = upright.y + 0f)
    }
}

/** How visible the ring around the camera is with the player [below] its place: it stays with the hole, and fades. */
internal fun cameraRingAlpha(below: Float, fade: Float): Float = (1f - abs(below) / fade).coerceIn(0f, 1f)
