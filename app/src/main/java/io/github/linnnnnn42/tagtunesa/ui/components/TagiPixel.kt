package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

// ---- Pixel art ----------------------------------------------------------------------------
//
// Tagi lives on a 24 x 12 grid: two spare rows on top (room to hop, and for the "z" of a nap),
// then a 10-row tag body, 21 cells wide, its point stepping out to the right. The face is a
// 13 x 6 sprite placed on the body; its top three rows are the eyes, which glance and blink.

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

private fun faceOf(mood: TagiMood): List<Cell> = when (mood) {
    TagiMood.Idle, TagiMood.Thinking -> FACE_OPEN
    TagiMood.Happy -> FACE_HAPPY
    TagiMood.Oops -> FACE_OOPS
    TagiMood.Puzzled -> FACE_PUZZLED
    TagiMood.Sleepy -> FACE_SLEEPY
}

/** Fills one grid cell; a hair larger than the cell so neighbours leave no seams. */
private fun DrawScope.pixel(x: Float, y: Float, cell: Float, color: Color, height: Float = 1f, alpha: Float = 1f) {
    drawRect(color, topLeft = Offset(x * cell, y * cell), size = Size(cell + 0.5f, cell * height + 0.5f), alpha = alpha)
}

/** A small "z" of half-size pixels with its top-left at grid cell ([x], [y]). */
private fun DrawScope.drawZ(x: Float, y: Float, cell: Float, color: Color, scale: Float, alpha: Float) {
    val p = cell * scale
    Z.forEach {
        drawRect(color, Offset(x * cell + it.x * p, y * cell + it.y * p), Size(p + 0.5f, p + 0.5f), alpha = alpha)
    }
}

private fun Modifier.tagiSize(size: Dp) = size(width = size * (COLS.toFloat() / ROWS), height = size)

// ---- Stepped: moves frame by frame --------------------------------------------------------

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

/** Pixel Tagi that moves in whole cells, a few frames a second. */
@Composable
internal fun SteppedPixelTagi(mood: TagiMood, modifier: Modifier, size: Dp) {
    val body = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onPrimary
    val zColor = MaterialTheme.colorScheme.onSurfaceVariant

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

    Canvas(modifier.tagiSize(size)) {
        val frame = frameOf(mood, tick, blinking)
        val cell = this.size.height / ROWS
        val left = frame.dx.toFloat()
        val top = (TOP + frame.dy).toFloat()
        BODY.forEach { pixel(it.x + left, it.y + top, cell, body) }
        frame.face.forEach {
            val dx = if (it.y < EYE_ROWS) frame.eyeDx else 0
            pixel(FACE_COL + it.x + dx + left, FACE_ROW + it.y + top, cell, ink)
        }
        frame.z?.let { drawZ(it.x.toFloat(), it.y.toFloat() - 2, cell, zColor, 0.5f, 1f) }
    }
}

// ---- Smooth: moves at the display's frame rate ------------------------------------------

/** Where the body is (in cells and degrees) and how the eyes look at one moment. */
private class Pose {
    var dx = 0f
    var dy = 0f
    var rotation = 0f

    /** Vertical squash of the body around its bottom, for landings. */
    var squash = 1f
    var eyeDx = 0f

    /** 1 = open, small = shut. */
    var eyeOpen = 1f
}

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

/** 0 → 1 → 0 over [period] seconds, eased at both ends. */
private fun breath(t: Float, period: Float): Float = 0.5f - 0.5f * cos(2 * PI.toFloat() * t / period)

/** A squash when a hop of height [h] (0 = on the ground, 1 = top) lands. */
private fun landing(h: Float): Float = if (h < 0.25f) 1f - 0.08f * (1f - h / 0.25f) else 1f

private fun Pose.set(mood: TagiMood, t: Float, blinkAge: Float) {
    dx = 0f; dy = 0f; rotation = 0f; squash = 1f; eyeDx = 0f
    // Blinks: a quick close and open, ~0.18 s.
    eyeOpen = if (blinkAge in 0f..0.18f) 1f - 0.85f * sin(PI.toFloat() * blinkAge / 0.18f) else 1f
    val pi = PI.toFloat()
    when (mood) {
        TagiMood.Idle -> dy = -0.35f * breath(t, 3f)

        TagiMood.Thinking -> {
            // Little hops, a sway, and a look left and right.
            val hop = abs(sin(pi * t / 0.6f))
            dy = -1.1f * hop
            squash = landing(hop)
            rotation = 2.5f * sin(2 * pi * t / 1.2f)
            val q = (t % 2.4f) / 2.4f
            eyeDx = when {
                q < 0.3f -> -1f
                q < 0.45f -> -1f + 2f * smoothstep(0.3f, 0.45f, q)
                q < 0.8f -> 1f
                else -> 1f - 2f * smoothstep(0.8f, 0.95f, q)
            }
        }

        TagiMood.Happy -> {
            // Bounces that die down, then settles into breathing.
            val decay = exp(-1.4f * t)
            val hop = abs(sin(pi * t / 0.38f))
            dy = -2f * hop * decay - 0.3f * breath(t, 3f) * (1f - decay)
            squash = 1f - (1f - landing(hop)) * decay
            eyeOpen = 1f
        }

        TagiMood.Oops -> {
            val decay = exp(-3.5f * t)
            val wave = sin(2 * pi * 6f * t)
            dx = 0.8f * wave * decay
            rotation = 4f * wave * decay
            eyeOpen = 1f
        }

        TagiMood.Puzzled -> {
            // Tilts the head and keeps wondering.
            rotation = -6f * smoothstep(0f, 0.4f, t) + 1.5f * sin(2 * pi * t / 2.6f) * smoothstep(0.4f, 1f, t)
            dy = -0.25f * breath(t, 3f)
        }

        TagiMood.Sleepy -> {
            val b = breath(t, 3.6f)
            rotation = -4f
            dy = -0.45f * b
            squash = 1f + 0.03f * b
            eyeOpen = 1f
        }
    }
}

/** Pixel Tagi whose pixels glide: positions follow the clock, not whole cells. */
@Composable
internal fun SmoothPixelTagi(mood: TagiMood, modifier: Modifier, size: Dp) {
    val body = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onPrimary
    val zColor = MaterialTheme.colorScheme.onSurfaceVariant

    // Seconds since the mood started; read only while drawing, so a frame costs a redraw only.
    val clock = remember { mutableFloatStateOf(0f) }
    // [last blink start, next blink start], in clock seconds.
    val blink = remember { floatArrayOf(-10f, 2f) }
    LaunchedEffect(mood) {
        val start = withFrameNanos { it }
        blink[0] = -10f
        blink[1] = 1.5f + Random.nextFloat() * 2f
        while (true) {
            withFrameNanos { now ->
                val t = (now - start) / 1_000_000_000f
                if (t > blink[1]) {
                    blink[0] = blink[1]
                    blink[1] = t + 2.5f + Random.nextFloat() * 2.5f
                }
                clock.floatValue = t
            }
        }
    }
    val pose = remember { Pose() }

    Canvas(modifier.tagiSize(size)) {
        val t = clock.floatValue
        val blinks = mood == TagiMood.Idle || mood == TagiMood.Thinking || mood == TagiMood.Puzzled
        pose.set(mood, t, if (blinks) t - blink[0] else -1f)
        val cell = this.size.height / ROWS
        val face = faceOf(mood)

        withTransform({
            translate(pose.dx * cell, pose.dy * cell)
            rotate(pose.rotation, pivot = Offset(10.5f * cell, (TOP + BODY_ROWS / 2f) * cell))
            scale(1f, pose.squash, pivot = Offset(10.5f * cell, (TOP + BODY_ROWS) * cell))
        }) {
            BODY.forEach { pixel(it.x.toFloat(), (it.y + TOP).toFloat(), cell, body) }
            face.forEach {
                if (it.y < EYE_ROWS) {
                    // Eyes close toward their middle row and slide sideways when glancing.
                    val y = 1.5f + (it.y - 1.5f) * pose.eyeOpen
                    pixel(FACE_COL + it.x + pose.eyeDx, FACE_ROW + TOP + y, cell, ink, height = pose.eyeOpen)
                } else {
                    pixel((FACE_COL + it.x).toFloat(), (FACE_ROW + TOP + it.y).toFloat(), cell, ink)
                }
            }
        }

        if (mood == TagiMood.Sleepy) {
            // Three z's drift up from above the point, growing and fading.
            for (i in 0 until 3) {
                val f = (t / 3.6f + i / 3f) % 1f
                drawZ(
                    x = 20.5f + 1.6f * f + 0.3f * sin(4 * PI.toFloat() * f),
                    y = 2f - 2.4f * f,
                    cell = cell,
                    color = zColor,
                    scale = 0.35f + 0.25f * f,
                    alpha = sin(PI.toFloat() * f),
                )
            }
        }
    }
}
