package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TagCoversTest {
    private fun song(id: Long, album: Long? = id, cover: String? = "c$id") =
        Song(id = id, uri = "", title = "s$id", albumId = album, coverPath = cover)

    private val songs = (1L..60L).map { song(it) }.associateBy { it.id }

    @Test
    fun `the same seed and tag draw the same covers, other tags draw others`() {
        val a = TagCovers.pick(songs.keys, songs, seed = 7, salt = 1)
        assertEquals(3, a.size)
        assertEquals(a, TagCovers.pick(songs.keys.reversed(), songs, seed = 7, salt = 1))
        assertNotEquals(a, TagCovers.pick(songs.keys, songs, seed = 7, salt = 2))
        assertNotEquals(a, TagCovers.pick(songs.keys, songs, seed = 8, salt = 1))
    }

    @Test
    fun `skips songs without covers and repeats of an album`() {
        val few = mapOf(
            1L to song(1),
            4L to song(4, cover = null),
            5L to song(5, album = 1), // same album as song 1
        )
        val picked = TagCovers.pick(few.keys, few, seed = 0, salt = 0)
        assertEquals(1, picked.size)
        assertTrue(picked.single() in setOf("c1", "c5"))
        assertEquals(1, TagCovers.pick(songs.keys, songs, seed = 0, salt = 0, limit = 1).size)
    }
}
