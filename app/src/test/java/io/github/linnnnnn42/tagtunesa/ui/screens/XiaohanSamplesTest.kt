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
 * and is skipped otherwise. A page is the Zen page's area between its top bar and its buttons on
 * a typical phone: 411 x 560 dp at 2.75 pixels to the dp.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class XiaohanSamplesTest {
    private val out = System.getenv("XIAOHAN_SAMPLES")?.let(::File)

    @Before
    fun onlyWhenAsked() = assumeTrue("XIAOHAN_SAMPLES not set", out != null)

    private val density = 2.75f
    private val page = Size(411 * density, 560 * density)
    private val steps = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)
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
            for (p in steps) {
                render("plum_${mode}_${percent(p)}", page) { drawXiaohanPlum(p, paint, silk(palette)) }
            }
            render("plum_${mode}_50_no_texture", page) { drawXiaohanPlum(0.5f, paint, null) }
            // Half way through, three times as large: a coloured blossom, the one being coloured
            // (its fifth petal half soaked), and one still white, seen from the side.
            val zoom = 3f
            val big = Size(page.width * zoom, page.height * zoom)
            for ((name, blossom) in listOf("full" to 2, "half" to 4, "blank" to 5)) {
                render("plum_${mode}_closeup_$name", big, crop = xiaohanPlumBlossomBounds(blossom, big)) {
                    drawXiaohanPlum(0.5f, paint, silk(palette, zoom))
                }
            }
        }
    }

    @Test
    fun text() {
        for (dark in listOf(false, true)) {
            val palette = XiaohanPalette.of(dark)
            val mode = if (dark) "dark" else "light"
            for (p in steps) {
                render("text_${mode}_${percent(p)}", page) { drawXiaohanText(p, glyphs, palette, texture(palette)) }
            }
            render("text_${mode}_50_no_texture", page) { drawXiaohanText(0.5f, glyphs, palette, null) }
            // The long left-falling stroke of 春 (its 4th) half coloured, three times as large.
            val unit = 7 * Xiaohan.PER_GROUP + 3
            val zoom = 3f
            val big = Size(page.width * zoom, page.height * zoom)
            val cell = xiaohanTextCell(7, big)
            val crop = Rect(cell.left - cell.width * 0.1f, cell.top - cell.height * 0.1f, cell.right + cell.width * 0.1f, cell.bottom + cell.height * 0.1f)
            render("text_${mode}_closeup", big, crop = crop) {
                drawXiaohanText((unit + 0.5f) / Xiaohan.UNITS, glyphs, palette, texture(palette, zoom))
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

    private fun percent(p: Float) = (p * 100).roundToInt().toString().padStart(3, '0')

    private fun render(name: String, size: Size, crop: Rect? = null, draw: DrawScope.() -> Unit) {
        val zoom = size.width / page.width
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
