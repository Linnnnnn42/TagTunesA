package io.github.linnnnnn42.tagtunesa.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.domain.Xiaohan
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The plum nine-nines winter chart (梅花消寒图): a branch of plum in ink with nine double blossoms
 * of nine petals, 81 in all, coloured in vermilion one at a time as the phase goes by. The petal
 * being coloured soaks from its base outwards. A whole page; [progress] (0..1) is read only while
 * drawing, so its ticks only redraw.
 */
@Composable
internal fun XiaohanPlumPage(progress: () -> Float, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val palette = XiaohanPalette.of(dark)
    val density = LocalDensity.current.density
    val texture = remember(palette, density) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) PaperTexture(palette, density).brush else null
    }
    Spacer(modifier.drawBehind { drawXiaohanPlum(progress(), palette, texture) })
}

/** Draws the plum chart at [progress] over the whole draw area, on paper with [texture], if any. */
internal fun DrawScope.drawXiaohanPlum(progress: Float, palette: XiaohanPalette, texture: Brush?) {
    drawXiaohanPaper(palette, texture)
    val state = Xiaohan.at(progress)
    val scale = min(size.width / PlumArt.WIDTH, size.height / PlumArt.HEIGHT)
    // Line widths are given on screen, so they stay fine however large the page is drawn.
    val hairline = 0.9.dp.toPx() / scale
    withTransform({
        translate((size.width - PlumArt.WIDTH * scale) / 2, (size.height - PlumArt.HEIGHT * scale) / 2)
        scale(scale, scale, Offset.Zero)
    }) {
        for (stroke in PlumArt.branch) {
            for (ribbon in stroke) drawPath(ribbon.path, palette.ink.copy(alpha = ribbon.alpha))
        }
        for (dot in PlumArt.dots) drawPath(dot, palette.ink.copy(alpha = 0.9f))
        PlumArt.blossoms.forEachIndexed { b, blossom ->
            drawBlossom(blossom, palette, hairline) { state.depthOf(b * Xiaohan.PER_GROUP + it) }
        }
    }
}

/** Where blossom [index] (in colouring order) is on a page of [size]: a square round it. */
internal fun xiaohanPlumBlossomBounds(index: Int, size: Size): Rect {
    val scale = min(size.width / PlumArt.WIDTH, size.height / PlumArt.HEIGHT)
    val blossom = PlumArt.blossoms[index]
    val x = (size.width - PlumArt.WIDTH * scale) / 2 + blossom.center.x * scale
    val y = (size.height - PlumArt.HEIGHT * scale) / 2 + blossom.center.y * scale
    val r = blossom.radius * scale * 1.3f
    return Rect(x - r, y - r, x + r, y + r)
}

private fun DrawScope.drawBlossom(blossom: Blossom, palette: XiaohanPalette, hairline: Float, depthOf: (Int) -> Float) {
    val outline = palette.ink.copy(alpha = 0.58f)
    withTransform({
        translate(blossom.center.x, blossom.center.y)
        rotate(blossom.rotation, Offset.Zero)
        scale(1f, blossom.squash, Offset.Zero)
    }) {
        blossom.petals.forEachIndexed { k, petal ->
            val depth = depthOf(k)
            val line = mix(outline, palette.vermilionDeep.copy(alpha = 0.6f), depth)
            // The rim curling back behind an outer petal: a second outline just beside it (双勾),
            // a shade deeper when coloured, as the back of a petal is.
            petal.rim?.let { rim ->
                drawPath(rim, palette.blank)
                if (depth > 0f) drawPath(rim, petalBrush(petal, blossom.radius, depth, palette, shade = 0.3f))
                drawPath(rim, line, style = Stroke(hairline))
            }
            drawPath(petal.path, palette.blank)
            if (depth > 0f) drawPath(petal.path, petalBrush(petal, blossom.radius, depth, palette))
            drawPath(petal.path, line, style = Stroke(hairline))
        }
        val filament = palette.ink.copy(alpha = 0.45f)
        val anther = palette.ink.copy(alpha = 0.85f)
        for (s in blossom.stamens) {
            drawLine(filament, s.from, s.to, strokeWidth = hairline * 0.7f, cap = StrokeCap.Round)
            drawCircle(palette.blank, radius = s.anther, center = s.to)
            drawCircle(anther, radius = s.anther, center = s.to, style = Stroke(hairline * 0.8f))
        }
    }
}

/**
 * A petal's colour, by distance from the blossom's centre: watery at the base, full vermilion in
 * the middle, deeper at the rim, where pigment gathers. Inner petals are a little deeper. While
 * [depth] is below 1 the colour has soaked out only so far from the base, fading at its front.
 */
private fun petalBrush(petal: Petal, radius: Float, depth: Float, palette: XiaohanPalette, shade: Float = 0f): Brush {
    val feather = radius * 0.3f
    val front = petal.base + Xiaohan.soak(depth, petal.tip - petal.base, feather).endInclusive
    val stops = Array(16) { i ->
        val x = i / 15f
        val d = x * radius
        var c = mix(palette.vermilionLight, palette.vermilion, smooth(0.05f, 0.6f, x))
        c = mix(c, palette.vermilionDeep, smooth(0.7f, 1f, x) * 0.45f + shade + if (petal.inner) 0.15f else 0f)
        x to c.copy(alpha = ((front - d) / feather).coerceIn(0f, 1f))
    }
    return Brush.radialGradient(*stops, center = Offset.Zero, radius = radius)
}

private fun smooth(from: Float, to: Float, x: Float): Float {
    val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}


/**
 * The picture, in its own units: a 1000 x 1360 portrait, fitted into the page. An old branch
 * enters from the lower left and climbs to the right in angular turns, as plum wood grows, and
 * splits into straight young shoots; the blossoms sit on the wood. The upper left and lower right
 * are left empty.
 */
private object PlumArt {
    const val WIDTH = 1000f
    const val HEIGHT = 1360f

    /** The branch's strokes as ribbons, old wood first, then twigs and shoots. */
    val branch: List<List<Ribbon>> = listOf(
        // The old branch: a pale wash with dark edges, dry and broken in places.
        brushstroke(
            listOf(Offset(-90f, 1330f), Offset(60f, 1196f), Offset(150f, 1140f), Offset(240f, 1020f),
                Offset(345f, 965f), Offset(395f, 850f), Offset(495f, 768f), Offset(540f, 650f), Offset(600f, 566f)),
            listOf(96f, 82f, 80f, 62f, 63f, 48f, 47f, 33f, 26f),
            tone = 1f, wash = 0.46f, dryness = 0.8f, seed = 1, bristles = 13,
        ),
        // A twig to the upper left, off the lower bend.
        brushstroke(
            listOf(Offset(165f, 1128f), Offset(128f, 1030f), Offset(78f, 952f), Offset(46f, 880f)),
            listOf(24f, 16f, 9f, 2.5f),
            tone = 1f, wash = 0.62f, dryness = 0.35f, seed = 2, bristles = 4,
        ),
        // A short twig to the right, off the upper trunk.
        brushstroke(
            listOf(Offset(488f, 772f), Offset(580f, 790f), Offset(680f, 818f), Offset(745f, 860f)),
            listOf(22f, 15f, 8f, 2.5f),
            tone = 1f, wash = 0.62f, dryness = 0.35f, seed = 3, bristles = 4,
        ),
        // Young shoots, straight as whips, in darker, wetter ink.
        brushstroke(
            listOf(Offset(592f, 580f), Offset(566f, 450f), Offset(548f, 336f), Offset(522f, 196f), Offset(506f, 96f)),
            listOf(22f, 16f, 11f, 6f, 1.5f),
            tone = 1f, wash = 0.82f, dryness = 0.12f, seed = 4, bristles = 3,
        ),
        brushstroke(
            listOf(Offset(594f, 572f), Offset(712f, 506f), Offset(822f, 470f), Offset(936f, 400f)),
            listOf(20f, 13f, 7f, 1.5f),
            tone = 1f, wash = 0.82f, dryness = 0.12f, seed = 5, bristles = 3,
        ),
        brushstroke(
            listOf(Offset(714f, 508f), Offset(748f, 420f), Offset(764f, 360f), Offset(772f, 300f)),
            listOf(10f, 7f, 4f, 1.5f),
            tone = 1f, wash = 0.85f, dryness = 0.1f, seed = 6, bristles = 2,
        ),
    )

    /**
     * Dots in dark ink: moss (苔点) in small clusters at the old branch's knots, and calyxes at the
     * twigs' tips.
     */
    val dots: List<Path> = buildList {
        val knots = listOf(Offset(150f, 1108f), Offset(342f, 932f), Offset(492f, 742f), Offset(60f, 1166f),
            Offset(398f, 826f), Offset(578f, 562f))
        knots.forEachIndexed { k, knot ->
            repeat(2 + (fixedNoise(k, 5) * 2).toInt()) { i ->
                val c = Offset(knot.x + (fixedNoise(k, 10 + i) - 0.5f) * 44f, knot.y + (fixedNoise(k, 20 + i) - 0.5f) * 22f)
                val angle = (fixedNoise(k, 30 + i) - 0.5f) * 1.2f
                add(ellipse(c, 3.5f + 4f * fixedNoise(k, 40 + i), 2.2f + 2.2f * fixedNoise(k, 50 + i), angle))
            }
        }
        val tips = listOf(Offset(48f, 876f), Offset(748f, 863f), Offset(505f, 92f), Offset(938f, 398f), Offset(773f, 296f))
        tips.forEachIndexed { k, tip ->
            add(ellipse(tip, 6f, 4.5f, fixedNoise(k, 60) * 3f))
            add(ellipse(Offset(tip.x + 9f, tip.y + 7f), 3.5f, 2.6f, fixedNoise(k, 61) * 3f))
        }
    }

    /**
     * The nine blossoms, in the order they're coloured: from the bottom of the branch up, of
     * five outer and four inner petals and of six and three by turns.
     */
    val blossoms: List<Blossom> = listOf(
        Blossom(0, Offset(196f, 1092f), 76f, 12f, 0.9f, outer = 5),
        Blossom(1, Offset(98f, 958f), 62f, -24f, 0.84f, outer = 6),
        Blossom(2, Offset(362f, 928f), 80f, 28f, 0.93f, outer = 5),
        Blossom(3, Offset(648f, 806f), 68f, -12f, 0.82f, outer = 6),
        Blossom(4, Offset(518f, 690f), 74f, 6f, 0.96f, outer = 5),
        Blossom(5, Offset(800f, 474f), 66f, 36f, 0.84f, outer = 6),
        Blossom(6, Offset(552f, 418f), 64f, -18f, 0.9f, outer = 5),
        Blossom(7, Offset(770f, 330f), 56f, 20f, 0.86f, outer = 6),
        Blossom(8, Offset(520f, 214f), 58f, -30f, 0.88f, outer = 5),
    )

    private fun ellipse(c: Offset, rx: Float, ry: Float, angle: Float): Path = Path().apply {
        val n = 18
        for (i in 0..n) {
            val t = i * 2 * PI.toFloat() / n
            val x = cos(t) * rx
            val y = sin(t) * ry
            val p = Offset(c.x + x * cos(angle) - y * sin(angle), c.y + x * sin(angle) + y * cos(angle))
            if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
        }
        close()
    }
}

/** A translucent track of ink: a brushstroke's wash, or one of its bristles. */
private class Ribbon(val path: Path, val alpha: Float)

/**
 * A tapered ink stroke through [points] (a smooth curve), [widths] wide at them: a pale [wash]
 * over its whole width, then [bristles] narrower tracks across it, darker at the edges, the way a
 * brush's hairs leave them. The more [dryness], the more tracks give out early or skip a stretch
 * (飞白). [tone] scales how dark the ink is. The pattern is fixed by [seed].
 */
private fun brushstroke(
    points: List<Offset>,
    widths: List<Float>,
    tone: Float,
    wash: Float,
    dryness: Float,
    seed: Int,
    bristles: Int,
): List<Ribbon> {
    val spine = sampleSpine(points, widths)
    val total = spine.last().s
    val ribbons = mutableListOf(Ribbon(ribbonPath(spine, 0f, total, -1f, 1f, seed, drift = 0f), tone * wash))
    for (j in 0 until bristles) {
        val edge = j == 0 || j == bristles - 1
        val half = (if (edge) 0.45f else 0.5f + 0.8f * fixedNoise(seed, 800 + j)) / bristles
        val centre = when (j) {
            0 -> -1f + half
            bristles - 1 -> 1f - half
            else -> -1f + (2f * j + 1f) / bristles + (fixedNoise(seed, 700 + j) - 0.5f) * 0.8f / bristles
        }
        // Edge tracks run long with the odd break; inner ones break up into short streaks,
        // more and longer gaps toward the end, where the brush runs dry.
        val pieces = mutableListOf<Pair<Float, Float>>()
        var t = 0.04f * fixedNoise(seed, 100 + j)
        val end = 1f - dryness * 0.08f * fixedNoise(seed, 200 + j)
        var n = 0
        while (t < end) {
            val noise = fixedNoise(seed, 300 + j * 16 + n)
            val to = min(end, t + if (edge) 0.3f + 0.7f * noise else 0.06f + 0.3f * noise)
            pieces += t to to
            val gap = if (edge) 0.03f else 0.02f + 0.09f * fixedNoise(seed, 400 + j * 16 + n)
            t = to + gap * dryness * (0.6f + 0.6f * t)
            n++
        }
        pieces.forEachIndexed { k, (from, to) ->
            if (to - from < 0.015f) return@forEachIndexed
            val noise = fixedNoise(seed, 600 + j * 16 + k)
            val alpha = tone * if (edge) 0.7f + 0.2f * noise else 0.12f + 0.4f * noise
            val path = ribbonPath(spine, from * total, to * total, centre - half, centre + half, seed * 31 + j, drift = 0.1f)
            ribbons += Ribbon(path, alpha.coerceAtMost(1f))
        }
    }
    return ribbons
}

/** A point of a stroke's smoothed spine: where, how wide, how far along. */
private class SpinePoint(val x: Float, val y: Float, val w: Float, val s: Float, var nx: Float = 0f, var ny: Float = 0f)

/** Catmull-Rom through [points], widths interpolated, with normals and distances along it. */
private fun sampleSpine(points: List<Offset>, widths: List<Float>, steps: Int = 16): List<SpinePoint> {
    val out = mutableListOf<SpinePoint>()
    val last = points.size - 1
    var s = 0f
    fun add(x: Float, y: Float, w: Float) {
        out.lastOrNull()?.let { s += hypot(x - it.x, y - it.y) }
        out += SpinePoint(x, y, w, s)
    }
    for (i in 0 until last) {
        val p0 = points[max(i - 1, 0)]
        val p1 = points[i]
        val p2 = points[i + 1]
        val p3 = points[min(i + 2, last)]
        for (k in 0 until steps) {
            val t = k / steps.toFloat()
            fun cr(a: Float, b: Float, c: Float, d: Float) =
                0.5f * (2 * b + (-a + c) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (-a + 3 * b - 3 * c + d) * t * t * t)
            add(cr(p0.x, p1.x, p2.x, p3.x), cr(p0.y, p1.y, p2.y, p3.y), widths[i] + (widths[i + 1] - widths[i]) * t)
        }
    }
    add(points[last].x, points[last].y, widths[last])
    for (i in out.indices) {
        val a = out[max(i - 1, 0)]
        val b = out[min(i + 1, out.size - 1)]
        val len = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1e-3f)
        out[i].nx = -(b.y - a.y) / len
        out[i].ny = (b.x - a.x) / len
    }
    return out
}

/**
 * The ribbon between distances [from] and [to] along the spine, across [c0]..[c1] of the
 * stroke's half width (-1 one edge, 1 the other). Its edges wander a little and it drifts across
 * the stroke by up to [drift], as a bristle does, and it narrows to its middle at its ends.
 */
private fun ribbonPath(spine: List<SpinePoint>, from: Float, to: Float, c0: Float, c1: Float, seed: Int, drift: Float): Path {
    val inside = spine.filter { it.s in from..to }
    val mid = (c0 + c1) / 2
    val taper = min(30f, (to - from) / 3)
    val left = ArrayList<Offset>(inside.size)
    val right = ArrayList<Offset>(inside.size)
    for (p in inside) {
        val narrow = min(1f, min(p.s - from, to - p.s).coerceAtLeast(0f) / taper)
        val half = p.w / 2 * (1f + 0.16f * (smoothNoise(p.s / 26f, seed) - 0.5f))
        val shift = drift * (smoothNoise(p.s / 80f, seed + 977) - 0.5f) * 2
        val a = (mid + (c0 - mid) * narrow + shift).coerceIn(-1.05f, 1.05f)
        val b = (mid + (c1 - mid) * narrow + shift).coerceIn(-1.05f, 1.05f)
        left += Offset(p.x + p.nx * half * a, p.y + p.ny * half * a)
        right += Offset(p.x + p.nx * half * b, p.y + p.ny * half * b)
    }
    return Path().apply {
        if (left.isEmpty()) return@apply
        moveTo(left[0].x, left[0].y)
        for (p in left) lineTo(p.x, p.y)
        for (i in right.indices.reversed()) lineTo(right[i].x, right[i].y)
        close()
    }
}

/** Smooth 1D value noise in 0..1, fixed by [seed]. */
private fun smoothNoise(x: Float, seed: Int): Float {
    val i = floor(x).toInt()
    val f = x - i
    val u = f * f * (3 - 2 * f)
    return fixedNoise(seed, i) * (1 - u) + fixedNoise(seed, i + 1) * u
}

/**
 * A petal of a blossom, in the blossom's frame: [base] and [tip] are distances from its centre.
 * An outer petal has a [rim], its edge curling back behind it, drawn first.
 */
private class Petal(val path: Path, val rim: Path?, val base: Float, val tip: Float, val inner: Boolean)

/** A stamen: a filament [from]..[to] with an anther at its tip. */
private class Stamen(val from: Offset, val to: Offset, val anther: Float)

/**
 * A double plum blossom at [center], [radius] to its outer petals' tips, turned by [rotation]
 * degrees and squashed to [squash] of its height, as if tilted away. Nine petals: [outer] large
 * round ones (five or six) and the rest smaller, cupped round the stamens; in the order they're
 * coloured, the outer ones clockwise from the top, then the inner. Each petal is a little
 * different, by a fixed pattern ([seed]).
 */
private class Blossom(
    seed: Int,
    val center: Offset,
    val radius: Float,
    val rotation: Float,
    val squash: Float,
    outer: Int,
) {
    val petals: List<Petal> = buildList {
        val inner = Xiaohan.PER_GROUP - outer
        val spread = 360f / outer
        for (k in 0 until outer) {
            val angle = -90f + k * spread - rotation + 10f * (fixedNoise(seed, k) - 0.5f)
            val tip = radius * (0.92f + 0.08f * fixedNoise(seed, 10 + k))
            val width = radius * (spread / 72f * 0.8f + 0.08f * fixedNoise(seed, 20 + k))
            add(petal(angle, radius * 0.05f, tip, width, skew = fixedNoise(seed, 25 + k) - 0.5f, inner = false))
        }
        val innerSpread = 360f / inner
        for (k in 0 until inner) {
            val angle = -90f + spread / 2 + k * innerSpread - rotation + 16f * (fixedNoise(seed, 30 + k) - 0.5f)
            val tip = radius * (if (inner == 3) 0.6f else 0.56f) + radius * 0.07f * fixedNoise(seed, 40 + k)
            val width = radius * if (inner == 3) 0.6f else 0.5f
            add(petal(angle, radius * 0.03f, tip, width, skew = fixedNoise(seed, 45 + k) - 0.5f, inner = true))
        }
    }

    /** The stamens: short filaments, their anthers a little cluster of rings at the heart. */
    val stamens: List<Stamen> = List(16) { i ->
        val ring = i % 3 == 0
        val a = (i / 16f + 0.03f * fixedNoise(seed, 50 + i)) * 2 * PI.toFloat()
        val length = radius * if (ring) 0.08f + 0.03f * fixedNoise(seed, 60 + i) else 0.15f + 0.07f * fixedNoise(seed, 60 + i)
        Stamen(
            Offset(cos(a), sin(a)) * (radius * 0.03f),
            Offset(cos(a), sin(a)) * length,
            radius * (0.03f + 0.01f * fixedNoise(seed, 70 + i)),
        )
    }

    /**
     * A round plum petal pointing at [angle] degrees (in the unturned frame: the blossom's turn
     * is taken out, so petals count clockwise from the top on screen): a narrow claw at [base]
     * opening into a round lobe [width] across, ending round at [tip]; one side a little fuller
     * by [skew] (-0.5..0.5), as real petals are uneven.
     */
    private fun petal(angle: Float, base: Float, tip: Float, width: Float, skew: Float, inner: Boolean): Petal {
        val path = petalPath(angle, base, tip, width, skew)
        val rim = if (inner) null else petalPath(angle + 5f + 4f * skew, base, tip * 1.035f, width * 1.04f, skew)
        return Petal(path, rim, base, tip, inner)
    }

    private fun petalPath(angle: Float, base: Float, tip: Float, width: Float, skew: Float): Path {
        val r = angle * PI.toFloat() / 180f
        val ux = cos(r)
        val uy = sin(r)
        fun at(along: Float, across: Float) = Offset(ux * along - uy * across, uy * along + ux * across)
        val length = tip - base
        val centre = base + length * 0.58f
        val ax = length * 0.42f
        val left = width / 2 * (1f + skew * 0.18f)
        val right = width / 2 * (1f - skew * 0.18f)
        val tipShift = skew * width * 0.08f
        return Path().apply {
            val p0 = at(base, 0f)
            moveTo(p0.x, p0.y)
            // Up one side of the lobe to the tip, and down the other side back to the claw.
            val s1 = at(centre, -left)
            val tipPoint = at(tip, tipShift)
            val s2 = at(centre, right)
            var c1 = at(base + length * 0.12f, -left * 0.55f)
            var c2 = at(centre - ax * 0.62f, -left)
            cubicTo(c1.x, c1.y, c2.x, c2.y, s1.x, s1.y)
            c1 = at(centre + ax * 0.56f, -left)
            c2 = at(tip, tipShift - left * 0.56f)
            cubicTo(c1.x, c1.y, c2.x, c2.y, tipPoint.x, tipPoint.y)
            c1 = at(tip, tipShift + right * 0.56f)
            c2 = at(centre + ax * 0.56f, right)
            cubicTo(c1.x, c1.y, c2.x, c2.y, s2.x, s2.y)
            c1 = at(centre - ax * 0.62f, right)
            c2 = at(base + length * 0.12f, right * 0.55f)
            cubicTo(c1.x, c1.y, c2.x, c2.y, p0.x, p0.y)
            close()
        }
    }
}
