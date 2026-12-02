package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    fun `a quoted query is exact`() {
        assertEquals("陈奕迅", SongSearch.exactPhrase("\"陈奕迅\""))
        assertEquals("陈奕迅", SongSearch.exactPhrase(" “陈奕迅” "))
        assertEquals("陈奕迅", SongSearch.exactPhrase("「陈奕迅」"))
        assertNull(SongSearch.exactPhrase("陈奕迅"))
        assertNull(SongSearch.exactPhrase("\"陈奕迅"))
    }

    private val songs = listOf(
        Song(id = 1, uri = "", title = "爱情转移", artist = "陈奕迅"),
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
}
