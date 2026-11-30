package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

private fun TagiMood.kaomoji(): String = when (this) {
    TagiMood.Idle, TagiMood.Thinking -> "| _ |"
    TagiMood.Happy -> "> ▽ <"
    TagiMood.Oops -> "> _ <"
    TagiMood.Puzzled -> "| _ －"
    TagiMood.Sleepy -> "－ _ －"
}

private const val BLINK_FACE = "－ _ －"

/** Tagi as a smooth vector tag with a kaomoji face. */
@Composable
internal fun KaomojiTagi(mood: TagiMood, modifier: Modifier, size: Dp) {
    val body = MaterialTheme.colorScheme.primary
    val faceColor = MaterialTheme.colorScheme.onPrimary
    val measurer = rememberTextMeasurer()

    var blinking by remember { mutableStateOf(false) }
    if (mood == TagiMood.Idle) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(Random.nextLong(2_500, 5_000))
                blinking = true
                delay(140)
                blinking = false
            }
        }
    }

    // Thinking: a gentle bob and tilt, and the eyes glance left and right.
    val transition = rememberInfiniteTransition(label = "tagi")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_600, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    // Happy hops once, Oops shakes once.
    val pop = remember { Animatable(0f) }
    LaunchedEffect(mood) {
        pop.snapTo(0f)
        when (mood) {
            TagiMood.Happy -> {
                pop.animateTo(1f, tween(140))
                pop.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
            }

            TagiMood.Oops -> {
                pop.animateTo(1f, tween(400, easing = LinearEasing))
                pop.snapTo(0f)
            }

            else -> Unit
        }
    }

    val face = if (mood == TagiMood.Idle && blinking) BLINK_FACE else mood.kaomoji()
    val faceStyle = remember(faceColor) { TextStyle(color = faceColor, fontWeight = FontWeight.Bold, fontSize = 100.sp) }

    Canvas(
        modifier
            .size(width = size * 2.1f, height = size)
            .graphicsLayer {
                val h = this.size.height
                when (mood) {
                    TagiMood.Thinking -> {
                        val wave = sin(phase * 2 * PI).toFloat()
                        translationY = wave * h * 0.06f
                        rotationZ = wave * 4f
                    }

                    TagiMood.Happy -> translationY = -pop.value * h * 0.25f
                    TagiMood.Oops -> translationX = sin(pop.value * 6 * PI).toFloat() * h * 0.08f
                    TagiMood.Sleepy -> rotationZ = -6f
                    else -> Unit
                }
            },
    ) {
        val box = this.size
        drawVectorTag(body)
        // The face sits on the wide part of the tag, left of the hole.
        val faceWidth = box.width - box.height * 0.75f
        var layout = measurer.measure(face, faceStyle.copy(fontSize = (box.height * 0.42f).toSp()))
        if (layout.size.width > faceWidth * 0.86f) {
            val scale = faceWidth * 0.86f / layout.size.width
            layout = measurer.measure(face, faceStyle.copy(fontSize = (box.height * 0.42f * scale).toSp()))
        }
        val glance = if (mood == TagiMood.Thinking) {
            // Hold left, move, hold right, move back.
            val p = phase
            val x = when {
                p < 0.35f -> -1f
                p < 0.5f -> -1f + (p - 0.35f) / 0.15f * 2f
                p < 0.85f -> 1f
                else -> 1f - (p - 0.85f) / 0.15f * 2f
            }
            x * box.height * 0.06f
        } else {
            0f
        }
        translate(
            left = (faceWidth - layout.size.width) / 2f + box.height * 0.08f + glance,
            top = (box.height - layout.size.height) / 2f,
        ) { drawText(layout) }
    }
}

/** The tag outline: rounded corners, a point to the right, and a hole near the point. */
private fun DrawScope.drawVectorTag(color: Color) {
    val w = size.width
    val h = size.height
    val shoulder = w - h * 0.5f
    val path = android.graphics.Path().apply {
        fillType = android.graphics.Path.FillType.EVEN_ODD
        moveTo(0f, 0f)
        lineTo(shoulder, 0f)
        lineTo(w, h / 2f)
        lineTo(shoulder, h)
        lineTo(0f, h)
        close()
        addCircle(shoulder + h * 0.06f, h / 2f, h * 0.1f, android.graphics.Path.Direction.CW)
    }
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color.toArgb()
        style = android.graphics.Paint.Style.FILL
        pathEffect = android.graphics.CornerPathEffect(h * 0.22f)
    }
    drawIntoCanvas { it.nativeCanvas.drawPath(path, paint) }
}
