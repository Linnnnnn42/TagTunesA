package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import io.github.linnnnnn42.tagtunesa.data.MiniLyricsMode
import io.github.linnnnnn42.tagtunesa.domain.LyricLine
import io.github.linnnnnn42.tagtunesa.domain.LyricWord
import kotlin.math.abs
import kotlin.math.exp

/**
 * A lyric line to light up word by word: the [words] as they are sung, then [rest] (a
 * translation, say), which has no timing and is shown lit throughout.
 */
@Immutable
data class SweptLine(val words: List<LyricWord>, val rest: String = "") {
    /** The words joined up: the text the sweep runs over. */
    val sung: String = words.joinToString("") { it.text }

    /** Where each word starts in [sung], and [sung]'s length last. */
    val starts: List<Int> = words.runningFold(0) { acc, w -> acc + w.text.length }

    val text: String get() = sung + rest

    /** Where the last word starts in [sung]. */
    val lastWordStart: Int get() = starts[words.lastIndex]

    /**
     * Whether it is time to bring [rest] into view, at [positionMs]: as soon as the last word is
     * being sung rather than once it ends, since a last word without a closing time tag lasts
     * until the next line.
     */
    fun restDue(positionMs: Long): Boolean = rest.isNotEmpty() && positionMs >= words.last().startMs
}

/**
 * The line under the full player's cover: the original swept, its translations lit on rows of
 * their own below, as the line shows without the sweep. Null when [line] isn't word-timed.
 */
fun coverLineSweep(line: LyricLine?): SweptLine? {
    val words = line?.words?.takeIf { it.isNotEmpty() } ?: return null
    return SweptLine(words, line.translations.filter { it.isNotEmpty() }.joinToString("") { "\n$it" })
}

/** The line in the side pages' header: the original only, as it shows without the sweep. */
fun headerLineSweep(line: LyricLine?): SweptLine? =
    line?.words?.takeIf { it.isNotEmpty() }?.let { SweptLine(it) }

/**
 * The floating player's line, as [miniLyricText] picks it, for the sweep: the original swept and,
 * with [MiniLyricsMode.Both], the translations after it, lit. Null where there is nothing to
 * sweep: the line isn't word-timed, or [MiniLyricsMode.Translation] shows only the translation.
 */
fun miniLineSweep(line: LyricLine?, mode: MiniLyricsMode): SweptLine? {
    val words = line?.words?.takeIf { it.isNotEmpty() } ?: return null
    val translations = line.translations.map { it.trim() }.filter { it.isNotEmpty() }
    if (translations.isEmpty()) return SweptLine(words)
    return when (mode) {
        MiniLyricsMode.Original -> SweptLine(words)
        MiniLyricsMode.Translation -> null
        MiniLyricsMode.Both -> SweptLine(words, translations.joinToString("") { "$MINI_LYRICS_SEPARATOR$it" })
    }
}

/** How much of [word] has been sung by [positionMs], from 0 to 1. */
internal fun sungFraction(word: LyricWord, positionMs: Long): Float = when {
    positionMs < word.startMs -> 0f
    word.endMs <= word.startMs -> 1f
    else -> ((positionMs - word.startMs).toFloat() / (word.endMs - word.startMs)).coerceIn(0f, 1f)
}

/** Where the singing has got to: the [glyph] being sung (or last sung), and the sung edge's [x] in it. */
internal data class SungPoint(val glyph: Int, val x: Float)

/**
 * Where the singing of [line] has got to by [positionMs], given the [glyphs]' boxes of its
 * [SweptLine.sung] text; null before the first word. Each word fills its glyphs from left to
 * right as it is sung, the same way the sweep lights them.
 */
internal fun sungPoint(line: SweptLine, glyphs: List<Rect>, positionMs: Long): SungPoint? {
    var point: SungPoint? = null
    for ((i, word) in line.words.withIndex()) {
        if (positionMs < word.startMs) break
        val range = line.starts[i] until line.starts[i + 1]
        if (range.isEmpty()) continue
        val fraction = sungFraction(word, positionMs)
        point = SungPoint(range.last, glyphs[range.last].right)
        if (fraction >= 1f) continue
        var remaining = range.sumOf { glyphs[it].width.toDouble() }.toFloat() * fraction
        for (c in range) {
            val box = glyphs[c]
            if (remaining <= box.width) {
                point = SungPoint(c, box.left + remaining)
                break
            }
            remaining -= box.width
        }
    }
    return point
}

/** Where a one-line text being sung should scroll to: [targetX] in view, and [keepX] never out of it. */
internal data class Follow(val targetX: Float, val keepX: Float)

/**
 * Where a one-line [line] should scroll to at [positionMs]: the sung edge and, once the last word
 * is being sung (see [SweptLine.restDue]), a point moving on from that word at [restPxPerMs]
 * towards [textEnd], the end of the [line]'s [SweptLine.rest], while the last word's start stays
 * in view.
 */
internal fun follow(line: SweptLine, glyphs: List<Rect>, textEnd: Float, restPxPerMs: Float, positionMs: Long): Follow {
    val point = sungPoint(line, glyphs, positionMs) ?: return Follow(0f, 0f)
    if (!line.restDue(positionMs)) return Follow(point.x, point.x)
    val lastX = glyphs[line.lastWordStart].left
    val moved = (lastX + (positionMs - line.words.last().startMs) * restPxPerMs).coerceAtMost(textEnd)
    return Follow(maxOf(point.x, moved), lastX)
}

/**
 * How far to scroll a text [contentPx] wide in a space [viewportPx] wide so [follow]'s target is
 * [anchor] of the way across, as far as its [Follow.keepX] stays in view: not at all while the
 * text fits, and never past either end.
 */
internal fun followOffset(follow: Follow, contentPx: Float, viewportPx: Float, anchor: Float = FOLLOW_ANCHOR): Float =
    keepInView(follow.targetX - viewportPx * anchor, follow.keepX, contentPx, viewportPx)

/**
 * [offset], a scroll of a text [contentPx] wide in a space [viewportPx] wide, moved as little as
 * needed for [keepX] to be in view, clear of the edges, and for the text to stay in place: not
 * scrolled while it fits, and never past either end.
 */
internal fun keepInView(offset: Float, keepX: Float, contentPx: Float, viewportPx: Float): Float {
    val max = contentPx - viewportPx
    if (max <= 0f) return 0f
    val margin = viewportPx * KEEP_MARGIN
    return offset.coerceIn(keepX - viewportPx + margin, keepX - margin).coerceIn(0f, max)
}

/**
 * The scroll [previous] eased towards [goal] over [dtMs] of playback, so the line glides instead
 * of lurching from word to word and stopping dead between them; straight to [goal] after a jump.
 */
internal fun easeOffset(previous: Float, goal: Float, dtMs: Long): Float {
    if (dtMs !in 0..RESYNC_MS) return goal
    return previous + (goal - previous) * (1f - exp(-dtMs / SCROLL_EASING_MS))
}

/** How long the eased scroll takes to get about two thirds of the way to where it should be. */
private const val SCROLL_EASING_MS = 350f

/** [followOffset] for [targetX] alone. */
internal fun followOffset(targetX: Float, contentPx: Float, viewportPx: Float): Float =
    followOffset(Follow(targetX, targetX), contentPx, viewportPx)

/**
 * The first of [maxLines] rows to show of a text [lineCount] rows long, so that [row], the one
 * being sung, is in view: the top ones until the singing goes past them, then the sung row last.
 */
internal fun firstVisibleRow(row: Int, lineCount: Int, maxLines: Int): Int =
    (row - (maxLines - 1)).coerceIn(0, (lineCount - maxLines).coerceAtLeast(0))

/**
 * The first of [maxLines] rows to show of a wrapped text [lineCount] rows long being sung: the
 * [sungRow] in view (see [firstVisibleRow]) and, once the rest is due (see [SweptLine.restDue]),
 * as much of the rest as fits with the last word's row, [lastWordRow], still shown.
 */
internal fun followRow(sungRow: Int, lastWordRow: Int, restDue: Boolean, lineCount: Int, maxLines: Int): Int =
    if (restDue) firstVisibleRow(lineCount - 1, lineCount, maxLines).coerceAtMost(lastWordRow)
    else firstVisibleRow(sungRow, lineCount, maxLines)

/**
 * The next value of a playback clock that runs on by itself at [clockMs] when the player reports
 * [reportedMs]: never back, since the regular reports come a frame or so off the frame clock,
 * unless the report is a real jump (a seek, a new song).
 */
internal fun steadyClock(clockMs: Long, reportedMs: Long): Long =
    if (abs(reportedMs - clockMs) > RESYNC_MS) reportedMs else maxOf(clockMs, reportedMs)

/** How far the player's position may be off a steady clock before the clock jumps to it. */
internal const val RESYNC_MS = 300L

/** How far across its space a one-line text being sung is kept: a little before the middle, to see what comes. */
internal const val FOLLOW_ANCHOR = 0.4f

/** How close to either side of its space what must stay in view of a one-line text may come. */
internal const val KEEP_MARGIN = 0.1f

/** Between the parts of the floating player's line. */
internal const val MINI_LYRICS_SEPARATOR = "  ·  "
