package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames.Companion.Automatic
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistSearchTest {
    @Test
    fun `artists are split on slashes, enumeration commas, semicolons and feat`() {
        assertEquals(listOf("周杰伦", "费玉清"), Automatic.split("周杰伦/费玉清"))
        assertEquals(listOf("A", "B", "C"), Automatic.split("A ／ B、C"))
        assertEquals(listOf("A", "B"), Automatic.split("A; B"))
        assertEquals(listOf("Drake", "Rihanna"), Automatic.split("Drake feat. Rihanna"))
        assertEquals(listOf("Drake", "Rihanna"), Automatic.split("Drake (ft. Rihanna)"))
        assertEquals(listOf("A", "B"), Automatic.split("A featuring B"))
        assertEquals(listOf("A", "B"), Automatic.split("A\u0000B"))
    }

    @Test
    fun `names with ampersands, commas or a tight slash stay whole`() {
        assertEquals(listOf("Simon & Garfunkel"), Automatic.split("Simon & Garfunkel"))
        assertEquals(listOf("Earth, Wind & Fire"), Automatic.split("Earth, Wind & Fire"))
        assertEquals(listOf("AC/DC"), Automatic.split("AC/DC"))
        assertEquals(listOf("AC/DC", "王菲"), Automatic.split("AC/DC / 王菲"))
        assertEquals(listOf("Taylor Swift"), Automatic.split("Taylor Swift"))
    }

    @Test
    fun `artists are split on commas`() {
        assertEquals(listOf("Taylor Swift", "Ed Sheeran"), Automatic.split("Taylor Swift, Ed Sheeran"))
        assertEquals(listOf("A", "B", "C"), Automatic.split("A,B ， C"))
        assertEquals(listOf("刘力扬", "Tank吕建忠"), Automatic.split("刘力扬, Tank吕建忠"))
        assertEquals(listOf("刘力扬", "Tank吕建忠"), Automatic.split("刘力扬，Tank吕建忠"))
        assertEquals(listOf("Theo", "Anderson"), Automatic.split("Theo, Anderson"))
        assertEquals(listOf("Simon & Garfunkel", "Sting"), Automatic.split("Simon & Garfunkel, Sting"))
        assertEquals(listOf("A", "B", "C"), Automatic.split("A (feat. B, C)"))
        assertEquals(listOf("A", "B"), Automatic.split("A,, B, "))
    }

    @Test
    fun `a comma within a name does not split it`() {
        val names = listOf(
            "Earth, Wind & Fire", "Crosby, Stills & Nash", "Crosby, Stills, Nash & Young", "Peter, Paul and Mary",
            "Peter, Paul, and Mary", "Tyler, The Creator", "Sammy Davis, Jr.", "Sammy Davis, Jr", "10,000 Maniacs",
        )
        for (name in names) assertEquals(listOf(name), Automatic.split(name))
        assertEquals(listOf("Tyler, The Creator", "王菲"), Automatic.split("Tyler, The Creator / 王菲"))
        assertEquals(listOf("Earth, Wind & Fire", "A", "B"), Automatic.split("Earth, Wind & Fire feat. A, B"))
        assertEquals(listOf("Earth, Wind & Fire", "Sting"), Automatic.split("Earth, Wind & Fire, Sting"))
        assertEquals(listOf("10,000 Maniacs", "Sting"), Automatic.split("10,000 Maniacs, Sting"))
    }

    @Test
    fun `a comma next to a Chinese, Japanese or Korean name always splits`() {
        assertEquals(listOf("周杰伦", "林俊杰", "蔡依林"), Automatic.split("周杰伦, 林俊杰 & 蔡依林"))
        assertEquals(listOf("周杰伦", "The Weeknd"), Automatic.split("周杰伦, The Weeknd"))
        assertEquals(listOf("あいみょん", "ミク"), Automatic.split("あいみょん, ミク"))
        assertEquals(listOf("아이유", "Suga"), Automatic.split("아이유, Suga"))
        assertEquals(listOf("A", "B", "周杰伦", "C"), Automatic.split("A, B, 周杰伦 & C"))
        assertEquals(listOf("周杰伦", "Earth, Wind & Fire"), Automatic.split("周杰伦, Earth, Wind & Fire"))
    }

    private fun assertSplit(text: String, vararg names: String) = assertEquals(text, names.toList(), Automatic.split(text))

    @Test
    fun `an ampersand without spaces separates artists`() {
        assertSplit("Rihanna&Calvin Harris", "Rihanna", "Calvin Harris")
        assertSplit("Daft Punk&Pharrell Williams&Nile Rodgers", "Daft Punk", "Pharrell Williams", "Nile Rodgers")
        assertSplit("Maroon 5&Christina Aguilera", "Maroon 5", "Christina Aguilera")
        assertSplit("のぶなが&ゆうゆ", "のぶなが", "ゆうゆ")
        assertSplit("ctrl+r&Aiobahn&Yunomi", "ctrl+r", "Aiobahn", "Yunomi")
        assertSplit("Rihanna＆Calvin Harris", "Rihanna", "Calvin Harris")
        assertSplit("Rihanna&Drake&rihanna", "Rihanna", "Drake")
    }

    @Test
    fun `an ampersand between one or two capital letters is part of a name`() {
        for (name in listOf("G&G", "C&K", "AB&C", "G＆G")) assertSplit(name, name)
        assertSplit("M&K&齐奕同", "M&K", "齐奕同")
        assertSplit("齐奕同&M&K", "齐奕同", "M&K")
        assertSplit("AK&Mapps", "AK", "Mapps")
        assertSplit("Rihanna (feat. M&K)", "Rihanna", "M&K")
        assertSplit("Rihanna, M&K", "Rihanna", "M&K")
        assertSplit("M&K, Rihanna / G&G", "M&K", "Rihanna", "G&G")
    }

    @Test
    fun `an ampersand with spaces separates only next to a Chinese character`() {
        assertSplit("AZmusic & 小米科技", "AZmusic", "小米科技")
        assertSplit("伍佰 & China Blue", "伍佰", "China Blue")
        assertSplit("伍佰　＆　China Blue", "伍佰", "China Blue")
        assertSplit("𠮷 & Blue", "𠮷", "Blue") // takes two chars
        for (name in listOf(
            "Smith & Thell", "Selena Gomez & The Scene", "Cookie & Choco", "Lo Ta-You & Ram Chiang", "のぶなが & ゆうゆ",
            "아이유 & Suga", "Simon ＆ Garfunkel", "Simon& Garfunkel",
        )) {
            assertSplit(name, name)
        }
    }

    @Test
    fun `each ampersand is told by the names right next to it`() {
        assertSplit("Gson & Abley&Amasi", "Gson & Abley", "Amasi")
        assertSplit("Stendahl&Blood Groove & Kikis", "Stendahl", "Blood Groove & Kikis")
        assertSplit("William Black&Rico & Miella", "William Black", "Rico & Miella")
        assertSplit("Gson & Abley & 周杰伦", "Gson & Abley", "周杰伦")
        assertSplit("周杰伦, Simon & Garfunkel", "周杰伦", "Simon & Garfunkel")
        assertSplit("周杰伦/Simon & Garfunkel", "周杰伦", "Simon & Garfunkel")
    }

    @Test
    fun `an ampersand goes with the other separators`() {
        assertSplit("Rihanna, Drake&Calvin Harris", "Rihanna", "Drake", "Calvin Harris")
        assertSplit("Rihanna, Drake & Calvin Harris", "Rihanna, Drake & Calvin Harris")
        assertSplit("Rihanna, Drake & 周杰伦", "Rihanna", "Drake", "周杰伦")
        assertSplit("Earth, Wind & Fire&Sting", "Earth, Wind & Fire", "Sting")
        assertSplit("Earth, Wind & Fire & 周杰伦", "Earth, Wind & Fire", "周杰伦")
        assertSplit("Tyler, The Creator&Drake", "Tyler, The Creator", "Drake")
        assertSplit("10,000 Maniacs&Sting", "10,000 Maniacs", "Sting")
        assertSplit("AC/DC&Queen", "AC/DC", "Queen")
        assertSplit("Queen&AC/DC", "Queen", "AC/DC")
        assertSplit("Drake (feat. Rihanna&Sting)", "Drake", "Rihanna", "Sting")
    }

    @Test
    fun `an ampersand with nothing on one side stays`() {
        for (name in listOf("&TEAM", "&", "Rihanna&", "周杰伦 &")) assertSplit(name, name)
        assertSplit("Rihanna / &TEAM", "Rihanna", "&TEAM")
    }

    @Test
    fun `repeats and blanks are dropped`() {
        assertEquals(listOf("A", "B"), Automatic.split("A / B / b / a /  "))
        assertEquals(emptyList<String>(), Automatic.split(null))
    }

    @Test
    fun `each name is found in the shown artist line`() {
        val line = "周杰伦/费玉清"
        assertEquals(
            listOf("周杰伦" to 0..2, "费玉清" to 4..6),
            ArtistNames.ranges(line, Automatic.split(line)),
        )
        val commas = "刘力扬, Tank吕建忠，Tyler, The Creator"
        assertEquals(
            listOf("刘力扬" to 0..2, "Tank吕建忠" to 5..11, "Tyler, The Creator" to 13..30),
            ArtistNames.ranges(commas, Automatic.split(commas)),
        )
        val ampersands = "Gson & Abley&Amasi＆M&K & 周杰伦"
        assertEquals(
            listOf("Gson & Abley" to 0..11, "Amasi" to 13..17, "M&K" to 19..21, "周杰伦" to 25..27),
            ArtistNames.ranges(ampersands, Automatic.split(ampersands)),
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
        SongSearch.filter(songs, query, fields.toSet(), ShownArtists.Plain).map { it.id }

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
            SongSearch.filter(duet, SongSearch.quoted(name), setOf(SearchField.Artist), ShownArtists.Plain).isNotEmpty()
        assertEquals(true, found("刘力扬"))
        assertEquals(true, found("Tank吕建忠"))
        assertEquals(true, found("刘力扬, Tank吕建忠"))
        assertEquals(false, found("Tank"))
    }

    @Test
    fun `exact search finds each artist around an ampersand, and the whole line`() {
        val songs = listOf(Song(id = 1, uri = "", title = "t", artist = "Gson & Abley&Amasi"))
        fun found(name: String) =
            SongSearch.filter(songs, SongSearch.quoted(name), setOf(SearchField.Artist), ShownArtists.Plain).isNotEmpty()
        assertEquals(true, found("Gson & Abley"))
        assertEquals(true, found("Amasi"))
        assertEquals(true, found("Gson & Abley&Amasi"))
        assertEquals(false, found("Gson"))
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
