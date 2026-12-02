package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistSearchTest {
    @Test
    fun `artists are split on slashes, enumeration commas, semicolons and feat`() {
        assertEquals(listOf("周杰伦", "费玉清"), ArtistNames.split("周杰伦/费玉清"))
        assertEquals(listOf("A", "B", "C"), ArtistNames.split("A ／ B、C"))
        assertEquals(listOf("A", "B"), ArtistNames.split("A; B"))
        assertEquals(listOf("Drake", "Rihanna"), ArtistNames.split("Drake feat. Rihanna"))
        assertEquals(listOf("Drake", "Rihanna"), ArtistNames.split("Drake (ft. Rihanna)"))
        assertEquals(listOf("A", "B"), ArtistNames.split("A featuring B"))
        assertEquals(listOf("A", "B"), ArtistNames.split("A\u0000B"))
    }

    @Test
    fun `names with ampersands, commas or a tight slash stay whole`() {
        assertEquals(listOf("Simon & Garfunkel"), ArtistNames.split("Simon & Garfunkel"))
        assertEquals(listOf("Earth, Wind & Fire"), ArtistNames.split("Earth, Wind & Fire"))
        assertEquals(listOf("AC/DC"), ArtistNames.split("AC/DC"))
        assertEquals(listOf("AC/DC", "王菲"), ArtistNames.split("AC/DC / 王菲"))
        assertEquals(listOf("Taylor Swift"), ArtistNames.split("Taylor Swift"))
    }

    @Test
    fun `repeats and blanks are dropped`() {
        assertEquals(listOf("A", "B"), ArtistNames.split("A / B / b / a /  "))
        assertEquals(emptyList<String>(), ArtistNames.split(null))
    }

    @Test
    fun `each name is found in the shown artist line`() {
        val line = "周杰伦/费玉清"
        assertEquals(
            listOf("周杰伦" to 0..2, "费玉清" to 4..6),
            ArtistNames.ranges(line, ArtistNames.split(line)),
        )
    }

    @Test
    fun `a query is read as words and quoted phrases`() {
        val exact = { text: String -> SongSearch.Term(text, exact = true) }
        val word = { text: String -> SongSearch.Term(text) }
        assertEquals(listOf(exact("陈奕迅")), SongSearch.terms("\"陈奕迅\""))
        assertEquals(listOf(exact("陈奕迅")), SongSearch.terms(" “陈奕迅” "))
        assertEquals(listOf(exact("陈奕迅")), SongSearch.terms("「陈奕迅」"))
        assertEquals(listOf(word("一起"), word("海")), SongSearch.terms("一起　 海"))
        assertEquals(listOf(exact("love you"), word("爱情")), SongSearch.terms("\"love you\"爱情"))
        assertEquals(listOf(word("陈奕"), word("爱")), SongSearch.terms("\"陈奕 爱"))
        assertEquals(emptyList<SongSearch.Term>(), SongSearch.terms(" \"\" "))
    }

    @Test
    fun `a query is built from picked words, quoting phrases with spaces`() {
        assertEquals("一起 看海 \"love you\"", SongSearch.queryOf(listOf("一起", " 看海", "love you", " ")))
    }

    private val songs = listOf(
        Song(id = 1, uri = "", title = "爱情转移", artist = "陈奕迅", lyricsSearchText = "我们一起去看海 把一个人的温暖转移到另一个人的胸膛"),
        Song(id = 2, uri = "", title = "Ye", artist = "Kanye West"),
        Song(id = 3, uri = "", title = "Love", artist = "Ye/Ty Dolla \$ign", lyricsSearchText = "I love you"),
        Song(id = 4, uri = "", title = "Lovely", artist = "Billie Eilish", lyricsSearchText = "lovely day"),
    )

    private fun ids(query: String, vararg fields: SearchField) =
        SongSearch.filter(songs, query, fields.toSet()).map { it.id }

    @Test
    fun `exact search matches whole artists, titles and lyric words`() {
        assertEquals(listOf(2L, 3L), ids("Ye", SearchField.Artist))
        assertEquals(listOf(3L), ids("\"ye\"", SearchField.Artist))
        assertEquals(listOf(1L), ids("“陈奕迅”", SearchField.Artist))
        assertEquals(listOf(2L), ids("\"Ye\"", SearchField.Title))
        assertEquals(listOf(3L, 4L), ids("love", SearchField.Lyrics))
        assertEquals(listOf(3L), ids("\"love\"", SearchField.Lyrics))
        assertEquals(songs.map { it.id }, ids("\"\"", SearchField.Title))
    }

    @Test
    fun `every word has to be found, each in any field`() {
        assertEquals(listOf(1L), ids("一起 海", SearchField.Lyrics))
        assertEquals(emptyList<Long>(), ids("一起 天空", SearchField.Lyrics))
        assertEquals(listOf(3L), ids("you love", SearchField.Lyrics))
        assertEquals(listOf(3L), ids("\"love you\"", SearchField.Lyrics))
        assertEquals(listOf(1L), ids("\"陈奕迅\" 温暖", SearchField.Artist, SearchField.Lyrics))
        assertEquals(emptyList<Long>(), ids("\"陈奕迅\" 温暖", SearchField.Artist))
    }
}
