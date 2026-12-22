package io.github.linnnnnn42.tagtunesa.ui.screens

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Build
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.domain.Xiaohan
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.roundToInt

/**
 * Renders sample images of the two nine-nines winter charts, for judging their look on a
 * computer. Not a check: it runs only when the environment variable XIAOHAN_SAMPLES names the
 * folder to write to, e.g. (Bash)
 *     XIAOHAN_SAMPLES=$PWD/app/build/xiaohan-samples ./gradlew testDebugUnitTest --tests '*XiaohanSamplesTest*'
 * and is skipped otherwise. A page is a whole screen: a tall phone's, 1080 x 2340 pixels at 2.95 to
 * the dp, and to see that the pictures fit others, a 9:16 one and a tablet's on its side.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class XiaohanSamplesTest {
    private val out = System.getenv("XIAOHAN_SAMPLES")?.let(::File)

    @Before
    fun onlyWhenAsked() = assumeTrue("XIAOHAN_SAMPLES not set", out != null)

    private val density = 2.95f
    private val phone = Size(1080f, 2340f)
    private val short = Size(1080f, 1920f)
    private val wide = Size(2560f, 1600f)

    /** About what the status bar with the page lines, and the navigation bar with the arrow, leave free. */
    private fun safe(page: Size, zoom: Float = 1f) =
        Rect(0f, 72 * density * zoom, page.width, page.height - 56 * density * zoom)

    private val glyphs by lazy { XiaohanGlyphs.load(ApplicationProvider.getApplicationContext()) }

    private fun texture(palette: XiaohanPalette, zoom: Float = 1f) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) PaperTexture(palette, density * zoom).brush else null

    private fun silk(palette: PlumPalette, zoom: Float = 1f) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) SilkTexture(palette, density * zoom).brush else null

    @Test
    fun plum() {
        for (dark in listOf(false, true)) {
            val palette = PlumPalette.of(dark)
            val paint = PlumPaint(palette)
            val mode = if (dark) "dark" else "light"
            fun page(name: String, size: Size, p: Float) =
                render("plum_${mode}_$name", size) { drawXiaohanPlum(p, safe(size), paint, silk(palette)) }
            page("050", phone, 0.5f)
            page("100", phone, 1f)
            if (dark) continue
            page("000", phone, 0f)
            page("050_9x16", short, 0.5f)
            page("050_wide", wide, 0.5f)
            // Twice as large: one from behind, a large one on the trunk, and one from the side being coloured.
            val zoom = 2f
            val big = phone * zoom
            for ((name, blossom) in listOf("back" to 2, "trunk" to 3, "side" to 4)) {
                val bounds = xiaohanPlumBlossomBounds(blossom, PlumPlace(big, safe(big, zoom)))
                render("plum_${mode}_closeup_$name", big, zoom, bounds.inflate(bounds.width * 0.3f)) {
                    drawXiaohanPlum(0.5f, safe(big, zoom), paint, silk(palette, zoom))
                }
            }
        }
    }

    @Test
    fun text() {
        for (dark in listOf(false, true)) {
            val palette = XiaohanPalette.of(dark)
            val mode = if (dark) "dark" else "light"
            fun page(name: String, size: Size, p: Float) =
                render("text_${mode}_$name", size) { drawXiaohanText(p, safe(size), glyphs, palette, texture(palette)) }
            page("050", phone, 0.5f)
            if (dark) continue
            page("050_9x16", short, 0.5f)
            page("050_wide", wide, 0.5f)
            // The long left-falling stroke of 春 (its 4th) half coloured, twice as large.
            val unit = 7 * Xiaohan.PER_GROUP + 3
            val zoom = 2f
            val big = phone * zoom
            val cell = xiaohanTextCell(7, safe(big, zoom), density * zoom)
            render("text_${mode}_closeup", big, zoom, cell.inflate(cell.width * 0.1f)) {
                drawXiaohanText((unit + 0.5f) / Xiaohan.UNITS, safe(big, zoom), glyphs, palette, texture(palette, zoom))
            }
        }
    }

    /**
     * Draws through the hardware pipeline (RenderNode, HardwareRenderer), as the app does on a
     * phone: a software canvas refuses AGSL shaders.
     */
    private fun renderHardware(width: Int, height: Int, draw: (android.graphics.Canvas) -> Unit): Bitmap {
        val node = RenderNode("xiaohan").apply { setPosition(0, 0, width, height) }
        draw(node.beginRecording())
        node.endRecording()
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 1,
            HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
        val renderer = HardwareRenderer()
        try {
            renderer.setSurface(reader.surface)
            renderer.setContentRoot(node)
            renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
            reader.acquireNextImage().use { image ->
                val plane = image.planes[0]
                val bitmap = Bitmap.createBitmap(plane.rowStride / plane.pixelStride, height, Bitmap.Config.ARGB_8888)
                bitmap.copyPixelsFromBuffer(plane.buffer)
                return Bitmap.createBitmap(bitmap, 0, 0, width, height)
            }
        } finally {
            renderer.destroy()
            reader.close()
        }
    }

    private fun render(name: String, size: Size, zoom: Float = 1f, crop: Rect? = null, draw: DrawScope.() -> Unit) {
        val bitmap = renderHardware(size.width.roundToInt(), size.height.roundToInt()) { canvas ->
            CanvasDrawScope().draw(Density(density * zoom), LayoutDirection.Ltr, Canvas(canvas), size, draw)
        }
        val image = if (crop == null) {
            bitmap
        } else {
            val left = crop.left.roundToInt().coerceAtLeast(0)
            val top = crop.top.roundToInt().coerceAtLeast(0)
            Bitmap.createBitmap(bitmap, left, top,
                crop.width.roundToInt().coerceAtMost(bitmap.width - left),
                crop.height.roundToInt().coerceAtMost(bitmap.height - top))
        }
        out!!.mkdirs()
        File(out, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
