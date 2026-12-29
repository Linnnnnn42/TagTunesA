package io.github.linnnnnn42.tagtunesa.ui.player

import android.os.Looper
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.plugins.PluginMethod
import io.github.linnnnnn42.tagtunesa.ui.player.FakePlatforms.Companion.comment
import io.github.linnnnnn42.tagtunesa.ui.player.FakePlatforms.Companion.page
import io.github.linnnnnn42.tagtunesa.ui.player.PlatformComments.Progress
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** Which platform is asked for comments, when, and what becomes of the answers. */
@RunWith(AndroidJUnit4::class)
class PlatformCommentsLoaderTest {
    private val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val platforms = FakePlatforms(db)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val loader = PlatformCommentsLoader(scope, platforms.source)
    private val state get() = loader.state.value

    init {
        runBlocking { db.songDao().upsert((1L..2L).map { Song(id = it, uri = "content://$it", title = "Song") }) }
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000
        while (!condition()) {
            assertTrue("still waiting: $what, $state", System.nanoTime() < end)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(1)
        }
    }

    /** What is under way without anybody waiting for it would have come by then. */
    private fun waitAWhile() = repeat(60) {
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(2)
    }

    private fun waitFor(progress: Progress) = waitUntil("$progress") { state.progress == progress }
    private fun texts() = state.comments.map { it.comment.text }

    private fun open(songId: Long = 1) {
        loader.open(songId)
        loader.allow()
    }

    @Test
    fun `nothing is asked before the page is there to stay`() {
        platforms.install("P")
        platforms.match(1, "P")
        platforms.answers["P"] = { page("p", 2, isEnd = true) }
        loader.open(1)
        waitFor(Progress.Loading)
        waitAWhile()
        assertEquals(emptyList<String>(), platforms.asked)
        loader.close()
        assertEquals("let go again", Progress.Unknown, state.progress)

        open()
        waitFor(Progress.End)
        loader.allow()
        waitAWhile()
        assertEquals(listOf("p 1", "p 2"), texts())
        assertEquals("only once", listOf("P s1 1"), platforms.asked)
        loader.close()
        loader.open(1)
        waitFor(Progress.Loading)
        waitAWhile()
        assertEquals("the next time it waits again", 1, platforms.asked.size)
    }

    @Test
    fun `the first platform that can be asked is, and others can be chosen`() {
        platforms.install("mute", methods = setOf(PluginMethod.Search))
        platforms.install("elsewhere", "P", "Q")
        for (platform in listOf("Q", "P", "mute", "gone")) platforms.match(1, platform, "on$platform")
        platforms.answers["P"] = { page(isEnd = true) }
        platforms.answers["Q"] = { page("q", 1, isEnd = true) }
        open()
        waitFor(Progress.End)
        assertEquals("P", state.current?.name)
        assertEquals(listOf("P", "Q"), state.platforms.map { it.name })
        assertTrue("it has none, and stays", state.comments.isEmpty() && !state.hasPart)
        waitAWhile()
        assertEquals(listOf("P onP 1"), platforms.asked)

        loader.choose("id-Q")
        waitUntil("Q's") { texts() == listOf("q 1") }
        // It is switched off meanwhile.
        platforms.state.value = platforms.state.value!!.changed("id-Q") { it.copy(isEnabled = false) }
        waitUntil("P is next") { state.current?.name == "P" && state.progress == Progress.End }
        assertEquals(listOf("P"), state.platforms.map { it.name })
        assertTrue(texts().isEmpty())
    }

    @Test
    fun `without a match it says so, and loads once there is one`() {
        platforms.install("mute", methods = setOf(PluginMethod.Search))
        platforms.match(1, "mute")
        open()
        waitFor(Progress.NoPlugin)
        platforms.install("no search", methods = setOf(PluginMethod.Comments))
        waitAWhile()
        assertEquals("it can't be matched there", Progress.NoPlugin, state.progress)
        platforms.install("P", "R")
        waitFor(Progress.Unmatched)
        assertEquals("it has a match, but none that helps", "P", state.matchOn)
        assertNull(state.current)
        runBlocking { platforms.matches.remove(1, "mute") }
        waitUntil("it has none") { state.matchOn == null }
        assertEquals(Progress.Unmatched, state.progress)
        platforms.answers["P"] = { page("p", 1, isEnd = true) }
        platforms.match(1, "P", "a")
        waitUntil("they come") { texts() == listOf("p 1") }
        platforms.install("Q")
        platforms.match(1, "Q")
        waitUntil("Q can be chosen") { state.platforms.size == 2 }
        platforms.state.value = platforms.state.value!!.ordered(listOf("id-Q"))
        waitUntil("Q is the first") { state.platforms.first().name == "Q" }
        assertEquals("but what is read stays", "P", state.current?.name)
        platforms.match(1, "P", "b")
        waitUntil("the other song's are asked for") { platforms.asked.last() == "P b 1" && state.progress == Progress.End }
        assertEquals(listOf("P a 1", "P b 1"), platforms.asked)
        assertEquals("from the first page again", 2, state.round)
    }

    @Test
    fun `a page that fails is asked for again only by hand`() {
        platforms.install("P", "Q")
        platforms.match(1, "P")
        platforms.match(1, "Q")
        open()
        waitFor(Progress.Failed)
        assertTrue(state.hasPart)
        loader.loadMore()
        waitAWhile()
        assertEquals("P", state.current?.name)
        assertEquals(listOf("P s1 1"), platforms.asked)
        platforms.answers["P"] = { if (it == 1) page("p", 2, isEnd = false) else throw IllegalStateException() }
        loader.retry()
        waitFor(Progress.More)
        assertEquals(listOf("p 1", "p 2"), texts())

        platforms.answers["P"] = { "nonsense" }
        loader.loadMore()
        waitFor(Progress.Failed)
        assertEquals("what is there stays", listOf("p 1", "p 2"), texts())
        platforms.answers["P"] = { page("page $it", 1, isEnd = true) }
        loader.retry()
        waitFor(Progress.End)
        assertEquals(listOf("p 1", "p 2", "page 2 1"), texts())
        loader.loadMore()
        loader.retry()
        waitAWhile()
        assertEquals(listOf(1, 1, 2, 2), platforms.asked.map { it.last().digitToInt() })
        assertEquals(3, state.comments.map { it.key }.toSet().size)
    }

    @Test
    fun `it goes on over pages with nothing new, but not for ever`() {
        platforms.install("P")
        platforms.match(1, "P")
        platforms.answers["P"] = { if (it < 3) page(isEnd = false) else page("p", 2, isEnd = false) }
        open()
        waitFor(Progress.More)
        assertEquals("over the empty ones", 3, platforms.asked.size)
        assertEquals(listOf("p 1", "p 2"), texts())

        // The same page for ever, from now on.
        loader.loadMore()
        waitFor(Progress.Failed)
        waitAWhile()
        assertEquals(3 + PlatformCommentsLoader.MAX_EMPTY_PAGES, platforms.asked.size)
        assertEquals(listOf("p 1", "p 2"), texts())
        platforms.answers["P"] = { page(comment("p 2"), comment("p 2", user = "another"), comment("new"), comment("new"), isEnd = false) }
        loader.retry()
        waitFor(Progress.More)
        assertEquals("only what is new", listOf("p 1", "p 2", "p 2", "new"), texts())
        assertEquals("P s1 9", platforms.asked.last())
    }

    @Test
    fun `an answer that comes too late is dropped`() {
        platforms.install("P", "Q")
        for (song in 1L..2L) for (platform in listOf("P", "Q")) platforms.match(song, platform)
        platforms.answers["P"] = { page("p", 1, isEnd = true) }
        platforms.answers["Q"] = { page("q", 1, isEnd = true) }
        val gate = CompletableDeferred<Unit>()
        platforms.gates["P"] = gate
        open()
        waitUntil("P is asked") { platforms.asked.size == 1 }
        loader.choose("id-Q")
        waitUntil("Q's") { texts() == listOf("q 1") }
        loader.choose("id-P")
        waitUntil("P is asked again") { platforms.asked.size == 3 }
        // Another song, which there is a match for on Q only.
        runBlocking { platforms.matches.remove(2, "P") }
        loader.open(2)
        waitUntil("the other song's") { texts() == listOf("q 1") }
        loader.close()
        gate.complete(Unit)
        waitAWhile()
        assertEquals(PlatformComments(round = state.round), state)
        assertEquals(listOf("P s1 1", "Q s1 1", "P s1 1", "Q s2 1"), platforms.asked)
    }

    @Test
    fun `a failure that comes too late is dropped`() {
        platforms.install("P", "Q")
        platforms.match(1, "P")
        platforms.match(1, "Q")
        platforms.answers["Q"] = { page("q", 1, isEnd = true) }
        val gates = listOf("P", "Q").associateWith { CompletableDeferred<Unit>() }
        platforms.gates += gates
        open()
        waitUntil("P is asked") { platforms.asked.size == 1 }
        // P fails, but this thread, which is the main one, hasn't heard of it when Q is chosen.
        gates.getValue("P").complete(Unit)
        Thread.sleep(200)
        loader.choose("id-Q")
        waitUntil("Q is asked") { platforms.asked.size == 2 }
        waitAWhile()
        assertEquals("P's failure isn't Q's", Progress.Loading, state.progress)
        gates.getValue("Q").complete(Unit)
        waitFor(Progress.End)
        assertEquals(listOf("q 1"), texts())
    }

    @Test
    fun `a song under a new id keeps what was loaded`() {
        platforms.install("P")
        platforms.match(1, "P", "x")
        platforms.match(2, "P", "x")
        platforms.answers["P"] = { page("p", 1, isEnd = false) }
        open()
        waitFor(Progress.More)
        val before = state
        loader.follow(2)
        waitAWhile()
        assertEquals(before, state)
        assertEquals(1, platforms.asked.size)
    }

    @Test
    fun `times that can't be are left out, and those in seconds understood`() {
        platforms.install("P")
        platforms.match(1, "P")
        val times = listOf("1700000000", "1700000000000", "\"1700000000\"", "5", "${FakePlatforms.NOW + 5 * 86_400_000L}", "1700000000000000", "-1")
        platforms.answers["P"] = {
            page(*times.mapIndexed { i, time -> comment("$i", more = ""","createAt":$time,"replies":[${comment("r", more = ""","createAt":1700000000""")}]""") }
                .toTypedArray(), isEnd = true)
        }
        open()
        waitFor(Progress.End)
        val time = 1_700_000_000_000L
        assertEquals(listOf(time, time, time, null, null, null, null), state.comments.map { it.comment.time })
        assertEquals(time, state.comments.first().comment.replies.single().time)
    }

    @Test
    fun `no more are kept than fit`() {
        platforms.install("P")
        platforms.match(1, "P")
        platforms.answers["P"] = { page("page $it", 700, isEnd = false) }
        open()
        waitFor(Progress.More)
        repeat(2) {
            val before = texts().size
            loader.loadMore()
            waitUntil("the next page") { texts().size > before && state.progress != Progress.Loading }
        }
        assertEquals(PlatformCommentsLoader.MAX_HELD, texts().size)
        assertEquals("that is all then", Progress.End, state.progress)
    }
}
