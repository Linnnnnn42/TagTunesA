package io.github.linnnnnn42.tagtunesa.ui.screens

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** A page spreading over another covers it bit by bit, softly, and nothing else happens to either. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InkSpreadTest {
    private val size = Size(411f, 891f)

    /** How much of a white page, for each pixel in 255ths, a black one covers at [progress]. */
    private fun cover(spread: InkSpread, progress: Float): IntArray {
        val width = size.width.toInt()
        val height = size.height.toInt()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap.asImageBitmap()), size) {
            drawRect(Color.White)
            with(spread) { drawSpread(progress) { drawRect(Color.Black) } }
        }
        val pixels = IntArray(width * height).also { bitmap.getPixels(it, 0, width, 0, 0, width, height) }
        assertTrue(pixels.all { it ushr 24 == 0xFF })
        return IntArray(pixels.size) { 255 - (pixels[it] and 0xFF) }
    }

    @Test
    fun itSpreadsSoftlyFromTheTouchOverAllOfThePage() {
        val width = size.width.toInt()
        for (origin in listOf(Offset(140f, 530f), Offset(0f, 0f), Offset(410f, 890f))) {
            val spread = InkSpread(size, origin, density = 1f)
            assertTrue(cover(spread, 0f).all { it == 0 })
            assertTrue(cover(spread, 1f).all { it == 255 })
            var last = IntArray(width * size.height.toInt())
            for (step in 1..19) {
                val now = cover(spread, step / 20f)
                assertTrue("$origin at $step goes back", now.indices.all { now[it] >= last[it] - 1 })
                // The edge is about 34 pixels wide, less where it's uneven: no line anywhere, at the limits of what is drawn either.
                val jump = now.indices.maxOf { i ->
                    maxOf(if (i % width > 0) abs(now[i] - now[i - 1]) else 0, if (i >= width) abs(now[i] - now[i - width]) else 0)
                }
                assertTrue("$origin at $step jumps by $jump", jump <= 40)
                last = now
            }
        }
    }
}
