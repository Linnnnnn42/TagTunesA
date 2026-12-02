package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayQueueTest {
    private fun song(id: Long) = Song(id = id, uri = "", title = "s$id")
    private val byId = (1L..4L).associateWith { song(it) }

    @Test
    fun `the queue follows the play order and marks the current song`() {
        val queue = PlayQueue.of(listOf(1L, 2L, 3L, 4L), playOrder = listOf(2, 0, 3, 1), currentIndex = 3, songsById = byId)
        assertEquals(listOf(3L, 1L, 4L, 2L), queue.entries.map { it.song.id })
        assertEquals(listOf(2, 0, 3, 1), queue.entries.map { it.index })
        assertEquals(2, queue.current)
    }

    @Test
    fun `songs gone from the library are left out`() {
        val queue = PlayQueue.of(listOf(1L, 9L, 3L), playOrder = listOf(0, 1, 2), currentIndex = 2, songsById = byId)
        assertEquals(listOf(1L, 3L), queue.entries.map { it.song.id })
        assertEquals(1, queue.current)
    }

    @Test
    fun `a play order that doesn't fit falls back to the queue's order`() {
        val queue = PlayQueue.of(listOf(1L, 2L, 3L), playOrder = listOf(0, 1), currentIndex = 0, songsById = byId)
        assertEquals(listOf(1L, 2L, 3L), queue.entries.map { it.song.id })
        assertEquals(-1, PlayQueue.of(emptyList(), emptyList(), -1, byId).current)
    }
}
