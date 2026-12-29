package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistMatchingTest {
    private fun song(id: Long, title: String, artist: String? = "周杰伦", seconds: Int = 269) =
        LibrarySong(id, "/music/$id.mp3", title, artist, null, seconds * 1000L)

    private fun item(id: String, title: String, artist: String = "周杰伦", seconds: Int? = 269) =
        PlaylistSong(id, title, artist, "", seconds?.let { it * 1000L }, null)

    private fun find(
        library: List<LibrarySong>,
        item: PlaylistSong,
        matched: Map<String, List<Long>> = emptyMap(),
        known: KnownItem? = null,
        names: ArtistNames = ArtistNames.Automatic,
    ): Finding = PlaylistMatching(library, matched, names).find(
        listOf(item), listOfNotNull(known).associateBy { it.itemId }, library.associateBy { it.id },
    ).getValue(item.id)

    private fun Finding.found() = (this as Finding.Found).song.id
    private fun Finding.unsure() = (this as Finding.Unsure).candidates.map { it.id }

    @Test
    fun `the id on the platform goes before all names`() {
        val library = listOf(song(1, "晴天"), song(2, "something else", "nobody", 10))
        assertEquals(2L, find(library, item("a", "晴天"), matched = mapOf("a" to listOf(2L))).found())
        // One the library doesn't have (any more) says nothing.
        assertEquals(1L, find(library, item("a", "晴天"), matched = mapOf("a" to listOf(9L))).found())
        // Of two copies with the same id, the one that is more alike
        assertEquals(1L, find(library, item("a", "晴天"), matched = mapOf("a" to listOf(2L, 1L))).found())
    }

    @Test
    fun `without an id, title, artist and length have to agree`() {
        val library = listOf(song(1, "晴天"), song(2, "晴天 (Live)", seconds = 300), song(3, "稻香", seconds = 223))
        assertEquals(1L, find(library, item("a", "晴天")).found())
        assertEquals(listOf(2L, 1L), find(library, item("a", "晴天", seconds = 301)).unsure())
        assertEquals(Finding.Missing(), find(library, item("a", "夜曲")))
        assertEquals(Finding.Missing(), find(library, item("a", "晴天", artist = "别人", seconds = 100)))
        assertEquals(Finding.Missing(), find(emptyList(), item("a", "晴天")))
    }

    @Test
    fun `a missing length alone makes a song unsure, and is told apart`() {
        val library = listOf(song(1, "晴天"), song(2, "晴天 (Live)", seconds = 300))
        val finding = find(library, item("a", "晴天", seconds = null)) as Finding.Unsure
        assertTrue(finding.onlyLacksLength)
        assertEquals(1L, finding.candidates.first().id)
        assertFalse((find(library, item("a", "晴天", artist = "周杰伦的朋友", seconds = null)) as Finding.Unsure).onlyLacksLength)
    }

    @Test
    fun `what the user said of an artist's name counts`() {
        val library = listOf(song(1, "Tom & Ann Lee - Rain", artist = "Tom & Ann Lee"))
        val item = item("a", "Rain", artist = "Ann Lee")
        assertEquals(Finding.Missing(), find(library, item))
        val names = ArtistNames(listOf(ArtistSplit("Tom & Ann Lee", listOf("Tom", "Ann Lee"))))
        assertEquals(listOf(1L), find(library, item, names = names).unsure())
    }

    @Test
    fun `a file without tags is offered when it is as long`() {
        val library = listOf(song(1, "周杰伦 - 晴天", artist = null), song(2, "周杰伦 - 晴天", artist = null, seconds = 100))
        assertEquals(listOf(1L), find(library, item("a", "晴天")).unsure())
        // Far too many have a word in common.
        assertEquals(Finding.Missing(), find(library, item("a", "晴天", seconds = null)))
    }

    @Test
    fun `what is one song for sure isn't offered for another`() {
        val library = listOf(song(1, "晴天"), song(2, "晴天 (Live)", seconds = 300))
        val found = PlaylistMatching(library, emptyMap(), ArtistNames.Automatic).find(listOf(item("a", "晴天"), item("b", "晴天", seconds = 290)))
        assertEquals(1L, found.getValue("a").found())
        assertEquals(listOf(2L), found.getValue("b").unsure())
        val alone = PlaylistMatching(library.take(1), emptyMap(), ArtistNames.Automatic).find(listOf(item("a", "晴天"), item("b", "晴天", seconds = 290)))
        assertEquals(Finding.Missing(), alone.getValue("b"))
    }

    @Test
    fun `no more candidates are offered than can be looked through`() {
        val library = (1L..9L).map { song(it, "晴天", seconds = 300 + 10 * it.toInt()) }
        assertEquals(PlaylistMatching.MAX_CANDIDATES, find(library, item("a", "晴天")).unsure().size)
    }

    @Test
    fun `what the user said is kept`() {
        val library = listOf(song(1, "晴天"), song(2, "晴天 (Live)", seconds = 300))
        assertEquals("their choice", 2L, find(library, item("a", "晴天"), known = KnownItem("a", 2, ImportedState.Placed)).found())
        val rejected = KnownItem("a", null, ImportedState.Rejected)
        assertTrue((find(library, item("a", "晴天", seconds = 290), known = rejected) as Finding.Unsure).isRejected)
        assertEquals("but this can only be it", 1L, find(library, item("a", "晴天"), known = rejected).found())
        val takenOff = KnownItem("a", null, ImportedState.TakenOff)
        assertEquals("downloaded again", 1L, find(library, item("a", "晴天"), known = takenOff).found())
        assertEquals("it isn't asked", Finding.TakenOff, find(library, item("a", "晴天", seconds = 290), known = takenOff))
        // Its song was deleted, and another copy is here.
        assertEquals(1L, find(library, item("a", "晴天"), known = KnownItem("a", 7, ImportedState.Placed)).found())
    }

    @Test
    fun `a song that waits for its file stays what it is, unless it is here`() {
        val library = listOf(song(1, "晴天"))
        assertEquals(Finding.Missing(-5), find(library, item("a", "晴天", seconds = 290), known = KnownItem("a", -5, ImportedState.Placed)))
        assertEquals(1L, find(library, item("a", "晴天"), known = KnownItem("a", -5, ImportedState.Placed)).found())
        assertEquals(Finding.Missing(-5), find(library, item("a", "晴天"), known = KnownItem("a", -5, ImportedState.TakenOff)))
    }
}
