package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistsTest {
    private fun song(id: Long, artist: String?) = Song(id = id, uri = "content://$id", title = "Song $id", artist = artist)

    private val songs = listOf(
        song(1, "罗大佑"),
        song(2, "罗大佑/周华健"),
        song(3, "Aimer"),
        song(4, "ＡＩＭＥＲ"),
        song(5, "aimer"),
        song(6, "Aimer"),
        song(7, null),
        song(8, "接个吻，开一枪"),
    )

    private fun ArtistIndex.counts() = artists.associate { it.name to it.songIds.toSet() }

    @Test
    fun `each artist has its songs, however the name is written`() {
        val index = ArtistIndex.of(songs, ArtistNames.Automatic)
        assertEquals(
            mapOf(
                "罗大佑" to setOf(1L, 2L), "周华健" to setOf(2L), "Aimer" to setOf(3L, 4L, 5L, 6L),
                "接个吻" to setOf(8L), "开一枪" to setOf(8L),
            ),
            index.counts(),
        )
        assertEquals(index.counts(), ArtistIndex.of(songs.reversed(), ArtistNames.Automatic).counts())
        assertEquals(setOf(3L, 4L, 5L, 6L), index.songIdsOf(StoredArtist(-1_000, "x", listOf("AIMER")).keys))
        assertEquals(setOf(1L, 2L, 8L), index.songIdsOf(StoredArtist(-1_000, "x", listOf("罗大佑", "开一枪", "Nobody")).keys))
        assertEquals(emptySet<Long>(), index.songIdsOf(StoredArtist(-1_000, "x", listOf("Nobody")).keys))
    }

    @Test
    fun `the user's word on a split counts`() {
        val text = "接个吻，开一枪"
        val names = ArtistNames(listOf(ArtistSplit(text, listOf(text))))
        val index = ArtistIndex.of(songs, names)
        assertEquals(setOf(8L), index.songIdsOf(setOf(TitleText.key(text))))
        assertEquals(emptySet<Long>(), index.songIdsOf(setOf(TitleText.key("开一枪"))))
    }

    @Test
    fun `an exact search for an artist finds the songs counted`() {
        // With quote marks too, in the name and as all of it.
        val quoted = listOf("\"Weird Al\" Yankovic", "“Weird Al” Yankovic", "Weird Al Yankovic", "「A」B", "『』", "\"", "Al", "\"Al\"", "\"!!!\"")
        val songs = songs + quoted.mapIndexed { i, artist -> song(20L + i, artist) }
        val index = ArtistIndex.of(songs, ArtistNames.Automatic)
        assertEquals(setOf(20L, 21L, 22L), index.songIdsOf(setOf(TitleText.key("Weird Al Yankovic"))))
        index.artists.filter { artist -> artist.name.any(Char::isLetter) }.forEach { artist ->
            val found = SongSearch.filter(songs, SongSearch.quotedArtist(artist.name), setOf(SearchField.Artist), ArtistNames.Automatic)
            assertEquals(artist.name, artist.songIds.toSet(), found.map { it.id }.toSet())
        }
    }

    @Test
    fun `a name with nothing but marks is searched for as it is`() {
        assertEquals("\"!!!\"", SongSearch.quotedArtist("!!!"))
        assertEquals("\"\"!!!\"\"", SongSearch.quotedArtist("\"!!!\""))
        assertEquals("\"『』\"", SongSearch.quotedArtist("『』"))
        assertEquals("\"罗大佑\"", SongSearch.quotedArtist("罗大佑"))
    }

    private val live = 10L
    private val luo = ArtistIds.FIRST
    private val aimer = ArtistIds.FIRST - 1
    private val byTag = mapOf(live to setOf(2L, 3L), luo to setOf(1L, 2L), aimer to setOf(3L, 4L, 5L, 6L))
    private val graph = TagGraph(listOf(live), emptyList())

    private fun apply(vararg states: Pair<Long, TagFilterState>) =
        TagFilter.apply(songs, { it.id }, byTag, states.toMap(), graph).map { it.id }

    @Test
    fun `artists and tags work together in a filter`() {
        assertEquals(listOf(1L), apply(luo to TagFilterState.Include, live to TagFilterState.Exclude))
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 6L), apply(luo to TagFilterState.Include, aimer to TagFilterState.Include))
        assertEquals(listOf(2L), apply(luo to TagFilterState.Require, live to TagFilterState.Include))
        assertEquals(emptyList<Long>(), apply(luo to TagFilterState.Require, aimer to TagFilterState.Require))
        assertEquals(listOf(1L, 2L, 7L, 8L), apply(AppTag.AllSongs.id to TagFilterState.Include, aimer to TagFilterState.Exclude))
        // An artist nobody knows any more.
        assertEquals(emptyList<Long>(), apply(ArtistIds.FIRST - 7 to TagFilterState.Include))
    }

    @Test
    fun `an artist makes no song a tagged one`() {
        val untagged = AppTag.Untagged.id
        val withoutArtists = TagFilter.apply(songs, { it.id }, byTag.filterKeys { it == live }, mapOf(untagged to TagFilterState.Include), graph)
        assertEquals(listOf(1L, 4L, 5L, 6L, 7L, 8L), withoutArtists.map { it.id })
        assertEquals(withoutArtists.map { it.id }, apply(untagged to TagFilterState.Include))
        assertEquals(listOf(1L), apply(untagged to TagFilterState.Require, luo to TagFilterState.Include))
        assertTrue(AppTags.contains(AppTag.Untagged, listOf(luo)))
        assertFalse(AppTags.contains(AppTag.Untagged, listOf(luo, live)))
    }

    @Test
    fun `artists go through the same states as the user's tags`() {
        for (state in TagFilterState.entries) {
            assertEquals(AppTags.nextState(live, state), AppTags.nextState(luo, state))
            assertEquals(AppTags.longPressState(live, state), AppTags.longPressState(luo, state))
        }
        assertTrue((AppTag.entries.map { it.id } + live).none(ArtistIds::isArtist))
    }
}
