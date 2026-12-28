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
    fun `artists are split on commas`() {
        assertEquals(listOf("Taylor Swift", "Ed Sheeran"), ArtistNames.split("Taylor Swift, Ed Sheeran"))
        assertEquals(listOf("A", "B", "C"), ArtistNames.split("A,B ， C"))
        assertEquals(listOf("刘力扬", "Tank吕建忠"), ArtistNames.split("刘力扬, Tank吕建忠"))
        assertEquals(listOf("刘力扬", "Tank吕建忠"), ArtistNames.split("刘力扬，Tank吕建忠"))
        assertEquals(listOf("Theo", "Anderson"), ArtistNames.split("Theo, Anderson"))
        assertEquals(listOf("Simon & Garfunkel", "Sting"), ArtistNames.split("Simon & Garfunkel, Sting"))
        assertEquals(listOf("A", "B", "C"), ArtistNames.split("A (feat. B, C)"))
        assertEquals(listOf("A", "B"), ArtistNames.split("A,, B, "))
    }

    @Test
    fun `a comma within a name does not split it`() {
        val names = listOf(
            "Earth, Wind & Fire", "Crosby, Stills & Nash", "Crosby, Stills, Nash & Young", "Peter, Paul and Mary",
            "Peter, Paul, and Mary", "Tyler, The Creator", "Sammy Davis, Jr.", "Sammy Davis, Jr", "10,000 Maniacs",
        )
        for (name in names) assertEquals(listOf(name), ArtistNames.split(name))
        assertEquals(listOf("Tyler, The Creator", "王菲"), ArtistNames.split("Tyler, The Creator / 王菲"))
        assertEquals(listOf("Earth, Wind & Fire", "A", "B"), ArtistNames.split("Earth, Wind & Fire feat. A, B"))
        assertEquals(listOf("Earth, Wind & Fire", "Sting"), ArtistNames.split("Earth, Wind & Fire, Sting"))
        assertEquals(listOf("10,000 Maniacs", "Sting"), ArtistNames.split("10,000 Maniacs, Sting"))
    }

    @Test
    fun `a comma next to a Chinese, Japanese or Korean name always splits`() {
        assertEquals(listOf("周杰伦", "林俊杰 & 蔡依林"), ArtistNames.split("周杰伦, 林俊杰 & 蔡依林"))
        assertEquals(listOf("周杰伦", "The Weeknd"), ArtistNames.split("周杰伦, The Weeknd"))
        assertEquals(listOf("あいみょん", "ミク"), ArtistNames.split("あいみょん, ミク"))
        assertEquals(listOf("아이유", "Suga"), ArtistNames.split("아이유, Suga"))
        // The "&" belongs to the names on its own side of the Chinese one.
        assertEquals(listOf("A", "B", "周杰伦 & C"), ArtistNames.split("A, B, 周杰伦 & C"))
        assertEquals(listOf("周杰伦", "Earth, Wind & Fire"), ArtistNames.split("周杰伦, Earth, Wind & Fire"))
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
        val commas = "刘力扬, Tank吕建忠，Tyler, The Creator"
        assertEquals(
            listOf("刘力扬" to 0..2, "Tank吕建忠" to 5..11, "Tyler, The Creator" to 13..30),
            ArtistNames.ranges(commas, ArtistNames.split(commas)),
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
    fun `exact search finds each artist of a comma list, and the whole line`() {
        val duet = listOf(Song(id = 1, uri = "", title = "t", artist = "刘力扬, Tank吕建忠"))
        fun found(name: String) =
            SongSearch.filter(duet, SongSearch.quoted(name), setOf(SearchField.Artist)).isNotEmpty()
        assertEquals(true, found("刘力扬"))
        assertEquals(true, found("Tank吕建忠"))
        assertEquals(true, found("刘力扬, Tank吕建忠"))
        assertEquals(false, found("Tank"))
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
