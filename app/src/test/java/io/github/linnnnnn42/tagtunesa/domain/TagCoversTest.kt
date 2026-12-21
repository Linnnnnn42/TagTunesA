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
    fun `drawing several covers is drawing one at a time from the albums not drawn yet`() {
        val random = kotlin.random.Random(42)
        repeat(20) { round ->
            // Albums of a few songs each, some songs without a cover.
            val library = (1L..200L).map { id ->
                song(id, album = random.nextLong(1, 40), cover = if (random.nextInt(5) == 0) null else "c$id")
            }.associateBy { it.id }
            val seed = random.nextLong()
            val drawn = TagCovers.pickSongs(library.keys, library, seed, salt = round.toLong(), limit = 5)
            val oneByOne = ArrayList<Song>()
            repeat(5) {
                TagCovers.pickSongs(library.keys, library, seed, salt = round.toLong(), limit = 1, skipping = oneByOne)
                    .firstOrNull()?.let { oneByOne += it }
            }
            assertEquals(oneByOne, drawn)
        }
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

    @Test
    fun `a preset's chosen cover stays on top, with others from other albums below`() {
        val list = songs.values.toList() + song(61, album = 5)
        val stack = TagCovers.stack(list, topSongId = 5, seed = 3, salt = 9, limit = 4)
        assertEquals(4, stack.size)
        assertEquals(5L, stack.first().id)
        assertTrue(stack.drop(1).none { it.albumId == 5L })
        // The chosen song left the preset (or lost its cover): a drawn one takes the top.
        assertEquals(
            TagCovers.pickSongs(songs.keys, songs, seed = 3, salt = 9, limit = 4),
            TagCovers.stack(songs.values.toList(), topSongId = 999, seed = 3, salt = 9, limit = 4),
        )
    }

    @Test
    fun `the next cover on top comes from another album when there is one`() {
        val current = songs.getValue(1)
        val sameAlbum = listOf(current, song(2, album = 1))
        assertEquals(2L, TagCovers.nextTop(sameAlbum, current, seed = 0, salt = 0)?.id)
        val next = TagCovers.nextTop(songs.values.toList(), current, seed = 0, salt = 0)
        assertNotEquals(current.albumId, next?.albumId)
        assertEquals(null, TagCovers.nextTop(listOf(current), current, seed = 0, salt = 0))
    }
}
