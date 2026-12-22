package io.github.linnnnnn42.tagtunesa.ui.screens

import android.os.Build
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
 * goes by. The petal being coloured soaks from its base outwards. A whole page; [progress] (0..1)
 * is read only while drawing, so its ticks only redraw.
 *
 * The branch and each blossom are kept as layers, so a tick paints again only the blossom whose
 * colour has changed.
 */
@Composable
internal fun XiaohanPlumPage(progress: () -> Float, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val palette = PlumPalette.of(dark)
    val density = LocalDensity.current.density
    val paint = remember(palette) { PlumPaint(palette) }
    val texture = remember(palette, density) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) SilkTexture(palette, density).brush else null
    }
    Spacer(
        modifier.drawWithCache {
            val still = obtainGraphicsLayer().apply {
                compositingStrategy = CompositingStrategy.Offscreen
                record { with(paint) { drawStill(texture) } }
            }
            val blossoms = PlumArt.blossoms.indices.map { i ->
                val area = xiaohanPlumBlossomBounds(i, size)
                val corner = IntOffset(floor(area.left).toInt(), floor(area.top).toInt())
                obtainGraphicsLayer().apply {
                    compositingStrategy = CompositingStrategy.Offscreen
                    topLeft = corner
                } to IntSize(ceil(area.width).toInt() + 1, ceil(area.height).toInt() + 1)
            }
            // How many petals of each blossom its layer shows coloured; none is recorded yet.
            val shown = FloatArray(blossoms.size) { -1f }
            val page = size
            onDrawBehind {
                drawLayer(still)
                val state = Xiaohan.at(progress())
                blossoms.forEachIndexed { i, (layer, area) ->
                    val coloured = state.petalsColoured(i)
                    if (coloured != shown[i]) {
                        val corner = layer.topLeft
                        layer.record(area) {
                            withTransform({ translate(-corner.x.toFloat(), -corner.y.toFloat()) }) {
                                with(paint) { drawPlumBlossom(i, state, page) }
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

/** Draws the plum chart at [progress] over the whole draw area, on silk with [texture], if any. */
internal fun DrawScope.drawXiaohanPlum(progress: Float, paint: PlumPaint, texture: Brush?) = with(paint) {
    drawStill(texture)
    val state = Xiaohan.at(progress)
    for (i in PlumArt.blossoms.indices) drawPlumBlossom(i, state, size)
}

/** The picture's brushes in [palette], made once. */
internal class PlumPaint(private val palette: PlumPalette) {
    private val blossoms = PlumArt.blossoms.map { BlossomPaint(it, palette) }
    private val buds = PlumArt.buds.map { BudPaint(it, palette) }

    /** What never changes: the silk with [texture], the branch and the buds. */
    fun DrawScope.drawStill(texture: Brush?) {
        drawXiaohanGround(palette.silk, palette.silkEdge, texture)
        onPage(size) {
            for (bud in buds) with(bud) { drawStalk() }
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

    /** Blossom [index] at [state], where it is on a page of [page]. */
    fun DrawScope.drawPlumBlossom(index: Int, state: XiaohanState, page: Size) = onPage(page) {
        with(blossoms[index]) { drawBlossom { state.depthOf(index * Xiaohan.PER_GROUP + it) } }
    }

    private fun DrawScope.onPage(page: Size, draw: DrawScope.() -> Unit) {
        val scale = PlumArt.scale(page)
        val corner = PlumArt.corner(page)
        withTransform({
            translate(corner.x, corner.y)
            scale(scale, scale, Offset.Zero)
        }) { draw() }
    }

    private companion object {
        val WOOD_SHADE = floatArrayOf(5f, 10f, 15f, 20f, 26f, 32f)
    }
}

/** Where blossom [index] (in colouring order) is on a page of [size]: a square round it. */
internal fun xiaohanPlumBlossomBounds(index: Int, size: Size): Rect {
    val blossom = PlumArt.blossoms[index]
    val scale = PlumArt.scale(size)
    return Rect(PlumArt.corner(size) + blossom.center * scale, blossom.radius * scale * 1.25f)
}

private fun at(x: Int, y: Int) = Offset(x.toFloat(), y.toFloat())

/**
 * The picture, in its own units: a 1000 x 1360 portrait, fitted into the page. An old trunk enters
 * from the lower left and climbs in angular turns; side branches leave it left and right, and long
 * straight shoots rise from its end. The lower right is left empty.
 */
private object PlumArt {
    private const val WIDTH = 1000f
    private const val HEIGHT = 1360f

    fun scale(page: Size) = min(page.width / WIDTH, page.height / HEIGHT)

    fun corner(page: Size) = Offset(page.width - WIDTH * scale(page), page.height - HEIGHT * scale(page)) / 2f

    val branch = Branch(
        listOf(
            // The side branch at the lower left.
            BoughSpec(
                listOf(at(218, 1160), at(166, 1048), at(98, 962), at(84, 838), at(38, 728)),
                listOf(30f, 20f, 13f, 8f, 2.5f), 0f..0.9f,
            ),
            // The side branch on the right.
            BoughSpec(
                listOf(at(436, 985), at(560, 992), at(672, 944), at(796, 972), at(886, 914), at(946, 922)),
                listOf(34f, 23f, 16f, 10f, 6f, 2.5f), 0f..0.8f, listOf(Knot(.24f, -1, 5f), Knot(.45f, 1, 4f)),
            ),
            // The long shoots: left, right, and up the middle.
            BoughSpec(
                listOf(at(492, 772), at(404, 668), at(354, 540), at(288, 440), at(262, 318), at(236, 210), at(196, 108)),
                listOf(32f, 21f, 14f, 10f, 7f, 5f, 2.2f), 0f..1f, listOf(Knot(.26f, 1, 4f)),
            ),
            BoughSpec(
                listOf(at(562, 640), at(700, 512), at(808, 424), at(900, 372), at(962, 288)),
                listOf(24f, 15f, 10f, 6f, 2.2f), .1f..1f, flare = false,
            ),
            BoughSpec(
                listOf(at(540, 690), at(592, 578), at(632, 440), at(646, 306), at(688, 176), at(700, 60)),
                listOf(26f, 24f, 16f, 11f, 7f, 2.2f), 0f..1f, flare = false,
            ),
            // Spurs on the old wood.
            BoughSpec(listOf(at(312, 1052), at(306, 985), at(326, 932)), listOf(10f, 6f, 2f), .1f..0.7f),
            BoughSpec(listOf(at(506, 850), at(572, 826), at(604, 776)), listOf(10f, 6f, 2f), .1f..0.7f),
            BoughSpec(listOf(at(100, 1262), at(78, 1168), at(36, 1120)), listOf(11f, 6f, 2f), 0f..0.6f),
            // The old trunk.
            BoughSpec(
                listOf(at(-80, 1352), at(66, 1240), at(206, 1176), at(300, 1050), at(424, 984), at(502, 858), at(480, 744), at(556, 656), at(590, 584)),
                listOf(116f, 100f, 92f, 74f, 70f, 56f, 48f, 36f, 23f), 0f..0.25f,
                listOf(
                    Knot(.17f, -1, 12f, moss = true), Knot(.33f, 1, 13f, 20f), Knot(.47f, -1, 10f, moss = true),
                    Knot(.60f, 1, 12f, 18f), Knot(.74f, -1, 9f), Knot(.86f, 1, 7f),
                ),
                flare = false,
            ),
        ),
    )

    /** The blossoms in the order they're coloured: from the root up. */
    val blossoms: List<Blossom> = listOf(
        at(240, 1132) to 106f, at(100, 926) to 96f, at(432, 962) to 108f,
        at(742, 952) to 98f, at(500, 742) to 104f, at(842, 428) to 98f,
        at(322, 484) to 102f, at(650, 318) to 96f, at(238, 252) to 94f,
    ).mapIndexed { i, (center, radius) -> Blossom(center, radius, blossomSpecs[i], i) }

    /** Buds at the shoots' ends and along them. */
    val buds: List<Bud> = listOf(
        Bud(at(700, 62), at(702, 56), 8f, 34f, 1), Bud(at(692, 158), at(712, 142), 58f, 36f, 2), Bud(at(676, 212), at(656, 190), -40f, 30f, 3),
        Bud(at(961, 290), at(964, 284), 28f, 34f, 4), Bud(at(908, 362), at(928, 358), 84f, 28f, 5),
        Bud(at(944, 922), at(950, 922), 92f, 32f, 6), Bud(at(880, 916), at(884, 896), 8f, 36f, 7),
        Bud(at(38, 730), at(36, 722), -22f, 32f, 8), Bud(at(72, 806), at(92, 788), 44f, 29f, 9),
        Bud(at(603, 778), at(607, 770), 24f, 34f, 10), Bud(at(326, 934), at(328, 926), 16f, 30f, 11),
        Bud(at(197, 110), at(194, 102), -18f, 33f, 12), Bud(at(214, 156), at(234, 134), 42f, 26f, 13),
    )
}
