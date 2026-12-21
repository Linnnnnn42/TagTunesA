package io.github.linnnnnn42.tagtunesa.ui.screens

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.domain.Xiaohan
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The text nine-nines winter chart (文字消寒图): 亭前垂柳珍重待春風, nine characters of nine strokes,
 * written in hollow outline (双钩) and filled in vermilion one stroke at a time, in stroke order,
 * as the phase goes by. The colour soaks along the stroke the way the brush moves. Laid out as
 * traditional writing, top to bottom in columns from the right. A whole page; [progress] (0..1)
 * is read only while drawing, so its ticks only redraw.
 */
@Composable
internal fun XiaohanTextPage(progress: () -> Float, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val palette = XiaohanPalette.of(dark)
    val density = LocalDensity.current.density
    val context = LocalContext.current
    val glyphs = remember { XiaohanGlyphs.load(context) }
    val texture = remember(palette, density) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) PaperTexture(palette, density).brush else null
    }
    Spacer(modifier.drawBehind { drawXiaohanText(progress(), glyphs, palette, texture) })
}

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

/** Where character [index] (in colouring order) goes on a page of [size]: its em box. */
internal fun xiaohanTextCell(index: Int, size: Size): Rect {
    val layout = TextLayout(size)
    val column = 2 - index / 3
    val row = index % 3
    val left = layout.left + column * layout.cellWidth + (layout.cellWidth - layout.em) / 2
    val top = layout.top + row * layout.cellHeight + (layout.cellHeight - layout.em) / 2
    return Rect(left, top, left + layout.em, top + layout.em)
}

/** Three columns of three, framed, centred on the page; cells a little taller than wide. */
private class TextLayout(size: Size) {
    val cellWidth = min(size.width * 0.86f / 3, size.height * 0.84f / 3 / 1.22f)
    val cellHeight = cellWidth * 1.22f
    val em = cellWidth * 0.82f
    val left = (size.width - cellWidth * 3) / 2
    val top = (size.height - cellHeight * 3) / 2
}

/** Draws the text chart at [progress] over the whole draw area, on paper with [texture], if any. */
internal fun DrawScope.drawXiaohanText(progress: Float, glyphs: XiaohanGlyphs, palette: XiaohanPalette, texture: Brush?) {
    drawXiaohanPaper(palette, texture)
    val state = Xiaohan.at(progress)
    val layout = TextLayout(size)
    drawFrame(layout, palette)
    for (i in 0 until Xiaohan.GROUPS) {
        val cell = xiaohanTextCell(i, size)
        val scale = cell.width / 1000f
        val hairline = 1.dp.toPx() / scale
        withTransform({
            translate(cell.left, cell.top)
            scale(scale, scale, Offset.Zero)
        }) {
            drawPath(glyphs.outlines[i], palette.ink.copy(alpha = 0.05f))
            glyphs.strokes[i].forEachIndexed { k, region ->
                val depth = state.depthOf(i * Xiaohan.PER_GROUP + k)
                when {
                    depth >= 1f -> drawPath(region, palette.vermilion)
                    depth > 0f -> clipPath(region) { drawSoak(XiaohanStrokes[i][k], depth, palette) }
                }
            }
            drawPath(glyphs.outlines[i], palette.ink.copy(alpha = 0.6f), style = Stroke(hairline))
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
        val front = Xiaohan.along(spine, soak.start)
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

/** A double rule round the three columns and a single one between them, in faint ink. */
private fun DrawScope.drawFrame(layout: TextLayout, palette: XiaohanPalette) {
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
