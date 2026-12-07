package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.ui.geometry.Rect
import io.github.linnnnnn42.tagtunesa.data.MiniLyricsMode
import io.github.linnnnnn42.tagtunesa.domain.LrcParser
import io.github.linnnnnn42.tagtunesa.domain.LyricLine
import io.github.linnnnnn42.tagtunesa.domain.LyricWord
import io.github.linnnnnn42.tagtunesa.domain.Lyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
            assertTrue("x $x is out of view at $offset", x - offset in 0f..100f)
        }
    }

    @Test
    fun followMovesOnToTheRestFromTheLastWord() {
        val both = SweptLine(words, "  ·  AB CD")
        // Before the first word: the start. While singing: the sung edge.
        assertEquals(Follow(0f, 0f), follow(both, glyphs, textEnd = 140f, restPxPerMs = 0.1f, positionMs = 0))
        assertEquals(Follow(10f, 10f), follow(both, glyphs, 140f, 0.1f, 1_500))
        // From the start of the last word ("cd", at x 20) on at 100 px a second, up to the end of
        // the rest, keeping that word's start in view.
        assertEquals(Follow(20f, 20f), follow(both, glyphs, 140f, 0.1f, 2_000))
        assertEquals(Follow(70f, 20f), follow(both, glyphs, 140f, 0.1f, 2_500))
        assertEquals(Follow(140f, 20f), follow(both, glyphs, 140f, 0.1f, 9_000))
        // Without a rest it stays with the words.
        assertEquals(Follow(30f, 30f), follow(swept, glyphs, 40f, 0.1f, 2_500))
        assertEquals(Follow(40f, 40f), follow(swept, glyphs, 40f, 0.1f, 9_000))
    }

    @Test
    fun followOffsetKeepsTheLastWordInView() {
        // 300 px in 100: the target alone would scroll to 160, past the last word at x 20.
        assertEquals(10f, followOffset(Follow(targetX = 200f, keepX = 20f), contentPx = 300f, viewportPx = 100f), 0.001f)
        // Within the margins the target has its way.
        assertEquals(110f, followOffset(Follow(targetX = 150f, keepX = 130f), 300f, 100f), 0.001f)
    }

    @Test
    fun theRestShowsWhileTheLastWordIsHeldWithoutAClosingTag() {
        // "cd" has no closing time tag: it lasts until the next line, at 10 s.
        val lyrics = LrcParser.parse(
            """
            [00:01.00]<00:01.00>ab<00:02.00>cd
            [00:01.00]AB CD
            [00:10.00]next
            """.trimIndent(),
        ) as Lyrics.Synced
        val held = lyrics.lines.first()
        assertEquals(10_000L, held.words.last().endMs)
        val both = miniLineSweep(held, MiniLyricsMode.Both)!!
        assertEquals("  ·  AB CD", both.rest)
        // Well before the line ends the rest is due and the line moves on towards it.
        assertTrue(both.restDue(2_000))
        val target = follow(both, glyphs + List(10) { Rect(40f + it * 10f, 0f, 50f + it * 10f, 20f) }, 140f, 0.1f, 3_000)
        assertTrue("moves on past the held word: $target", target.targetX > 60f)
        assertEquals(20f, target.keepX, 0f)
        // The same under the cover: the translation's row comes into view.
        val cover = coverLineSweep(held)!!
        assertTrue(cover.restDue(2_000))
        assertEquals(1, followRow(sungRow = 0, lastWordRow = 1, restDue = cover.restDue(3_000), lineCount = 3, maxLines = 2))
    }

    @Test
    fun followRowShowsTheRestWithTheLastWord() {
        // Not due yet: the sung row.
        assertEquals(0, followRow(sungRow = 1, lastWordRow = 2, restDue = false, lineCount = 4, maxLines = 2))
        // Three rows of original, one of translation: the last word's row and the translation.
        assertEquals(2, followRow(sungRow = 2, lastWordRow = 2, restDue = true, lineCount = 4, maxLines = 2))
        // Two and two: the last word's row and the first of the translation.
        assertEquals(1, followRow(sungRow = 1, lastWordRow = 1, restDue = true, lineCount = 4, maxLines = 2))
        // Everything fits.
        assertEquals(0, followRow(sungRow = 0, lastWordRow = 0, restDue = true, lineCount = 2, maxLines = 2))
    }

    @Test
    fun easedScrollGlidesButKeepsTheSungPartInView() {
        // Part of the way there in a frame, most of it in a second; straight there after a jump.
        val frame = easeOffset(previous = 0f, goal = 100f, dtMs = 16)
        assertTrue("one frame: $frame", frame > 0f && frame < 10f)
        assertTrue(easeOffset(0f, 100f, 1_000) > 90f)
        assertEquals(100f, easeOffset(0f, 100f, RESYNC_MS + 1), 0f)
        assertEquals(100f, easeOffset(0f, 100f, -1), 0f)
        assertEquals(50f, easeOffset(50f, 50f, 16), 0f)
        // However far behind, the sung edge stays 10 px clear of either side of 100 px.
        assertEquals(60f, keepInView(offset = 0f, keepX = 150f, contentPx = 300f, viewportPx = 100f), 0.001f)
        assertEquals(140f, keepInView(offset = 200f, keepX = 150f, contentPx = 300f, viewportPx = 100f), 0.001f)
        assertEquals(100f, keepInView(offset = 100f, keepX = 150f, contentPx = 300f, viewportPx = 100f), 0f)
        // And a text that fits doesn't move.
        assertEquals(0f, keepInView(offset = 30f, keepX = 50f, contentPx = 80f, viewportPx = 100f), 0f)
    }

    @Test
    fun steadyClockOnlyGoesBackOnARealJump() {
        // A report a frame behind the clock leaves it be; one ahead moves it on.
        assertEquals(10_016L, steadyClock(clockMs = 10_016, reportedMs = 10_000))
        assertEquals(10_020L, steadyClock(clockMs = 10_000, reportedMs = 10_020))
        // Seeks either way, and a new song, are followed.
        assertEquals(5_000L, steadyClock(clockMs = 10_000, reportedMs = 5_000))
        assertEquals(60_000L, steadyClock(clockMs = 10_000, reportedMs = 60_000))
        assertEquals(0L, steadyClock(clockMs = 10_000, reportedMs = 0))
        // Just within reach either way.
        assertEquals(10_000L, steadyClock(clockMs = 10_000, reportedMs = 10_000 - RESYNC_MS))
        assertEquals(9_699L, steadyClock(clockMs = 10_000, reportedMs = 10_000 - RESYNC_MS - 1))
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
