package io.github.linnnnnn42.tagtunesa.ui.screens

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.domain.Xiaohan
import io.github.linnnnnn42.tagtunesa.domain.XiaohanState
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * The colour soaking along each of the text chart's 81 strokes has one soft front from its start to
 * its end: read off the painted characters, about as large as on a phone.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class XiaohanSoakTest {
    private val glyphs = XiaohanGlyphs()
    private val spec = XiaohanPageSpec(Size(1080f, 2340f), Rect(0f, 212f, 1080f, 2175f), density = 2.95f, dark = false)
    private val painter = TextPainter(spec, glyphs)

    /** The blue of every pixel [draw] leaves on white in [area]: the vermilion has little of it. */
    private fun blue(area: Rect, draw: DrawScope.() -> Unit): IntArray {
        val width = area.width.toInt()
        val height = area.height.toInt()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        CanvasDrawScope().draw(Density(spec.density), LayoutDirection.Ltr, Canvas(bitmap.asImageBitmap()), Size(area.width, area.height)) {
            drawRect(Color.White)
            translate(-area.left, -area.top) { draw() }
        }
        val pixels = IntArray(width * height).also { bitmap.getPixels(it, 0, width, 0, 0, width, height) }
        return IntArray(pixels.size) { pixels[it] and 0xFF }
    }

    /** Which pixels of [area] are well inside [region] of the character in it, clear of every outline. */
    private fun inside(area: Rect, region: Path): BooleanArray {
        val em = area.width / 1.08f
        val shape = blue(area) {
            translate(area.left + em * 0.04f, area.top + em * 0.04f) {
                scale(em / 1000, em / 1000, pivot = Offset.Zero) {
                    drawPath(region, Color.Black)
                    drawPath(region, Color.White, style = Stroke(6f * 1000 / em))
                }
            }
        }
        return BooleanArray(shape.size) { shape[it] == 0 }
    }

    @Test
    fun theFrontIsSoftAllTheWay() {
        val wrong = mutableListOf<String>()
        for (group in 0 until Xiaohan.GROUPS) {
            val area = painter.area(group)
            val width = area.width.toInt()
            for (k in 0 until Xiaohan.PER_GROUP) {
                val unit = group * Xiaohan.PER_GROUP + k
                fun at(state: XiaohanState) = blue(area) { with(painter) { drawGroup(group, state) } }
                val before = at(XiaohanState(unit, 0f))
                val full = at(XiaohanState(unit + 1, 0f))
                val shape = inside(area, glyphs.strokes[group][k])
                // Not where a stroke before it has coloured the paper already.
                val ink = shape.indices.filter { shape[it] && before[it] - full[it] > 150 }.toIntArray()
                val alpha = FloatArray(shape.size) { Float.NaN }
                var last = FloatArray(shape.size)
                var jump = 0f
                var jumpAt = 0f
                var back = 0f
                for (step in 0..STEPS) {
                    val depth = if (step == STEPS) 0.9999f else step / STEPS.toFloat()
                    val now = at(XiaohanState(unit, depth))
                    for (i in ink) alpha[i] = (before[i] - now[i]).toFloat() / (before[i] - full[i])
                    for (i in ink) {
                        for (next in intArrayOf(i + 1, i + width)) {
                            if (next < alpha.size && abs(alpha[next] - alpha[i]) > jump) {
                                jump = abs(alpha[next] - alpha[i])
                                jumpAt = depth
                            }
                        }
                        back = maxOf(back, last[i] - alpha[i])
                    }
                    if (step == 0 && ink.any { alpha[it] != 0f }) wrong += "$group.$k shows at the start"
                    if (step == STEPS && ink.any { alpha[it] < 0.98f }) wrong += "$group.$k isn't full at the end"
                    last = alpha.copyOf()
                }
                if (jump > MAX_JUMP) wrong += "$group.$k jumps by $jump at $jumpAt"
                if (back > 0.02f) wrong += "$group.$k loses colour again, $back"
            }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    private companion object {
        const val STEPS = 16

        /** Of the alpha, from a pixel to the next. A front straight across a stroke makes 0.04. */
        const val MAX_JUMP = 0.12f
    }
}
