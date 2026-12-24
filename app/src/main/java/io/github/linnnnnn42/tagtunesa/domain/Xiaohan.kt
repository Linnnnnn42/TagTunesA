package io.github.linnnnnn42.tagtunesa.domain

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min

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

/**
 * How far along a stroke's [spine] (a polyline of x, y pairs) any point beside it lies, for colour
 * soaking along the stroke. It's the mean of the distances along the spine, those of the spine's
 * points near the given one counting most: beside a straight spine just the distance to the point
 * across from it, and round a bend a value that turns with it, without the jump that the nearest
 * point makes on a bend's inner side. [spread] is how far along the spine the mean reaches.
 */
class SoakField(spine: FloatArray, private val spread: Float) {
    val length = Xiaohan.length(spine)

    /** Points evenly along the spine, which goes straight on at both ends, or the mean would lean there. */
    private val x: FloatArray
    private val y: FloatArray
    private val s: FloatArray

    init {
        val count = ceil((length + 2 * REACH * spread) / (spread * STEP)).toInt() + 1
        s = FloatArray(count) { -REACH * spread + it * spread * STEP }
        x = FloatArray(count)
        y = FloatArray(count)
        val last = spine.size / 2 - 2
        var segment = 0
        var start = 0f
        var size = Xiaohan.length(spine.copyOfRange(0, 4))
        for (i in 0 until count) {
            while (segment < last && s[i] > start + size) {
                segment++
                start += size
                size = Xiaohan.length(spine.copyOfRange(segment * 2, segment * 2 + 4))
            }
            val t = (s[i] - start) / size
            x[i] = spine[segment * 2] + (spine[segment * 2 + 2] - spine[segment * 2]) * t
            y[i] = spine[segment * 2 + 1] + (spine[segment * 2 + 3] - spine[segment * 2 + 1]) * t
        }
    }

    /** How far along the spine (px, py) lies, from 0 to [length]. */
    fun at(px: Float, py: Float): Float {
        fun square(i: Int) = (x[i] - px) * (x[i] - px) + (y[i] - py) * (y[i] - py)
        var nearest = Float.MAX_VALUE
        for (i in s.indices) nearest = min(nearest, square(i))
        var sum = 0f
        var weights = 0f
        for (i in s.indices) {
            val weight = exp((nearest - square(i)) / (2 * spread * spread))
            sum += weight * s[i]
            weights += weight
        }
        return (sum / weights).coerceIn(0f, length)
    }

    /**
     * [at] the middles of a grid's cells of size [cell], row by row, [width] to a row, the first at
     * ([left], [top]); [ink] tells which cells the stroke is in. Where a stroke turns back on itself
     * (a hook) its two sides lie so close that the values still climb steeply between them: in the
     * ink they are evened out, to climb at most [STEEPEST] times as fast as along a straight spine.
     */
    fun grid(left: Float, top: Float, width: Int, cell: Float, ink: BooleanArray): FloatArray {
        val values = FloatArray(ink.size) { at(left + (it % width + 0.5f) * cell, top + (it / width + 0.5f) * cell) }
        // Halfway between the highest values that stay under these and climb no faster, and the lowest that stay over them.
        val under = limited(values, width, cell * STEEPEST, ink)
        val over = limited(FloatArray(values.size) { -values[it] }, width, cell * STEEPEST, ink)
        return FloatArray(values.size) { (under[it] - over[it]) / 2 }
    }

    /** The highest values no higher than [values] that differ by at most [step] from a cell to the next in the [ink]. */
    private fun limited(values: FloatArray, width: Int, step: Float, ink: BooleanArray): FloatArray {
        val out = values.copyOf()
        val height = values.size / width
        var changed = true
        fun pass(cells: IntProgression) {
            for (i in cells) {
                if (!ink[i]) continue
                for (dy in -1..1) for (dx in -1..1) {
                    val column = i % width + dx
                    val row = i / width + dy
                    if (column !in 0 until width || row !in 0 until height || !ink[row * width + column]) continue
                    val most = out[row * width + column] + step * hypot(dx.toFloat(), dy.toFloat())
                    if (most < out[i]) {
                        out[i] = most
                        changed = true
                    }
                }
            }
        }
        // There and back carries a value along a straight way; again, for one round corners.
        while (changed) {
            changed = false
            pass(out.indices)
            pass(out.indices.reversed())
        }
        return out
    }

    private companion object {
        /** In spreads: how far the spine goes on past its ends, and how far apart its points are. */
        const val REACH = 3f
        const val STEP = 0.5f

        /** See [grid]. */
        const val STEEPEST = 2f
    }
}
