package io.github.linnnnnn42.tagtunesa.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongComment
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CommentRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var comments: CommentRepository
    private var now = 1_000L

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        comments = CommentRepository(db, now = { now })
        db.songDao().upsert((1L..2L).map { Song(id = it, uri = "content://$it", title = "song $it") })
    }

    @After
    fun tearDown() = db.close()

    private suspend fun on(song: Long): List<SongComment> = comments.ofSong(song).first()

    @Test
    fun `the newest is first, and editing changes neither its time nor its place`() = runBlocking {
        assertTrue(comments.add(1, "first"))
        now = 2_000
        assertTrue(comments.add(1, "second"))
        assertTrue(comments.add(2, "elsewhere"))
        assertEquals(listOf("second" to 2_000L, "first" to 1_000L), on(1).map { it.text to it.createdAt })
        assertEquals("no two have the same time", listOf(2_001L), on(2).map { it.createdAt })

        assertTrue(comments.edit(on(1).last().id, "first,\nedited"))
        assertEquals(listOf("second" to 2_000L, "first,\nedited" to 1_000L), on(1).map { it.text to it.createdAt })
    }

    @Test
    fun `a deleted one comes back where it was`() = runBlocking {
        listOf("a", "b", "c").forEach {
            comments.add(1, it)
            now++
        }
        val before = on(1)
        val deleted = before.drop(1)
        deleted.forEach { comments.delete(it.id) }
        assertEquals(before.take(1), on(1))
        assertFalse(comments.edit(deleted[0].id, "gone"))

        assertTrue(comments.restore(deleted))
        assertEquals(before, on(1))
        assertTrue("one that is back already doesn't come twice", comments.restore(deleted))
        assertEquals(before, on(1))
    }

    @Test
    fun `a song that is gone takes its comments along and gets no new ones`() = runBlocking {
        comments.add(1, "a")
        comments.add(2, "b")
        val deleted = on(1) + on(2)
        db.songDao().deleteByIds(listOf(1))
        assertEquals(emptyList<SongComment>(), on(1))
        assertFalse(comments.add(1, "late"))

        comments.delete(deleted[1].id)
        assertFalse(comments.restore(deleted))
        assertEquals("the other one is back", listOf("b"), on(2).map { it.text })
    }
}
