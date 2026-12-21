package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.TagiMotion

/** A kaomoji face in three parts, so the eyes can blink and glance while the mouth stays put. */
private class Kaomoji(val left: String, val mouth: String, val right: String) {
    val text = "$left $mouth $right"
}

private val OPEN = Kaomoji("|", "_", "|")
private val HAPPY = Kaomoji(">", "▽", "<")
private val OOPS = Kaomoji(">", "_", "<")
private val PUZZLED = Kaomoji("|", "_", "－")
private val SLEEPY = Kaomoji("－", "_", "－")
private const val SHUT_EYE = "－"

private fun TagiMood.kaomoji(): Kaomoji = when (this) {
    TagiMood.Idle, TagiMood.Thinking, TagiMood.Grooving -> OPEN
    TagiMood.Happy -> HAPPY
    TagiMood.Oops -> OOPS
    TagiMood.Puzzled -> PUZZLED
    TagiMood.Sleepy, TagiMood.Meditating -> SLEEPY
}

/**
 * Everything Tagi writes (face, z's, notes) in a bundled subset of Noto Sans CJK SC Bold, so it
 * looks the same on every phone rather than depending on the system font. Built by
 * tools/tagi_face_font.py; a new character in a kaomoji has to be added there.
 */
private val TagiFace = FontFamily(Font(R.font.tagi_face, FontWeight.Bold))

/** The face's center on the body, in cells: the middle of the part left of the hole. */
private const val FACE_CENTER = 8.5f

/** Tagi as a smooth vector tag with a kaomoji face. */
@Composable
internal fun KaomojiTagi(mood: TagiMood, motion: TagiMotion, modifier: Modifier, size: Dp) {
    val body = MaterialTheme.colorScheme.primary
    val faceColor = MaterialTheme.colorScheme.onPrimary
    val zColor = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val faceStyle = remember(faceColor) { TextStyle(color = faceColor, fontFamily = TagiFace, fontWeight = FontWeight.Bold, fontSize = 100.sp) }
    val zStyle = remember(zColor) { TextStyle(color = zColor, fontFamily = TagiFace, fontWeight = FontWeight.Bold, fontSize = 100.sp) }
    // Notes in Tagi's own color: it is the one singing.
    val noteStyle = remember(body) { TextStyle(color = body, fontFamily = TagiFace, fontWeight = FontWeight.Bold, fontSize = 100.sp) }

    TagiCanvas(mood, motion, size, modifier) { pose, cell ->
        withPose(pose, cell) {
            drawVectorTag(body, cell)
            drawFace(mood.kaomoji(), pose, cell, measurer, faceStyle)
        }
        for (i in 0 until pose.zCount) {
            drawGlyph("z", pose.zX[i], pose.zY[i], pose.zScale[i], pose.zAlpha[i], cell, measurer, zStyle)
        }
        for (i in 0 until pose.noteCount) {
            drawGlyph("♪", pose.noteX[i], pose.noteY[i], pose.noteScale[i], pose.noteAlpha[i], cell, measurer, noteStyle)
        }
    }
}

/**
 * A small [glyph] ("z", music note) at [size] (1 = five cells tall) with its top-left near cell
 * ([x], [y]). It is laid out once at full size and scaled down while drawing, so a growing glyph
 * reuses the measurer's cached layout instead of laying out again every frame.
 */
private fun DrawScope.drawGlyph(
    glyph: String,
    x: Float,
    y: Float,
    size: Float,
    alpha: Float,
    cell: Float,
    measurer: TextMeasurer,
    style: TextStyle,
) {
    val full = 5f * cell
    val layout = measurer.measure(glyph, style.copy(fontSize = full.toSp()))
    val topLeft = Offset(x * cell, y * cell - full * size * 0.35f)
    scale(size, pivot = topLeft) { drawText(layout, topLeft = topLeft, alpha = alpha) }
}

/**
 * Lays the whole face out as one line so the parts sit where they would in plain text, then
 * draws each part on its own: the eyes glance by [TagiPose.eyeDx] and squeeze by
 * [TagiPose.eyeOpen], or turn into dashes while [TagiPose.eyesShut].
 */
private fun DrawScope.drawFace(face: Kaomoji, pose: TagiPose, cell: Float, measurer: TextMeasurer, style: TextStyle) {
    var fontSize = TAGI_BODY_ROWS * 0.42f * cell
    var line = measurer.measure(face.text, style.copy(fontSize = fontSize.toSp()))
    // Keep the face clear of the hole.
    val room = (TAGI_SHOULDER - 2.5f) * cell
    if (line.size.width > room) {
        fontSize *= room / line.size.width
        line = measurer.measure(face.text, style.copy(fontSize = fontSize.toSp()))
    }
    val partStyle = style.copy(fontSize = fontSize.toSp())
    val left = FACE_CENTER * cell - line.size.width / 2f
    val lineTop = (TAGI_TOP + TAGI_BODY_ROWS / 2f) * cell - line.size.height / 2f
    val baseline = lineTop + line.firstBaseline

    fun part(text: String, index: Int, glance: Float, eye: Boolean) {
        val box = line.getBoundingBox(index)
        val shown = if (eye && pose.eyesShut) SHUT_EYE else text
        val layout = measurer.measure(shown, partStyle)
        val centerX = left + box.center.x + glance
        val top = baseline - layout.firstBaseline
        val origin = Offset(centerX - layout.size.width / 2f, top)
        if (eye && pose.eyeOpen < 1f) {
            scale(1f, pose.eyeOpen, pivot = Offset(centerX, lineTop + box.center.y)) { drawText(layout, topLeft = origin) }
        } else {
            drawText(layout, topLeft = origin)
        }
    }

    val glance = pose.eyeDx * 0.6f * cell
    part(face.left, 0, glance, eye = true)
    part(face.mouth, 2, 0f, eye = false)
    part(face.right, 4, glance, eye = true)
}

/** The tag outline on the body rows: rounded corners, a point to the right, and a hole near it. */
private fun DrawScope.drawVectorTag(color: Color, cell: Float) {
    val top = TAGI_TOP * cell
    val h = TAGI_BODY_ROWS * cell
    val shoulder = TAGI_SHOULDER * cell
    val tip = TAGI_BODY_COLS * cell
    val path = android.graphics.Path().apply {
        fillType = android.graphics.Path.FillType.EVEN_ODD
        moveTo(0f, top)
        lineTo(shoulder, top)
        lineTo(tip, top + h / 2f)
        lineTo(shoulder, top + h)
        lineTo(0f, top + h)
        close()
        addCircle(shoulder + h * 0.06f, top + h / 2f, h * 0.1f, android.graphics.Path.Direction.CW)
    }
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color.toArgb()
        style = android.graphics.Paint.Style.FILL
        pathEffect = android.graphics.CornerPathEffect(h * 0.22f)
    }
    drawIntoCanvas { it.nativeCanvas.drawPath(path, paint) }
}
