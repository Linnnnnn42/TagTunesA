package io.github.linnnnnn42.tagtunesa.ui.screens

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.domain.SoakField
import io.github.linnnnnn42.tagtunesa.domain.Xiaohan
import io.github.linnnnnn42.tagtunesa.domain.XiaohanState
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * The text nine-nines winter chart (文字消寒图): 亭前垂柳珍重待春風, nine characters of nine strokes,
 * written in hollow outline (双钩) and filled in vermilion one stroke at a time, in stroke order,
 * as the phase goes by. The colour soaks along the stroke the way the brush moves. Laid out as
 * traditional writing, top to bottom in columns from the right, in the page's safe part.
 */

/**
 * The nine characters' outlines and their strokes' regions, in font units with y down from the
 * em box's top: each stroke is the glyph's outline inside its mask (see tools/xiaohan_strokes.py).
 * The outlines come with the app, not from a font on the phone: a system setting for bolder text
 * would change those, and they would no longer fit the strokes.
 */
internal class XiaohanGlyphs {
    val outlines: List<Path> = XiaohanOutlines.map { PathParser().parsePathString(it).toPath() }
    val strokes: List<List<Path>> = XiaohanStrokes.mapIndexed { i, character ->
        character.map { Path.combine(PathOperation.Intersect, outlines[i], polygon(it.mask)) }
    }
    val soaks: List<List<XiaohanSoak>> = XiaohanStrokes.mapIndexed { i, character ->
        character.mapIndexed { k, stroke -> XiaohanSoak(stroke, strokes[i][k]) }
    }

    private fun polygon(points: FloatArray) = Path().apply {
        moveTo(points[0], points[1])
        for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
        close()
    }
}

/**
 * Three columns of three, framed, in the middle of [safe]. The columns fill its width; on a tall page
 * the characters stand well apart in them, on a short one they close up and then get smaller.
 */
private class TextLayout(safe: Rect, density: Float) {
    private val margin = (SIDE + FRAME) * density
    val cellWidth = min((safe.width - margin * 2) / 3, (safe.height - margin * 2) / 3 / CLOSE)
    val cellHeight = min(cellWidth * APART, (safe.height - margin * 2) / 3)
    private val em = cellWidth * 0.86f
    val left = safe.center.x - cellWidth * 1.5f
    val top = safe.center.y - cellHeight * 1.5f

    fun cell(index: Int): Rect {
        val x = left + (2 - index / 3) * cellWidth + (cellWidth - em) / 2
        val y = top + index % 3 * cellHeight + (cellHeight - em) / 2
        return Rect(x, y, x + em, y + em)
    }

    private companion object {
        /** From the page's edge to the frame, and from there to the columns, in dp. */
        const val SIDE = 16f
        const val FRAME = 8f

        /** How tall a cell is for its width, at least and at most. */
        const val CLOSE = 1.12f
        const val APART = 1.56f
    }
}

/**
 * Paints the text chart's characters, with the outlines [glyphs], for the page of [spec]. Its frame
 * is part of the ground, see [textGround].
 */
internal class TextPainter(spec: XiaohanPageSpec, private val glyphs: XiaohanGlyphs) : XiaohanPainter {
    private val palette = XiaohanPalette.of(spec.dark)
    private val layout = TextLayout(spec.safe, spec.density)

    override val hasStill get() = false

    /** The character's em box, and a little for the lines round its outline. */
    override fun area(group: Int): Rect = layout.cell(group).let { it.inflate(it.width * 0.04f) }

    override fun DrawScope.drawGroup(group: Int, state: XiaohanState) {
        val cell = layout.cell(group)
        val scale = cell.width / 1000f
        val hairline = 1.dp.toPx() / scale
        val seam = 1.2f / scale
        withTransform({
            translate(cell.left, cell.top)
            scale(scale, scale, Offset.Zero)
        }) {
            drawPath(glyphs.outlines[group], palette.ink.copy(alpha = 0.05f))
            glyphs.strokes[group].forEachIndexed { k, region ->
                val depth = state.depthOf(group * Xiaohan.PER_GROUP + k)
                when {
                    depth >= 1f -> {
                        drawPath(region, palette.vermilion)
                        // Reaches just over its edge, or the paper would show as a hairline where two strokes meet.
                        drawPath(region, palette.vermilion, style = Stroke(seam))
                    }
                    depth > 0f -> with(glyphs.soaks[group][k]) { drawSoak(depth, palette.vermilion) }
                }
            }
            drawPath(glyphs.outlines[group], palette.ink.copy(alpha = 0.6f), style = Stroke(hairline))
        }
    }
}

/**
 * The colour soaking along one [stroke], whose ink is [region]: solid behind its front, fading out
 * over a short way ahead of it, and round the bends without a break. How far along the stroke each
 * point lies never changes, so it's worked out once, as a small [map] over the stroke, and a colour
 * matrix makes the colour at any depth of it. The spine is lengthened a little at both ends, so the
 * colour arrives gradually at the stroke's head and tail too.
 */
internal class XiaohanSoak(stroke: XiaohanStroke, private val region: Path) {
    private val field = SoakField(extended(stroke.spine, stroke.brush * 0.8f, stroke.brush * 0.5f), SPREAD)
    private val topLeft: IntOffset
    private val map: ImageBitmap

    init {
        // Pixels to spare all round, for the smooth scaling.
        val bounds = region.getBounds().inflate(PIXEL * SPARE)
        topLeft = IntOffset(floor(bounds.left).toInt(), floor(bounds.top).toInt())
        val width = ceil((bounds.right - topLeft.x) / PIXEL).toInt()
        val height = ceil((bounds.bottom - topLeft.y) / PIXEL).toInt()
        val along = field.grid(topLeft.x.toFloat(), topLeft.y.toFloat(), width, PIXEL.toFloat(), ink(width, height))
        val pixels = IntArray(width * height) { i ->
            // Red fills up first, then green, then blue: their sum has three times the steps of one, so
            // no bands show, and stays right when pixels are blended in scaling.
            val value = (along[i] / field.length * LEVELS).roundToInt()
            val red = min(value, 255)
            val green = (value - 255).coerceIn(0, 255)
            val blue = (value - 510).coerceIn(0, 255)
            0xFF shl 24 or (red shl 16) or (green shl 8) or blue
        }
        map = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
    }

    /** Which of the map's pixels the stroke's ink is in, or near enough to that they show in it once scaled. */
    private fun ink(width: Int, height: Int): BooleanArray {
        val image = ImageBitmap(width, height)
        val canvas = Canvas(image)
        canvas.scale(1f / PIXEL, 1f / PIXEL)
        canvas.translate(-topLeft.x.toFloat(), -topLeft.y.toFloat())
        val paint = Paint()
        canvas.drawPath(region, paint)
        paint.style = PaintingStyle.Stroke
        paint.strokeWidth = PIXEL * SPARE * 2
        canvas.drawPath(region, paint)
        val pixels = IntArray(width * height).also { image.readPixels(it) }
        return BooleanArray(pixels.size) { pixels[it] != 0 }
    }

    /** Draws it in [color], in font units, soaked to [depth]. */
    fun DrawScope.drawSoak(depth: Float, color: Color) {
        val front = Xiaohan.soak(depth, field.length, FEATHER).endInclusive
        // Opaque a feather's length behind the front, and nothing from there on.
        val fade = -255f / FEATHER * field.length / LEVELS
        val matrix = ColorMatrix(
            floatArrayOf(
                0f, 0f, 0f, 0f, color.red * 255,
                0f, 0f, 0f, 0f, color.green * 255,
                0f, 0f, 0f, 0f, color.blue * 255,
                fade, fade, fade, 0f, 255f / FEATHER * front,
            ),
        )
        clipPath(region) {
            drawImage(
                map,
                dstOffset = topLeft,
                dstSize = IntSize(map.width * PIXEL, map.height * PIXEL),
                colorFilter = ColorFilter.colorMatrix(matrix),
            )
        }
    }

    private companion object {
        /** All in font units: how long the front fades, how softly it rounds a bend, and a map pixel's size. */
        const val FEATHER = 90f
        const val SPREAD = 40f
        const val PIXEL = 8

        /** How many pixels beyond the ink the map is good for. */
        const val SPARE = 1.5f

        /** The steps of the map's values. */
        const val LEVELS = 765f
    }
}

/** [spine] lengthened by [before] at its start and [after] at its end, straight on. */
private fun extended(spine: FloatArray, before: Float, after: Float): FloatArray {
    val out = spine.copyOf()
    fun push(i: Int, j: Int, by: Float) {
        val dx = spine[i] - spine[j]
        val dy = spine[i + 1] - spine[j + 1]
        val d = hypot(dx, dy).coerceAtLeast(1e-3f)
        out[i] = spine[i] + dx / d * by
        out[i + 1] = spine[i + 1] + dy / d * by
    }
    push(0, 2, before)
    push(spine.size - 2, spine.size - 4, after)
    return out
}

/** The text chart's frame in [safe]: a double rule round the three columns and a single one between them, in faint ink. */
internal fun DrawScope.drawXiaohanFrame(safe: Rect, palette: XiaohanPalette) {
    val layout = TextLayout(safe, density)
    val color = palette.ink.copy(alpha = 0.22f)
    val thin = 0.8.dp.toPx()
    val gap = 4.dp.toPx()
    val width = layout.cellWidth * 3
    val height = layout.cellHeight * 3
    val outer = Rect(layout.left - gap * 2, layout.top - gap * 2, layout.left + width + gap * 2, layout.top + height + gap * 2)
    drawRect(color, outer.topLeft, outer.size, style = Stroke(thin * 2.2f))
    drawRect(color, Offset(layout.left - gap, layout.top - gap), Size(width + gap * 2, height + gap * 2), style = Stroke(thin))
    for (c in 1..2) {
        val x = layout.left + c * layout.cellWidth
        drawLine(color, Offset(x, layout.top - gap), Offset(x, layout.top + height + gap), strokeWidth = thin)
    }
}
