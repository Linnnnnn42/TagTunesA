package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ShownArtistsTest {
    private fun song(id: Long, artist: String?, artists: String? = null, title: String = "Song $id") =
        Song(id = id, uri = "content://$id", title = title, artist = artist, artists = artists, durationMs = 200_000)

    private fun shown(vararg artists: List<String>, names: ArtistNames = ArtistNames.Automatic) =
        ShownArtists(names, artists.mapIndexed { i, all -> StoredArtist(ArtistIds.FIRST - i, all.first(), all) })

    private val luo = shown(listOf("罗大佑", "Lo Ta-You", "Luo Da You"))

    private fun ShownArtists.line(artist: String?, artists: String? = null) = line(song(1, artist, artists))

    @Test
    fun `only the name itself is replaced, what is between the artists stays`() {
        assertEquals("罗大佑", luo.line("Lo Ta-You"))
        assertEquals("罗大佑/张艾嘉", luo.line("Lo Ta-You/张艾嘉"))
        assertEquals("张艾嘉 ;  罗大佑", luo.line("张艾嘉 ;  lo ta you"))
        assertEquals("A feat. 罗大佑", luo.line("A feat. Luo Da You"))
        assertEquals("A (feat. 罗大佑)", luo.line("A (feat. Luo Da You)"))
        assertEquals("A (feat. 罗大佑 & 张艾嘉)", luo.line("A (feat. Lo Ta-You & 张艾嘉)"))
        assertEquals("罗大佑", luo.line("ＬＯ ＴＡ－ＹＯＵ"))
        // Whole names alone: a part of another one is somebody else.
        for (other in listOf("Lo Ta-You Band", "Lo Ta-You & Friends", "Polo Ta-You", "张艾嘉", "")) assertEquals(other, luo.line(other))
        assertEquals(null, luo.line(null))
        assertEquals("a name in brackets is one name", "罗大佑 (Lo Ta-You)", luo.line("罗大佑 (Lo Ta-You)"))
    }

    @Test
    fun `an artist that would be there twice is there once`() {
        assertEquals("罗大佑", luo.line("罗大佑/Lo Ta-You"))
        assertEquals("罗大佑/张艾嘉", luo.line("罗大佑/Lo Ta-You/张艾嘉"))
        assertEquals("罗大佑/张艾嘉", luo.line("罗大佑/张艾嘉/Lo Ta-You"))
        assertEquals("罗大佑", luo.line("罗大佑 (feat. Lo Ta-You)"))
        assertEquals("罗大佑 (feat. 张艾嘉)", luo.line("罗大佑 (feat. Lo Ta-You/张艾嘉)"))
        // The brackets stay for whoever is left in them, and go with the last one.
        assertEquals("罗大佑", luo.line("罗大佑 (feat. Lo Ta-You/Luo Da You)"))
        assertEquals("罗大佑 (feat. 张艾嘉)", luo.line("罗大佑 (feat. Lo Ta-You/Luo Da You/张艾嘉)"))
        assertEquals("罗大佑 (feat. 张艾嘉)", luo.line("罗大佑 (feat. Lo Ta-You/张艾嘉/Luo Da You)"))
        assertEquals("罗大佑 (feat. 张艾嘉)", luo.line("罗大佑 (feat. 张艾嘉/Lo Ta-You/Luo Da You)"))
        assertEquals("罗大佑/张艾嘉", luo.line("罗大佑 (feat. Lo Ta-You/Luo Da You)/张艾嘉"))
        assertEquals("others are left as they are", "张艾嘉/张艾嘉/罗大佑", luo.line("张艾嘉/张艾嘉/Lo Ta-You"))
    }

    @Test
    fun `an alias that is a part of another name leaves that alone`() {
        val key = shown(listOf("VISUAL ARTS", "Key"))
        assertEquals("Keyakizaka46/VISUAL ARTS", key.line("Keyakizaka46/Key"))
        assertEquals("Alicia Keys", key.line("Alicia Keys"))
        // With the file's own list of artists the line may have them any way.
        assertEquals("Keyakizaka46 with VISUAL ARTS", key.line("Keyakizaka46 with Key", "Keyakizaka46 / Key"))
        assertEquals("Keyakizaka46 with VISUAL ARTS", key.line("Keyakizaka46 with Key", "Key / Keyakizaka46"))
        assertEquals("Key of Life", key.line("Key of Life", "Key of Life / Someone"))
        assertEquals("the list doesn't name it", "Key/B", key.line("Key/B", "Key & Co / B"))
    }

    @Test
    fun `the user's word on a split counts`() {
        val names = ArtistNames(listOf(ArtistSplit("VISUAL ARTS / Key", listOf("VISUAL ARTS / Key"))))
        val artists = shown(listOf("Key", "Kii"), listOf("VA", "VISUAL ARTS / Key"), names = names)
        assertEquals("Lia&VA", artists.line("Lia&VISUAL ARTS / Key"))
        assertEquals("Key", artists.line("Kii"))
    }

    @Test
    fun `the links are where the names are shown`() {
        fun links(artist: String, artists: String? = null): List<Pair<String, String>> {
            val song = song(1, artist, artists)
            val line = luo.line(song)!!
            return luo.links(song).map { (name, range) -> name to line.substring(range) }
        }
        assertEquals(listOf("A" to "A", "罗大佑" to "罗大佑", "张艾嘉" to "张艾嘉"), links("A/Lo Ta-You/张艾嘉"))
        assertEquals(listOf("罗大佑" to "罗大佑", "B" to "B"), links("Lo Ta-You and B", "Lo Ta-You / B"))
        assertEquals(listOf("Ann" to "Ann", "Bob" to "Bob"), links("Ann/Bob"))
        assertEquals(listOf("罗大佑" to "罗大佑"), links("罗大佑/Lo Ta-You"))
    }

    @Test
    fun `without several names nothing is worked out`() {
        val song = song(1, "Lo Ta-You/张艾嘉")
        val single = shown(listOf("Lo Ta-You"))
        assertTrue(single.isPlain)
        assertTrue(single.changedLines(listOf(song)).isEmpty())
        assertEquals("Lo Ta-You/张艾嘉", single.line(song))
        assertEquals(ArtistNames.Automatic.links(song), single.links(song))
        assertEquals(ShownArtists.Plain, single)
    }

    private val songs = listOf(
        song(1, "罗大佑", title = "童年"),
        song(2, "Lo Ta-You/张艾嘉", title = "童年"),
        song(3, "Luo Da You", title = "Home"),
        song(4, "Lo Ta-You Band", title = "童年"),
        song(5, null),
        song(6, "B"),
    )

    @Test
    fun `any of the names finds the songs of all`() {
        fun found(query: String) = SongSearch.filter(songs, query, setOf(SearchField.Artist), luo).map { it.id }
        for (name in listOf("罗大佑", "Lo Ta-You", "luo da you")) {
            assertEquals(name, listOf(1L, 2L, 3L), found(SongSearch.quotedArtist(name)))
        }
        assertEquals(listOf(1L, 2L, 3L), found("罗大"))
        assertEquals("what other songs have is still found", listOf(1L, 2L, 3L, 4L), found("Ta-You"))
        assertEquals("the line as shown", listOf(2L), found("\"罗大佑/张艾嘉\""))
        assertEquals("the line as it is in the file", listOf(2L), found("\"Lo Ta-You/张艾嘉\""))
        assertEquals(listOf(2L), found("\"张艾嘉\" 罗大佑"))
    }

    @Test
    fun `sorting goes by what is shown`() {
        val pair = shown(listOf("Zed", "Alias"))
        val songs = listOf(song(1, "Alias"), song(2, "Mia"), song(3, "Zed"), song(4, null))
        fun order(artists: ShownArtists) = SongSearch.sort(songs, SortOrder.Artist, locale = Locale.ENGLISH, artists = artists).map { it.id }
        assertEquals(listOf(2L, 1L, 3L, 4L), order(pair))
        assertEquals(listOf(1L, 2L, 3L, 4L), order(ShownArtists.Plain))
        assertEquals(mapOf(1L to "Zed"), pair.changedLines(songs))
    }

    @Test
    fun `the names are one artist to the duplicate finder`() {
        fun groups(artists: ShownArtists) = Duplicates.find(songs, artists).map { it.ids }
        assertEquals(listOf(setOf(1L, 2L)), groups(luo).distinct())
        assertFalse(groups(ShownArtists.Plain).any { 1L in it })
    }

    @Test
    fun `names in brackets hint at another name`() {
        fun hints(names: List<String>, vararg library: String): Set<String> {
            val keys = ArtistHints.of(names, library.toList())
            return library.filterTo(LinkedHashSet()) { TitleText.key(it) in keys }
        }
        val all = setOf("罗大佑 (Lo Ta-You)", "Lo Ta-You")
        assertEquals(all, hints(listOf("罗大佑"), "罗大佑", "罗大佑 (Lo Ta-You)", "Lo Ta-You", "Lo Ta-You Band", "B"))
        assertEquals(setOf("罗大佑", "罗大佑（Lo Ta-You）"), hints(listOf("Lo Ta-You"), "罗大佑", "罗大佑（Lo Ta-You）", "Lo Ta-You"))
        assertEquals("from its own name", setOf("罗大佑", "Lo Ta-You"), hints(listOf("罗大佑 (Lo Ta-You)"), "罗大佑", "Lo Ta-You"))
        // A label that several have behind their names is none of them.
        val label = arrayOf("上松範康(Elements Garden)", "藤田淳平(Elements Garden)", "Elements Garden", "上松範康")
        assertEquals(emptySet<String>(), hints(listOf("Elements Garden"), *label))
        assertEquals(setOf("上松範康(Elements Garden)"), hints(listOf("上松範康"), *label))
    }
}
