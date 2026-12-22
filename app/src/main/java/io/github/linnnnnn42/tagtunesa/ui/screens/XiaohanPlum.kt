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
 * The picture, in its own units, 1000 wide: an old trunk thrust in from the left edge, winding up
 * the page and ending in a long shoot. Large blossoms crowd the old wood and look at the viewer;
 * higher up they thin out, smaller and turned aside. Silk is left bare above and below.
 */
private object PlumArt {
    const val WIDTH = 1000f

    /** What has to be seen lies between these. */
    const val TOP = 40f
    const val BOTTOM = 1560f

    val branch = Branch(
        listOf(
            // The side branch at the lower left.
            BoughSpec(
                listOf(at(236, 1424), at(182, 1300), at(112, 1206), at(104, 1080), at(58, 962)),
                listOf(40f, 27f, 17f, 10f, 3f), 0f..0.9f,
            ),
            // The side branch on the right.
            BoughSpec(
                listOf(at(560, 1128), at(690, 1142), at(790, 1076), at(882, 1036), at(936, 1046)),
                listOf(42f, 30f, 20f, 11f, 3f), 0f..0.8f, listOf(Knot(.3f, -1, 5f)),
            ),
            // To the left, from the trunk's second turn, long and low, then up.
            BoughSpec(
                listOf(at(508, 838), at(414, 742), at(326, 652), at(214, 604), at(176, 480), at(104, 372), at(100, 268)),
                listOf(40f, 28f, 20f, 14f, 9f, 6f, 2.6f), 0f..1f, listOf(Knot(.2f, 1, 5f)),
            ),
            // To the right, high up.
            BoughSpec(
                listOf(at(618, 600), at(726, 512), at(812, 446), at(900, 330), at(936, 232)),
                listOf(26f, 20f, 14f, 8f, 2.6f), .1f..1f, flare = false,
            ),
            // Spurs on the old wood: low down, and inside the trunk's bend.
            BoughSpec(listOf(at(322, 1316), at(284, 1238), at(290, 1174)), listOf(13f, 7f, 2.4f), .1f..0.8f),
            BoughSpec(listOf(at(546, 900), at(650, 846), at(694, 762)), listOf(14f, 8f, 2.4f), .1f..0.8f),
            // The old trunk, and the shoot it ends in. It comes from well outside the page, for wider ones.
            BoughSpec(
                listOf(
                    at(-1000, 2110), at(-420, 1770), at(-80, 1612), at(76, 1498), at(232, 1428), at(330, 1296), at(452, 1220), at(596, 1122),
                    at(604, 984), at(500, 836), at(536, 706), at(630, 590), at(664, 452), at(618, 330), at(650, 196), at(634, 92),
                ),
                listOf(184f, 160f, 138f, 124f, 110f, 94f, 84f, 74f, 66f, 54f, 44f, 34f, 22f, 14f, 8f, 2.6f), 0f..1f,
                listOf(
                    Knot(.445f, -1, 12f, 26f, moss = true), Knot(.585f, -1, 11f, 24f, moss = true), Knot(.635f, 1, 10f, 22f),
                    Knot(.72f, 1, 6f, 20f), Knot(.775f, -1, 7f),
                ),
                flare = false, greenFrom = .74f,
            ),
        ),
    )

    /** The blossoms in the order they're coloured, from the root up: where, how large, and where on the wood a stalk starts. */
    val blossoms: List<Blossom> = listOf(
        Triple(at(244, 1404), 118f, null),
        Triple(at(124, 1172), 110f, null),
        Triple(at(450, 1226), 120f, null),
        Triple(at(794, 1080), 104f, null),
        Triple(at(604, 1006), 112f, null),
        Triple(at(322, 664), 102f, null),
        Triple(at(806, 452), 104f, null),
        Triple(at(174, 486), 112f, null),
        Triple(at(622, 344), 114f, null),
    ).mapIndexed { i, (center, radius, stem) -> Blossom(center, radius, blossomSpecs[i], i, stem) }

    /** Buds: two to a shoot's end for the most part, three at the top, one on each spur. */
    val buds: List<Bud> = listOf(
        Bud(at(634, 94), at(633, 86), -4f, 35f, 1), Bud(at(651, 188), at(677, 168), 52f, 34f, 2), Bud(at(645, 160), at(620, 138), -44f, 30f, 3),
        Bud(at(935, 234), at(938, 226), 22f, 35f, 4), Bud(at(918, 286), at(942, 280), 74f, 29f, 5),
        Bud(at(100, 270), at(100, 262), 0f, 34f, 6), Bud(at(101, 322), at(125, 302), 48f, 29f, 7),
        Bud(at(59, 965), at(56, 956), -16f, 34f, 8), Bud(at(80, 1022), at(103, 1002), 46f, 29f, 9),
        Bud(at(934, 1046), at(941, 1047), 100f, 32f, 10), Bud(at(896, 1037), at(902, 1011), 12f, 34f, 11),
        Bud(at(693, 764), at(697, 756), 26f, 36f, 12), Bud(at(290, 1176), at(291, 1168), 6f, 31f, 13),
    )
}
