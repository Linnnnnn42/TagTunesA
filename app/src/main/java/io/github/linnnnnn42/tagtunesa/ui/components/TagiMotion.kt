package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import io.github.linnnnnn42.tagtunesa.data.TagiMotion
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

// ---- The grid every look of Tagi is drawn on ----------------------------------------------
//
// 26 x 12 cells: two spare rows on top (room to hop, and for the "z" of a nap), then a 10-row
// tag body, 23 cells wide, its point reaching out to the right, and three spare columns for the
// z's and music notes. Both shapes share it, so they move the same way and take the same room.

internal const val TAGI_COLS = 26
internal const val TAGI_ROWS = 12
internal const val TAGI_TOP = 2
internal const val TAGI_BODY_ROWS = 10

/** The body's straight part ends here; the point takes the next [TAGI_BODY_ROWS] / 2 columns. */
internal const val TAGI_SHOULDER = 18
internal const val TAGI_BODY_COLS = TAGI_SHOULDER + TAGI_BODY_ROWS / 2

/** Where Tagi is (in cells and degrees) and how its eyes look at one moment. */
internal class TagiPose {
    var dx = 0f
    var dy = 0f
    var rotation = 0f

    /** Vertical squash of the body around its bottom, for landings. */
    var squash = 1f

    /** Sideways glance of the eyes: -1 left … 1 right. */
    var eyeDx = 0f

    /** 1 = open, small = nearly shut: smooth blinks squeeze the eyes. */
    var eyeOpen = 1f

    /** Stepped blinks shut the eyes in a single frame instead. */
    var eyesShut = false

    /** The z's of a nap: top-left (cells), size (1 = a pixel z three cells tall) and opacity. */
    var zCount = 0
    val zX = FloatArray(3)
    val zY = FloatArray(3)
    val zScale = FloatArray(3)
    val zAlpha = FloatArray(3)

    /**
     * The music notes of [TagiMood.Grooving], placed like the z's: top-left (cells), size (1 = a
     * pixel note three cells wide and four tall) and opacity.
     */
    var noteCount = 0
    val noteX = FloatArray(2)
    val noteY = FloatArray(2)
    val noteScale = FloatArray(2)
    val noteAlpha = FloatArray(2)

    fun reset() {
        dx = 0f; dy = 0f; rotation = 0f; squash = 1f; eyeDx = 0f; eyeOpen = 1f; eyesShut = false; zCount = 0
        noteCount = 0
    }

    fun addZ(x: Float, y: Float, scale: Float, alpha: Float) {
        zX[zCount] = x; zY[zCount] = y; zScale[zCount] = scale; zAlpha[zCount] = alpha
        zCount++
    }

    fun addNote(x: Float, y: Float, scale: Float, alpha: Float) {
        noteX[noteCount] = x; noteY[noteCount] = y; noteScale[noteCount] = scale; noteAlpha[noteCount] = alpha
        noteCount++
    }
}

/** Moves, rotates and squashes everything drawn in [block] by [pose]. */
internal inline fun DrawScope.withPose(pose: TagiPose, cell: Float, block: DrawScope.() -> Unit) {
    val centerX = TAGI_BODY_COLS / 2f * cell
    withTransform({
        translate(pose.dx * cell, pose.dy * cell)
        rotate(pose.rotation, pivot = Offset(centerX, (TAGI_TOP + TAGI_BODY_ROWS / 2f) * cell))
        scale(1f, pose.squash, pivot = Offset(centerX, (TAGI_TOP + TAGI_BODY_ROWS) * cell))
    }, block)
}

/**
 * Draws Tagi on the shared grid, moving the way [motion] says. [draw] gets the pose of the moment
 * and the size of a cell in pixels.
 */
@Composable
internal fun TagiCanvas(
    mood: TagiMood,
    motion: TagiMotion,
    size: Dp,
    modifier: Modifier,
    draw: DrawScope.(pose: TagiPose, cell: Float) -> Unit,
) {
    val pose = remember { TagiPose() }
    val sized = modifier.size(width = size * (TAGI_COLS.toFloat() / TAGI_ROWS), height = size)
    when (motion) {
        TagiMotion.Smooth -> {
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
            Canvas(sized) {
                val t = clock.floatValue
                val blinks = mood == TagiMood.Idle || mood == TagiMood.Thinking || mood == TagiMood.Puzzled ||
                    mood == TagiMood.Grooving
                pose.smooth(mood, t, if (blinks) t - blink[0] else -1f)
                draw(pose, this.size.height / TAGI_ROWS)
            }
        }

        TagiMotion.Stepped -> {
            var tick by remember { mutableIntStateOf(0) }
            LaunchedEffect(mood) {
                tick = 0
                while (true) {
                    delay(tickMs(mood))
                    tick++
                }
            }
            var blinking by remember { mutableStateOf(false) }
            if (mood == TagiMood.Idle || mood == TagiMood.Grooving) {
                LaunchedEffect(Unit) {
                    // A mood change mid-blink cancels this; open the eyes again however it ends.
                    try {
                        while (true) {
                            delay(Random.nextLong(2_500, 5_000))
                            blinking = true
                            delay(150)
                            blinking = false
                        }
                    } finally {
                        blinking = false
                    }
                }
            }
            Canvas(sized) {
                pose.stepped(mood, tick, blinking)
                draw(pose, this.size.height / TAGI_ROWS)
            }
        }
    }
}

// ---- Smooth: follows the clock ------------------------------------------------------------

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

/** 0 → 1 → 0 over [period] seconds, eased at both ends. */
private fun breath(t: Float, period: Float): Float = 0.5f - 0.5f * cos(2 * PI.toFloat() * t / period)

/** A squash when a hop of height [h] (0 = on the ground, 1 = top) lands. */
private fun landing(h: Float): Float = if (h < 0.25f) 1f - 0.08f * (1f - h / 0.25f) else 1f

private fun TagiPose.smooth(mood: TagiMood, t: Float, blinkAge: Float) {
    reset()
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
            // Three z's drift up from above the point, growing and fading.
            for (i in 0 until 3) {
                val f = (t / 3.6f + i / 3f) % 1f
                addZ(
                    x = TAGI_BODY_COLS - 0.5f + 1.6f * f + 0.3f * sin(4 * pi * f),
                    y = 2f - 2.4f * f,
                    scale = 0.35f + 0.25f * f,
                    alpha = sin(pi * f),
                )
            }
        }

        TagiMood.Grooving -> {
            // A steady groove at about 100 bpm: a sway every two beats, a bob on every beat.
            val sway = sin(2 * pi * t / (2 * GROOVE_BEAT))
            val bob = abs(sin(pi * t / GROOVE_BEAT))
            rotation = 5f * sway
            dx = 0.4f * sway
            dy = -0.5f * bob
            squash = 1f - 0.05f * (1f - bob)
            // Two notes drift up from above the point, one after the other, then a short rest.
            for (i in 0 until 2) {
                val age = ((t - i * 2 * GROOVE_BEAT) % NOTE_CYCLE + NOTE_CYCLE) % NOTE_CYCLE
                if (age < NOTE_LIFE) {
                    val f = age / NOTE_LIFE
                    addNote(
                        x = 20.5f + 1.2f * i + 1.5f * f + 0.4f * sin(2 * pi * f),
                        y = 2f - 2.8f * f,
                        scale = 0.55f + 0.15f * f,
                        alpha = sin(pi * f),
                    )
                }
            }
        }

        TagiMood.Meditating -> {
            // One slow breath every four seconds: rises and fills out a little, then settles.
            val b = breath(t, 4f)
            dy = -0.45f * b
            squash = 1f + 0.04f * b
        }
    }
}

/** One beat of the groove, in seconds: about 100 bpm. */
private const val GROOVE_BEAT = 0.6f

/** A note floats for [NOTE_LIFE] seconds; the pair repeats every [NOTE_CYCLE] (eight beats). */
private const val NOTE_LIFE = 4 * GROOVE_BEAT
private const val NOTE_CYCLE = 8 * GROOVE_BEAT

// ---- Stepped: whole cells, a few frames a second ------------------------------------------

private val THINK_GLANCE = intArrayOf(0, 0, -1, -1, -1, -1, 0, 0, 1, 1, 1, 1)
private val HAPPY_HOP = intArrayOf(-1, -2, -2, -1, 0, -1, 0)
private val OOPS_SHAKE = intArrayOf(-1, 1, -1, 1, -1, 0)

/** Two ticks a beat: right and up, back, left and up, back. */
private val GROOVE_DX = intArrayOf(0, 1, 0, -1)
private val GROOVE_DY = intArrayOf(0, -1, 0, -1)

private fun tickMs(mood: TagiMood): Long = when (mood) {
    TagiMood.Thinking -> 180
    TagiMood.Happy -> 90
    TagiMood.Oops -> 70
    TagiMood.Sleepy -> 600
    TagiMood.Grooving -> 300
    // A breath is four ticks: two in, two out.
    TagiMood.Meditating -> 1_000
    else -> 1_000
}

private fun TagiPose.stepped(mood: TagiMood, tick: Int, blinking: Boolean) {
    reset()
    when (mood) {
        TagiMood.Idle -> eyesShut = blinking
        TagiMood.Thinking -> {
            eyesShut = tick % 23 == 22
            dy = if ((tick / 2) % 2 == 0) 0f else -1f
            eyeDx = THINK_GLANCE[tick % THINK_GLANCE.size].toFloat()
        }
        TagiMood.Happy -> dy = HAPPY_HOP.getOrElse(tick) { 0 }.toFloat()
        TagiMood.Oops -> dx = OOPS_SHAKE.getOrElse(tick) { 0 }.toFloat()
        TagiMood.Puzzled -> Unit
        TagiMood.Sleepy -> {
            // A "z" floats up from above the point, then a pause; the body breathes slowly.
            val step = tick % 5
            dy = if (tick % 4 < 2) 0f else -1f
            if (step < 3) addZ(TAGI_COLS - 3f, -step.toFloat(), 0.5f, 1f)
        }
        TagiMood.Grooving -> {
            eyesShut = blinking
            dx = GROOVE_DX[tick % GROOVE_DX.size].toFloat()
            dy = GROOVE_DY[tick % GROOVE_DY.size].toFloat()
            // A note rises a cell a tick for three ticks, then a rest; the next one starts a bit to the side.
            val step = tick % 8
            if (step < 3) addNote(if ((tick / 8) % 2 == 0) 21f else 22.5f, 1f - step, 0.5f, 1f)
        }
        TagiMood.Meditating -> dy = if (tick % 4 < 2) 0f else -1f
    }
}
