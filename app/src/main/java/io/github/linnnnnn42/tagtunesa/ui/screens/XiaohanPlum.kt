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
import androidx.compose.ui.graphics.StrokeJoin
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
import kotlin.math.pow
import kotlin.math.sin

/**
 * The plum nine-nines winter chart (梅花消寒图), in the fine-brush manner (工笔) on silk: a plum
 * branch with nine double blossoms of nine petals, 81 in all, coloured one at a time as the phase
 * goes by. The petal being coloured soaks from its base outwards. A whole page; [progress] (0..1)
 * is read only while drawing, so its ticks only redraw.
 */
@Composable
internal fun XiaohanPlumPage(progress: () -> Float, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val palette = PlumPalette.of(dark)
    val density = LocalDensity.current.density
    val texture = remember(palette, density) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) SilkTexture(palette, density).brush else null
    }
    Spacer(modifier.drawBehind { drawXiaohanPlum(progress(), palette, texture) })
}

/** Draws the plum chart at [progress] over the whole draw area, on silk with [texture], if any. */
internal fun DrawScope.drawXiaohanPlum(progress: Float, palette: PlumPalette, texture: Brush?) {
    drawXiaohanGround(palette.silk, palette.silkEdge, texture)
    val state = Xiaohan.at(progress)
    val scale = min(size.width / PlumArt.WIDTH, size.height / PlumArt.HEIGHT)
    // Petal lines are given on screen, so they stay fine however large the page is drawn.
    val hairline = 0.8.dp.toPx() / scale
    withTransform({
        translate((size.width - PlumArt.WIDTH * scale) / 2, (size.height - PlumArt.HEIGHT * scale) / 2)
        scale(scale, scale, Offset.Zero)
    }) {
        for (bough in PlumArt.boughs) drawBough(bough, palette)
        for (dot in PlumArt.moss) drawPath(dot, palette.moss.copy(alpha = 0.85f))
        for (dot in PlumArt.inkDots) drawPath(dot, palette.line.copy(alpha = 0.85f))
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

/** A bough: washed in ochre ink, shaded on its lower side, lit on its upper, then outlined. */
private fun DrawScope.drawBough(bough: Bough, palette: PlumPalette) {
    drawPath(bough.body, if (bough.young) palette.shoot else palette.bark)
    for (layer in bough.shade) drawPath(layer, palette.barkShade.copy(alpha = if (bough.young) 0.12f else 0.2f))
    for (layer in bough.light) drawPath(layer, palette.barkLight.copy(alpha = 0.22f))
    for (dash in bough.texture) drawPath(dash, palette.barkShade.copy(alpha = 0.6f))
    for (edge in bough.edges) drawPath(edge, palette.line.copy(alpha = 0.9f))
}

private fun DrawScope.drawBlossom(blossom: Blossom, palette: PlumPalette, hairline: Float, depthOf: (Int) -> Float) {
    val blankLine = palette.line.copy(alpha = 0.62f)
    val stroke = Stroke(hairline, cap = StrokeCap.Round, join = StrokeJoin.Round)
    withTransform({
        translate(blossom.center.x, blossom.center.y)
        rotate(blossom.rotation, Offset.Zero)
        scale(1f, blossom.squash, Offset.Zero)
    }) {
        blossom.petals.forEachIndexed { k, petal ->
            val depth = depthOf(k)
            val line = mix(blankLine, palette.petalLine.copy(alpha = 0.85f), depth)
            // The back of the curled rim shows round the face; then the face, then the line
            // where the face turns into the rim.
            drawPath(petal.silhouette, palette.blankRim)
            if (depth > 0f) drawPath(petal.silhouette, petalBrush(petal, blossom.radius, depth, palette, rim = true))
            drawPath(petal.face, palette.blank)
            if (depth > 0f) drawPath(petal.face, petalBrush(petal, blossom.radius, depth, palette, rim = false))
            drawPath(petal.silhouette, line, style = stroke)
            drawPath(petal.fold, line, style = stroke)
        }
        drawCircle(palette.heart, radius = blossom.radius * 0.13f, center = Offset.Zero)
        val filament = palette.filament.copy(alpha = 0.6f)
        for (s in blossom.stamens) {
            if (s.from != s.to) drawLine(filament, s.from, s.to, strokeWidth = hairline * 0.7f, cap = StrokeCap.Round)
        }
        val antherLine = palette.line.copy(alpha = 0.55f)
        for (s in blossom.stamens) {
            drawCircle(palette.anther, radius = s.anther, center = s.to)
            drawCircle(antherLine, radius = s.anther, center = s.to, style = Stroke(hairline * 0.6f))
        }
    }
}

/**
 * A petal's colour by distance from the blossom's centre, washed from the base (分染): deep at the
 * base, vermilion in the middle, lighter toward the tip; its curled [rim] a shade deeper all over.
 * While [depth] is below 1 the colour has soaked out only so far from the base, fading at its
 * front.
 */
private fun petalBrush(petal: Petal, radius: Float, depth: Float, palette: PlumPalette, rim: Boolean): Brush {
    val feather = radius * 0.3f
    val front = petal.base + Xiaohan.soak(depth, petal.reach - petal.base, feather).endInclusive
    val stops = Array(16) { i ->
        val x = i / 15f
        val d = x * radius
        var c = mix(palette.petalBase, palette.petal, smooth(0.05f, 0.45f, x))
        c = mix(c, palette.petalTip, smooth(0.5f, 1f, x) * 0.7f)
        if (petal.inner) c = mix(c, palette.petalBase, 0.15f)
        if (rim) c = mix(c, palette.petalRim, 0.55f)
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

    /** The boughs, back to front: side twigs, the old branch, then the young shoots. */
    val boughs: List<Bough> = listOf(
        bough(listOf(Offset(165f, 1128f), Offset(128f, 1030f), Offset(78f, 952f), Offset(46f, 880f)),
            listOf(24f, 16f, 9f, 3f), seed = 2, young = false),
        bough(listOf(Offset(488f, 772f), Offset(580f, 790f), Offset(680f, 818f), Offset(745f, 860f)),
            listOf(22f, 15f, 8f, 3f), seed = 3, young = false),
        bough(listOf(Offset(-90f, 1330f), Offset(60f, 1196f), Offset(150f, 1140f), Offset(240f, 1020f),
            Offset(345f, 965f), Offset(395f, 850f), Offset(495f, 768f), Offset(540f, 650f), Offset(600f, 566f)),
            listOf(96f, 82f, 80f, 62f, 63f, 48f, 47f, 33f, 26f), seed = 1, young = false),
        bough(listOf(Offset(714f, 508f), Offset(748f, 420f), Offset(764f, 360f), Offset(772f, 300f)),
            listOf(10f, 7f, 4.5f, 2.5f), seed = 6, young = true),
        bough(listOf(Offset(594f, 572f), Offset(712f, 506f), Offset(822f, 470f), Offset(936f, 400f)),
            listOf(20f, 13f, 8f, 2.5f), seed = 5, young = true),
        bough(listOf(Offset(592f, 580f), Offset(566f, 450f), Offset(548f, 336f), Offset(522f, 196f), Offset(506f, 96f)),
            listOf(22f, 16f, 11f, 6f, 2.5f), seed = 4, young = true),
    )

    /** Malachite moss dots (石绿点苔) in small clusters at the old branch's knots. */
    val moss: List<Path> = buildList {
        val knots = listOf(Offset(150f, 1108f), Offset(342f, 932f), Offset(492f, 742f), Offset(60f, 1166f),
            Offset(398f, 826f), Offset(578f, 562f))
        knots.forEachIndexed { k, knot ->
            repeat(3 + (fixedNoise(k, 5) * 2).toInt()) { i ->
                val c = Offset(knot.x + (fixedNoise(k, 10 + i) - 0.5f) * 50f, knot.y + (fixedNoise(k, 20 + i) - 0.5f) * 26f)
                val r = 3.5f + 3.5f * fixedNoise(k, 40 + i)
                add(ellipse(c, r, r * 0.8f, fixedNoise(k, 30 + i) * 3f))
            }
        }
    }

    /** Dark dots: a few in the moss, and the calyxes at the twigs' tips. */
    val inkDots: List<Path> = buildList {
        listOf(Offset(156f, 1104f), Offset(338f, 936f), Offset(496f, 738f), Offset(402f, 822f)).forEachIndexed { k, c ->
            add(ellipse(c, 2.6f, 2f, fixedNoise(k, 80) * 3f))
        }
        val tips = listOf(Offset(48f, 876f), Offset(748f, 863f), Offset(505f, 92f), Offset(938f, 398f), Offset(773f, 296f))
        tips.forEachIndexed { k, tip ->
            add(ellipse(tip, 5.5f, 4f, fixedNoise(k, 60) * 3f))
            add(ellipse(Offset(tip.x + 8f, tip.y + 6f), 3f, 2.3f, fixedNoise(k, 61) * 3f))
        }
    }

    /**
     * The nine blossoms, in the order they're coloured: from the bottom of the branch up, of
     * five outer and four inner petals and of six and three by turns. Their rims curl one way or
     * the other.
     */
    val blossoms: List<Blossom> = listOf(
        Blossom(0, Offset(196f, 1092f), 76f, 12f, 0.9f, outer = 5, curl = 1f),
        Blossom(1, Offset(98f, 958f), 62f, -24f, 0.84f, outer = 6, curl = -1f),
        Blossom(2, Offset(362f, 928f), 80f, 28f, 0.93f, outer = 5, curl = -1f),
        Blossom(3, Offset(648f, 806f), 68f, -12f, 0.82f, outer = 6, curl = 1f),
        Blossom(4, Offset(518f, 690f), 74f, 6f, 0.96f, outer = 5, curl = 1f),
        Blossom(5, Offset(800f, 474f), 66f, 36f, 0.84f, outer = 6, curl = -1f),
        Blossom(6, Offset(552f, 418f), 64f, -18f, 0.9f, outer = 5, curl = -1f),
        Blossom(7, Offset(770f, 330f), 56f, 20f, 0.86f, outer = 6, curl = 1f),
        Blossom(8, Offset(520f, 214f), 58f, -30f, 0.88f, outer = 5, curl = 1f),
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

/**
 * A bough as the fine brush paints it: its [body], [shade] layers deepening toward its lower side
 * and [light] ones on its upper side (晕染 in steps), short [texture] strokes of bark (皴) on old
 * wood, and its two [edges] in thin lines of slightly varying weight.
 */
private class Bough(
    val body: Path,
    val shade: List<Path>,
    val light: List<Path>,
    val texture: List<Path>,
    val edges: List<Path>,
    val young: Boolean,
)

/** A bough through [points] (a smooth curve), [widths] wide at them; its details fixed by [seed]. */
private fun bough(points: List<Offset>, widths: List<Float>, seed: Int, young: Boolean): Bough {
    val spine = sampleSpine(points, widths)
    val total = spine.last().s
    fun band(c0: Float, c1: Float) = band(spine, c0, c1, seed)
    val dashes = (total / 22f).toInt()
    val texture = if (young) emptyList() else List(dashes) { i ->
        val s = total * (i + fixedNoise(seed, 900 + i)) / dashes
        val across = (fixedNoise(seed, 1000 + i) - 0.5f) * 1.3f
        dash(spine, s, across, length = 12f + 22f * fixedNoise(seed, 1100 + i), width = 1.6f + 2.4f * fixedNoise(seed, 1200 + i))
    }
    val weight = if (young) 1.7f else 2.4f
    return Bough(
        body = band(-1f, 1f),
        shade = listOf(band(0.05f, 1f), band(0.4f, 1f), band(0.72f, 1f)),
        light = listOf(band(-0.85f, -0.3f), band(-0.75f, -0.5f)),
        texture = texture,
        edges = listOf(edge(spine, -1f, weight, seed), edge(spine, 1f, weight * 1.25f, seed)),
        young = young,
    )
}

/** A point of a bough's smoothed spine: where, how wide, how far along, and its normal. */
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

/** The half width of the bough at [p]: its width, wandering a little, as old wood does. */
private fun halfWidth(p: SpinePoint, seed: Int) = p.w / 2 * (1f + 0.14f * (smoothNoise(p.s / 30f, seed) - 0.5f))

/** The band along the whole spine across [c0]..[c1] of its half width (-1 one edge, 1 the other). */
private fun band(spine: List<SpinePoint>, c0: Float, c1: Float, seed: Int): Path =
    outline(spine.map { it.offset(halfWidth(it, seed) * c0) }, spine.map { it.offset(halfWidth(it, seed) * c1) })

/** The bough's outline on [side] (-1 or 1): a line [weight] thick, swelling and thinning a little. */
private fun edge(spine: List<SpinePoint>, side: Float, weight: Float, seed: Int): Path {
    val total = spine.last().s
    val outer = spine.map { it.offset(halfWidth(it, seed) * side) }
    val inner = spine.map {
        val w = weight * (0.7f + 0.6f * smoothNoise(it.s / 40f, seed + 31)) * min(1f, (total - it.s) / 25f + 0.15f)
        it.offset((halfWidth(it, seed) - w) * side)
    }
    return outline(outer, inner)
}

/** A short tapered stroke of bark [length] long at distance [s] along the spine, [across] it. */
private fun dash(spine: List<SpinePoint>, s: Float, across: Float, length: Float, width: Float): Path {
    val p = spine[spine.indexOfFirst { it.s >= s }.coerceAtLeast(0)]
    val half = p.w / 2 * across.coerceIn(-0.8f, 0.8f)
    val cx = p.x + p.nx * half
    val cy = p.y + p.ny * half
    val tx = p.ny
    val ty = -p.nx
    return Path().apply {
        moveTo(cx - tx * length / 2, cy - ty * length / 2)
        lineTo(cx + p.nx * width / 2, cy + p.ny * width / 2)
        lineTo(cx + tx * length / 2, cy + ty * length / 2)
        lineTo(cx - p.nx * width / 2, cy - p.ny * width / 2)
        close()
    }
}

private fun SpinePoint.offset(by: Float) = Offset(x + nx * by, y + ny * by)

/** The closed shape between two lines side by side. */
private fun outline(left: List<Offset>, right: List<Offset>): Path = Path().apply {
    if (left.isEmpty()) return@apply
    moveTo(left[0].x, left[0].y)
    for (p in left) lineTo(p.x, p.y)
    for (i in right.indices.reversed()) lineTo(right[i].x, right[i].y)
    close()
}

/** Smooth 1D value noise in 0..1, fixed by [seed]. */
private fun smoothNoise(x: Float, seed: Int): Float {
    val i = floor(x).toInt()
    val f = x - i
    val u = f * f * (3 - 2 * f)
    return fixedNoise(seed, i) * (1 - u) + fixedNoise(seed, i + 1) * u
}

/**
 * A petal of a blossom, in the blossom's frame. Its edge curls in toward the blossom's heart, so
 * the back of its rim shows as a band round part of it: [silhouette] is the whole petal, rim
 * included, [face] its front, and [fold] the line where the face turns into the rim. [base] and
 * [reach] are distances from the blossom's centre to the claw and the farthest point.
 */
private class Petal(val silhouette: Path, val face: Path, val fold: Path, val base: Float, val reach: Float, val inner: Boolean)

/** A stamen: a filament [from]..[to] with an anther at its tip (no filament when they're the same). */
private class Stamen(val from: Offset, val to: Offset, val anther: Float)

/**
 * A double plum blossom at [center], [radius] to its outer petals' tips, turned by [rotation]
 * degrees and squashed to [squash] of its height, as if tilted away. Nine petals: [outer] large
 * round ones (five or six) and the rest smaller, cupped round the stamens; in the order they're
 * coloured, the outer ones clockwise from the top, then the inner. All their rims curl the same
 * way round ([curl], 1 or -1), as an opening blossom turns its petals. Each petal is a little
 * different, by a fixed pattern ([seed]).
 */
private class Blossom(
    seed: Int,
    val center: Offset,
    val radius: Float,
    val rotation: Float,
    val squash: Float,
    outer: Int,
    curl: Float,
) {
    val petals: List<Petal> = buildList {
        val inner = Xiaohan.PER_GROUP - outer
        val spread = 360f / outer
        for (k in 0 until outer) {
            val angle = -90f + k * spread - rotation + 10f * (fixedNoise(seed, k) - 0.5f)
            val tip = radius * (0.9f + 0.08f * fixedNoise(seed, 10 + k))
            val width = radius * (spread / 72f * 0.8f + 0.08f * fixedNoise(seed, 20 + k))
            add(petal(angle, radius * 0.05f, tip, width, curl, rim = 0.11f, seed = seed * 16 + k, inner = false))
        }
        val innerSpread = 360f / inner
        for (k in 0 until inner) {
            val angle = -90f + spread / 2 + k * innerSpread - rotation + 16f * (fixedNoise(seed, 30 + k) - 0.5f)
            val tip = radius * (if (inner == 3) 0.6f else 0.56f) + radius * 0.07f * fixedNoise(seed, 40 + k)
            val width = radius * if (inner == 3) 0.6f else 0.5f
            add(petal(angle, radius * 0.03f, tip, width, curl, rim = 0.09f, seed = seed * 16 + 8 + k, inner = true))
        }
    }

    /**
     * The stamens: anthers packed round the heart, a few close in on no filament, the rest on
     * short filaments around them.
     */
    val stamens: List<Stamen> = List(15) { i ->
        val close = i < 5
        val turn = (if (close) i / 5f + 0.1f else (i - 5) / 10f) + 0.04f * fixedNoise(seed, 50 + i)
        val a = turn * 2 * PI.toFloat()
        val dir = Offset(cos(a), sin(a))
        val to = dir * (radius * if (close) 0.07f else 0.16f + 0.05f * fixedNoise(seed, 60 + i))
        Stamen(if (close) to else dir * (radius * 0.04f), to, radius * (0.033f + 0.01f * fixedNoise(seed, 70 + i)))
    }

    /**
     * A round plum petal pointing at [angle] degrees (in the unturned frame: the blossom's turn
     * is taken out, so petals count clockwise from the top on screen): a narrow claw at [base]
     * opening into a round lobe [width] across, round at [tip]. Its rim curls in along one flank
     * and round the tip, the way [curl] says: the band of rim showing grows from nothing on the
     * other flank, is widest past the tip ([rim] of the petal's length) and ends abruptly where
     * the curl tucks under, with a small notch in the edge there; the face's edge gives a little
     * along the curl, too.
     */
    private fun petal(angle: Float, base: Float, tip: Float, width: Float, curl: Float, rim: Float, seed: Int, inner: Boolean): Petal {
        val r = angle * PI.toFloat() / 180f
        val ux = cos(r)
        val uy = sin(r)
        val length = tip - base
        // The plain outline as a loop from the claw, up the -y flank, round the tip and down the
        // other; u runs 0..1 along it.
        val loop = lobe(base, tip, width, skew = fixedNoise(seed, 1) - 0.5f)
        val n = loop.size
        val start = 0.26f + 0.06f * fixedNoise(seed, 2)
        val peak = 0.6f + 0.06f * fixedNoise(seed, 3)
        val end = 0.8f + 0.05f * fixedNoise(seed, 4)
        val amount = rim * length * (0.8f + 0.4f * fixedNoise(seed, 5))
        val silhouette = ArrayList<Offset>(n)
        val face = ArrayList<Offset>(n)
        val fold = ArrayList<Offset>()
        for (i in 0 until n) {
            val u = if (curl > 0) i / n.toFloat() else 1f - i / n.toFloat()
            val w = when {
                u <= start || u >= end -> 0f
                u < peak -> amount * smooth(start, peak, u)
                else -> amount * (1f - ((u - peak) / (end - peak)).pow(2))
            }
            val notch = amount * 0.35f * smooth(end - 0.07f, end - 0.02f, u) * (1f - smooth(end - 0.02f, end + 0.03f, u))
            val p = loop[i]
            val a = loop[(i - 1 + n) % n]
            val b = loop[(i + 1) % n]
            val len = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1e-4f)
            // The outward normal of the loop, which runs claw, -y flank, tip, +y flank.
            val nx = (b.y - a.y) / len
            val ny = -(b.x - a.x) / len
            silhouette += Offset(p.x + nx * (w * 0.7f - notch), p.y + ny * (w * 0.7f - notch))
            face += Offset(p.x - nx * (w * 0.3f + notch), p.y - ny * (w * 0.3f + notch))
            if (w > 0f) fold += face.last()
        }
        fun turn(p: Offset) = Offset(ux * p.x - uy * p.y, uy * p.x + ux * p.y)
        return Petal(
            silhouette = smoothLoop(silhouette.map(::turn)),
            face = smoothLoop(face.map(::turn)),
            fold = smoothLine(fold.map(::turn)),
            base = base,
            reach = tip + amount * 0.7f,
            inner = inner,
        )
    }

    /**
     * The petal's plain outline in its own frame (pointing along +x), as points: a claw at
     * [base] opening into a round lobe [width] across and round at [tip], one flank a little
     * fuller by [skew] (-0.5..0.5).
     */
    private fun lobe(base: Float, tip: Float, width: Float, skew: Float): List<Offset> {
        val length = tip - base
        val centre = base + length * 0.58f
        val ax = length * 0.42f
        val left = width / 2 * (1f + skew * 0.18f)
        val right = width / 2 * (1f - skew * 0.18f)
        val tipShift = skew * width * 0.08f
        val curves = listOf(
            listOf(Offset(base, 0f), Offset(base + length * 0.12f, -left * 0.55f), Offset(centre - ax * 0.62f, -left), Offset(centre, -left)),
            listOf(Offset(centre, -left), Offset(centre + ax * 0.56f, -left), Offset(tip, tipShift - left * 0.56f), Offset(tip, tipShift)),
            listOf(Offset(tip, tipShift), Offset(tip, tipShift + right * 0.56f), Offset(centre + ax * 0.56f, right), Offset(centre, right)),
            listOf(Offset(centre, right), Offset(centre - ax * 0.62f, right), Offset(base + length * 0.12f, right * 0.55f), Offset(base, 0f)),
        )
        return buildList {
            for (c in curves) {
                for (k in 0 until 20) {
                    val t = k / 20f
                    val m = 1 - t
                    add(c[0] * (m * m * m) + c[1] * (3 * m * m * t) + c[2] * (3 * m * t * t) + c[3] * (t * t * t))
                }
            }
        }
    }
}

/** A closed path through [points], smoothed: quadratic curves between their midpoints. */
private fun smoothLoop(points: List<Offset>): Path = Path().apply {
    val n = points.size
    val first = (points[n - 1] + points[0]) / 2f
    moveTo(first.x, first.y)
    for (i in 0 until n) {
        val p = points[i]
        val next = (p + points[(i + 1) % n]) / 2f
        quadraticTo(p.x, p.y, next.x, next.y)
    }
    close()
}

/** An open path through [points], smoothed the same way. */
private fun smoothLine(points: List<Offset>): Path = Path().apply {
    if (points.size < 2) return@apply
    moveTo(points[0].x, points[0].y)
    for (i in 1 until points.size - 1) {
        val next = (points[i] + points[i + 1]) / 2f
        quadraticTo(points[i].x, points[i].y, next.x, next.y)
    }
    lineTo(points.last().x, points.last().y)
}
