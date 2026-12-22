package io.github.linnnnnn42.tagtunesa.ui.screens

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.domain.Xiaohan
import io.github.linnnnnn42.tagtunesa.domain.XiaohanState
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/*
 * The text nine-nines winter chart (文字消寒图): 亭前垂柳珍重待春風, nine characters of nine strokes,
 * written in hollow outline (双钩) and filled in vermilion one stroke at a time, in stroke order,
 * as the phase goes by. The colour soaks along the stroke the way the brush moves. Laid out as
 * traditional writing, top to bottom in columns from the right, in the page's safe part.
 */

/**
 * The nine characters' outlines and their strokes' regions, in font units with y down from the
 * em box's top: each stroke is the glyph's outline inside its mask (see tools/xiaohan_strokes.py).
 */
internal class XiaohanGlyphs(typeface: Typeface) {
    val outlines: List<Path>
    val strokes: List<List<Path>>

    init {
        val paint = Paint().apply {
            this.typeface = typeface
            textSize = 1000f
        }
        val glyphs = XIAOHAN_TEXT.map { char ->
            android.graphics.Path().also { paint.getTextPath(char.toString(), 0, 1, 0f, XIAOHAN_BASELINE, it) }
        }
        outlines = glyphs.map { it.asComposePath() }
        strokes = XiaohanStrokes.mapIndexed { i, character ->
            character.map { stroke ->
                val region = android.graphics.Path(glyphs[i])
                region.op(polygon(stroke.mask), android.graphics.Path.Op.INTERSECT)
                region.asComposePath()
            }
        }
    }

    private fun polygon(points: FloatArray) = android.graphics.Path().apply {
        moveTo(points[0], points[1])
        for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
        close()
    }

    companion object {
        fun load(context: Context) = XiaohanGlyphs(context.resources.getFont(R.font.tagi_xiaohan))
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
                    depth > 0f -> clipPath(region) { drawSoak(XiaohanStrokes[group][k], depth, palette) }
                }
            }
            drawPath(glyphs.outlines[group], palette.ink.copy(alpha = 0.6f), style = Stroke(hairline))
        }
    }
}

/**
 * Vermilion soaking along [stroke]'s spine to [depth]: solid behind its front, fading out over a
 * short way ahead of it. The spine is lengthened a little at both ends, so the brush also covers
 * the stroke's head and tail, and the colour arrives there gradually too.
 */
private fun DrawScope.drawSoak(stroke: XiaohanStroke, depth: Float, palette: XiaohanPalette) {
    val spine = extended(stroke.spine, stroke.brush * 0.8f, stroke.brush * 0.5f)
    val length = Xiaohan.length(spine)
    val feather = 90f
    val soak = Xiaohan.soak(depth, length, feather)
    val width = stroke.brush * 2
    if (soak.start > 0f) {
        val solid = Path()
        solid.moveTo(spine[0], spine[1])
        var walked = 0f
        for (i in 2 until spine.size step 2) {
            walked += hypot(spine[i] - spine[i - 2], spine[i + 1] - spine[i - 1])
            if (walked >= soak.start) break
            solid.lineTo(spine[i], spine[i + 1])
        }
        // A little under the fading part, or the paper would show between the two.
        val front = Xiaohan.along(spine, min(length, soak.start + 4f))
        solid.lineTo(front.x, front.y)
        drawPath(solid, palette.vermilion, style = Stroke(width, cap = StrokeCap.Butt, join = StrokeJoin.Round))
    }
    // The fading front, a piece per spine segment it crosses, each with its own gradient.
    val from = max(0f, soak.start)
    val to = min(length, soak.endInclusive)
    var start = 0f
    for (i in 2 until spine.size step 2) {
        val end = start + hypot(spine[i] - spine[i - 2], spine[i + 1] - spine[i - 1])
        val a = max(from, start)
        val b = min(to, end)
        if (b > a) {
            val p = Xiaohan.along(spine, a)
            val q = Xiaohan.along(spine, b)
            fun alpha(s: Float) = ((soak.endInclusive - s) / feather).coerceIn(0f, 1f)
            drawLine(
                Brush.linearGradient(
                    listOf(palette.vermilion.copy(alpha = alpha(a)), palette.vermilion.copy(alpha = alpha(b))),
                    start = Offset(p.x, p.y),
                    end = Offset(q.x, q.y),
                ),
                Offset(p.x, p.y),
                Offset(q.x, q.y),
                strokeWidth = width,
                cap = StrokeCap.Butt,
            )
        }
        start = end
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
