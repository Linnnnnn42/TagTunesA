package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import io.github.linnnnnn42.tagtunesa.domain.LyricLine
import io.github.linnnnnn42.tagtunesa.domain.LyricWord

/** How the full player shows synced lyrics. */
data class LyricsStyle(
    /** Sweep the active line word by word when it is word-timed. */
    val wordByWord: Boolean = true,
    /** Show the pronunciation line above the original. */
    val pronunciation: Boolean = true,
    /** Sweep the single current line (under the cover, in the side pages' header) the same way. */
    val lineWordByWord: Boolean = false,
)

/**
 * The colors of a single lyric line being swept, those of the scrolling lyrics' active line:
 * lit as sung, dim before.
 */
internal val PlayerPalette.sweepLit: Color get() = title
internal val PlayerPalette.sweepDim: Color get() = lyrics.copy(alpha = 0.55f)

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
 * [rememberPlaybackClock] for what moves along with it, such as a [KaraokeLine] scrolling: it runs
 * on frame by frame and never steps back on the player's regular position reports (see
 * [steadyClock]), only on a real jump, and when playback stops or starts again.
 */
@Composable
fun rememberSteadyPlaybackClock(positionMs: Long, playing: Boolean, enabled: Boolean): () -> Long {
    val clock = remember { mutableLongStateOf(positionMs) }
    val position = rememberUpdatedState(positionMs)
    LaunchedEffect(playing, enabled) {
        if (!playing || !enabled) {
            snapshotFlow { position.value }.collect { clock.longValue = it }
            return@LaunchedEffect
        }
        var reported = position.value
        var value = reported
        clock.longValue = value
        var lastFrame = withFrameMillis { it }
        while (true) {
            withFrameMillis { now ->
                value += now - lastFrame
                lastFrame = now
                val latest = position.value
                if (latest != reported) {
                    reported = latest
                    value = steadyClock(value, latest)
                }
                clock.longValue = value
            }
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
    val line = remember(words) { SweptLine(words) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val glyphs = remember(layout) { layout?.let { l -> List(line.sung.length) { l.getBoundingBox(it) } } }
    Box {
        Text(
            line.sung,
            color = dimColor,
            style = style,
            onTextLayout = { layout = it },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            line.sung,
            color = color,
            style = style,
            modifier = Modifier
                .fillMaxWidth()
                .sungOnly(line, { glyphs }, clock),
        )
    }
}

/**
 * A single lyric line in a space that may be too small for it, swept word by word as it is sung
 * the way the scrolling lyrics' active line is (see [LyricText]); [SweptLine.rest] is lit
 * throughout. With [maxLines] 1 it stays on one line, centered, and scrolls sideways when it
 * doesn't fit; with more it wraps, centered, and scrolls up a row at a time when it needs more
 * rows. Either way the part being sung stays in view, and once the last word is being sung the
 * scrolling moves on to the rest.
 */
@Composable
internal fun KaraokeLine(
    line: SweptLine,
    clock: () -> Long,
    color: Color,
    dimColor: Color,
    style: TextStyle,
    maxLines: Int,
    modifier: Modifier = Modifier,
) = key(line) {
    val oneLine = maxLines == 1
    val text = remember(color) {
        buildAnnotatedString {
            append(line.sung)
            withStyle(SpanStyle(color = color)) { append(line.rest) }
        }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val glyphs by remember { derivedStateOf { layout?.let { l -> List(line.sung.length) { l.getBoundingBox(it) } } } }
    // One line: the width it has, for the sideways scrolling, which follows the clock frame by frame.
    var viewportPx by remember { mutableIntStateOf(0) }
    val restPxPerMs = with(LocalDensity.current) { REST_SCROLL_VELOCITY.toPx() } / 1000f
    // Where it last scrolled to, and when, for easing (worked out while drawing, not observed).
    val scroll = remember { SideScroll() }
    // Several: the first row shown changes only now and then, and the move up is animated.
    val firstRow by remember(maxLines) {
        derivedStateOf {
            val l = layout
            val boxes = glyphs
            if (oneLine || l == null || boxes == null || l.lineCount <= maxLines) return@derivedStateOf 0
            val now = clock()
            val sungRow = sungPoint(line, boxes, now)?.let { l.getLineForOffset(it.glyph) } ?: 0
            followRow(sungRow, l.getLineForOffset(line.lastWordStart), line.restDue(now), l.lineCount, maxLines)
        }
    }
    val rowShift = animateFloatAsState(layout?.getLineTop(firstRow) ?: 0f, label = "karaokeRow")

    Box(
        modifier
            // Clipped only when it doesn't fit, which is known by the time it is drawn, even on a
            // new line's first frame: glyphs may reach a little past a text that fits.
            .drawWithContent {
                val l = layout
                val overflows = l == null || if (oneLine) l.size.width > viewportPx else l.lineCount > maxLines
                if (overflows) clipRect { this@drawWithContent.drawContent() } else drawContent()
            }
            .layout { measurable, constraints ->
                if (oneLine) {
                    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
                    val width = if (constraints.hasBoundedWidth) constraints.maxWidth else placeable.width
                    viewportPx = width
                    layout(width, placeable.height) { placeable.place(((width - placeable.width) / 2).coerceAtLeast(0), 0) }
                } else {
                    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                    val shown = layout?.takeIf { it.lineCount > maxLines }?.let { ceil(it.getLineBottom(maxLines - 1)).toInt() }
                    val height = (shown ?: placeable.height).coerceIn(constraints.minHeight, constraints.maxHeight)
                    layout(placeable.width, height) { placeable.place(0, 0) }
                }
            },
    ) {
        val fill = if (oneLine) Modifier else Modifier.fillMaxWidth()
        Box(
            Modifier.graphicsLayer {
                if (!oneLine) {
                    translationY = -rowShift.value
                    return@graphicsLayer
                }
                val l = layout ?: return@graphicsLayer
                val boxes = glyphs ?: return@graphicsLayer
                val width = l.size.width.toFloat()
                val viewport = viewportPx.toFloat()
                val now = clock()
                val follow = follow(line, boxes, width, restPxPerMs, now)
                val goal = followOffset(follow, width, viewport)
                val eased = if (scroll.offset.isNaN()) goal else easeOffset(scroll.offset, goal, now - scroll.atMs)
                scroll.offset = keepInView(eased, follow.keepX, width, viewport)
                scroll.atMs = now
                translationX = -scroll.offset
            },
        ) {
            Text(
                text,
                color = dimColor,
                style = style,
                softWrap = !oneLine,
                maxLines = if (oneLine) 1 else Int.MAX_VALUE,
                onTextLayout = { layout = it },
                modifier = fill,
            )
            Text(
                text,
                color = color,
                style = style,
                softWrap = !oneLine,
                maxLines = if (oneLine) 1 else Int.MAX_VALUE,
                modifier = fill
                    .clearAndSetSemantics {}
                    .sungOnly(line, { glyphs }, clock),
            )
        }
    }
}

/** A one-line [KaraokeLine]'s sideways scroll [offset] at the playback position [atMs]; NaN before the first. */
private class SideScroll(var offset: Float = Float.NaN, var atMs: Long = 0L)

/** How fast a one-line [KaraokeLine] scrolls on through its rest: as fast as the app's marquees. */
private val REST_SCROLL_VELOCITY = 30.dp

/** Draws only the glyphs of [line] sung so far, by the [clock]; nothing before the text is laid out. */
private fun Modifier.sungOnly(line: SweptLine, glyphs: () -> List<Rect>?, clock: () -> Long): Modifier = drawWithContent {
    val boxes = glyphs() ?: return@drawWithContent
    clipPath(sungPath(line, boxes, clock())) { this@drawWithContent.drawContent() }
}

/** The area of the glyphs sung by [positionMs]; the current word is filled partially. */
private fun sungPath(line: SweptLine, glyphs: List<Rect>, positionMs: Long): Path {
    val path = Path()
    for ((i, word) in line.words.withIndex()) {
        if (positionMs < word.startMs) break
        val fraction = sungFraction(word, positionMs)
        val range = line.starts[i] until line.starts[i + 1]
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
