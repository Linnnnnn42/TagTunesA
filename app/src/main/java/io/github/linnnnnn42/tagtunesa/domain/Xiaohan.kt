package io.github.linnnnnn42.tagtunesa.domain

import kotlin.math.floor
import kotlin.math.hypot

/**
 * The maths of the nine-nines winter charts (九九消寒图) of Zen mode: 81 units (petals of a plum
 * branch, or strokes of nine characters) coloured one at a time as a phase goes by. Everything is
 * a pure function of the phase's progress, so the same progress always draws the same picture.
 */
object Xiaohan {
    /** Nine groups (blossoms or characters) of nine units (petals or strokes). */
    const val GROUPS = 9
    const val PER_GROUP = 9
    const val UNITS = GROUPS * PER_GROUP

    /**
     * Where the colouring is at [progress] (0..1, clamped): [filled] units are fully coloured, and
     * the next one, if there is one, is coloured to [depth] (0..1). At 1 all 81 are filled.
     */
    fun at(progress: Float): XiaohanState {
        val units = progress.coerceIn(0f, 1f) * UNITS
        val filled = floor(units).toInt().coerceAtMost(UNITS)
        val depth = if (filled == UNITS) 0f else units - filled
        return XiaohanState(filled, depth)
    }

    /**
     * [at] in steps too small to see ([ZenProgress.STEPS_PER_UNIT] to a unit), so that a chart is
     * painted again only when it would look otherwise. A unit still ends exactly full.
     */
    fun stepped(progress: Float): XiaohanState =
        at(progress).let { it.copy(depth = floor(it.depth * ZenProgress.STEPS_PER_UNIT) / ZenProgress.STEPS_PER_UNIT) }

    /**
     * How far colour soaking along a stroke [length] long has got at [depth]: fully coloured up to
     * the returned range's start, fading out to nothing at its end, [feather] further on. At depth
     * 0 nothing shows (the fade ends where the stroke starts); at 1 all of it is fully coloured.
     */
    fun soak(depth: Float, length: Float, feather: Float): ClosedFloatingPointRange<Float> {
        val end = depth.coerceIn(0f, 1f) * (length + feather)
        return (end - feather)..end
    }

    /** The length of a polyline of x, y pairs. */
    fun length(points: FloatArray): Float {
        var total = 0f
        for (i in 2 until points.size step 2) {
            total += hypot(points[i] - points[i - 2], points[i + 1] - points[i - 1])
        }
        return total
    }

    /**
     * The point [distance] along a polyline of x, y pairs, clamped to its ends, with the index of
     * the segment it lies on (0 for the first).
     */
    fun along(points: FloatArray, distance: Float): PolylinePoint {
        val segments = points.size / 2 - 1
        var left = distance.coerceAtLeast(0f)
        for (segment in 0 until segments) {
            val x0 = points[segment * 2]
            val y0 = points[segment * 2 + 1]
            val x1 = points[segment * 2 + 2]
            val y1 = points[segment * 2 + 3]
            val d = hypot(x1 - x0, y1 - y0)
            if (left <= d || segment == segments - 1) {
                val t = if (d == 0f) 1f else (left / d).coerceAtMost(1f)
                return PolylinePoint(segment, x0 + (x1 - x0) * t, y0 + (y1 - y0) * t)
            }
            left -= d
        }
        return PolylinePoint(0, points[0], points[1])
    }
}

/** See [Xiaohan.at]. The unit being coloured is number [filled] (0-based), when below 81. */
data class XiaohanState(val filled: Int, val depth: Float) {
    /** The group (blossom or character) of the unit being coloured. */
    val group: Int get() = filled / Xiaohan.PER_GROUP

    /** Its place in the group. */
    val member: Int get() = filled % Xiaohan.PER_GROUP

    /** Whether unit [index] (0-based) is fully coloured. */
    fun isFilled(index: Int): Boolean = index < filled

    /** How far unit [index] is coloured: 1 when filled, [depth] for the current one, else 0. */
    fun depthOf(index: Int): Float = when {
        index < filled -> 1f
        index == filled -> depth
        else -> 0f
    }
}

/** A point on a polyline, on its [segment]-th segment. */
data class PolylinePoint(val segment: Int, val x: Float, val y: Float)
