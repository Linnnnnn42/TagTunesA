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
 * The plum chart's branch, as a brush lays it down: an uneven pale wash first, broad damp strokes
 * over it, then a half-dry brush dragged along the wood, whose hairs part and catch on the silk
 * and leave the wash showing between them (飞白). The hairs also make the wood's edges; ink is
 * pressed in only where it turns and in the shade. Dots of ink and moss (点苔) sit on the old wood.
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
    /** How far up it starts turning green. */
    val greenFrom: Float = 0f,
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

    /** Draws the boughs back to front. */
    fun DrawScope.drawBranch(palette: PlumPalette) {
        for (b in boughs) {
            fun wash(t: Float) = mix(mix(palette.silk, palette.bark, WASH), palette.shoot, t)
            drawPath(b.body, Brush.linearGradient(
                0f to wash(b.green.start), b.greenFrom to wash(b.green.start), 1f to wash(b.green.endInclusive), start = b.base, end = b.tip,
            ))
            clipPath(b.body) {
                for (band in b.shade) drawPath(band, palette.barkShade.copy(alpha = .075f))
                for (damp in b.damp) drawPath(damp, palette.barkShade.copy(alpha = .10f))
                for (pool in b.pools) drawPath(pool, palette.barkLine.copy(alpha = .10f))
            }
            drawPath(b.bare, palette.bare)
            b.hairs.forEachIndexed { i, hairs -> drawPath(hairs, palette.barkLine.copy(alpha = HAIR_INK[i])) }
            drawPath(b.accents, palette.barkLine.copy(alpha = .82f))
            drawPath(b.dots, palette.barkLine.copy(alpha = .88f))
            drawPath(b.moss, palette.moss)
        }
    }

    private companion object {
        /** How dark the brush's hairs are, from the driest to the wettest. */
        val HAIR_INK = floatArrayOf(.24f, .46f, .78f)

        /** How much of the bark's colour the first wash has. */
        const val WASH = .88f
    }
}

/**
 * A point of a bough's middle: where, its normal, how far along, how far out each edge is, how far
 * it would be were the wood smooth, and how sharply it turns.
 */
private class Station(
    val at: Offset, val normal: Offset, val s: Float, val left: Float, val right: Float, val smooth: Float, val turn: Float,
) {
    /** The point [across] the bough: -1 its left edge, 0 the middle, 1 its right edge. Away from the edges their bumps die out. */
    fun across(across: Float): Offset {
        val edge = min(1f, abs(across)).pow(5)
        return at + normal * (across * (smooth + ((if (across < 0) left else right) - smooth) * edge))
    }

    val width get() = left + right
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
            val steps = max(6, ((points[i + 1] - points[i]).getDistance() / SPACING).toInt())
            for (k in 0 until steps) {
                val t = k / steps.toFloat()
                val a = 2 * t * t * t - 3 * t * t + 1
                val b = t * t * t - 2 * t * t + t
                val c = -2 * t * t * t + 3 * t * t
                val d = t * t * t - t * t
                middle += points[i] * a + tangent(i) * b + points[i + 1] * c + tangent(i + 1) * d
                // Wood narrows in steps, at its joints, more than evenly.
                val u = t * t * (3 - 2 * t)
                wide += spec.widths[i] + (spec.widths[i + 1] - spec.widths[i]) * u
            }
        }
        middle += points[last]
        wide += spec.widths[last]
        val s = FloatArray(middle.size)
        for (i in 1 until middle.size) s[i] = s[i - 1] + (middle[i] - middle[i - 1]).getDistance()
        fun direction(i: Int): Offset {
            val d = middle[min(i + 1, middle.size - 1)] - middle[max(i - 1, 0)]
            return d / d.getDistance().coerceAtLeast(1e-3f)
        }
        return middle.indices.map { i ->
            val dir = direction(i)
            val normal = Offset(-dir.y, dir.x)
            val before = direction(max(i - 4, 0))
            val after = direction(min(i + 4, middle.size - 1))
            val base = wide[i] / 2 * if (spec.flare) 1f + .35f * exp(-s[i] / (wide[0] * 1.1f)) else 1f
            fun half(side: Int): Float {
                // Old wood wanders a lot, a thin shoot hardly.
                val rough = (wide[i] / 40f).coerceIn(.12f, 1f)
                val wander = (wave(s[i] / 58f, seed * 2 + side) - .5f) * .36f + (wave(s[i] / 23f, seed * 2 + side + 50) - .5f) * .20f +
                    (wave(s[i] / 10f, seed * 2 + side + 90) - .5f) * .09f
                val swell = spec.knots.filter { it.side == side }.sumOf { k ->
                    val x = (s[i] / s.last() - k.at) * s.last() / k.spread
                    (k.size * exp(-x * x)).toDouble()
                }.toFloat()
                return base * (1f + wander * rough) + swell
            }
            Station(middle[i], normal, s[i], half(-1), half(1), base, abs(before.x * after.y - before.y * after.x))
        }
    }

    private companion object {
        /** About how far apart the stations are. */
        const val SPACING = 6f
        const val TENSION = .34f
    }
}

/** A bough ready to draw. */
private class Bough(frame: BoughFrame, private val hidden: (Offset) -> Boolean) {
    val base = frame.stations.first().at
    val tip = frame.stations.last().at
    val green = frame.spec.green
    val greenFrom = frame.spec.greenFrom
    val body: Path

    /** Nested bands deepening toward the side away from the light. */
    val shade: List<Path>

    /** Broad damp strokes along the wood, and pools of ink where it turns and under its knots. */
    val damp: List<Path>
    val pools: List<Path>

    /** The streaks of a half-dry brush along the wood: faint, middling and dark ones. */
    val hairs: List<Path> = List(3) { Path() }

    /** Where the brush skipped and the silk shows through the wash. */
    val bare: Path = Path()

    /** Strokes of nearly black ink where the brush was pressed. */
    val accents: Path = Path()

    /** Dots of ink, and of moss, on old wood. */
    val dots: Path = Path()
    val moss: Path = Path()

    init {
        val st = frame.stations
        val seed = frame.seed
        body = polygon(st.map { it.across(-1f) } + st.asReversed().map { it.across(1f) })
        // The light comes from the upper left.
        val dark = if (st.sumOf { (it.normal.x * .7f + it.normal.y * .7f).toDouble() } >= 0) 1f else -1f
        shade = List(9) { i ->
            polygon(st.map { it.across(dark * (-.35f + 1.2f * (i / 9f).pow(.8f) + .45f * (wave(it.s / 70f + i * .13f, seed + 800) - .5f))) } +
                st.asReversed().map { it.across(dark * 1.1f) })
        }
        damp = damp(frame, dark)
        drag(frame, dark)
        press(frame, dark)
        val wet = ArrayList<Path>()
        for (k in frame.spec.knots) {
            eye(frame, k, wet)
            if (k.moss) moss(frame, k)
        }
        pools = wet
    }

    /** How old the wood is at a station: 0 for a shoot, 1 for the trunk. */
    private fun Station.old() = ((width - 12f) / 46f).coerceIn(0f, 1f)

    /** Broad strokes of thin ink laid along the wood while the wash was damp, more of them in the shade. */
    private fun damp(frame: BoughFrame, dark: Float): List<Path> {
        val st = frame.stations
        val seed = frame.seed * 700
        val out = ArrayList<Path>()
        for (n in 0 until (frame.length / 16f).toInt()) {
            val i = (fixedNoise(seed, n) * (st.size - 12)).toInt()
            val run = 16 + (fixedNoise(seed, 100 + n) * 40).toInt()
            val width = st[i].width
            if (width < 20f) continue
            val place = dark * (fixedNoise(seed, 200 + n).pow(.7f) * 1.7f - .75f)
            val stroke = (i..min(i + run, st.size - 1)).map { st[it].across(place + .22f * (wave(it / 16f, seed + n) - .5f)) }
            val weight = width * (.03f + .09f * fixedNoise(seed, 300 + n))
            out += ribbon(stroke) { t -> weight * min(1f, min(t * 5f + .15f, (1f - t) * 2.5f)) * (.7f + .6f * wave(t * 5f, seed + n + 400)) }
        }
        return out
    }

    /**
     * The ink dragged along the wood by a half-dry brush. Each hair runs at its own place across
     * the wood and leaves ink where it presses: nearly all along the shaded side and at the turns,
     * in broken streaks elsewhere, hardly at all on the lit side; and the silk's threads break it up
     * the more the drier it is. The outermost hairs make the wood's edges.
     */
    private fun drag(frame: BoughFrame, dark: Float) {
        val st = frame.stations
        val seed = frame.seed * 1000
        val widest = st.maxOf { it.width }
        val count = max(4, (widest / HAIR).toInt())
        for (h in 0 until count) {
            val place = -1.02f + 2.04f * (h + .8f * (fixedNoise(seed, h) - .5f)) / (count - 1)
            val side = place * dark
            val rim = max(0f, abs(place) - .86f) / .14f
            // Neighbouring hairs clot together, so the streaks are of every width.
            val clot = wave(h / 3.2f, seed + 3)
            val weight = .8f + 1.1f * fixedNoise(seed + h, 70)
            val stretch = 34f + 50f * fixedNoise(seed, 300 + h)
            var run = ArrayList<Offset>()
            var press = 0f
            var skipped = ArrayList<Offset>()
            fun land() {
                if (skipped.size > 1) bare.addPath(ribbon(skipped) { t -> weight * .95f * min(1f, min(t, 1f - t) * 4f + .2f) })
                skipped = ArrayList()
            }
            fun lift() {
                if (run.size > 1) {
                    val ink = press / run.size
                    val level = if (ink > .40f) 2 else if (ink > .20f) 1 else 0
                    hairs[level].addPath(ribbon(run) { t -> weight * (if (level == 2) 1.2f else 1f) * min(1f, min(t * 6f, (1f - t) * 4f) + .25f) })
                }
                run = ArrayList()
                press = 0f
            }
            for (i in st.indices) {
                val x = st[i]
                // Where the wood is thin fewer hairs fit on it.
                val fits = fixedNoise(seed + 7, h) < x.width / widest
                val wet = .44f + .27f * side + .55f * min(.5f, x.turn) + .85f * x.old() * (wave(x.s / 120f, seed + 11) - .5f) +
                    .34f * (clot - .5f) + rim * (if (side > 0) .22f else .30f) + (1f - x.old()) * .06f
                val over = wet - .66f * wave(x.s / stretch, seed + 20 + h) - .62f * (fixedNoise(seed + 40 + h, i) - .30f)
                val point = x.across(place + .05f * (wave(x.s / 80f, seed + 500 + h / 4) - .5f))
                if (fits && over > 0f && !(rim > 0f && hidden(point))) {
                    run += point
                    press += over
                } else {
                    lift()
                }
                if (fits && over < -.24f && x.width > 30f) skipped += point else land()
            }
            lift()
            land()
        }
    }

    /**
     * The few strokes that carry the drawing: pressed hard at the turns and trailing off dry, along
     * the shaded edge mostly and now and then on the lit one, with short ones within the old wood.
     */
    private fun press(frame: BoughFrame, dark: Float) {
        val st = frame.stations
        val seed = frame.seed * 90
        var i = 2
        var n = 0
        while (i < st.size - 5) {
            val here = (i until min(i + 12, st.size - 4)).maxBy { st[it].turn }
            val x = st[here]
            val old = x.old()
            val lit = fixedNoise(seed, n) > .74f
            val inside = old > .3f && fixedNoise(seed, 50 + n) > .62f
            val place = when {
                inside -> dark * (.75f * fixedNoise(seed, 100 + n) - .05f)
                lit -> -dark * .985f
                else -> dark * .985f
            }
            val run = if (inside) 5 + (fixedNoise(seed, 150 + n) * 9).toInt() else 9 + (fixedNoise(seed, 150 + n) * 20).toInt()
            val drift = if (inside) dark * .5f * (fixedNoise(seed, 200 + n) - .3f) else 0f
            val stroke = ArrayList<Offset>()
            for (k in here..min(here + run, st.size - 1)) {
                val q = st[k].across((place + drift * (k - here) / run).coerceIn(-1f, 1f))
                if (hidden(q)) break
                stroke += q
            }
            if (stroke.size > 3) {
                val weight = (1.1f + 7.5f * old * (.35f + .65f * fixedNoise(seed, 250 + n))) * if (lit || inside) .6f else 1f
                accents.addPath(ribbon(stroke) { t ->
                    weight * min(1f, t * 7f + .25f) * (1f - t).pow(.75f) * (.7f + .6f * wave(t * 7f, seed + n)) + .2f
                })
            }
            i = here + (run * (.55f + .8f * fixedNoise(seed, 300 + n))).toInt() + 3
            n++
        }
    }

    /** A pool of ink where a twig once grew. */
    private fun eye(frame: BoughFrame, knot: Knot, wet: MutableList<Path>) {
        val x = frame.stations.minBy { abs(it.s - knot.at * frame.length) }
        if (x.width < 34f) return
        val seed = frame.seed * 31 + (knot.at * 1000).toInt()
        val c = x.across(knot.side * .45f)
        val along = Offset(-x.normal.y, x.normal.x)
        val r = min(x.left, x.right) * .30f
        for (k in 0 until 6) wet += blob(c, r * (1.5f - .2f * k), along, seed + k, long = 2.4f)
    }

    /** Dots by a knot in a loose cluster along the edge, large and small: ink, then moss on some. */
    private fun moss(frame: BoughFrame, knot: Knot) {
        val seed = frame.seed * 53 + (knot.at * 1000).toInt()
        repeat(16) { n ->
            val s = knot.at * frame.length + (fixedNoise(seed, n) + fixedNoise(seed, 90 + n) - 1f) * 70f
            val x = frame.stations.minBy { abs(it.s - s) }
            val c = x.across(knot.side * (.98f - .6f * fixedNoise(seed, 20 + n).pow(2.4f)))
            val r = 1.7f + 4.6f * fixedNoise(seed, 40 + n).pow(2.2f)
            // Set down with the tip of the brush, slanting.
            val slant = Offset(.8f, .35f + .5f * fixedNoise(seed, 60 + n))
            val along = slant / slant.getDistance()
            dots.addPath(blob(c, r, along, seed + n, long = 1.4f))
            if (n % 3 == 0) moss.addPath(blob(c - Offset(.35f, .45f) * r, r * .8f, along, seed + n + 200, long = 1.35f))
        }
    }

    private fun blob(c: Offset, r: Float, along: Offset, seed: Int, long: Float = 1.7f): Path {
        val side = Offset(-along.y, along.x)
        return polygon(List(22) { k ->
            val a = k * 2 * PI.toFloat() / 22
            val q = r * (.75f + .4f * wave(k / 3.5f, seed)) * if (k > 18) 1f - (k - 18) * .02f else 1f
            c + along * (cos(a) * q * long) + side * (sin(a) * q)
        })
    }

    private companion object {
        /** About how far apart the brush's hairs are. */
        const val HAIR = 1.45f
    }
}

/** Smooth noise in 0..1 along [x], fixed by [seed]. */
private fun wave(x: Float, seed: Int): Float {
    val i = floor(x).toInt()
    val f = x - i
    val u = f * f * (3 - 2 * f)
    return fixedNoise(seed, i) * (1 - u) + fixedNoise(seed, i + 1) * u
}
