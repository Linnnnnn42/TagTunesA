package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SongMatchingTest {
    private fun song(
        id: Long,
        path: String,
        size: Long = 1000 + id,
        title: String = path.substringAfterLast('/').substringBeforeLast('.'),
        artist: String? = "Artist",
        durationMs: Long = 200_000,
        album: String? = null,
    ) = SongTraits(id, "/storage/$path", size, title, artist, durationMs, album)

    private fun match(songs: List<SongTraits>, others: List<SongTraits>) = SongMatcher.match(songs, others).also { found ->
        found.forEach { (id, other) ->
            assertTrue("what is found is what may be", other in SongMatcher.mayBe(songs, others).getValue(id))
        }
    }

    @Test
    fun `a song may be another by all that could match them, but not by less`() {
        val songs = listOf(
            song(1, "emulated/0/Music/a.mp3", size = 70, title = "Rain"),
            song(2, "emulated/0/Music/z.mp3", title = "Sea", artist = "Other"),
        )
        val others = listOf(
            song(11, "1234-ABCD/Music/A.mp3", size = 5, title = "New"),
            song(12, "emulated/0/X/a.mp3", size = 70, title = "New"),
            song(13, "emulated/0/X/rain.flac", title = "RAIN", durationMs = 200_900),
            song(14, "emulated/0/X/b.mp3", title = "Rain"),
            // Another version, other artists, another length, another file of the same name.
            song(15, "emulated/0/X/c.mp3", title = "Rain (Live)"),
            song(16, "emulated/0/X/d.mp3", title = "Rain", artist = "Other"),
            song(17, "emulated/0/X/e.mp3", title = "Rain", durationMs = 240_000),
            song(18, "emulated/0/Y/a.mp3", size = 71, title = "Sea"),
        )
        assertEquals(mapOf(1L to setOf(11L, 12L, 13L, 14L)), SongMatcher.mayBe(songs, others))
        assertEquals(emptyMap<Long, Set<Long>>(), SongMatcher.mayBe(emptyList(), others))
    }

    @Test
    fun `places on shared storage are told apart from the phone`() {
        mapOf(
            "/storage/emulated/0/Music/a.mp3" to StoragePath(null, "Music/a.mp3"),
            "/storage/emulated/0" to StoragePath(null, ""),
            "/storage/1234-ABCD/Music" to StoragePath("1234-ABCD", "Music"),
            "/storage/1234-ABCD" to StoragePath("1234-ABCD", ""),
        ).forEach { (absolute, place) ->
            assertEquals(place, StoragePath.of(absolute))
            assertEquals(absolute, place.absolute())
        }
        assertEquals("/storage/emulated/10/Music", StoragePath(null, "Music").absolute("/storage/emulated/10"))
    }

    @Test
    fun `by the path, also on another volume and with new tags in the file`() {
        val old = listOf(song(1, "emulated/0/Music/a.mp3"), song(2, "1234-ABCD/Music/b.mp3"))
        val new = listOf(
            song(11, "9999-FFFF/music/A.mp3", size = 5, title = "New", artist = "Other", durationMs = 200_400),
            song(12, "emulated/0/Music/b.mp3"),
        )
        assertEquals(mapOf(1L to 11L, 2L to 12L), match(old, new))
    }

    @Test
    fun `not by the path alone when another song lies there now`() {
        val old = listOf(song(1, "emulated/0/Music/01.mp3", title = "Rain"))
        assertEquals(emptyMap<Long, Long>(), match(old, listOf(song(11, "emulated/0/Music/01.mp3", title = "Sea", durationMs = 90_000))))
    }

    @Test
    fun `by name and size, then by title, artist and length`() {
        val old = listOf(
            song(1, "emulated/0/Music/a.mp3", size = 70, title = "Old title"),
            song(2, "emulated/0/Music/b.mp3", size = 80, title = "Sea"),
            song(3, "emulated/0/Music/c.mp3", size = 90, title = "Wind"),
        )
        val new = listOf(
            song(11, "emulated/0/Download/a.mp3", size = 70, title = "New title"),
            song(12, "emulated/0/Download/02 sea.flac", size = 81, title = "SEA", durationMs = 200_900),
            // Another recording.
            song(13, "emulated/0/Download/wind.flac", size = 91, title = "Wind", durationMs = 203_000),
        )
        assertEquals(mapOf(1L to 11L, 2L to 12L), match(old, new))
    }

    @Test
    fun `a title without an artist or a length says too little`() {
        val old = listOf(
            song(1, "emulated/0/Music/a.mp3", title = "Intro", artist = null),
            song(2, "emulated/0/Music/b.mp3", title = "Outro", durationMs = 0),
        )
        val new = listOf(
            song(11, "emulated/0/New/x.mp3", title = "Intro", artist = null),
            song(12, "emulated/0/New/y.mp3", title = "Outro", durationMs = 0),
        )
        assertEquals(emptyMap<Long, Long>(), match(old, new))
    }

    @Test
    fun `the title doesn't take one version for another, whether the title or the album tells it`() {
        val old = listOf(song(1, "emulated/0/Music/a.mp3", title = "Rain", album = "EP"))
        fun other(title: String, album: String?) = listOf(song(11, "emulated/0/New/x.flac", title = title, album = album))
        assertEquals(mapOf(1L to 11L), match(old, other("Rain", "EP")))
        assertEquals("another album is no other version", mapOf(1L to 11L), match(old, other("Rain", "Best of")))
        assertEquals(mapOf(1L to 11L), match(old, other("Rain", null)))
        assertEquals(emptyMap<Long, Long>(), match(old, other("Rain", "EP (Instrumental)")))
        assertEquals("nor the other way round", emptyMap<Long, Long>(), match(other("Rain", "EP (Instrumental)"), old))
        val moved = song(12, "emulated/0/Music/a.mp3", title = "Rain", album = "EP (Instrumental)")
        assertEquals("the file itself may have got another album", mapOf(1L to 12L), match(old, listOf(moved)))
    }

    @Test
    fun `none is taken when several fit alike`() {
        val old = listOf(song(1, "emulated/0/Music/a.mp3", size = 70))
        val new = listOf(song(11, "emulated/0/X/a.mp3", size = 70), song(12, "emulated/0/Y/a.mp3", size = 70))
        assertEquals(emptyMap<Long, Long>(), match(old, new))
        assertEquals("nor when one could be either", emptyMap<Long, Long>(), match(new, old))
        assertEquals("the same folder stands out", mapOf(1L to 12L), match(old, new.dropLast(1) + new.last().copy(path = "/storage/emulated/0/Z/Music/a.mp3")))
    }

    @Test
    fun `copies go to a copy each`() {
        val old = listOf(song(1, "emulated/0/Music/a.mp3", size = 70), song(2, "emulated/0/Backup/a.mp3", size = 70))
        // One is where it was; the other can only be the one left.
        val new = listOf(song(11, "emulated/0/Elsewhere/a.mp3", size = 70), song(12, "emulated/0/Music/a.mp3", size = 70))
        assertEquals(mapOf(1L to 12L, 2L to 11L), match(old, new))
        assertEquals("only one is there", mapOf(1L to 12L), match(old, new.drop(1)))
    }

    @Test
    fun `the same path on both volumes`() {
        val old = listOf(song(1, "emulated/0/Music/a.mp3", size = 70), song(2, "1234-ABCD/Music/a.mp3", size = 70))
        val new = listOf(song(11, "1234-ABCD/Music/a.mp3", size = 70), song(12, "emulated/0/Music/a.mp3", size = 70))
        assertEquals(mapOf(1L to 12L, 2L to 11L), match(old, new))
    }
}
