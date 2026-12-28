package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SongCandidatesTest {
    private fun facts(title: String, artist: String? = "周杰伦", seconds: Int? = 269, album: String? = null, alias: String? = null) =
        SongFacts(title, artist, album, seconds?.let { it * 1000L }, alias)

    private fun likeness(song: SongFacts, found: SongFacts) = SongCandidates.rank(song, listOf(found)) { it }.single().second

    private fun assertCertain(song: SongFacts, found: SongFacts) = assertEquals("$found", Likeness.Certain, likeness(song, found))
    private fun assertPossible(song: SongFacts, found: SongFacts) = assertEquals("$found", Likeness.Possible, likeness(song, found))
    private fun assertOther(song: SongFacts, found: SongFacts) = assertEquals("$found", Likeness.Other, likeness(song, found))

    @Test
    fun `only when title, artist, length and version agree is it certain`() {
        val song = facts("晴天")
        assertCertain(song, facts("晴天"))
        assertCertain(song, facts("晴天", seconds = 271, album = "叶惠美"))
        assertPossible(song, facts("晴天", seconds = 275))
        assertPossible(song, facts("晴天", seconds = null))
        assertPossible(song, facts("晴天", artist = "刘瑞琦"))
        assertOther(song, facts("晴天", artist = "刘瑞琦", seconds = 200))
        assertOther(song, facts("雨天"))
    }

    @Test
    fun `lengths are apart exactly where that keeps a song from being certain`() {
        for (seconds in 260..280) {
            val isApart = SongCandidates.areLengthsApart(269_000, seconds * 1000L)
            assertEquals("$seconds", if (isApart) Likeness.Possible else Likeness.Certain, likeness(facts("晴天", seconds = 269), facts("晴天", seconds = seconds)))
        }
        assertFalse(SongCandidates.areLengthsApart(269_000, null))
        assertFalse(SongCandidates.areLengthsApart(0, 269_000))
    }

    @Test
    fun `another version is never certain, wherever it says so`() {
        val song = facts("晴天")
        for (found in listOf(
            facts("晴天 (Live)"), facts("晴天", alias = "现场版"), facts("晴天", album = "2004 无与伦比演唱会"),
            facts("晴天(伴奏)"), facts("晴天 (DJ版)"), facts("晴天", alias = "(cover: 周杰伦)"),
            facts("晴天", alias = "八音盒版"), facts("晴天", alias = "（八音盒版）"),
        )) {
            assertPossible(song, found)
        }
        assertCertain(facts("晴天 (Live)"), facts("晴天（live）"))
        assertPossible(facts("晴天 (Live)"), facts("晴天"))
    }

    @Test
    fun `artists agree however several of them are written`() {
        val duet = facts("千里之外", artist = "周杰伦/费玉清")
        assertCertain(duet, facts("千里之外", artist = "周杰伦、费玉清"))
        assertCertain(duet, facts("千里之外", artist = "费玉清 & 周杰伦"))
        assertCertain(duet, facts("千里之外", artist = "周杰伦"))
        assertCertain(facts("Song (feat. B)", artist = "A"), facts("Song", artist = "A, B"))
        assertCertain(facts("Song", artist = "A"), facts("Song ft. B", artist = "A"))
        // An "&" is part of many names.
        assertPossible(facts("The Boxer", artist = "Simon"), facts("The Boxer", artist = "Simon & Garfunkel"))
        assertPossible(duet, facts("千里之外", artist = "周杰伦/别人"))
    }

    @Test
    fun `without an artist nothing is certain`() {
        assertPossible(facts("晴天", artist = "<unknown>"), facts("晴天"))
        assertPossible(facts("晴天"), facts("晴天", artist = ""))
        assertPossible(facts("周杰伦 - 晴天", artist = null, seconds = 100), facts("晴天"))
    }

    @Test
    fun `the likeliest come first, and otherwise the platform's order stays`() {
        val song = facts("晴天", album = "叶惠美")
        val found = listOf(
            facts("雨天"), facts("晴天 (Live)", seconds = 300), facts("晴天", seconds = 270), facts("晴天", seconds = 268),
            facts("晴天", album = "叶惠美"), facts("晴天", artist = "别人"),
        )
        val ranked = SongCandidates.rank(song, found) { it }
        assertEquals(listOf(4, 2, 3), ranked.filter { it.second == Likeness.Certain }.map { found.indexOf(it.first) })
        assertEquals(listOf(1, 5), ranked.filter { it.second == Likeness.Possible }.map { found.indexOf(it.first) }.sorted())
        assertEquals(found[0], ranked.last().first)
    }

    @Test
    fun `the title and its first artist are searched for`() {
        assertEquals("千里之外 周杰伦", SongCandidates.words(facts("千里之外", artist = "周杰伦/费玉清")))
        assertEquals("Song A", SongCandidates.words(facts("Song (feat. B)", artist = "A")))
        assertEquals("晴天 (Live) 周杰伦", SongCandidates.words(facts("晴天 (Live)")))
        assertEquals("01 晴天", SongCandidates.words(facts("01 晴天", artist = "未知歌手")))
    }

    @Test
    fun `titles are the same whatever the version`() {
        assertTrue(SongCandidates.haveSameTitle("晴天", "晴天 (Live)"))
        assertTrue(SongCandidates.haveSameTitle("Song (feat. B)", "song"))
        assertFalse(SongCandidates.haveSameTitle("晴天", "雨天"))
    }
}
