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
 * The picture, in its own units, 1000 wide: an old trunk thrust in from the left edge, turning up
 * toward the middle and sending long shoots to the top, with large open blossoms from the root
 * up. It is as wide as a phone's screen and not much taller, so silk is left bare above and below.
 */
private object PlumArt {
    const val WIDTH = 1000f

    /** What has to be seen lies between these. */
    const val TOP = 30f
    const val BOTTOM = 1290f

    val branch = Branch(
        listOf(
            // The side branch at the lower left.
            BoughSpec(
                listOf(at(218, 1160), at(172, 1048), at(110, 962), at(94, 838), at(62, 742)),
                listOf(38f, 25f, 16f, 10f, 3f), 0f..0.9f,
            ),
            // The side branch on the right.
            BoughSpec(
                listOf(at(436, 985), at(560, 992), at(672, 944), at(796, 972), at(886, 914), at(940, 904)),
                listOf(44f, 30f, 20f, 13f, 8f, 3f), 0f..0.8f, listOf(Knot(.24f, -1, 5f), Knot(.45f, 1, 4f)),
            ),
            // The long shoots: left, right, and up the middle.
            BoughSpec(
                listOf(at(492, 772), at(404, 668), at(354, 540), at(288, 440), at(262, 318), at(236, 210), at(204, 120)),
                listOf(42f, 28f, 19f, 13f, 9f, 6f, 2.6f), 0f..1f, listOf(Knot(.26f, 1, 4f)),
            ),
            BoughSpec(
                listOf(at(566, 640), at(700, 512), at(808, 424), at(890, 372), at(946, 296)),
                listOf(26f, 19f, 13f, 8f, 2.6f), .1f..1f, flare = false,
            ),
            // The old trunk, and the shoot it ends in. It comes from well outside the page, for wider ones.
            BoughSpec(
                listOf(
                    at(-1000, 1840), at(-420, 1500), at(-80, 1352), at(66, 1240), at(206, 1176), at(300, 1050), at(424, 984), at(502, 858),
                    at(480, 744), at(556, 640), at(604, 556), at(632, 440), at(646, 306), at(688, 176), at(698, 76),
                ),
                listOf(180f, 158f, 136f, 122f, 108f, 90f, 80f, 66f, 56f, 44f, 34f, 22f, 14f, 8f, 2.6f), 0f..1f,
                listOf(
                    Knot(.505f, -1, 12f, 26f, moss = true), Knot(.615f, -1, 10f, 22f, moss = true),
                    Knot(.665f, 1, 11f, 20f), Knot(.715f, -1, 8f), Knot(.76f, 1, 6f),
                ),
                flare = false, greenFrom = .70f,
            ),
        ),
    )

    /** The blossoms in the order they're coloured: from the root up. */
    val blossoms: List<Blossom> = listOf(
        at(240, 1132) to 114f, at(112, 926) to 98f, at(440, 956) to 116f,
        at(742, 952) to 104f, at(500, 736) to 108f, at(836, 424) to 98f,
        at(322, 484) to 106f, at(650, 318) to 98f, at(240, 252) to 92f,
    ).mapIndexed { i, (center, radius) -> Blossom(center, radius, blossomSpecs[i], i) }

    /** Buds, few: one at each shoot's end, and one beside the topmost. */
    val buds: List<Bud> = listOf(
        Bud(at(698, 78), at(699, 70), 8f, 36f, 1), Bud(at(690, 168), at(712, 148), 52f, 33f, 2),
        Bud(at(945, 298), at(949, 291), 28f, 35f, 3), Bud(at(938, 904), at(945, 902), 78f, 34f, 4),
        Bud(at(63, 745), at(60, 736), -18f, 34f, 5), Bud(at(205, 122), at(202, 114), -16f, 34f, 6),
    )
}
