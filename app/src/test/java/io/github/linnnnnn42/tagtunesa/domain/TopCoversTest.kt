package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongPlayStats
import org.junit.Assert.assertEquals
import org.junit.Test

class TopCoversTest {
    private fun song(id: Long, album: Long? = id, added: Long = 0, cover: String? = "c$id") =
        Song(id = id, uri = "", title = "s$id", albumId = album, dateAdded = added, coverPath = cover)

    private val songs = listOf(
        song(1, added = 10),
        song(2, added = 20),
        song(3, added = 30),
        song(4, added = 40, cover = null),
        song(5, album = 1, added = 50), // same album as song 1
        song(6, added = 60),
    ).associateBy { it.id }

    @Test
    fun `most played first, then recently played, then recently added`() {
        val stats = mapOf(
            2L to SongPlayStats(2, playCount = 5, lastPlayedAt = 100),
            3L to SongPlayStats(3, playCount = 5, lastPlayedAt = 200),
            1L to SongPlayStats(1, playCount = 1, lastPlayedAt = 300),
        )
        assertEquals(listOf("c3", "c2", "c1"), TopCovers.pick(songs.keys, songs, stats))
        assertEquals(listOf("c6", "c5", "c3"), TopCovers.pick(songs.keys, songs, emptyMap()))
    }

    @Test
    fun `skips songs without covers and repeats of an album`() {
        // 5 shares the album of 1, and 4 has no cover.
        assertEquals(listOf("c5", "c2"), TopCovers.pick(listOf(1L, 2L, 4L, 5L), songs, emptyMap()))
        assertEquals(listOf("c3"), TopCovers.pick(listOf(3L, 99L), songs, emptyMap(), limit = 3))
        assertEquals(listOf("c6"), TopCovers.pick(songs.keys, songs, emptyMap(), limit = 1))
    }
}
