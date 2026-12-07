package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import io.github.linnnnnn42.tagtunesa.data.MiniLyricsMode
import io.github.linnnnnn42.tagtunesa.domain.LyricLine
import io.github.linnnnnn42.tagtunesa.domain.LyricWord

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

    /** Whether every word has been sung by [positionMs]. */
    fun allSung(positionMs: Long): Boolean = words.last().let { positionMs >= maxOf(it.startMs, it.endMs) }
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

/**
 * The x a one-line [line] should keep in view at [positionMs]: the sung edge and, once every word
 * has been sung, a point moving on at [restPxPerMs] towards [textEnd], the end of the [line]'s
 * [SweptLine.rest].
 */
internal fun followTarget(line: SweptLine, glyphs: List<Rect>, textEnd: Float, restPxPerMs: Float, positionMs: Long): Float {
    val point = sungPoint(line, glyphs, positionMs) ?: return 0f
    if (!line.allSung(positionMs) || line.rest.isEmpty()) return point.x
    val sungEnd = line.words.last().let { maxOf(it.startMs, it.endMs) }
    return (point.x + (positionMs - sungEnd) * restPxPerMs).coerceAtMost(maxOf(point.x, textEnd))
}

/**
 * How far to scroll a text [contentPx] wide in a space [viewportPx] wide so [targetX] stays in
 * view, [anchor] of the way across: not at all while the text fits, and never past either end.
 */
internal fun followOffset(targetX: Float, contentPx: Float, viewportPx: Float, anchor: Float = FOLLOW_ANCHOR): Float {
    val max = contentPx - viewportPx
    if (max <= 0f) return 0f
    return (targetX - viewportPx * anchor).coerceIn(0f, max)
}

/**
 * The first of [maxLines] rows to show of a text [lineCount] rows long, so that [row], the one
 * being sung, is in view: the top ones until the singing goes past them, then the sung row last.
 */
internal fun firstVisibleRow(row: Int, lineCount: Int, maxLines: Int): Int =
    (row - (maxLines - 1)).coerceIn(0, (lineCount - maxLines).coerceAtLeast(0))

/** How far across its space a one-line text being sung is kept: a little before the middle, to see what comes. */
internal const val FOLLOW_ANCHOR = 0.4f

/** Between the parts of the floating player's line. */
internal const val MINI_LYRICS_SEPARATOR = "  ·  "
