package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * One line of text, centered, that scrolls round like `basicMarquee` when it doesn't fit. Unlike
 * `basicMarquee`, which only shifts the drawing, it really scrolls, so a tap on one of the
 * text's links lands on the link drawn under the finger.
 */
@Composable
fun MarqueeLine(text: AnnotatedString, style: TextStyle, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val containerPx = constraints.maxWidth
        var contentPx by remember { mutableIntStateOf(0) }
        val overflows = contentPx > containerPx
        val gapPx = containerPx / 3
        val scroll = rememberScrollState()
        val density = LocalDensity.current

        LaunchedEffect(text, overflows, contentPx, containerPx) {
            scroll.scrollTo(0)
            if (!overflows) return@LaunchedEffect
            // Round once: the copy behind the gap then sits where the text started.
            val distance = contentPx + gapPx
            val durationMs = (distance / with(density) { VELOCITY.toPx() } * 1000).toInt()
            delay(INITIAL_DELAY_MS)
            while (true) {
                scroll.animateScrollTo(distance, tween(durationMs, easing = LinearEasing))
                scroll.scrollTo(0)
                delay(REPEAT_DELAY_MS)
            }
        }

        Row(Modifier.horizontalScroll(scroll, enabled = false)) {
            Text(text, style = style, maxLines = 1, softWrap = false, modifier = Modifier.onSizeChanged { contentPx = it.width })
            if (overflows) {
                Spacer(Modifier.width(with(density) { gapPx.toDp() }))
                Text(text, style = style, maxLines = 1, softWrap = false, modifier = Modifier.clearAndSetSemantics {})
            }
        }
    }
}

// basicMarquee's defaults, apart from the first delay the app's other marquees use.
private val VELOCITY = 30.dp
private const val INITIAL_DELAY_MS = 1500L
private const val REPEAT_DELAY_MS = 1200L
