package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import kotlinx.coroutines.delay
import kotlin.random.Random

/** What Tagi, the AI helper's mascot, is feeling. Each mood has its own face and motion. */
enum class TagiMood {
    /** Waiting around; blinks now and then. */
    Idle,

    /** Working on a request; bobs and looks around. */
    Thinking,

    /** Something went well; hops. */
    Happy,

    /** Something went wrong; shakes. */
    Oops,

    /** Nothing to show. */
    Puzzled,

    /** Can't work yet (no API key); dozes. */
    Sleepy,
}

// ---- Pixel art ----------------------------------------------------------------------------
//
// Tagi lives on a 24 x 12 grid: two spare rows on top (room to hop, and for the "z" of a nap),
// then a 10-row tag body, 21 cells wide, its point stepping out to the right. The face is a
// 13 x 6 sprite placed on the body; its top three rows are the eyes, which can glance sideways.

private const val COLS = 24
private const val ROWS = 12
private const val TOP = 2
private const val BODY_ROWS = 10
private const val FACE_COL = 2
private const val FACE_ROW = 2
private const val EYE_ROWS = 3

private data class Cell(val x: Int, val y: Int)

private fun sprite(vararg rows: String): List<Cell> =
    rows.flatMapIndexed { y, row -> row.mapIndexedNotNull { x, c -> if (c == '#') Cell(x, y) else null } }

/** Body cells (relative to the body's top-left): a rectangle with a stepped point and a hole. */
private val BODY: List<Cell> = buildList {
    for (y in 0 until BODY_ROWS) {
        val right = 16 + minOf(y, BODY_ROWS - 1 - y)
        for (x in 0..right) {
            val corner = x == 0 && (y == 0 || y == BODY_ROWS - 1)
            val hole = x in 16..17 && y in 4..5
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
private val FACE_BLINK = sprite(
    ".............",
    ".............",
    ".###.....###.",
    ".............",
    ".....###.....",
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
private val Z = sprite("###", ".#.", "###")

/** One frame: where the body sits and what the face looks like. */
private data class Frame(
    val face: List<Cell>,
    val dx: Int = 0,
    val dy: Int = 0,
    val eyeDx: Int = 0,
    /** Top-left of a "z", or null. */
    val z: Cell? = null,
)

private val THINK_GLANCE = intArrayOf(0, 0, -1, -1, -1, -1, 0, 0, 1, 1, 1, 1)
private val HAPPY_HOP = intArrayOf(-1, -2, -2, -1, 0, -1, 0)
private val OOPS_SHAKE = intArrayOf(-1, 1, -1, 1, -1, 0)

/** How long each frame of [mood] lasts. Steps, not tweens: that is what makes it look pixel. */
private fun tickMs(mood: TagiMood): Long = when (mood) {
    TagiMood.Thinking -> 180
    TagiMood.Happy -> 90
    TagiMood.Oops -> 70
    TagiMood.Sleepy -> 600
    else -> 1_000
}

private fun frameOf(mood: TagiMood, tick: Int, blinking: Boolean): Frame = when (mood) {
    TagiMood.Idle -> Frame(if (blinking) FACE_BLINK else FACE_OPEN)
    TagiMood.Thinking -> Frame(
        face = if (tick % 23 == 22) FACE_BLINK else FACE_OPEN,
        dy = if ((tick / 2) % 2 == 0) 0 else -1,
        eyeDx = THINK_GLANCE[tick % THINK_GLANCE.size],
    )
    TagiMood.Happy -> Frame(FACE_HAPPY, dy = HAPPY_HOP.getOrElse(tick) { 0 })
    TagiMood.Oops -> Frame(FACE_OOPS, dx = OOPS_SHAKE.getOrElse(tick) { 0 })
    TagiMood.Puzzled -> Frame(FACE_PUZZLED)
    TagiMood.Sleepy -> {
        // A "z" floats up from above the point, then a pause; the body breathes slowly.
        val step = tick % 5
        Frame(
            face = FACE_SLEEPY,
            dy = if (tick % 4 < 2) 0 else -1,
            z = if (step < 3) Cell(COLS - 3, 2 - step) else null,
        )
    }
}

/**
 * Tagi: a sideways price tag in pixel art, in the theme's primary color, point to the right with
 * a punched hole near the tip, and a blocky face. [size] is the height; it is twice as wide. It
 * is decorative: put the meaning in the text next to it.
 */
@Composable
fun Tagi(mood: TagiMood, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val body = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onPrimary
    val z = MaterialTheme.colorScheme.onSurfaceVariant

    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(mood) {
        tick = 0
        while (true) {
            delay(tickMs(mood))
            tick++
        }
    }
    var blinking by remember { mutableStateOf(false) }
    if (mood == TagiMood.Idle) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(Random.nextLong(2_500, 5_000))
                blinking = true
                delay(150)
                blinking = false
            }
        }
    }

    Canvas(modifier.size(width = size * (COLS.toFloat() / ROWS), height = size)) {
        val frame = frameOf(mood, tick, blinking)
        val cell = this.size.height / ROWS
        val left = frame.dx
        val top = TOP + frame.dy
        BODY.forEach { pixel(it.x + left, it.y + top, cell, body) }
        frame.face.forEach {
            val dx = if (it.y < EYE_ROWS) frame.eyeDx else 0
            pixel(FACE_COL + it.x + dx + left, FACE_ROW + it.y + top, cell, ink)
        }
        // The "z" is drawn in half-size pixels so it reads as small, far-off text.
        frame.z?.let { origin ->
            val half = cell / 2
            Z.forEach {
                drawRect(
                    z,
                    topLeft = Offset(origin.x * cell + it.x * half, origin.y * cell + it.y * half),
                    size = Size(half + 0.5f, half + 0.5f),
                )
            }
        }
    }
}

/** Fills one grid cell; a hair larger than the cell so neighbours leave no seams. */
private fun DrawScope.pixel(x: Int, y: Int, cell: Float, color: Color) {
    drawRect(color, topLeft = Offset(x * cell, y * cell), size = Size(cell + 0.5f, cell + 0.5f))
}

/**
 * A playful verb ("Tasting…") that changes every few seconds while it is shown, like a spinner
 * label. Picks a different one each time.
 */
@Composable
fun rememberSpinnerVerb(): String {
    val verbs = stringArrayResource(R.array.tagi_spinner_verbs)
    var index by remember(verbs) { mutableIntStateOf(Random.nextInt(verbs.size)) }
    LaunchedEffect(verbs) {
        while (true) {
            delay(2_800)
            if (verbs.size > 1) {
                var next = index
                while (next == index) next = Random.nextInt(verbs.size)
                index = next
            }
        }
    }
    return verbs[index]
}

/** Tagi with a line of text beside it. */
@Composable
fun TagiStatus(mood: TagiMood, text: String, modifier: Modifier = Modifier, size: Dp = 28.dp) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Tagi(mood, size = size)
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (mood == TagiMood.Oops) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
