package io.github.linnnnnn42.tagtunesa.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.compose.ui.graphics.asAndroidPath
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The outlines and strokes of the text winter chart's characters, compared as pixels, one to a font unit. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class XiaohanGlyphsTest {
    private val text = "亭前垂柳珍重待春風"
    private val glyphs = XiaohanGlyphs()

    /** Which pixels of the em box [paths] cover together, drawn with a line of [seam] round them, if any. */
    private fun ink(paths: List<Path>, seam: Float? = null): BooleanArray {
        val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint().apply { isAntiAlias = false }
        for (path in paths) canvas.drawPath(path, paint)
        if (seam != null) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = seam
            for (path in paths) canvas.drawPath(path, paint)
        }
        val pixels = IntArray(SIZE * SIZE).also { bitmap.getPixels(it, 0, SIZE, 0, 0, SIZE, SIZE) }
        return BooleanArray(pixels.size) { pixels[it] != 0 }
    }

    /** How many pixels of [ink] are not as in [expected], other than right on an edge, where rounding tells. */
    private fun wrong(expected: BooleanArray, ink: BooleanArray): Int = expected.indices.count { i ->
        expected[i] != ink[i] && NEIGHBOURS.all { expected.getOrElse(i + it) { false } == expected[i] }
    }

    @Test
    fun theOutlinesAreTheFonts() {
        // The font isn't in the app; tests run in the app module's folder.
        val font = Paint().apply {
            typeface = Typeface.createFromFile(File("../tools/tagi_xiaohan.otf"))
            textSize = SIZE.toFloat()
        }
        assertEquals(text.length, glyphs.outlines.size)
        text.forEachIndexed { i, char ->
            val glyph = Path().also { font.getTextPath(char.toString(), 0, 1, 0f, 880f, it) }
            val expected = ink(listOf(glyph))
            assertTrue("$char is empty", expected.count { it } > 50_000)
            assertEquals("$char", 0, wrong(expected, ink(listOf(glyphs.outlines[i].asAndroidPath()))))
        }
    }

    @Test
    fun theStrokesOfACharacterCoverItsOutline() {
        text.forEachIndexed { i, char ->
            val outline = ink(listOf(glyphs.outlines[i].asAndroidPath()))
            assertEquals(9, glyphs.strokes[i].size)
            // Where two strokes only meet, the painter closes the seam the same way, with a wider line.
            assertEquals("$char", 0, wrong(outline, ink(glyphs.strokes[i].map { it.asAndroidPath() }, seam = 1f)))
        }
    }

    private companion object {
        const val SIZE = 1000
        val NEIGHBOURS = listOf(-SIZE - 1, -SIZE, -SIZE + 1, -1, 1, SIZE - 1, SIZE, SIZE + 1)
    }
}
