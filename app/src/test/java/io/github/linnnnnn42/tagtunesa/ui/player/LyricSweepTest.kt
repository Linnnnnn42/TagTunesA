package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.ui.geometry.Rect
import io.github.linnnnnn42.tagtunesa.data.MiniLyricsMode
import io.github.linnnnnn42.tagtunesa.domain.LyricLine
import io.github.linnnnnn42.tagtunesa.domain.LyricWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricSweepTest {
    // "ab" sung 1000..2000, "cd" 2000..3000; each glyph 10 px wide, in a row from x = 0.
    private val words = listOf(LyricWord(1_000, 2_000, "ab"), LyricWord(2_000, 3_000, "cd"))
    private val line = LyricLine(timeMs = 1_000, text = "abcd", words = words, translations = listOf("AB CD"))
    private val swept = SweptLine(words)
    private val glyphs = List(4) { Rect(it * 10f, 0f, it * 10f + 10f, 20f) }

    @Test
    fun sungPointFollowsTheWords() {
        assertNull(sungPoint(swept, glyphs, 999))
        assertEquals(SungPoint(0, 0f), sungPoint(swept, glyphs, 1_000))
        // Half of "ab": one glyph of two.
        assertEquals(SungPoint(0, 10f), sungPoint(swept, glyphs, 1_500))
        assertEquals(SungPoint(1, 15f), sungPoint(swept, glyphs, 1_750))
        assertEquals(SungPoint(2, 25f), sungPoint(swept, glyphs, 2_250))
        // All sung, and after.
        assertEquals(SungPoint(3, 40f), sungPoint(swept, glyphs, 3_000))
        assertEquals(SungPoint(3, 40f), sungPoint(swept, glyphs, 9_000))
    }

    @Test
    fun sungPointWaitsBetweenWords() {
        val gap = SweptLine(listOf(LyricWord(0, 1_000, "ab"), LyricWord(2_000, 3_000, "cd")))
        assertEquals(SungPoint(1, 20f), sungPoint(gap, glyphs, 1_500))
    }

    @Test
    fun followOffsetKeepsTheSungEdgeInView() {
        // Fits: no scrolling, wherever the singing is.
        assertEquals(0f, followOffset(targetX = 90f, contentPx = 100f, viewportPx = 100f), 0f)
        // 300 px in 100: the sung edge stays 40 px in once it gets there.
        assertEquals(0f, followOffset(targetX = 20f, contentPx = 300f, viewportPx = 100f), 0f)
        assertEquals(110f, followOffset(targetX = 150f, contentPx = 300f, viewportPx = 100f), 0.001f)
        // Never past the end.
        assertEquals(200f, followOffset(targetX = 290f, contentPx = 300f, viewportPx = 100f), 0f)
        for (x in 0..300 step 5) {
            val offset = followOffset(x.toFloat(), 300f, 100f)
            assert(x - offset in 0f..100f) { "x $x is out of view at $offset" }
        }
    }

    @Test
    fun followTargetMovesOnToTheRestOnceSung() {
        val both = SweptLine(words, "  ·  AB CD")
        // While singing: the sung edge.
        assertEquals(25f, followTarget(both, glyphs, textEnd = 140f, restPxPerMs = 0.1f, positionMs = 2_250), 0.001f)
        // Then on at 100 px a second from the end of the words, up to the end of the rest.
        assertEquals(40f, followTarget(both, glyphs, 140f, 0.1f, 3_000), 0.001f)
        assertEquals(90f, followTarget(both, glyphs, 140f, 0.1f, 3_500), 0.001f)
        assertEquals(140f, followTarget(both, glyphs, 140f, 0.1f, 9_000), 0.001f)
        // Without a rest it stays at the end of the words.
        assertEquals(40f, followTarget(swept, glyphs, 40f, 0.1f, 9_000), 0.001f)
        // Before the first word: the start.
        assertEquals(0f, followTarget(both, glyphs, 140f, 0.1f, 0), 0f)
    }

    @Test
    fun firstVisibleRowKeepsTheSungRowShown() {
        // Two rows of four: the top two until the third is sung, then the sung row last.
        assertEquals(0, firstVisibleRow(row = 0, lineCount = 4, maxLines = 2))
        assertEquals(0, firstVisibleRow(row = 1, lineCount = 4, maxLines = 2))
        assertEquals(1, firstVisibleRow(row = 2, lineCount = 4, maxLines = 2))
        assertEquals(2, firstVisibleRow(row = 3, lineCount = 4, maxLines = 2))
        // Everything fits.
        assertEquals(0, firstVisibleRow(row = 1, lineCount = 2, maxLines = 2))
    }

    @Test
    fun miniSplitsOriginalAndTranslation() {
        assertEquals(SweptLine(words), miniLineSweep(line, MiniLyricsMode.Original))
        assertNull(miniLineSweep(line, MiniLyricsMode.Translation))
        val both = miniLineSweep(line, MiniLyricsMode.Both)!!
        assertEquals("abcd", both.sung)
        assertEquals("  ·  AB CD", both.rest)
        // The same line as without the sweep.
        assertEquals(miniLyricText(line.displayText, MiniLyricsMode.Both), both.text)
    }

    @Test
    fun miniWithoutTranslationSweepsTheOriginalInEveryMode() {
        val plain = line.copy(translations = emptyList())
        MiniLyricsMode.entries.forEach { mode ->
            assertEquals(SweptLine(words), miniLineSweep(plain, mode))
            assertEquals(miniLyricText(plain.displayText, mode), miniLineSweep(plain, mode)!!.text)
        }
    }

    @Test
    fun linesWithoutWordTimingsAreNotSwept() {
        val untimed = line.copy(words = emptyList())
        MiniLyricsMode.entries.forEach { assertNull(miniLineSweep(untimed, it)) }
        assertNull(coverLineSweep(untimed))
        assertNull(headerLineSweep(untimed))
        assertNull(coverLineSweep(null))
    }

    @Test
    fun coverAndHeaderShowWhatTheyShowWithoutTheSweep() {
        assertEquals(line.displayText, coverLineSweep(line)!!.text)
        assertEquals("abcd", headerLineSweep(line)!!.text)
    }
}
