package io.github.linnnnnn42.tagtunesa.ui.player

import android.os.Bundle
import android.os.Looper
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.CommentRepository
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongComment
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class CommentsViewModelTest {
    private lateinit var db: AppDatabase
    private lateinit var viewModel: CommentsViewModel
    private val renumbered = MutableSharedFlow<Map<Long, Long>>(extraBufferCapacity = 1)
    private val savedState = SavedStateHandle()
    private val songs = (1L..2L).map { Song(id = it, uri = "content://$it", title = "song $it") }

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        runBlocking { db.songDao().upsert(songs) }
        viewModel = CommentsViewModel(CommentRepository(db), renumbered, savedState)
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        db.close()
    }

    /** The view model works on the main thread, which is this one, and the database on its own. */
    private fun waitUntil(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!condition()) {
            assertTrue("still waiting: $what", System.nanoTime() < end)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(2)
        }
    }

    private fun list() = (viewModel.comments.value as CommentList.Loaded).comments
    private fun texts() = (viewModel.comments.value as? CommentList.Loaded)?.comments?.map { it.text }
    private fun waitFor(vararg texts: String) = waitUntil("${texts.toList()}, not ${texts()}") { texts() == texts.toList() }
    private fun type(text: String) = viewModel.draftOf(viewModel.song.value!!.id).field.setTextAndPlaceCursorAtEnd(text)
    private fun typed(song: Long) = viewModel.draftOf(song).field.text.toString()
    private fun deleted(): CommentNotice.Deleted? = viewModel.notice.value as? CommentNotice.Deleted
    private fun sql(sql: String) = db.openHelper.writableDatabase.execSQL(sql)

    private fun post(text: String) {
        type(text)
        viewModel.submit(null)
        waitUntil("the input is empty") { viewModel.draftOf(viewModel.song.value!!.id).field.text.isEmpty() }
    }

    @Test
    fun `what is written stays with its song`() {
        assertEquals(CommentList.Loading, viewModel.comments.value)
        viewModel.open(songs[0])
        waitFor()
        post("  one \n")
        waitFor("one")
        type("half")
        viewModel.close()
        waitUntil("nothing is read") { viewModel.comments.value == CommentList.Loading }

        viewModel.open(songs[1])
        waitFor()
        assertEquals("", typed(2))
        post("two")
        waitFor("two")
        viewModel.open(songs[0])
        waitFor("one")
        assertEquals("half", typed(1))
    }

    @Test
    fun `editing leaves the new comment as it is`() {
        viewModel.open(songs[0])
        post("one")
        post("two")
        waitFor("two", "one")
        type("half")
        val draft = viewModel.draftOf(1)
        val one = list()[1]
        draft.edit(one)
        assertEquals("one", typed(1))
        type("ONE")
        viewModel.submit(one.id)
        waitFor("two", "ONE")
        waitUntil("the editing is over") { draft.editing == null }
        assertEquals("half", typed(1))
        // The second tap on "Save".
        viewModel.submit(one.id)
        assertFalse(draft.saving)
        assertEquals("half", typed(1))

        draft.edit(list()[0])
        viewModel.delete(list()[0])
        assertNull("there is nothing to edit any more", draft.editing)
        waitFor("ONE")
    }

    @Test
    fun `deleted ones come back together, until the sheet is closed`() {
        viewModel.open(songs[0])
        listOf("one", "two", "three").forEach(::post)
        waitFor("three", "two", "one")
        list().take(2).forEach(viewModel::delete)
        waitFor("one")
        waitUntil("both can be brought back") { deleted()?.comments?.size == 2 }
        viewModel.undoDelete()
        waitFor("three", "two", "one")
        assertNull(viewModel.notice.value)

        viewModel.delete(list()[0])
        waitUntil("it can be brought back") { deleted()?.comments?.size == 1 }
        viewModel.close()
        assertNull(viewModel.notice.value)
    }

    @Test
    fun `an undo that fails is offered again`() {
        viewModel.open(songs[0])
        listOf("one", "two").forEach(::post)
        waitFor("two", "one")
        list().forEach(viewModel::delete)
        waitUntil("both can be brought back") { deleted()?.comments?.size == 2 }
        sql("CREATE TEMP TRIGGER full BEFORE INSERT ON song_comment BEGIN SELECT RAISE(ABORT, 'full'); END")
        viewModel.undoDelete()
        waitUntil("it failed") { deleted()?.undoFailed == true }
        val first = deleted()!!
        assertEquals(2, first.comments.size)
        viewModel.undoDelete()
        waitUntil("it failed again") { deleted()?.undoFailed == true }
        assertNotSame("the sheet says so again", first, deleted())
        viewModel.forget(first)
        assertEquals("that was the last one's", 2, deleted()?.comments?.size)

        sql("DROP TRIGGER full")
        viewModel.undoDelete()
        waitFor("two", "one")
        assertNull(viewModel.notice.value)
    }

    @Test
    fun `an undo for a song that is gone says so`() {
        viewModel.open(songs[0])
        post("one")
        waitFor("one")
        viewModel.delete(list()[0])
        waitUntil("it can be brought back") { deleted() != null }
        runBlocking { db.songDao().deleteByIds(listOf(1)) }
        viewModel.undoDelete()
        waitUntil("it says so") { viewModel.notice.value == CommentNotice.SongGone }
    }

    @Test
    fun `an undo is finished when the activity ends`() {
        viewModel.open(songs[0])
        post("one")
        waitFor("one")
        viewModel.delete(list()[0])
        waitUntil("it can be brought back") { deleted() != null }
        viewModel.undoDelete()
        viewModel.viewModelScope.cancel()
        waitUntil("it is back") { runBlocking { db.commentDao().observe(1).first() }.size == 1 }
    }

    @Test
    fun `comments that can't be read don't end the app`() {
        sql("ALTER TABLE song_comment RENAME TO elsewhere")
        viewModel.open(songs[0])
        waitUntil("it says so") { viewModel.comments.value == CommentList.Unreadable }
        viewModel.close()
        waitUntil("nothing is read") { viewModel.comments.value == CommentList.Loading }
        sql("ALTER TABLE elsewhere RENAME TO song_comment")
        viewModel.open(songs[0])
        waitFor()
    }

    @Test
    fun `what is being written outlives the app`() {
        fun restarted(): CommentsViewModel {
            val saved = savedState.savedStateProvider().saveState()
            return CommentsViewModel(CommentRepository(db), renumbered, SavedStateHandle.createHandle(saved, Bundle()))
        }
        assertNull("nothing was open", restarted().also { it.viewModelScope.cancel() }.song.value)
        viewModel.open(songs[0])
        post("one")
        waitFor("one")
        type("half")
        val one = list()[0]
        viewModel.draftOf(1).edit(one)
        type("ONE")

        val saved = restarted()
        viewModel.viewModelScope.cancel()
        viewModel = saved
        assertEquals(CommentedSong(1, "song 1"), viewModel.song.value)
        assertEquals("ONE", typed(1))
        viewModel.submit(one.id)
        waitFor("ONE")
        waitUntil("the editing is over") { viewModel.draftOf(1).editing == null }
        assertEquals("half", typed(1))
    }

    @Test
    fun `a text far too long isn't handed to the system`() {
        viewModel.open(songs[0])
        type("a".repeat(1_000_000))
        val saved = savedState.savedStateProvider().saveState()
        val parcel = android.os.Parcel.obtain().also { it.writeBundle(saved) }
        assertTrue("${parcel.dataSize()} bytes", parcel.dataSize() < 10_000)
        parcel.recycle()
    }

    @Test
    fun `a text that is too long, blank or can't be saved stays`() {
        viewModel.open(songs[0])
        waitFor()
        // Two chars each, and one character to the user.
        val longest = "🎵".repeat(CommentsViewModel.MAX_LENGTH)
        type(longest + "a")
        viewModel.submit(null)
        assertEquals(longest + "a", typed(1))
        type("  ")
        viewModel.submit(null)
        assertEquals("  ", typed(1))
        post("$longest ")
        waitFor(longest)

        runBlocking { db.songDao().deleteByIds(listOf(1)) }
        type("late")
        viewModel.submit(null)
        waitUntil("it failed") { viewModel.draftOf(1).failed }
        assertEquals("late", typed(1))
    }

    @Test
    fun `a song under a new id stays open, with what was being written`() {
        viewModel.open(songs[0])
        post("one")
        waitFor("one")
        viewModel.delete(list()[0])
        waitUntil("it can be brought back") { deleted() != null }
        type("half")
        runBlocking {
            db.songDao().upsert(listOf(songs[0].copy(id = 9)))
            db.commentDao().move(1, 9)
            db.songDao().deleteByIds(listOf(1))
        }
        renumbered.tryEmit(mapOf(1L to 9L))
        waitUntil("the song is followed") { viewModel.song.value == CommentedSong(9, "song 1") }
        assertEquals("half", typed(9))
        assertFalse(viewModel.draftOf(9).failed)
        viewModel.undoDelete()
        waitFor("one")
        viewModel.submit(null)
        waitFor("half", "one")
    }
}
