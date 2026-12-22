package io.github.linnnnnn42.tagtunesa.ui.screens

import android.graphics.Matrix
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import io.github.linnnnnn42.tagtunesa.domain.Xiaohan
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/*
 * The plum chart's blossoms. A petal is drawn from two hand-set curves: its outline, and the curl,
 * the petal's own wavy margin where it has rolled over onto the face. Between the two lies the
 * rim, showing the petal's back.
 */

/**
 * A petal's outline by hand: cubic Béziers in its own frame, from its claw at (0, 0) up the -y
 * flank to the tip near (1, 0) and back down the +y flank. [first] is the first handle; then each
 * curve is given by its second handle and its end, its first handle mirroring the one before, so
 * the outline is smooth all the way round but at the claw.
 */
private class Lobe(vararg first: Float) {
    /** The outline as points, evenly spaced, from the claw round to the claw. */
    val points: List<Offset>

    init {
        val dense = ArrayList<Offset>()
        var from = Offset.Zero
        var handle = Offset(first[0], first[1])
        dense += from
        for (i in 2 until first.size step 4) {
            val second = Offset(first[i], first[i + 1])
            val to = Offset(first[i + 2], first[i + 3])
            for (k in 1..STEPS) dense += cubic(from, handle, second, to, k / STEPS.toFloat())
            handle = to * 2f - second
            from = to
        }
        points = resample(round(resample(dense, POINTS)), POINTS)
    }

    /** Softens any corner between the curves; the claw stays put. */
    private fun round(line: List<Offset>): List<Offset> {
        var out = line
        repeat(ROUNDING) {
            out = out.mapIndexed { i, q -> if (i == 0 || i == out.size - 1) q else (out[i - 1] + q * 2f + out[i + 1]) / 4f }
        }
        return out
    }

    private companion object {
        const val STEPS = 24
        const val POINTS = 96
        const val ROUNDING = 22
    }
}

/**
 * A curl by hand: where along the outline it leaves (0..1 from claw to claw, the tip near 0.5),
 * then pairs of how far along and how deep inside the outline (in petal lengths) it passes, then
 * where it meets the outline again. It leaves and meets it along the outline's own direction.
 */
private class Curl(vararg val knots: Float)

private val lobes = listOf(
    // 0: broad, its right shoulder low.
    Lobe(.06f, -.14f, .22f, -.42f, .47f, -.455f, .83f, -.41f, .905f, -.25f, 1f, -.04f, .985f, .11f, .83f, .455f, .62f, .45f, .14f, .19f, 0f, 0f),
    // 1: a shallow dent off the tip.
    Lobe(.08f, -.10f, .20f, -.36f, .42f, -.43f, .80f, -.46f, .92f, -.25f, .972f, -.06f, .960f, .03f, .985f, .20f, .92f, .30f, .66f, .485f, .50f, .44f, .12f, .16f, 0f, 0f),
    // 2: an egg leaning to the right.
    Lobe(.05f, -.12f, .22f, -.33f, .45f, -.40f, .78f, -.45f, .91f, -.31f, 1.03f, -.13f, 1f, .05f, .95f, .30f, .78f, .40f, .42f, .50f, .28f, .33f, .08f, .10f, 0f, 0f),
    // 3: wide and flat-tipped.
    Lobe(.04f, -.18f, .17f, -.45f, .40f, -.49f, .74f, -.52f, .86f, -.34f, .97f, -.14f, .955f, .03f, .95f, .26f, .83f, .39f, .62f, .53f, .42f, .47f, .10f, .22f, 0f, 0f),
    // 4: full on the left, sloping away on the right.
    Lobe(.10f, -.12f, .30f, -.46f, .56f, -.47f, .90f, -.43f, .965f, -.20f, 1.01f, .02f, .93f, .17f, .76f, .41f, .53f, .42f, .16f, .24f, 0f, 0f),
    // 5: nearly round.
    Lobe(.05f, -.15f, .20f, -.40f, .44f, -.44f, .80f, -.47f, .93f, -.22f, 1.02f, 0f, .94f, .20f, .78f, .47f, .50f, .46f, .13f, .22f, 0f, 0f),
    // 6: slender.
    Lobe(.08f, -.10f, .26f, -.34f, .50f, -.38f, .84f, -.40f, .95f, -.20f, 1.03f, 0f, .97f, .16f, .84f, .40f, .58f, .40f, .18f, .20f, 0f, 0f),
    // 7: a gently waving edge.
    Lobe(.06f, -.13f, .18f, -.37f, .38f, -.42f, .60f, -.50f, .74f, -.42f, .93f, -.34f, .95f, -.14f, .98f, .02f, .985f, .10f, .95f, .33f, .80f, .40f, .56f, .50f, .40f, .42f, .10f, .18f, 0f, 0f),
    // 8, 9: short and cupped, for the inner petals.
    Lobe(.02f, -.20f, .16f, -.44f, .42f, -.47f, .80f, -.48f, .92f, -.20f, 1f, .06f, .88f, .27f, .70f, .50f, .42f, .47f, .06f, .26f, 0f, 0f),
    Lobe(0f, -.16f, .10f, -.38f, .34f, -.46f, .68f, -.52f, .86f, -.33f, 1.04f, -.10f, .97f, .12f, .88f, .40f, .60f, .46f, .16f, .40f, 0f, 0f),
)

private val curls = listOf(
    // 0: over the tip, two waves.
    Curl(.30f, .37f, .035f, .44f, .12f, .50f, .10f, .57f, .135f, .66f, .06f, .76f),
    // 1: from the tip down the right.
    Curl(.42f, .48f, .07f, .53f, .15f, .585f, .11f, .65f, .12f, .73f, .045f, .82f),
    // 2: up the left side.
    Curl(.14f, .21f, .06f, .27f, .055f, .33f, .12f, .40f, .095f, .47f, .03f, .55f),
    // 3: a sliver.
    Curl(.38f, .46f, .03f, .54f, .045f, .62f, .02f, .70f),
    // 4: folded deep at the tip.
    Curl(.34f, .39f, .05f, .45f, .16f, .515f, .17f, .57f, .10f, .64f, .085f, .72f),
    // 5: long and gentle.
    Curl(.26f, .34f, .07f, .43f, .11f, .50f, .07f, .58f, .06f, .66f, .11f, .74f, .07f, .82f),
    // 6: low on the right.
    Curl(.56f, .62f, .04f, .68f, .11f, .74f, .075f, .80f, .10f, .88f),
    // 7: a short one at the tip.
    Curl(.36f, .42f, .09f, .47f, .125f, .52f, .085f, .58f, .105f, .63f, .05f, .69f),
    // 8: rolled in from the left, thinning to a thread along the tip.
    Curl(.18f, .23f, .05f, .29f, .14f, .345f, .125f, .40f, .06f, .47f, .045f, .54f, .02f, .60f),
    // 9: a thread over the tip, then a deep fold on the right.
    Curl(.40f, .47f, .025f, .54f, .04f, .61f, .13f, .66f, .15f, .71f, .09f, .76f, .06f, .80f),
    // 10: a small nick folded over beside the tip.
    Curl(.43f, .47f, .07f, .51f, .10f, .55f, .055f, .61f),
    // 11: three soft waves over the tip.
    Curl(.28f, .33f, .06f, .38f, .045f, .44f, .115f, .50f, .08f, .56f, .13f, .62f, .075f, .67f, .08f, .74f),
)

/**
 * How a petal sits in its blossom: pointing at [angle] degrees clockwise from the top, [length]
 * and [width] of the blossom's radius, with outline [lobe] and curl [curl]; [flip] mirrors both.
 */
internal class PetalSpec(val angle: Float, val length: Float, val width: Float, val lobe: Int, val curl: Int, val flip: Boolean)

private fun p(angle: Int, length: Float, width: Float, lobe: Int, curl: Int, flip: Boolean = false) =
    PetalSpec(angle.toFloat(), length, width, lobe, curl, flip)

/**
 * A blossom: its outer petals, then its inner ones, each clockwise from the top, which is the
 * order they're coloured in. [stack] lists them from the bottom up, as they overlap. It faces
 * [tilt] degrees away from the viewer, toward [facing] degrees clockwise from the top.
 */
internal class BlossomSpec(val outer: List<PetalSpec>, val inner: List<PetalSpec>, val stack: List<Int>, val tilt: Float, val facing: Float)

internal val blossomSpecs = listOf(
    BlossomSpec(
        outer = listOf(p(8, .97f, .95f, 0, 0), p(81, .93f, .99f, 4, 3), p(149, 1f, .92f, 1, 1), p(221, .91f, .97f, 5, 5, true), p(292, .98f, .92f, 7, 2)),
        inner = listOf(p(36, .57f, .58f, 8, 7), p(124, .49f, .55f, 9, 10, true), p(222, .53f, .56f, 5, 4), p(310, .47f, .53f, 9, 2)),
        stack = listOf(3, 1, 4, 2, 0, 7, 6, 8, 5), tilt = 14f, facing = 200f,
    ),
    BlossomSpec(
        outer = listOf(p(-4, .98f, .80f, 2, 11), p(58, .92f, .78f, 6, 9), p(121, .97f, .84f, 5, 3, true), p(178, .90f, .80f, 3, 1), p(236, .96f, .78f, 0, 8, true), p(301, .93f, .82f, 7, 6)),
        inner = listOf(p(22, .62f, .68f, 5, 4, true), p(138, .52f, .64f, 9, 2), p(262, .55f, .62f, 8, 1, true)),
        stack = listOf(5, 0, 3, 1, 4, 2, 7, 8, 6), tilt = 36f, facing = 310f,
    ),
    BlossomSpec(
        outer = listOf(p(-10, .95f, .98f, 3, 8), p(60, .99f, .93f, 2, 5, true), p(133, .93f, 1f, 7, 11), p(203, .98f, .94f, 0, 10), p(277, .95f, .97f, 4, 1, true)),
        inner = listOf(p(12, .50f, .54f, 9, 4), p(98, .56f, .57f, 5, 2, true), p(190, .48f, .55f, 8, 7), p(280, .54f, .55f, 0, 8, true)),
        stack = listOf(4, 2, 0, 3, 1, 5, 7, 8, 6), tilt = 0f, facing = 0f,
    ),
    BlossomSpec(
        outer = listOf(p(14, .94f, .82f, 7, 1), p(72, .97f, .78f, 0, 10, true), p(133, .91f, .82f, 4, 5), p(194, .98f, .77f, 2, 0, true), p(252, .92f, .83f, 5, 2), p(315, .97f, .78f, 6, 3)),
        inner = listOf(p(70, .56f, .66f, 8, 11), p(186, .53f, .64f, 0, 9, true), p(308, .61f, .65f, 9, 0)),
        stack = listOf(2, 0, 4, 1, 5, 3, 7, 6, 8), tilt = 32f, facing = 115f,
    ),
    BlossomSpec(
        outer = listOf(p(2, .99f, .92f, 4, 5, true), p(74, .94f, .97f, 0, 2), p(145, .98f, .95f, 6, 11, true), p(214, .94f, 1f, 3, 7), p(288, .97f, .94f, 2, 9)),
        inner = listOf(p(-14, .53f, .56f, 5, 1), p(76, .48f, .54f, 8, 8), p(158, .55f, .56f, 9, 0, true), p(250, .50f, .55f, 7, 10)),
        stack = listOf(1, 3, 0, 4, 2, 6, 8, 5, 7), tilt = 10f, facing = 40f,
    ),
    BlossomSpec(
        outer = listOf(p(-8, .93f, .82f, 5, 9, true), p(51, .98f, .80f, 3, 0), p(112, .94f, .80f, 1, 2, true), p(174, .97f, .82f, 7, 4), p(238, .91f, .80f, 4, 10), p(296, .98f, .77f, 0, 5, true)),
        inner = listOf(p(44, .60f, .66f, 0, 7, true), p(160, .54f, .66f, 8, 5), p(284, .53f, .63f, 5, 8)),
        stack = listOf(3, 5, 1, 4, 0, 2, 8, 7, 6), tilt = 40f, facing = 55f,
    ),
    BlossomSpec(
        outer = listOf(p(12, .96f, .96f, 1, 2, true), p(86, .97f, .92f, 5, 11), p(156, .92f, .98f, 2, 8), p(226, .99f, .93f, 7, 1, true), p(299, .94f, .97f, 3, 10)),
        inner = listOf(p(52, .54f, .55f, 9, 2, true), p(142, .51f, .57f, 0, 4), p(232, .49f, .53f, 5, 9), p(326, .57f, .56f, 8, 1)),
        stack = listOf(0, 3, 1, 4, 2, 5, 7, 6, 8), tilt = 28f, facing = 265f,
    ),
    BlossomSpec(
        outer = listOf(p(4, .98f, .78f, 6, 4, true), p(63, .93f, .83f, 4, 8), p(126, .97f, .79f, 2, 3), p(185, .92f, .81f, 0, 11, true), p(246, .97f, .80f, 3, 9), p(308, .92f, .81f, 5, 1, true)),
        inner = listOf(p(2, .55f, .65f, 8, 2, true), p(118, .60f, .67f, 5, 5), p(236, .53f, .64f, 9, 7, true)),
        stack = listOf(4, 1, 5, 2, 0, 3, 8, 6, 7), tilt = 33f, facing = 10f,
    ),
    BlossomSpec(
        outer = listOf(p(-6, .94f, .97f, 7, 5), p(67, .98f, .94f, 6, 1, true), p(138, .93f, .97f, 3, 2, true), p(210, .97f, .95f, 4, 0), p(281, .95f, .96f, 1, 8)),
        inner = listOf(p(26, .56f, .57f, 0, 11, true), p(118, .49f, .54f, 5, 8, true), p(204, .54f, .56f, 8, 9), p(296, .50f, .54f, 9, 4, true)),
        stack = listOf(2, 0, 3, 1, 4, 6, 8, 7, 5), tilt = 24f, facing = 335f,
    ),
)

/** A petal ready to draw, in page units. */
internal class Petal(
    val outline: Path,
    /** The petal's back where it has rolled over: between the outline and the curl. */
    val rim: Path,
    /** The soft shade the rim casts on the face, as nested bands. */
    val shade: List<Path>,
    val veins: Path,
    val outlineLine: Path,
    val curlLine: Path,
    val claw: Offset,
    /** How far the farthest point is from the claw. */
    val reach: Float,
    /** Maps a unit circle onto the petal's face. */
    val frame: Matrix,
    val bounds: Rect,
    val inner: Boolean,
)

internal class Stamen(val filament: Path, val anther: Offset, val size: Float, val tone: Float)

/** Blossom [spec] at [center], [radius] to its outer petals' tips. */
internal class Blossom(val center: Offset, val radius: Float, private val spec: BlossomSpec, private val seed: Int, open: Boolean = true) {
    private val facing = (spec.facing - 90f) * RAD
    private val towards = Offset(cos(facing), sin(facing))
    private val cosTilt = cos(spec.tilt * RAD)
    private val sinTilt = sin(spec.tilt * RAD)

    val stack get() = spec.stack
    val petals: List<Petal> = spec.outer.mapIndexed { i, s -> petal(s, inner = false, seed * 16 + i) } +
        spec.inner.mapIndexed { i, s -> petal(s, inner = true, seed * 16 + 8 + i) }

    /** What lies under each petal: the outlines of those stacked before it, or null at the bottom. */
    val below: List<Path?> = petals.indices.map { k ->
        val under = spec.stack.takeWhile { it != k }
        if (under.isEmpty()) null else Path().apply { for (i in under) addPath(petals[i].outline) }
    }
    val heart: Offset = project(Offset(.03f, -.02f) * radius, HEART_CUP)
    val stamens: List<Stamen> = if (open) List(STAMENS) { stamen(it) } else emptyList()

    /**
     * Where a point of the blossom, seen face on, falls on the page. The blossom is a shallow
     * bowl, rising [cup] by its edge, so when it's tilted the petals on the near side shorten and
     * those on the far side lengthen.
     */
    private fun project(point: Offset, cup: Float): Offset {
        if (spec.tilt == 0f) return center + point
        val along = point.x * towards.x + point.y * towards.y
        val rise = cup * (point.x * point.x + point.y * point.y) / radius
        return center + point + towards * (along * (cosTilt - 1f) + rise * sinTilt)
    }

    private fun petal(s: PetalSpec, inner: Boolean, seed: Int): Petal {
        val angle = (s.angle - 90f) * RAD
        val axis = Offset(cos(angle), sin(angle))
        val side = Offset(-axis.y, axis.x) * if (s.flip) -1f else 1f
        val start = radius * if (inner) .02f else .05f
        val length = radius * s.length - start
        val width = radius * s.width
        val cup = if (inner) INNER_CUP else OUTER_CUP
        fun place(q: Offset) = project(axis * (start + q.x * length) + side * (q.y * width), cup)

        val flat = lobes[s.lobe].points
        val curl = curlAlong(flat, curls[s.curl].knots)
        val outline = flat.map(::place)
        val claw = outline.first()
        val from = curls[s.curl].knots.first()
        val to = curls[s.curl].knots.last()
        val rolled = flat.filterIndexed { i, _ -> i / (flat.size - 1f) in from..to }.map(::place)
        val curlPoints = curl.map(::place)
        val veins = Path()
        val count = if (inner) 7 else 11
        for (k in 0 until count) {
            val u = .17f + .66f * (k + .6f * (fixedNoise(seed, k) - .5f)) / (count - 1)
            val end = at(flat, u) * (.58f + .24f * fixedNoise(seed, 20 + k))
            val bend = Offset(end.x * .5f, end.y * .30f)
            val vein = List(13) { i -> place(quad(Offset.Zero, bend, end, .12f + .88f * i / 12f)) }
            veins.addPath(ribbon(vein) { t -> .8f * (1f - t) + .12f })
        }
        val origin = place(Offset(.47f, 0f))
        val ax = place(Offset(1.02f, 0f)) - origin
        val ay = place(Offset(.47f, .47f)) - origin
        val xs = outline.map { it.x }
        val ys = outline.map { it.y }
        // How wide the rim is all along the curl; its shade is as deep, within limits.
        val depths = curlPoints.map { q -> outline.minOf { (it - q).getDistance() } }
        val shadeDepth = radius * if (inner) .09f else .13f
        return Petal(
            // Every outline runs the same way round, mirrored or not, so that outlines put together
            // in one path cover their overlaps.
            outline = polygon(if (s.flip) outline.asReversed() else outline),
            rim = polygon(rolled + curlPoints.asReversed()),
            shade = (1..SHADES).map { polygon(curlPoints + under(curlPoints, depths, claw, shadeDepth, (it / SHADES.toFloat()).pow(1.4f)).asReversed()) },
            veins = veins,
            outlineLine = ribbon(outline) { t -> pressure(t, seed, .07f) * OUTLINE },
            curlLine = ribbon(curlPoints) { t -> pressure(t, seed + 7, .22f) * CURL },
            claw = claw,
            reach = outline.maxOf { (it - claw).getDistance() },
            frame = Matrix().apply { setValues(floatArrayOf(ax.x, ay.x, origin.x, ax.y, ay.y, origin.y, 0f, 0f, 1f)) },
            bounds = Rect(xs.min() - 3f, ys.min() - 3f, xs.max() + 3f, ys.max() + 3f),
            inner = inner,
        )
    }

    /** The curl's points: smooth through its knots, leaving and meeting the outline along it. */
    private fun curlAlong(outline: List<Offset>, knots: FloatArray): List<Offset> {
        val us = ArrayList<Float>()
        val through = ArrayList<Offset>()
        us += knots.first()
        through += at(outline, knots.first())
        for (i in 1 until knots.size - 1 step 2) {
            us += knots[i]
            through += at(outline, knots[i]) + inward(outline, knots[i]) * knots[i + 1]
        }
        us += knots.last()
        through += at(outline, knots.last())
        val last = through.size - 1
        val tangents = through.indices.map { i ->
            when (i) {
                0 -> along(outline, us[0]) * (through[1] - through[0]).getDistance()
                last -> along(outline, us[last]) * (through[last] - through[last - 1]).getDistance()
                else -> (through[i + 1] - through[i - 1]) * .5f
            }
        }
        val dense = ArrayList<Offset>()
        for (i in 0 until last) {
            for (k in 0 until 12) {
                dense += cubic(through[i], through[i] + tangents[i] / 3f, through[i + 1] - tangents[i + 1] / 3f, through[i + 1], k / 12f)
            }
        }
        dense += through[last]
        return dense
    }

    /** [curl] moved toward the [claw] by [share] of its shade: as deep as the rim is wide ([depths]), up to [most], and nothing at its ends. */
    private fun under(curl: List<Offset>, depths: List<Float>, claw: Offset, most: Float, share: Float): List<Offset> = curl.mapIndexed { i, q ->
        val d = claw - q
        val t = i / (curl.size - 1f)
        val ends = min(1f, min(t, 1f - t) / .12f)
        q + d / d.getDistance().coerceAtLeast(1e-3f) * (min(depths[i] * 1.3f, most) * share * ends)
    }

    private fun stamen(i: Int): Stamen {
        val turn = (i + .7f * (fixedNoise(seed, 100 + i) - .5f)) / STAMENS * 2 * PI.toFloat()
        val length = radius * (.09f + .15f * fixedNoise(seed, 130 + i))
        val dir = Offset(cos(turn), sin(turn))
        val bend = Offset(-dir.y, dir.x) * (length * .5f * (fixedNoise(seed, 160 + i) - .5f))
        val base = Offset(.03f, -.02f) * radius
        val points = List(9) { k -> project(base + quad(dir * (radius * .015f), dir * (length * .55f) + bend, dir * length + bend * .3f, k / 8f), STAMEN_CUP) }
        return Stamen(
            filament = ribbon(points) { t -> .75f - .3f * t },
            anther = points.last(),
            size = radius * (.011f + .0075f * fixedNoise(seed, 190 + i)),
            tone = fixedNoise(seed, 220 + i),
        )
    }

    private companion object {
        const val RAD = (PI / 180).toFloat()
        const val OUTER_CUP = .22f
        const val INNER_CUP = .62f
        const val HEART_CUP = .1f
        const val STAMEN_CUP = 1.3f
        const val STAMENS = 21
        const val SHADES = 10

        /** How thick the lines are at their thickest, in page units (about 0.4 dp each). */
        const val OUTLINE = .95f
        const val CURL = .72f
    }
}

/** A line's weight along it (0..1): tapered over [taper] at both ends, swelling a little between. */
private fun pressure(t: Float, seed: Int, taper: Float): Float {
    val ends = min(1f, min(t, 1f - t) / taper)
    return (.25f + .75f * ends) * (.8f + .2f * sin(t * 9f + seed * 1.7f))
}

private fun cubic(a: Offset, b: Offset, c: Offset, d: Offset, t: Float): Offset {
    val m = 1 - t
    return a * (m * m * m) + b * (3 * m * m * t) + c * (3 * m * t * t) + d * (t * t * t)
}

private fun quad(a: Offset, b: Offset, c: Offset, t: Float): Offset = a * ((1 - t) * (1 - t)) + b * (2 * t * (1 - t)) + c * (t * t)

/** [count] + 1 points evenly spaced along [line]. */
private fun resample(line: List<Offset>, count: Int): List<Offset> {
    val s = FloatArray(line.size)
    for (i in 1 until line.size) s[i] = s[i - 1] + (line[i] - line[i - 1]).getDistance()
    var j = 1
    return List(count + 1) { k ->
        val target = s.last() * k / count
        while (j < line.size - 1 && s[j] < target) j++
        val span = (s[j] - s[j - 1]).coerceAtLeast(1e-6f)
        line[j - 1] + (line[j] - line[j - 1]) * ((target - s[j - 1]) / span).coerceIn(0f, 1f)
    }
}

/** The point [u] (0..1) of the way along evenly spaced [line]. */
private fun at(line: List<Offset>, u: Float): Offset {
    val x = u.coerceIn(0f, 1f) * (line.size - 1)
    val i = min(x.toInt(), line.size - 2)
    return line[i] + (line[i + 1] - line[i]) * (x - i)
}

/** The direction of [line] at [u]. */
private fun along(line: List<Offset>, u: Float): Offset {
    val d = at(line, u + .015f) - at(line, u - .015f)
    return d / d.getDistance().coerceAtLeast(1e-6f)
}

/** The direction into a lobe from its outline at [u]. */
private fun inward(line: List<Offset>, u: Float): Offset = along(line, u).let { Offset(-it.y, it.x) }

internal fun polygon(points: List<Offset>): Path = Path().apply {
    moveTo(points[0].x, points[0].y)
    for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
    close()
}

/** A brush line along [points], [width] thick by how far along (0..1). */
internal fun ribbon(points: List<Offset>, width: (Float) -> Float): Path {
    val left = ArrayList<Offset>(points.size)
    val right = ArrayList<Offset>(points.size)
    for (i in points.indices) {
        val a = points[max(i - 1, 0)]
        val b = points[min(i + 1, points.size - 1)]
        val len = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1e-4f)
        val half = width(i / (points.size - 1f)) / 2
        val n = Offset(-(b.y - a.y) / len, (b.x - a.x) / len) * half
        left += points[i] + n
        right += points[i] - n
    }
    return polygon(left + right.asReversed())
}

/** A radial gradient mapped by [frame] from the unit circle: washes shaped to a petal. */
private class FrameGradient(private val frame: Matrix, private val stops: List<Pair<Float, Color>>) : ShaderBrush() {
    override fun createShader(size: Size): Shader =
        RadialGradientShader(Offset.Zero, 1f, stops.map { it.second }, stops.map { it.first }).apply { setLocalMatrix(frame) }
}

/** The washes and lines of a petal in one state: white, or coloured. */
private class PetalPaint(
    val ground: Color,
    val washes: List<Brush>,
    val vein: Color,
    val shade: Color,
    val rim: Color,
    val rimWash: Brush,
    val line: Color,
    val curlLine: Color,
)

/**
 * A bud at [at], opening toward [angle] degrees clockwise from the top, [size] long: three petals
 * wrapped round each other in a cup of sepals, on a short stalk that leaves its twig at [from].
 * Buds are never coloured.
 */
internal class Bud(from: Offset, at: Offset, angle: Float, size: Float, seed: Int) {
    val petals: Blossom = Blossom(at, size, budSpec(angle, seed), seed, open = false)

    val stalk: Path
    val sepals: List<Path>
    val lines: List<Path>

    init {
        val up = Offset(cos((angle - 90f) * (PI / 180).toFloat()), sin((angle - 90f) * (PI / 180).toFloat()))
        val foot = at - up * (size * .06f)
        stalk = ribbon(List(9) { i -> quad(from, foot - up * ((foot - from).getDistance() * .5f), foot, i / 8f) }) { t -> 3.4f - 1.2f * sin(PI.toFloat() * t) + .8f * t }
        val shapes = floatArrayOf(-46f, 44f, -4f).mapIndexed { i, off ->
            val a = (angle + off - 90f) * (PI / 180).toFloat()
            val axis = Offset(cos(a), sin(a))
            val side = Offset(-axis.y, axis.x)
            val back = up * (-size * .12f)
            val long = size * (if (i == 2) .40f else .52f) * (.9f + .2f * fixedNoise(seed, 300 + i))
            lobes[if (i == 1) 2 else 6].points.map { at + back + axis * (it.x * long) + side * (it.y * size * .36f) }
        }
        sepals = shapes.map(::polygon)
        lines = shapes.map { ribbon(it) { t -> pressure(t, seed, .1f) * .8f } }
    }

    private companion object {
        /** The three petals: two at the sides, one wrapped over them, by turns from the left and the right. */
        fun budSpec(angle: Float, seed: Int): BlossomSpec {
            val left = seed % 2 == 0
            val a = angle.toInt()
            return BlossomSpec(
                outer = listOf(
                    p(a + if (left) -24 else 26, .98f, .84f, 5, if (left) 9 else 2, left),
                    p(a + if (left) 25 else -23, .94f, .80f, 0, if (left) 1 else 10, left),
                    p(a + if (left) -3 else 4, .90f, .82f, if (left) 3 else 5, if (left) 6 else 1, !left),
                ),
                inner = emptyList(), stack = listOf(0, 1, 2), tilt = 0f, facing = 0f,
            )
        }
    }
}

/** A wash from the claw outward (分染): [color] at [strong] there, [middle] a third out, gone by [end]. */
private fun claw(petal: Petal, color: Color, strong: Float, middle: Float, end: Float): Brush = Brush.radialGradient(
    0f to color.copy(alpha = strong), .33f * end to color.copy(alpha = middle), .66f * end to color.copy(alpha = middle * .33f), end to color.copy(alpha = 0f),
    center = petal.claw, radius = petal.reach,
)

/** The rim's own wash, from where it rolls over, at the outline, to its margin. */
private fun edge(petal: Petal, color: Color): Brush =
    FrameGradient(petal.frame, listOf(.72f to color.copy(alpha = 0f), 1.02f to color))

private fun DrawScope.drawPetal(petal: Petal, paint: PetalPaint) {
    drawPath(petal.outline, paint.ground)
    for (wash in paint.washes) drawPath(petal.outline, wash)
    drawPath(petal.veins, paint.vein)
    for (band in petal.shade) drawPath(band, paint.shade)
    drawPath(petal.rim, paint.rim)
    drawPath(petal.rim, paint.rimWash)
    drawPath(petal.outlineLine, paint.line)
    drawPath(petal.curlLine, paint.curlLine)
}

/** A bud's brushes in [palette], made once. */
internal class BudPaint(private val bud: Bud, private val palette: PlumPalette) {
    /** A bud's petals: white, blushing from the base. */
    private val blush = bud.petals.petals.map { petal ->
        PetalPaint(
            ground = palette.white,
            washes = listOf(claw(petal, palette.budBlush, 1f, .7f, 1.05f)),
            vein = palette.whiteVein,
            shade = palette.redShade,
            rim = palette.whiteRim,
            rimWash = edge(petal, palette.redRimEdge.copy(alpha = palette.redRimEdge.alpha * .5f)),
            line = palette.redLine.copy(alpha = palette.redLine.alpha * .75f),
            curlLine = palette.redLine.copy(alpha = palette.redLine.alpha * .55f),
        )
    }

    fun DrawScope.drawStalk() = drawPath(bud.stalk, palette.sepal)

    fun DrawScope.drawBud() {
        for (k in bud.petals.stack) drawPetal(bud.petals.petals[k], blush[k])
        bud.sepals.forEachIndexed { i, sepal ->
            drawPath(sepal, palette.sepal)
            drawPath(bud.lines[i], palette.line.copy(alpha = .7f))
        }
    }
}

/** A blossom's brushes in [palette], made once. */
internal class BlossomPaint(private val blossom: Blossom, private val palette: PlumPalette) {
    private val white = blossom.petals.map { petal ->
        PetalPaint(
            ground = palette.white,
            washes = listOf(claw(petal, palette.whiteBase, .75f, .30f, .8f)),
            vein = palette.whiteVein,
            shade = palette.whiteShade,
            rim = palette.whiteRim,
            rimWash = edge(petal, palette.whiteRimEdge),
            line = palette.whiteLine,
            curlLine = palette.whiteLine.copy(alpha = palette.whiteLine.alpha * .8f),
        )
    }
    private val red = blossom.petals.map { petal ->
        PetalPaint(
            ground = palette.redTip,
            washes = listOf(
                FrameGradient(petal.frame, listOf(
                    0f to palette.red, .45f to palette.red.copy(alpha = .92f),
                    .75f to palette.red.copy(alpha = .54f), 1.02f to palette.red.copy(alpha = if (petal.inner) .2f else .08f),
                )),
                claw(petal, palette.redBase, .95f, .6f, .85f),
            ),
            vein = palette.redVein,
            shade = palette.redShade,
            rim = palette.redRim,
            rimWash = edge(petal, palette.redRimEdge),
            line = palette.redLine,
            curlLine = palette.redLine.copy(alpha = palette.redLine.alpha * .8f),
        )
    }

    private val heart = Brush.radialGradient(
        0f to palette.heart, .5f to palette.heart.copy(alpha = .6f), 1f to palette.heart.copy(alpha = 0f),
        center = blossom.heart, radius = blossom.radius * HEART,
    )

    private val layerPaint = Paint()

    /** Draws the blossom, petal k coloured to depthOf(k). */
    fun DrawScope.drawBlossom(depthOf: (Int) -> Float) {
        for (k in blossom.stack) {
            val petal = blossom.petals[k]
            // The petals under this one are shaded round it, so it stands off them.
            blossom.below[k]?.let { below ->
                clipPath(below) { for (w in UNDER) drawPath(petal.outline, palette.under, style = Stroke(w, join = StrokeJoin.Round)) }
            }
            val depth = depthOf(k)
            if (depth >= 1f) {
                drawPetal(petal, red[k])
            } else {
                drawPetal(petal, white[k])
                if (depth > 0f) soaking(petal, depth) { drawPetal(petal, red[k]) }
            }
        }
        val outer = blossom.petals.count { !it.inner }
        val warm = (outer until Xiaohan.PER_GROUP).map(depthOf).average().toFloat()
        drawCircle(heart, blossom.radius * HEART, blossom.heart)
        val filament = mix(palette.whiteFilament, palette.redFilament, warm)
        for (s in blossom.stamens) drawPath(s.filament, filament)
        for (s in blossom.stamens) drawCircle(mix(palette.anther, palette.antherDeep, s.tone), s.size, s.anther)
    }

    /** Draws [content] only as far out from the claw as the colour has soaked at [depth]. */
    private fun DrawScope.soaking(petal: Petal, depth: Float, content: DrawScope.() -> Unit) {
        val feather = petal.reach * .42f
        val front = Xiaohan.soak(depth, petal.reach, feather).endInclusive
        drawIntoCanvas { it.saveLayer(petal.bounds, layerPaint) }
        content()
        drawRect(
            Brush.radialGradient(
                *Array(12) { i -> (i / 11f).let { x -> x to Color.Black.copy(alpha = ease((front - x * petal.reach * 1.02f) / feather)) } },
                center = petal.claw, radius = petal.reach * 1.02f,
            ),
            topLeft = petal.bounds.topLeft, size = petal.bounds.size, blendMode = BlendMode.DstIn,
        )
        drawIntoCanvas { it.restore() }
    }

    private fun ease(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    private companion object {
        /** The heart's size, as a share of the blossom's radius. */
        const val HEART = .11f

        /** How wide the strokes are that build up the shade round a petal. */
        val UNDER = floatArrayOf(2f, 4f, 6f, 8f, 10f, 12.5f, 15f, 17.5f, 20f, 23f, 26f, 30f)
    }
}
