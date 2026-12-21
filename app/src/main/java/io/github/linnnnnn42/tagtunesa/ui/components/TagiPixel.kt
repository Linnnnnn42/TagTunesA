package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import io.github.linnnnnn42.tagtunesa.data.TagiMotion

// ---- Pixel art ----------------------------------------------------------------------------
//
// The body fills the shared grid's 10 body rows, a rectangle with a stepped point and a punched
// hole. The face is a 13 x 6 sprite placed on the body; its top three rows are the eyes, which
// glance and blink. The hole sits a few cells past the right eye so the two don't crowd.

private const val FACE_COL = 2
private const val FACE_ROW = 2
private const val EYE_ROWS = 3

private data class Cell(val x: Int, val y: Int)

private fun sprite(vararg rows: String): List<Cell> =
    rows.flatMapIndexed { y, row -> row.mapIndexedNotNull { x, c -> if (c == '#') Cell(x, y) else null } }

/** Body cells (relative to the body's top-left). */
private val BODY: List<Cell> = buildList {
    for (y in 0 until TAGI_BODY_ROWS) {
        val right = TAGI_SHOULDER + minOf(y, TAGI_BODY_ROWS - 1 - y)
        for (x in 0..right) {
            val corner = x == 0 && (y == 0 || y == TAGI_BODY_ROWS - 1)
            val hole = x in TAGI_SHOULDER..TAGI_SHOULDER + 1 && y in 4..5
            if (!corner && !hole) add(Cell(x, y))
        }
    }
}

private val FACE_OPEN = sprite(
    "..#.......#..",
    "..#.......#..",
    "..#.......#..",
    ".............",
    ".....###.....",
)
private val SHUT_EYES = sprite(
    ".............",
    ".............",
    ".###.....###.",
)
private val FACE_HAPPY = sprite(
    ".#.........#.",
    "..#.......#..",
    ".#.........#.",
    "....#####....",
    ".....###.....",
    "......#......",
)
private val FACE_OOPS = sprite(
    ".#.........#.",
    "..#.......#..",
    ".#.........#.",
    ".............",
    ".............",
    "....#####....",
)
private val FACE_PUZZLED = sprite(
    "..#..........",
    "..#......###.",
    "..#..........",
    ".............",
    ".............",
    "......###....",
)
private val FACE_SLEEPY = sprite(
    ".............",
    ".............",
    ".###.....###.",
    ".............",
    ".............",
    ".....###.....",
)
/** Eyes shut in happy arches, mouth open in a little "o", humming along. */
private val FACE_GROOVING = sprite(
    ".............",
    "..#.......#..",
    ".#.#.....#.#.",
    "......#......",
    ".....#.#.....",
    "......#......",
)

/** Eyes shut in calm downward curves, a faint smile. */
private val FACE_MEDITATING = sprite(
    ".............",
    ".#.#.....#.#.",
    "..#.......#..",
    ".............",
    "....#...#....",
    ".....###.....",
)
private val Z = sprite("###", ".#.", "###")
private val NOTE = sprite(".##", ".#.", "##.", "##.")

private fun faceOf(mood: TagiMood): List<Cell> = when (mood) {
    TagiMood.Idle, TagiMood.Thinking -> FACE_OPEN
    TagiMood.Happy -> FACE_HAPPY
    TagiMood.Oops -> FACE_OOPS
    TagiMood.Puzzled -> FACE_PUZZLED
    TagiMood.Sleepy -> FACE_SLEEPY
    TagiMood.Grooving -> FACE_GROOVING
    TagiMood.Meditating -> FACE_MEDITATING
}

/** Fills one grid cell; a hair larger than the cell so neighbours leave no seams. */
private fun DrawScope.pixel(x: Float, y: Float, cell: Float, color: Color, height: Float = 1f) {
    drawRect(color, topLeft = Offset(x * cell, y * cell), size = Size(cell + 0.5f, cell * height + 0.5f))
}

/** A small [glyph] ("z", music note) of [scale]-size pixels with its top-left at grid cell ([x], [y]). */
private fun DrawScope.drawGlyph(glyph: List<Cell>, x: Float, y: Float, cell: Float, color: Color, scale: Float, alpha: Float) {
    val p = cell * scale
    glyph.forEach {
        drawRect(color, Offset(x * cell + it.x * p, y * cell + it.y * p), Size(p + 0.5f, p + 0.5f), alpha = alpha)
    }
}

/** Pixel-art Tagi. Smooth motion lets the pixels glide between cells; stepped keeps them on the grid. */
@Composable
internal fun PixelTagi(mood: TagiMood, motion: TagiMotion, modifier: Modifier, size: Dp) {
    val body = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onPrimary
    val zColor = MaterialTheme.colorScheme.onSurfaceVariant

    TagiCanvas(mood, motion, size, modifier) { pose, cell ->
        val face = faceOf(mood)
        withPose(pose, cell) {
            BODY.forEach { pixel(it.x.toFloat(), (it.y + TAGI_TOP).toFloat(), cell, body) }
            val faceTop = (FACE_ROW + TAGI_TOP).toFloat()
            face.forEach {
                if (it.y >= EYE_ROWS) {
                    pixel((FACE_COL + it.x).toFloat(), faceTop + it.y, cell, ink)
                } else if (!pose.eyesShut) {
                    // Eyes close toward their middle row and slide sideways when glancing.
                    val y = 1.5f + (it.y - 1.5f) * pose.eyeOpen
                    pixel(FACE_COL + it.x + pose.eyeDx, faceTop + y, cell, ink, height = pose.eyeOpen)
                }
            }
            if (pose.eyesShut) SHUT_EYES.forEach { pixel(FACE_COL + it.x + pose.eyeDx, faceTop + it.y, cell, ink) }
        }
        for (i in 0 until pose.zCount) {
            drawGlyph(Z, pose.zX[i], pose.zY[i], cell, zColor, pose.zScale[i], pose.zAlpha[i])
        }
        // Notes in Tagi's own color: it is the one singing.
        for (i in 0 until pose.noteCount) {
            drawGlyph(NOTE, pose.noteX[i], pose.noteY[i], cell, body, pose.noteScale[i], pose.noteAlpha[i])
        }
    }
}
