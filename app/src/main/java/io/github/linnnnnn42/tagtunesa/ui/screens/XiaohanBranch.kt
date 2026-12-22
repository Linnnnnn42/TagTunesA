package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/*
 * The plum chart's branch: old wood turning at angles, with knots, broken outlines and bark
 * strokes (皴) that follow its form, and the young shoots growing out of it.
 */

/** A swelling of a bough's outline [size] high at [at] (0..1 along it) on [side] (-1 left, 1 right), with [moss] near it or not. */
internal class Knot(val at: Float, val side: Int, val size: Float, val spread: Float = 16f, val moss: Boolean = false)

/**
 * A bough by hand: the points its middle goes through from the base, how wide it is at each, its
 * knots, and how green it is at the base and the tip (0 old wood, 1 a green shoot).
 */
internal class BoughSpec(
    val points: List<Offset>,
    val widths: List<Float>,
    val green: ClosedFloatingPointRange<Float>,
    val knots: List<Knot> = emptyList(),
    /** Whether the base widens into the wood it grows from. */
    val flare: Boolean = true,
)

/** The branch [specs] draw, back to front. */
internal class Branch(specs: List<BoughSpec>) {
    private val boughs: List<Bough>
    private val wood: Path

    init {
        val frames = specs.mapIndexed { i, s -> BoughFrame(s, i + 1) }
        // An outline stops where it runs into another bough, so the boughs grow together.
        boughs = frames.map { frame -> Bough(frame) { p -> frames.any { it !== frame && it.covers(p) } } }
        wood = Path().apply { for (b in boughs) addPath(b.body) }
    }

    /** Draws [shadow] on the wood only. */
    fun DrawScope.drawOnWood(shadow: DrawScope.() -> Unit) = clipPath(wood) { shadow() }

    /** Draws the boughs back to front: washes, bark, then lines. */
    fun DrawScope.drawBranch(palette: PlumPalette) {
        for (b in boughs) {
            fun wash(t: Float) = mix(palette.bark, palette.shoot, t)
            drawPath(b.body, Brush.linearGradient(listOf(wash(b.green.start), wash(b.green.endInclusive)), start = b.base, end = b.tip))
            for (band in b.shade) drawPath(band, palette.barkShade.copy(alpha = .085f))
            for (band in b.light) drawPath(band, palette.barkLight.copy(alpha = .12f))
            drawPath(b.pools, palette.barkShade.copy(alpha = .22f))
            drawPath(b.barkPale, palette.barkLine.copy(alpha = .38f))
            drawPath(b.barkDark, palette.barkLine.copy(alpha = .62f))
            drawPath(b.edges, palette.line)
            drawPath(b.moss, palette.moss)
        }
    }
}

/** A point of a bough's middle: where, its normal, how far along, and how far out each edge is. */
private class Station(val at: Offset, val normal: Offset, val s: Float, val left: Float, val right: Float) {
    /** The point [across] the bough: -1 its left edge, 0 the middle, 1 its right edge. */
    fun across(across: Float) = at + normal * if (across < 0) across * left else across * right
}

/** A bough's form: its [stations], and whether a point is inside it. */
private class BoughFrame(val spec: BoughSpec, val seed: Int) {
    val stations: List<Station> = stations()
    val length = stations.last().s
    private val bounds = (stations.map { it.across(-1f) } + stations.map { it.across(1f) }).let { all ->
        Rect(all.minOf { it.x }, all.minOf { it.y }, all.maxOf { it.x }, all.maxOf { it.y })
    }

    fun covers(p: Offset): Boolean {
        if (!bounds.contains(p)) return false
        val near = stations.minBy { (it.at - p).getDistanceSquared() }
        if (near === stations.first() || near === stations.last()) return false
        val d = p - near.at
        val across = d.x * near.normal.x + d.y * near.normal.y
        return across > -near.left + 1f && across < near.right - 1f
    }

    private fun stations(): List<Station> {
        val points = spec.points
        val last = points.size - 1
        val middle = ArrayList<Offset>()
        val wide = ArrayList<Float>()
        // A tight spline: nearly straight between the points and turning at them, as plum wood does.
        fun tangent(i: Int) = (points[min(i + 1, last)] - points[max(i - 1, 0)]) * TENSION
        for (i in 0 until last) {
            for (k in 0 until STEPS) {
                val t = k / STEPS.toFloat()
                val a = 2 * t * t * t - 3 * t * t + 1
                val b = t * t * t - 2 * t * t + t
                val c = -2 * t * t * t + 3 * t * t
                val d = t * t * t - t * t
                middle += points[i] * a + tangent(i) * b + points[i + 1] * c + tangent(i + 1) * d
                wide += spec.widths[i] + (spec.widths[i + 1] - spec.widths[i]) * t
            }
        }
        middle += points[last]
        wide += spec.widths[last]
        val s = FloatArray(middle.size)
        for (i in 1 until middle.size) s[i] = s[i - 1] + (middle[i] - middle[i - 1]).getDistance()
        return middle.indices.map { i ->
            val d = middle[min(i + 1, middle.size - 1)] - middle[max(i - 1, 0)]
            val normal = Offset(-d.y, d.x) / d.getDistance().coerceAtLeast(1e-3f)
            val base = wide[i] / 2 * if (spec.flare) 1f + .7f * exp(-s[i] / (wide[0] * 1.1f)) else 1f
            fun half(side: Int): Float {
                // Old wood wanders a lot, a thin shoot hardly.
                val rough = (wide[i] / 40f).coerceIn(.12f, 1f)
                val wander = (wave(s[i] / 34f, seed * 2 + side) - .5f) * .34f + (wave(s[i] / 13f, seed * 2 + side + 50) - .5f) * .13f
                val swell = spec.knots.filter { it.side == side }.sumOf { k ->
                    val x = (s[i] / s.last() - k.at) * s.last() / k.spread
                    (k.size * exp(-x * x)).toDouble()
                }.toFloat()
                return base * (1f + wander * rough) + swell
            }
            Station(middle[i], normal, s[i], half(-1), half(1))
        }
    }

    private companion object {
        const val STEPS = 30
        const val TENSION = .34f
    }
}

/** A bough ready to draw. */
private class Bough(frame: BoughFrame, hidden: (Offset) -> Boolean) {
    /** How old its wood is: 0 for a shoot, 1 for the trunk. */
    private val old = ((frame.spec.widths.max() - 14f) / 40f).coerceIn(0f, 1f)
    val base = frame.stations.first().at
    val tip = frame.stations.last().at
    val green = frame.spec.green
    val body: Path
    /** Nested bands deepening toward the side away from the light, and lighter ones toward it. */
    val shade: List<Path>
    val light: List<Path>
    /** Pools of ink where the wood turns and under its knots. */
    val pools: Path = Path()
    /** Bark strokes, pale and dark, and the broken outlines. */
    val barkPale: Path = Path()
    val barkDark: Path = Path()
    val edges: Path = Path()
    /** Moss dots (苔点) along the lit edge of old wood. */
    val moss: Path = Path()

    init {
        val st = frame.stations
        val seed = frame.seed
        fun band(from: Float, to: Float) = polygon(st.map { it.across(from) } + st.asReversed().map { it.across(to) })
        body = band(-1f, 1f)
        // The light comes from the upper left.
        val dark = if (st.sumOf { (it.normal.x * .5f + it.normal.y).toDouble() } >= 0) 1f else -1f
        shade = List(8) { band(dark * (-.25f + 1.15f * (it / 8f).pow(.8f)), dark) }
        light = List(4) { band(-dark * .92f, -dark * (.25f + .16f * it)) }
        for (side in intArrayOf(-1, 1)) edge(frame, side, side.toFloat() == dark, hidden)
        if (old > 0f) bark(frame, dark)
        if (old > .2f) {
            for (k in frame.spec.knots) {
                eye(frame, k)
                if (k.moss) moss(frame, k, -dark)
            }
            var i = 6 + (fixedNoise(seed, 400) * 10).toInt()
            var n = 0
            while (i < st.size - 4) {
                pool(st[i], dark * (.25f + .5f * fixedNoise(seed, 410 + n)), seed * 100 + n)
                i += 15 + (fixedNoise(seed, 430 + n) * 20).toInt()
                n++
            }
        }
    }

    /** One outline, laid down in separate strokes that taper, lift and start again. */
    private fun edge(frame: BoughFrame, side: Int, heavy: Boolean, hidden: (Offset) -> Boolean) {
        val seed = frame.seed * 7 + side
        val st = frame.stations
        val weight = (.8f + 1.0f * old) * if (heavy) 1.2f else .85f
        var i = 0
        var n = 0
        while (i < st.size - 2) {
            val run = (16 + fixedNoise(seed, n) * (if (old > 0f) 34 else 56)).toInt()
            val stroke = ArrayList<Offset>()
            var j = i
            while (j <= min(i + run, st.size - 1)) {
                val p = st[j].across(side * (1f + .03f * old * (fixedNoise(seed, 500 + n) - .5f)))
                if (hidden(p)) break
                stroke += p
                j++
            }
            if (stroke.size > 3) edges.addPath(ribbon(stroke) { t -> weight * (.25f + .75f * sin(PI.toFloat() * t.coerceIn(.04f, .96f)).pow(.5f)) * (.75f + .5f * wave(t * 5f, seed + n)) })
            // Old wood's strokes leave gaps, a shoot's run on into each other.
            val gap = if (old > 0f) (fixedNoise(seed, 700 + n) * 4.6f).toInt() - 2 else -4
            i = max(j + gap, i + 1)
            n++
        }
    }

    /** Bark strokes along the wood: long dry ones, and short cracks hooking across it, thickest on the dark side. */
    private fun bark(frame: BoughFrame, dark: Float) {
        val st = frame.stations
        val seed = frame.seed
        val count = (frame.length * (.10f + .42f * old)).toInt()
        for (n in 0 until count) {
            val i = (fixedNoise(seed, 1000 + n) * (st.size - 14)).toInt()
            // Where it's thin the wood is young and smooth.
            val width = st[i].left + st[i].right
            if (width < 34f && fixedNoise(seed, 9000 + n) > (width - 8f) / 26f) continue
            val lean = fixedNoise(seed, 2000 + n)
            // Two in three on the dark side.
            val across = dark * (if (fixedNoise(seed, 3000 + n) < .68f) .1f + .8f * lean else -.85f * lean)
            val kind = fixedNoise(seed, 4000 + n)
            val stroke: List<Offset>
            val weight: Float
            if (kind < .62f) {
                val run = 5 + (fixedNoise(seed, 5000 + n) * 13).toInt()
                val drift = (fixedNoise(seed, 6000 + n) - .5f) * .35f
                stroke = (0..run).map { k ->
                    val x = st[min(i + k, st.size - 1)]
                    x.across((across + drift * k / run + .05f * sin(k * .7f + n)).coerceIn(-.95f, .95f))
                }
                weight = .7f + 1.3f * fixedNoise(seed, 7000 + n)
            } else {
                // A crack: across the wood, bending along it at its end.
                val reach = .16f + .3f * fixedNoise(seed, 5000 + n)
                stroke = (0..5).map { k ->
                    val t = k / 5f
                    st[min(i + (t * t * 5.2f).toInt(), st.size - 1)].across((across + dark * reach * (t - .5f)).coerceIn(-.95f, .95f)) +
                        (st[min(i + 1, st.size - 1)].at - st[i].at) * (t * t * 2.2f)
                }
                weight = .8f + 1.1f * fixedNoise(seed, 7000 + n)
            }
            val into = if (fixedNoise(seed, 8000 + n) < .45f) barkDark else barkPale
            into.addPath(ribbon(stroke) { t -> weight * (1f - t).pow(.6f) * min(1f, .35f + t * 5f) + .12f })
        }
    }

    /** A knot's eye: rings of bark round where a twig once grew. */
    private fun eye(frame: BoughFrame, knot: Knot) {
        val x = frame.stations[(knot.at * (frame.stations.size - 1)).toInt()]
        val c = x.across(knot.side * .52f)
        val along = Offset(-x.normal.y, x.normal.x)
        val r = min(x.left, x.right) * .34f
        for (ring in 0 until 2) {
            val q = r * (.4f + .42f * ring)
            val start = fixedNoise(frame.seed, 900 + ring) * 6f
            barkDark.addPath(ribbon(List(16) { k ->
                val a = start + (4.4f + ring * .4f) * k / 15f
                c + along * (cos(a) * q * 1.5f) + x.normal * (sin(a) * q * .85f)
            }) { t -> (1.2f - .3f * ring) * sin(PI.toFloat() * t.coerceIn(.05f, .95f)) + .2f })
        }
        pools.addPath(blob(c, r * .75f, along, frame.seed * 31 + (knot.at * 100).toInt()))
    }

    /** A few dots of moss by a knot, scattered over the bough's lit edge. */
    private fun moss(frame: BoughFrame, knot: Knot, lit: Float) {
        val seed = frame.seed * 53 + (knot.at * 100).toInt()
        repeat(7) { n ->
            val i = ((knot.at + (fixedNoise(seed, n) - .5f) * .055f) * (frame.stations.size - 1)).toInt().coerceIn(0, frame.stations.size - 1)
            val x = frame.stations[i]
            val c = x.across(lit * (1.04f - .5f * fixedNoise(seed, 20 + n).pow(2)))
            moss.addPath(blob(c, 1.6f + 2.2f * fixedNoise(seed, 40 + n), x.normal, seed + n, long = 1.25f))
        }
    }

    private fun pool(x: Station, across: Float, seed: Int) {
        val along = Offset(-x.normal.y, x.normal.x)
        val room = min(x.left, x.right) * (1f - abs(across)) * .7f
        pools.addPath(blob(x.across(across), room, along, seed))
    }

    private fun blob(c: Offset, r: Float, along: Offset, seed: Int, long: Float = 1.7f): Path {
        val side = Offset(-along.y, along.x)
        return polygon(List(22) { k ->
            val a = k * 2 * PI.toFloat() / 22
            val q = r * (.75f + .4f * wave(k / 3.5f, seed)) * if (k > 18) 1f - (k - 18) * .02f else 1f
            c + along * (cos(a) * q * long) + side * (sin(a) * q)
        })
    }
}

/** Smooth noise in 0..1 along [x], fixed by [seed]. */
private fun wave(x: Float, seed: Int): Float {
    val i = floor(x).toInt()
    val f = x - i
    val u = f * f * (3 - 2 * f)
    return fixedNoise(seed, i) * (1 - u) + fixedNoise(seed, i + 1) * u
}
