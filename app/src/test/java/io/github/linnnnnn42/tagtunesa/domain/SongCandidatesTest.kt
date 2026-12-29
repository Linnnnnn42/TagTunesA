package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SongCandidatesTest {
    private fun facts(title: String, artist: String? = "周杰伦", seconds: Int? = 269, album: String? = null, alias: String? = null) =
        SongFacts(title, artist, album, seconds?.let { it * 1000L }, alias)

    private fun likeness(song: SongFacts, found: SongFacts) = SongCandidates.rank(song, listOf(found), ArtistNames.Automatic) { it }.single().second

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
    fun `artists agree however an ampersand between them is written`() {
        val song = facts("Song", artist = "Rihanna&Calvin Harris")
        for (artist in listOf("Rihanna/Calvin Harris", "Calvin Harris, Rihanna", "Rihanna & Calvin Harris", "Rihanna")) {
            assertCertain(song, facts("Song", artist = artist))
            assertCertain(facts("Song", artist = artist), song)
        }
        assertPossible(song, facts("Song", artist = "Rihanna/Drake"))
        for (artist in listOf("Gson/Abley/Amasi", "Gson & Abley & Amasi", "Gson & Abley/Amasi", "Gson & Abley")) {
            assertCertain(facts("Song", artist = "Gson & Abley&Amasi"), facts("Song", artist = artist))
        }
        assertCertain(facts("Song", artist = "G&G"), facts("Song", artist = "G & G"))
        assertCertain(facts("Song (feat. Rihanna&Drake)", artist = "Sting"), facts("Song", artist = "Sting/Drake/Rihanna"))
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
        val ranked = SongCandidates.rank(song, found, ArtistNames.Automatic) { it }
        assertEquals(listOf(4, 2, 3), ranked.filter { it.second == Likeness.Certain }.map { found.indexOf(it.first) })
        assertEquals(listOf(1, 5), ranked.filter { it.second == Likeness.Possible }.map { found.indexOf(it.first) }.sorted())
        assertEquals(found[0], ranked.last().first)
    }

    /** The [found] ones as they are ranked, by their places in the list; all are possible ones. */
    private fun order(song: SongFacts, vararg found: SongFacts): List<Int> {
        val ranked = SongCandidates.rank(song, found.toList(), ArtistNames.Automatic) { it }
        assertEquals(setOf(Likeness.Possible), ranked.map { it.second }.toSet())
        return ranked.map { (facts, _) -> found.indexOfFirst { it === facts } }
    }

    @Test
    fun `of the possible ones those of the same length come first`() {
        val song = facts("秒针", artist = "阿梨粤", seconds = 178, album = "秒针")
        assertEquals(
            listOf(1, 2, 0, 3, 4),
            order(
                song,
                facts("秒针", artist = "阿梨粤", seconds = 108),
                facts("秒针 (DJ R7版)", artist = "阿梨粤, R7", seconds = 178),
                facts("秒针 (网友自制版)", artist = "阿梨粤", seconds = 178),
                facts("秒针 (网友改编)", artist = "阿梨粤, R7", seconds = 168),
                facts("秒针 (复古版片段)", artist = "阿梨粤", seconds = 42),
            ),
        )
    }

    @Test
    fun `a length that isn't known comes after a near one and before one that is off`() {
        val song = facts("晴天", seconds = 269)
        val off = facts("晴天", seconds = 276)
        val unknown = facts("晴天 (Live)", seconds = null)
        val near = facts("晴天 (Live)", seconds = 275)
        val same = facts("晴天 (Live)", artist = "周杰", seconds = 271)
        assertEquals(listOf(3, 2, 1, 0), order(song, off, unknown, near, same))
        // The library's isn't known: only the names tell.
        assertEquals(listOf(2, 0, 1), order(facts("晴天", seconds = null), facts("晴天 (Live)"), facts("晴天 (Live)", seconds = 1), off))
    }

    @Test
    fun `what is alike otherwise is ordered by the length, and then as the platform has it`() {
        val song = facts("晴天", seconds = 269)
        fun live(seconds: Int?) = facts("晴天 (Live)", seconds = seconds)
        assertEquals(listOf(1, 0, 2), order(song, live(271), live(269), live(267)))
        assertEquals(listOf(1, 2, 0), order(song, live(400), live(280), live(258)))
        assertEquals(listOf(0, 1), order(song, live(null), live(null)))
        // Within a step the names go first.
        assertEquals(listOf(1, 0), order(song, facts("晴天 (Live)", artist = "周杰", seconds = 269), live(271)))
    }

    @Test
    fun `a backing track doesn't come first for being as long as the song`() {
        val song = facts("晴天", seconds = 269)
        val original = facts("晴天", seconds = 276)
        for (title in listOf("晴天 (伴奏)", "晴天 (Instrumental)", "晴天 (纯音乐)")) {
            val backing = facts(title, seconds = 269)
            assertEquals(title, listOf(1, 0), order(song, backing, original))
            assertEquals(title, listOf(1, 0), order(song, facts(title, seconds = null), original))
            assertEquals("$title is in the library", listOf(1, 0), order(backing, facts("晴天", seconds = 269), facts(title, seconds = 276)))
        }
        // Both are sung by nobody, whatever it is called.
        assertEquals(listOf(1, 0), order(facts("晴天 (伴奏)"), original, facts("晴天 (纯音乐)")))
    }

    @Test
    fun `the order of the certain and of the others isn't by length`() {
        val certain = listOf(facts("晴天", seconds = 271), facts("晴天", seconds = 269))
        val others = listOf(facts("雨天", seconds = 100), facts("雨天", seconds = 270), facts("雨天", artist = "别人", seconds = 269))
        val possible = facts("晴天 (Live)")
        val ranked = SongCandidates.rank(facts("晴天"), others + possible + certain, ArtistNames.Automatic) { it }
        assertEquals(certain + possible + listOf(others[1], others[0], others[2]), ranked.map { it.first })
    }

    @Test
    fun `the title and its first artist are searched for`() {
        assertEquals("千里之外 周杰伦", SongCandidates.words(facts("千里之外", artist = "周杰伦/费玉清"), ArtistNames.Automatic))
        assertEquals("Song Rihanna", SongCandidates.words(facts("Song", artist = "Rihanna&Calvin Harris"), ArtistNames.Automatic))
        assertEquals("Song Gson & Abley", SongCandidates.words(facts("Song", artist = "Gson & Abley&Amasi"), ArtistNames.Automatic))
        assertEquals("Song A", SongCandidates.words(facts("Song (feat. B)", artist = "A"), ArtistNames.Automatic))
        assertEquals("晴天 (Live) 周杰伦", SongCandidates.words(facts("晴天 (Live)"), ArtistNames.Automatic))
        assertEquals("01 晴天", SongCandidates.words(facts("01 晴天", artist = "未知歌手"), ArtistNames.Automatic))
    }

    @Test
    fun `titles are the same whatever the version`() {
        assertTrue(SongCandidates.haveSameTitle("晴天", "晴天 (Live)"))
        assertTrue(SongCandidates.haveSameTitle("Song (feat. B)", "song"))
        assertFalse(SongCandidates.haveSameTitle("晴天", "雨天"))
    }
}
