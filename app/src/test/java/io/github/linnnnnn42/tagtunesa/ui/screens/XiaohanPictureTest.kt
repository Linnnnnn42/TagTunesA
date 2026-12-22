package io.github.linnnnnn42.tagtunesa.ui.screens

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.domain.Xiaohan
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** The winter charts painted ahead look as if painted at each progress, and stay within the page's safe part. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class XiaohanPictureTest {
    private val size = Size(270f, 585f)
    private val spec = XiaohanPageSpec(size, Rect(0f, 53f, 270f, 544f), density = 0.74f, dark = false)

    private val painters: List<(XiaohanPageSpec) -> XiaohanPainter> = listOf(
        { PlumPainter(it) },
        { TextPainter(it, XiaohanGlyphs.load(ApplicationProvider.getApplicationContext())) },
    )

    private fun draw(content: DrawScope.() -> Unit): IntArray {
        val width = size.width.toInt()
        val height = size.height.toInt()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        CanvasDrawScope().draw(Density(spec.density), LayoutDirection.Ltr, Canvas(bitmap.asImageBitmap()), size, content)
        return IntArray(width * height).also { bitmap.getPixels(it, 0, width, 0, 0, width, height) }
    }

    @Test
    fun aChartPaintedAheadLooksAsIfPaintedAfresh() {
        for (painterFor in painters) {
            val painter = painterFor(spec)
            val picture = runBlocking { XiaohanPicture.paint(spec, painterFor) }
            // Before any colour, within a petal, at a blossom's end, within a later one, and full.
            for (progress in listOf(0f, 0.5f / 81, 9f / 81, 40.4f / 81, 1f)) {
                val fresh = draw {
                    drawRect(Color.White)
                    with(painter) {
                        drawStill()
                        for (i in 0 until Xiaohan.GROUPS) drawGroup(i, Xiaohan.at(progress))
                    }
                }
                val ahead = draw {
                    drawRect(Color.White)
                    with(picture) { drawChart(Xiaohan.at(progress)) }
                }
                // An edge's anti-aliasing may come out a little otherwise by way of an image.
                val off = fresh.indices.map { i ->
                    (0..16 step 8).maxOf { abs((fresh[i] ushr it and 0xFF) - (ahead[i] ushr it and 0xFF)) }
                }
                assertTrue("$painter at $progress: ${off.max()}", off.max() <= 24)
                assertTrue("$painter at $progress: ${off.count { it > 6 }} pixels", off.count { it > 6 } <= off.size / 1000)
            }
        }
    }

    @Test
    fun onlyTheGroupBeingColouredIsPaintedAsThePhaseGoesBy() {
        val picture = runBlocking { XiaohanPicture.paint(spec, painters.first()) }
        fun painted(progress: Float) = buildList { draw { with(picture) { drawChart(Xiaohan.at(progress)) { group, _ -> add(group) } } } }
        assertEquals(emptyList<Int>(), painted(0f))
        assertEquals(listOf(0), painted(0.5f / 81))
        assertEquals(emptyList<Int>(), painted(9f / 81))
        assertEquals(listOf(4), painted(0.5f))
        assertEquals(emptyList<Int>(), painted(1f))
    }

    @Test
    fun aPageTooSmallForAPictureHasNoneAndTheSmallestCanBePainted() {
        fun spec(width: Float, height: Float) =
            XiaohanPageSpec(Size(400f, 400f), Rect(0f, 100f, width, 100f + height), density = 1f, dark = false).orNullIfTooSmall()
        assertNull(spec(400f, -20f))
        assertNull(spec(400f, 0f))
        assertNull(spec(0f, 300f))
        assertNull(spec(400f, 119f))
        for (smallest in listOf(spec(400f, 120f), spec(120f, 300f))) {
            for (painterFor in painters) runBlocking { XiaohanPicture.paint(smallest!!, painterFor) }
        }
    }

    @Test
    fun everyGroupIsInTheSafePart() {
        for (page in listOf(spec, spec.copy(size = Size(640f, 400f), safe = Rect(0f, 53f, 640f, 359f)))) {
            for (painterFor in painters) {
                val painter = painterFor(page)
                for (i in 0 until Xiaohan.GROUPS) {
                    val area = painter.area(i)
                    assertTrue("$painter $i: $area", page.safe.intersect(area) == area && page.safe.contains(area.center))
                }
            }
        }
    }
}
