package io.github.linnnnnn42.tagtunesa.ui.screens

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toRect
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.domain.Xiaohan
import io.github.linnnnnn42.tagtunesa.domain.XiaohanState
import kotlinx.coroutines.runBlocking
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

    private val glyphs by lazy { XiaohanGlyphs() }

    /** A chart as its page shows it: painted ahead for a page, then drawn on its ground at any progress. */
    private inner class Chart(
        val name: String, dark: Boolean, val size: Size, val zoom: Float = 1f,
        ground: (Boolean, Float, Rect) -> (DrawScope.() -> Unit), painter: (XiaohanPageSpec) -> XiaohanPainter,
    ) {
        private val spec = XiaohanPageSpec(size, safe(size, zoom), density * zoom, dark)
        private val drawGround = ground(dark, spec.density, spec.safe)
        private val picture: XiaohanPicture
        private val mode = if (dark) "dark" else "light"

        init {
            val start = System.nanoTime()
            picture = runBlocking { XiaohanPicture.paint(spec, painter) }
            println("$name $mode ${size.width.toInt()} x ${size.height.toInt()} painted in ${(System.nanoTime() - start) / 1_000_000} ms")
        }

        fun save(suffix: String, progress: Float, crop: Rect? = null) =
            render("${name}_${mode}_$suffix", size, zoom, crop) { draw(progress) }

        private fun DrawScope.draw(progress: Float) {
            drawGround()
            with(picture) { drawChart(Xiaohan.at(progress)) }
        }

        fun page(progress: Float) = renderHardware(size.width.toInt(), size.height.toInt()) { canvas ->
            CanvasDrawScope().draw(Density(density * zoom), LayoutDirection.Ltr, Canvas(canvas), size) { draw(progress) }
        }.asImageBitmap()

        /** The part of the page round [group], with [margin] of its width left on every side. */
        fun around(group: Int, margin: Float): Rect = picture.area(group).toRect().let { it.inflate(it.width * margin) }
    }

    private fun plum(dark: Boolean, size: Size, zoom: Float = 1f) =
        Chart("plum", dark, size, zoom, { d, px, _ -> plumGround(d, px) }) { PlumPainter(it) }

    private fun text(dark: Boolean, size: Size, zoom: Float = 1f) =
        Chart("text", dark, size, zoom, { d, px, safe -> textGround(d, px, safe) }) { TextPainter(it, glyphs) }

    @Test
    fun plum() {
        for (dark in listOf(false, true)) {
            val page = plum(dark, phone)
            page.save("050", 0.5f)
            page.save("100", 1f)
            if (!dark) page.save("000", 0f)
        }
        plum(dark = false, short).save("050_9x16", 0.5f)
        plum(dark = false, wide).save("050_wide", 0.5f)
        // Twice as large: a large one on the trunk, the one being coloured, and the two seen from the side.
        val big = plum(dark = false, phone * 2f, zoom = 2f)
        for ((name, blossom) in listOf("trunk" to 2, "half" to 4, "side" to 7, "opening" to 8)) {
            big.save("closeup_$name", 0.5f, big.around(blossom, margin = 0.3f))
        }
    }

    @Test
    fun text() {
        for (dark in listOf(false, true)) text(dark, phone).save("050", 0.5f)
        text(dark = false, short).save("050_9x16", 0.5f)
        text(dark = false, wide).save("050_wide", 0.5f)
        // The long left-falling stroke of 春 (its 4th) half coloured, twice as large.
        val unit = 7 * Xiaohan.PER_GROUP + 3
        val big = text(dark = false, phone * 2f, zoom = 2f)
        big.save("closeup", (unit + 0.5f) / Xiaohan.UNITS, big.around(7, margin = 0.06f))
    }

    /** One chart spreading over the other from a tap, a few moments of it side by side. */
    @Test
    fun spreading() {
        val moments = listOf(0.08f, 0.22f, 0.42f, 0.7f)
        for (dark in listOf(false, true)) {
            // Each page is painted once: its texture takes long without a graphics card.
            val pages = listOf(plum(dark, phone), text(dark, phone)).map { it.name to it.page(0.5f) }
            for ((below, above) in listOf(pages, pages.reversed())) {
                val spread = InkSpread(phone, Offset(phone.width * 0.35f, phone.height * 0.6f), density)
                val image = Bitmap.createBitmap((phone.width * moments.size).toInt(), phone.height.toInt(), Bitmap.Config.ARGB_8888)
                moments.forEachIndexed { i, moment ->
                    val canvas = android.graphics.Canvas(image).apply { translate(phone.width * i, 0f) }
                    CanvasDrawScope().draw(Density(density), LayoutDirection.Ltr, Canvas(canvas), phone) {
                        clipRect {
                            drawImage(below.second)
                            with(spread) { drawSpread(moment) { drawImage(above.second) } }
                        }
                    }
                }
                save("spreading_${above.first}_${if (dark) "dark" else "light"}", image)
            }
        }
    }

    /** Strokes as the colour soaks along them, a row each, from just begun to nearly done, larger than on a phone. */
    @Test
    fun soaking() {
        // A dot, a horizontal turning down, a hook, two sharp ones and the longest curves: character and stroke, from 0.
        val strokes = listOf(0 to 0, 0 to 3, 0 to 6, 1 to 4, 3 to 6, 7 to 3, 8 to 1)
        val zoom = 1.3f
        val depths = listOf(0.1f, 0.25f, 0.4f, 0.55f, 0.7f, 0.85f, 0.95f)
        for (dark in listOf(false, true)) {
            val spec = XiaohanPageSpec(phone * zoom, safe(phone * zoom, zoom), density * zoom, dark)
            val painter = TextPainter(spec, glyphs)
            val cell = painter.area(0).width
            render("soaking_${if (dark) "dark" else "light"}", Size(cell * depths.size, cell * strokes.size), zoom) {
                drawRect(if (dark) Color(0xFF24201D) else Color(0xFFF5EDE0))
                strokes.forEachIndexed { row, (character, stroke) ->
                    val area = painter.area(character)
                    depths.forEachIndexed { column, depth ->
                        translate(column * cell - area.left, row * cell - area.top) {
                            with(painter) { drawGroup(character, XiaohanState(character * Xiaohan.PER_GROUP + stroke, depth)) }
                        }
                    }
                }
            }
        }
    }

    /** The same for the plum's petals: one blossom, each of its petals in turn. */
    @Test
    fun soakingPetals() {
        val spec = XiaohanPageSpec(phone * 1.3f, safe(phone * 1.3f, 1.3f), density * 1.3f, false)
        val painter = PlumPainter(spec)
        val depths = listOf(0.1f, 0.25f, 0.4f, 0.55f, 0.7f, 0.85f, 0.95f)
        val cell = (2..7).maxOf { maxOf(painter.area(it).width, painter.area(it).height) }
        render("soaking_petals", Size(cell * depths.size, cell * 6), 1.3f) {
            drawRect(Color(0xFFE6DCC6))
            for (row in 0..5) {
                val area = painter.area(row + 2)
                depths.forEachIndexed { column, depth ->
                    translate(column * cell - area.left, row * cell - area.top) {
                        with(painter) { drawGroup(row + 2, XiaohanState((row + 2) * Xiaohan.PER_GROUP + row, depth)) }
                    }
                }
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

    /** Draws a page of [size], or only the [crop] of it, and saves it as [name]. */
    private fun render(name: String, size: Size, zoom: Float = 1f, crop: Rect? = null, draw: DrawScope.() -> Unit) {
        val area = (crop ?: Rect(Offset.Zero, size)).intersect(Rect(Offset.Zero, size))
        val image = renderHardware(area.width.roundToInt(), area.height.roundToInt()) { canvas ->
            canvas.translate(-area.left, -area.top)
            CanvasDrawScope().draw(Density(density * zoom), LayoutDirection.Ltr, Canvas(canvas), size, draw)
        }
        save(name, image)
    }

    private fun save(name: String, image: Bitmap) {
        out!!.mkdirs()
        File(out, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
