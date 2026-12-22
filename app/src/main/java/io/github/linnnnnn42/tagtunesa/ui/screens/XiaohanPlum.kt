package io.github.linnnnnn42.tagtunesa.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import io.github.linnnnnn42.tagtunesa.domain.Xiaohan
import io.github.linnnnnn42.tagtunesa.domain.XiaohanState
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

/**
 * The plum nine-nines winter chart (梅花消寒图), in the fine-brush manner (工笔) on silk: a plum
 * branch with nine double blossoms of nine petals, 81 in all, coloured one at a time as the phase
 * goes by. The petal being coloured soaks from its base outwards. A whole page, painted from edge to
 * edge with every petal clear of [safe]; [progress] (0..1) is read only while drawing, so its ticks
 * only redraw.
 *
 * The branch and each blossom are kept as layers, so a tick paints again only the blossom whose
 * colour has changed.
 */
@Composable
internal fun XiaohanPlumPage(progress: () -> Float, safe: PaddingValues, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val palette = PlumPalette.of(dark)
    val density = LocalDensity.current.density
    val paint = remember(palette) { PlumPaint(palette) }
    val texture = remember(palette, density) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) SilkTexture(palette, density).brush else null
    }
    Spacer(
        modifier.drawWithCache {
            val place = PlumPlace(size, safeArea(safe))
            val still = obtainGraphicsLayer().apply {
                compositingStrategy = CompositingStrategy.Offscreen
                record { with(paint) { drawStill(texture, place) } }
            }
            val blossoms = PlumArt.blossoms.indices.map { i ->
                val area = xiaohanPlumBlossomBounds(i, place)
                val corner = IntOffset(floor(area.left).toInt(), floor(area.top).toInt())
                obtainGraphicsLayer().apply {
                    compositingStrategy = CompositingStrategy.Offscreen
                    topLeft = corner
                } to IntSize(ceil(area.width).toInt() + 1, ceil(area.height).toInt() + 1)
            }
            // How many petals of each blossom its layer shows coloured; none is recorded yet.
            val shown = FloatArray(blossoms.size) { -1f }
            onDrawBehind {
                drawLayer(still)
                val state = Xiaohan.at(progress())
                blossoms.forEachIndexed { i, (layer, area) ->
                    val coloured = state.petalsColoured(i)
                    if (coloured != shown[i]) {
                        val corner = layer.topLeft
                        layer.record(area) {
                            withTransform({ translate(-corner.x.toFloat(), -corner.y.toFloat()) }) {
                                with(paint) { drawPlumBlossom(i, state, place) }
                            }
                        }
                        shown[i] = coloured
                    }
                    drawLayer(layer)
                }
            }
        },
    )
}

/** How many petals of blossom [index] are coloured, the one being coloured counting by its depth. */
private fun XiaohanState.petalsColoured(index: Int): Float =
    (0 until Xiaohan.PER_GROUP).sumOf { depthOf(index * Xiaohan.PER_GROUP + it).toDouble() }.toFloat()

/** Draws the plum chart at [progress] over the whole draw area, its petals within [safe], on silk with [texture], if any. */
internal fun DrawScope.drawXiaohanPlum(progress: Float, safe: Rect, paint: PlumPaint, texture: Brush?) = with(paint) {
    val place = PlumPlace(size, safe)
    drawStill(texture, place)
    val state = Xiaohan.at(progress)
    for (i in PlumArt.blossoms.indices) drawPlumBlossom(i, state, place)
}

/**
 * Where the picture goes on a page of [page]: as large as lets everything that matters, from the
 * lowest petal to the topmost bud, fit in [safe], and in the middle of it. The trunk runs on
 * down past the foot of the page, however much room is left there.
 */
internal class PlumPlace(page: Size, safe: Rect) {
    val scale = min(page.width / PlumArt.WIDTH, safe.height / (PlumArt.BOTTOM - PlumArt.TOP))
    val corner = Offset(safe.center.x - PlumArt.WIDTH / 2 * scale, safe.center.y - (PlumArt.TOP + PlumArt.BOTTOM) / 2 * scale)
}

/** The picture's brushes in [palette], made once. */
internal class PlumPaint(private val palette: PlumPalette) {
    private val blossoms = PlumArt.blossoms.map { BlossomPaint(it, palette) }
    private val buds = PlumArt.buds.map { BudPaint(it, palette) }

    /** What never changes: the silk with [texture], the branch and the buds. */
    fun DrawScope.drawStill(texture: Brush?, place: PlumPlace) {
        drawXiaohanGround(palette.silk, palette.silkEdge, texture)
        onPage(place) {
            for (bud in buds) with(bud) { drawStalk() }
            for (blossom in blossoms) with(blossom) { drawStalk() }
            with(PlumArt.branch) {
                drawBranch(palette)
                // The blossoms shade the wood behind them.
                drawOnWood {
                    for (blossom in PlumArt.blossoms) {
                        for (petal in blossom.petals) {
                            if (petal.inner) continue
                            for (w in WOOD_SHADE) drawPath(petal.outline, palette.under, style = Stroke(w, join = StrokeJoin.Round))
                        }
                    }
                }
            }
            for (bud in buds) with(bud) { drawBud() }
        }
    }

    /** Blossom [index] at [state]. */
    fun DrawScope.drawPlumBlossom(index: Int, state: XiaohanState, place: PlumPlace) = onPage(place) {
        with(blossoms[index]) { drawBlossom { state.depthOf(index * Xiaohan.PER_GROUP + it) } }
    }

    private fun DrawScope.onPage(place: PlumPlace, draw: DrawScope.() -> Unit) {
        withTransform({
            translate(place.corner.x, place.corner.y)
            scale(place.scale, place.scale, Offset.Zero)
        }) { draw() }
    }

    private companion object {
        val WOOD_SHADE = floatArrayOf(5f, 10f, 15f, 20f, 26f, 32f)
    }
}

/** Where blossom [index] (in colouring order) is on a page. */
internal fun xiaohanPlumBlossomBounds(index: Int, place: PlumPlace): Rect {
    val bounds = PlumArt.blossoms[index].bounds
    return Rect(place.corner + bounds.topLeft * place.scale, bounds.size * place.scale)
}

private fun at(x: Int, y: Int) = Offset(x.toFloat(), y.toFloat())

/**
 * The picture, in its own units, 1000 wide and tall as a phone's screen. An old trunk rises from the
 * foot of the page, bending left and right as it climbs, and thins into a long shoot near the
 * top; side branches leave it by turns. The blossoms are large on the old wood and smaller toward
 * the shoots, and face every way.
 */
private object PlumArt {
    const val WIDTH = 1000f

    /** What has to be seen lies between these. */
    const val TOP = 205f
    const val BOTTOM = 2005f

    val branch = Branch(
        listOf(
            // To the right, low down.
            BoughSpec(
                listOf(at(330, 1950), at(470, 1880), at(590, 1905), at(716, 1822), at(838, 1836), at(936, 1768)),
                listOf(56f, 38f, 29f, 19f, 11f, 3f), 0f..0.8f, listOf(Knot(.22f, -1, 6f), Knot(.44f, 1, 6f)),
            ),
            // To the left, up along the edge.
            BoughSpec(
                listOf(at(318, 1750), at(214, 1668), at(150, 1548), at(84, 1470), at(84, 1350), at(56, 1262)),
                listOf(44f, 29f, 21f, 14f, 9f, 2.6f), 0f..0.9f, listOf(Knot(.3f, -1, 5f)),
            ),
            // To the right, from the middle.
            BoughSpec(
                listOf(at(560, 1480), at(690, 1438), at(780, 1338), at(880, 1300), at(926, 1190), at(944, 1080)),
                listOf(48f, 32f, 23f, 15f, 9f, 2.6f), 0f..0.9f, listOf(Knot(.25f, 1, 6f)),
            ),
            // To the left, and a shoot rising from it.
            BoughSpec(
                listOf(at(338, 966), at(318, 830), at(276, 716), at(296, 590), at(262, 470), at(268, 372)),
                listOf(16f, 14f, 11f, 8f, 5f, 2.4f), .2f..1f,
            ),
            BoughSpec(
                listOf(at(508, 1160), at(404, 1076), at(326, 956), at(214, 908), at(150, 796), at(70, 730)),
                listOf(44f, 31f, 24f, 15f, 9f, 2.6f), 0f..0.9f, listOf(Knot(.2f, 1, 5f)),
            ),
            // To the right, high up.
            BoughSpec(
                listOf(at(626, 896), at(736, 800), at(808, 672), at(904, 594), at(910, 470), at(940, 384)),
                listOf(24f, 20f, 15f, 10f, 6f, 2.4f), 0f..1f,
            ),
            // Spurs on the old wood.
            BoughSpec(listOf(at(388, 1640), at(470, 1668), at(520, 1636)), listOf(14f, 8f, 2f), .1f..0.7f),
            BoughSpec(listOf(at(584, 1316), at(664, 1262), at(684, 1196)), listOf(13f, 7f, 2f), .1f..0.7f),
            BoughSpec(listOf(at(660, 716), at(572, 668), at(548, 604)), listOf(11f, 6f, 2f), .3f..0.9f),
            // The old trunk, and the shoot it ends in.
            BoughSpec(
                listOf(
                    at(-60, 3300), at(60, 2760), at(130, 2380), at(222, 2146), at(346, 1948), at(306, 1760), at(414, 1598),
                    at(566, 1484), at(594, 1312), at(500, 1156), at(546, 1024), at(630, 870), at(664, 700), at(612, 540),
                    at(632, 396), at(596, 296), at(604, 236),
                ),
                listOf(230f, 200f, 176f, 160f, 136f, 118f, 106f, 88f, 76f, 62f, 50f, 36f, 25f, 16f, 10f, 5f, 2.4f), 0f..1f,
                listOf(
                    Knot(.32f, -1, 14f, 30f, moss = true), Knot(.375f, 1, 12f, 26f), Knot(.47f, -1, 15f, 28f, moss = true), Knot(.50f, 1, 11f, 24f),
                    Knot(.60f, 1, 11f, 24f, moss = true), Knot(.655f, -1, 9f, 20f), Knot(.72f, 1, 7f),
                ),
                flare = false, greenFrom = .72f,
            ),
        ),
    )

    /** The blossoms in the order they're coloured, from the root up: where, how large, and where on the wood a stalk starts. */
    val blossoms: List<Blossom> = listOf(
        Triple(at(352, 1866), 142f, null),
        Triple(at(742, 1776), 108f, at(716, 1822)),
        Triple(at(196, 1600), 98f, at(210, 1662)),
        Triple(at(492, 1520), 126f, null),
        Triple(at(838, 1262), 104f, at(846, 1316)),
        Triple(at(528, 1112), 82f, null),
        Triple(at(262, 906), 112f, at(262, 924)),
        Triple(at(872, 560), 88f, at(878, 612)),
        Triple(at(620, 470), 94f, at(618, 500)),
    ).mapIndexed { i, (center, radius, stem) -> Blossom(center, radius, blossomSpecs[i], i, stem) }

    /** Buds at the shoots' ends and along them. */
    val buds: List<Bud> = listOf(
        Bud(at(934, 1770), at(940, 1764), 60f, 36f, 1), Bud(at(858, 1830), at(872, 1804), 22f, 32f, 2),
        Bud(at(57, 1266), at(56, 1256), -14f, 36f, 3), Bud(at(85, 1362), at(106, 1340), 40f, 31f, 4),
        Bud(at(943, 1086), at(944, 1076), 12f, 38f, 5), Bud(at(929, 1180), at(904, 1156), -44f, 32f, 6),
        Bud(at(268, 378), at(268, 368), 6f, 36f, 7), Bud(at(264, 462), at(242, 440), -40f, 30f, 8), Bud(at(292, 596), at(314, 572), 46f, 34f, 9),
        Bud(at(76, 734), at(66, 728), -58f, 35f, 10), Bud(at(142, 788), at(146, 760), 8f, 30f, 11),
        Bud(at(938, 390), at(941, 380), 16f, 36f, 12), Bud(at(911, 466), at(890, 444), -38f, 30f, 13),
        Bud(at(603, 242), at(604, 234), 6f, 34f, 14), Bud(at(599, 304), at(622, 286), 48f, 29f, 15),
        Bud(at(519, 1638), at(524, 1630), 34f, 36f, 16), Bud(at(684, 1200), at(686, 1190), 10f, 34f, 17), Bud(at(549, 608), at(546, 598), -18f, 31f, 18),
    )
}
