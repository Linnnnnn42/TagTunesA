package io.github.linnnnnn42.tagtunesa.ui.player

import android.os.Bundle
import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Song
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class CommentsViewModelTest {
    private lateinit var db: AppDatabase
    private lateinit var platforms: FakePlatforms
    private lateinit var viewModel: CommentsViewModel
    private val renumbered = MutableSharedFlow<Map<Long, Long>>(extraBufferCapacity = 1)
    private val savedState = SavedStateHandle()
    private val songs = (1L..2L).map { Song(id = it, uri = "content://$it", title = "song $it") }

    /** P has three pages of ten on song 1, and Q one comment. */
    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        runBlocking { db.songDao().upsert(songs) }
        platforms = FakePlatforms(db)
        platforms.install("P", "Q")
        platforms.match(1, "P")
        platforms.match(1, "Q")
        platforms.answers["P"] = { FakePlatforms.page("page $it", 10, isEnd = it == 3) }
        platforms.answers["Q"] = { FakePlatforms.page("q", 1, isEnd = true) }
        viewModel = CommentsViewModel(platforms.source, renumbered, savedState)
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

    private fun keys() = viewModel.comments.value.comments.map { it.key }
    private fun hasItems(count: Int) = waitUntil("$count comments, not ${keys()}") { keys().size == count }
    private fun isAt(progress: PlatformComments.Progress) = waitUntil("$progress") { viewModel.comments.value.progress == progress }

    /** The one after the app was ended in the background. */
    private fun restarted() = CommentsViewModel(
        platforms.source, renumbered, SavedStateHandle.createHandle(savedState.savedStateProvider().saveState(), Bundle()),
    )

    @Test
    fun `a page after the other is loaded once the page is there`() {
        viewModel.open(songs[0])
        isAt(PlatformComments.Progress.Loading)
        assertEquals("nothing is asked yet", emptyList<String>(), platforms.asked)
        viewModel.arrive()
        hasItems(10)
        val first = keys()
        // Held back, or the page may be there before it is asked for a second time.
        val gate = CompletableDeferred<Unit>().also { platforms.gates["P"] = it }
        viewModel.loadMore()
        viewModel.loadMore()
        gate.complete(Unit)
        hasItems(20)
        assertEquals("more come after them", first, keys().take(10))
        assertEquals(listOf("P s1 1", "P s1 2"), platforms.asked)

        viewModel.close()
        assertNull(viewModel.song.value)
        assertEquals(emptyList<String>(), keys())
        viewModel.open(songs[0])
        isAt(PlatformComments.Progress.Loading)
        assertEquals("they wait again", 2, platforms.asked.size)
    }

    @Test
    fun `what failed is asked for again, and another platform can be chosen`() {
        val answer = platforms.answers.remove("P")!!
        viewModel.open(songs[0])
        viewModel.arrive()
        isAt(PlatformComments.Progress.Failed)
        viewModel.choosePlatform("id-Q")
        hasItems(1)
        viewModel.choosePlatform("id-P")
        isAt(PlatformComments.Progress.Failed)
        platforms.answers["P"] = answer
        viewModel.retry()
        hasItems(10)
    }

    @Test
    fun `another song's are loaded at once when the page is there`() {
        platforms.match(2, "Q")
        viewModel.open(songs[0])
        viewModel.arrive()
        hasItems(10)
        viewModel.open(songs[1])
        hasItems(1)
        assertEquals("Q s2 1", platforms.asked.last())

        // The same song under another id stays as it is.
        val before = keys()
        runBlocking { db.songDao().upsert(listOf(songs[1].copy(id = 9))) }
        platforms.match(9, "Q", "s2")
        renumbered.tryEmit(mapOf(2L to 9L))
        waitUntil("the song is followed") { viewModel.song.value == CommentedSong(9, "song 2") }
        repeat(20) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(2)
        }
        assertEquals(before, keys())
        assertEquals(2, platforms.asked.size)
    }

    @Test
    fun `the song that is open outlives the app`() {
        assertNull("nothing was open", restarted().also { it.viewModelScope.cancel() }.song.value)
        viewModel.open(songs[0])
        viewModel.arrive()
        hasItems(10)

        val new = restarted()
        viewModel.viewModelScope.cancel()
        viewModel = new
        assertEquals(CommentedSong(1, "song 1"), viewModel.song.value)
        assertEquals(emptyList<String>(), keys())
        viewModel.arrive()
        hasItems(10)
    }
}
