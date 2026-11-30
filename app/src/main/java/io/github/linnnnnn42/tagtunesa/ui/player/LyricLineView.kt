package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import io.github.linnnnnn42.tagtunesa.domain.LyricLine
import io.github.linnnnnn42.tagtunesa.domain.LyricWord

/** How the full player shows synced lyrics. */
data class LyricsStyle(
    /** Sweep the active line word by word when it is word-timed. */
    val wordByWord: Boolean = true,
    /** Show the pronunciation line above the original. */
    val pronunciation: Boolean = true,
)

/**
 * The playback position, advanced every frame while [playing] so a word-by-word sweep moves
 * smoothly between the player's (coarser) position updates. Read it in the draw phase only, so
 * that frames just redraw instead of recomposing.
 */
@Composable
fun rememberPlaybackClock(positionMs: Long, playing: Boolean, enabled: Boolean): () -> Long {
    val clock = remember { mutableLongStateOf(positionMs) }
    LaunchedEffect(positionMs, playing, enabled) {
        clock.longValue = positionMs
        if (!playing || !enabled) return@LaunchedEffect
        val start = withFrameMillis { it }
        while (true) {
            withFrameMillis { now -> clock.longValue = positionMs + (now - start) }
        }
    }
    return remember { { clock.longValue } }
}

/**
 * One entry of the scrolling lyrics: the pronunciation (if shown), the original and its
 * translations. The active, word-timed original (and pronunciation) light up as they are sung.
 */
@Composable
fun SyncedLyricLine(
    line: LyricLine,
    active: Boolean,
    style: LyricsStyle,
    palette: PlayerPalette,
    clock: () -> Long,
    modifier: Modifier = Modifier,
) {
    val dim = palette.lyrics.copy(alpha = 0.55f)
    val sweep = active && style.wordByWord
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        val pronunciation = line.pronunciation
        if (style.pronunciation && pronunciation != null) {
            LyricText(
                text = pronunciation,
                words = line.pronunciationWords.takeIf { sweep }.orEmpty(),
                clock = clock,
                color = if (active) palette.title.copy(alpha = 0.8f) else palette.lyrics.copy(alpha = 0.45f),
                dimColor = palette.lyrics.copy(alpha = 0.45f),
                style = TextStyle(
                    fontSize = if (active) 14.sp else 12.sp,
                    lineHeight = if (active) 19.sp else 16.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                ),
            )
        }
        LyricText(
            text = line.text.ifBlank { "•  •  •" },
            words = line.words.takeIf { sweep }.orEmpty(),
            clock = clock,
            color = if (active) palette.title else dim,
            dimColor = dim,
            style = TextStyle(
                fontSize = if (active) 20.sp else 16.sp,
                lineHeight = if (active) 28.sp else 23.sp,
                fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            ),
        )
        line.translations.forEach { translation ->
            Text(
                text = translation,
                color = if (active) palette.title.copy(alpha = 0.85f) else dim,
                style = TextStyle(
                    fontSize = if (active) 16.sp else 14.sp,
                    lineHeight = if (active) 22.sp else 20.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * [text] in [color], or, when [words] are given, swept from [dimColor] to [color] as the words
 * are sung: the bright copy is clipped to the glyphs sung so far.
 */
@Composable
private fun LyricText(
    text: String,
    words: List<LyricWord>,
    clock: () -> Long,
    color: Color,
    dimColor: Color,
    style: TextStyle,
) {
    if (words.isEmpty()) {
        Text(text, color = color, style = style, modifier = Modifier.fillMaxWidth())
        return
    }
    val sweepText = remember(words) { words.joinToString("") { it.text } }
    val starts = remember(words) { words.runningFold(0) { acc, w -> acc + w.text.length } }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val boxes = remember(layout) { layout?.let { l -> List(sweepText.length) { l.getBoundingBox(it) } } }
    Box {
        Text(
            sweepText,
            color = dimColor,
            style = style,
            onTextLayout = { layout = it },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            sweepText,
            color = color,
            style = style,
            modifier = Modifier
                .fillMaxWidth()
                .drawWithContent {
                    val glyphs = boxes ?: return@drawWithContent
                    clipPath(sungPath(words, starts, glyphs, clock())) { this@drawWithContent.drawContent() }
                },
        )
    }
}

/** The area of the glyphs sung by [positionMs]; the current word is filled partially. */
private fun sungPath(words: List<LyricWord>, starts: List<Int>, glyphs: List<Rect>, positionMs: Long): Path {
    val path = Path()
    for ((i, word) in words.withIndex()) {
        if (positionMs < word.startMs) break
        val fraction = if (word.endMs <= word.startMs) 1f
        else ((positionMs - word.startMs).toFloat() / (word.endMs - word.startMs)).coerceIn(0f, 1f)
        val range = starts[i] until starts[i + 1]
        var remaining = range.sumOf { glyphs[it].width.toDouble() }.toFloat() * fraction
        for (c in range) {
            val box = glyphs[c]
            if (fraction >= 1f) {
                path.addRect(box)
                continue
            }
            if (remaining <= 0f) break
            path.addRect(Rect(box.left, box.top, box.left + minOf(box.width, remaining), box.bottom))
            remaining -= box.width
        }
    }
    return path
}
