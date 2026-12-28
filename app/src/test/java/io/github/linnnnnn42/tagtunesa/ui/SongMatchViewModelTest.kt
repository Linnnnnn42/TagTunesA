package io.github.linnnnnn42.tagtunesa.ui

import android.os.Looper
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongMatch
import io.github.linnnnnn42.tagtunesa.data.match.MatchGroup
import io.github.linnnnnn42.tagtunesa.data.match.MatchRepository
import io.github.linnnnnn42.tagtunesa.data.match.SongSearch
import io.github.linnnnnn42.tagtunesa.data.match.facts
import io.github.linnnnnn42.tagtunesa.data.match.group
import io.github.linnnnnn42.tagtunesa.domain.Likeness
import io.github.linnnnnn42.tagtunesa.plugins.InstalledPlugin
import io.github.linnnnnn42.tagtunesa.plugins.MusicPlugin
import io.github.linnnnnn42.tagtunesa.plugins.PlatformSong
import io.github.linnnnnn42.tagtunesa.plugins.PluginEngine
import io.github.linnnnnn42.tagtunesa.plugins.PluginException
import io.github.linnnnnn42.tagtunesa.plugins.PluginMethod
import io.github.linnnnnn42.tagtunesa.plugins.PluginScript
import io.github.linnnnnn42.tagtunesa.plugins.PluginsState
import io.github.linnnnnn42.tagtunesa.plugins.SongOnPlatform
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/** The sheet for one song: from the player, and from the page for many. */
@RunWith(AndroidJUnit4::class)
class SongMatchViewModelTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var matches: MatchRepository
    private lateinit var viewModel: SongMatchViewModel
    private val plugins = MutableStateFlow<PluginsState?>(null)
    private val renumbered = MutableSharedFlow<Map<Long, Long>>()
    private val asked = CopyOnWriteArrayList<String>()
    private var error: PluginException.Kind? = null
    private var tag: SongOnPlatform? = null

    private val engine = object : PluginEngine {
        override suspend fun load(script: PluginScript) = """{"platform":"${script.source}","methods":["search"]}"""
        override suspend fun call(script: PluginScript, method: PluginMethod, arguments: String, timeoutMs: Long): String {
            val words = JSONArray(arguments).getString(0)
            asked += "${script.source}: $words"
            error?.let { throw PluginException(it) }
            return """{"data":[{"id":"a","title":"$words","artist":"other"},{"id":"b","title":"Song","artist":"by","duration":200}]}"""
        }
        override fun unload(id: String) = Unit
        override fun close() = Unit
    }

    private suspend fun plugin(platform: String) =
        InstalledPlugin("id-$platform", MusicPlugin.load(engine, PluginScript("x", platform)).info, hash = "1")

    private fun item(id: String) = PlatformSong(id, "Song", "by", "", 200_000, null, null, """{"id":"$id","title":"Song"}""")

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java)
            .allowMainThreadQueries().build()
        plugins.value = PluginsState(listOf(plugin("P"), plugin("Q")))
        matches = MatchRepository(db, plugins = { plugins.value!! })
        val file = File(folder.root, "1.mp3").apply { writeText("") }
        db.songDao().upsert(
            listOf(1L, 2L).map {
                Song(id = it, uri = "content://$it", title = "Song", artist = "by", durationMs = 200_000, dateModified = 7, path = file.path)
            },
        )
        val search = {
            SongSearch({ plugins.value!! }) { id -> MusicPlugin.load(engine, PluginScript(id, plugins.value!!.plugin(id)!!.platform)) }
        }
        viewModel = SongMatchViewModel(matches, { plugins }, renumbered, search, read = { _, _ -> tag })
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        db.close()
    }

    /** The view model works on the main thread, which is this one; the database has threads of its own. */
    private fun <T : Any> waitFor(read: () -> T?): T {
        val end = System.nanoTime() + 10_000_000_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            read()?.let { return it }
            check(System.nanoTime() < end) { "Still waiting: ${viewModel.song.value}, ${viewModel.current.value}" }
            Thread.sleep(1)
        }
    }

    private fun open(condition: (SongToChoose) -> Boolean): SongToChoose = waitFor { viewModel.song.value?.takeIf(condition) }

    private fun waitForClosed() = waitFor { Unit.takeIf { viewModel.song.value == null } }

    private fun lines() = runBlocking { matches.proposals.first() }

    private fun found(): MatchSearch.Found = open { it.search is MatchSearch.Found }.search as MatchSearch.Found

    private fun shown(condition: (SongMatches) -> Boolean): SongMatches = waitFor { viewModel.current.value?.takeIf(condition) }

    private suspend fun platforms(id: Long) = db.matchDao().get(id).map { "${it.platform} ${it.itemId}" }

    @Test
    fun `the playing song is looked for, and what is chosen is its match at once`() = runBlocking {
        viewModel.openDirect(1)
        val found = found()
        assertEquals("the likeliest first", listOf("b", "a"), found.songs.map { it.id })
        assertEquals(listOf("P: Song by"), asked)
        assertEquals("nothing is stored unasked", emptyList<String>(), platforms(1))
        assertEquals(emptyList<String>(), viewModel.platformsOf(1).first())
        viewModel.choose(found.songs.first())
        shown { it.matches.isNotEmpty() }
        open { it.search == MatchSearch.None }
        assertEquals(listOf("P b"), platforms(1))
        assertEquals("for a button", listOf("P"), viewModel.platformsOf(1).first())

        viewModel.close()
        viewModel.openDirect(1)
        open { it.search == MatchSearch.None }
        assertEquals("a matched song isn't looked for", 1, asked.size)
        viewModel.search("P")
        viewModel.choose(found().songs.last())
        open { it.search == MatchSearch.None }
        assertEquals("one for each platform", listOf("P a"), platforms(1))
        viewModel.remove("P")
        assertEquals("it can be looked for again", "P", shown { it.matches.isEmpty() }.more)
    }

    @Test
    fun `what the file says needs no search`() = runBlocking {
        tag = SongOnPlatform("Gone", item("7"))
        viewModel.openDirect(1)
        val shown = shown { it.matches.isNotEmpty() }
        open { it.search == MatchSearch.None }
        assertEquals(listOf("Gone 7"), platforms(1))
        assertEquals(0, asked.size)
        assertTrue("there is no plugin to change it with", !shown.matches.single().canChange)
        assertEquals("P", shown.more)
        viewModel.remove("Gone")
        shown { it.matches.isEmpty() }
        viewModel.openDirect(1)
        found()
        assertEquals("what was taken away doesn't come back", emptyList<String>(), platforms(1))
    }

    @Test
    fun `changing a match under another name of the platform replaces it`() = runBlocking {
        plugins.value = plugins.value!!.copy(aliases = mapOf("P Music" to "P"))
        for (platform in listOf("P Music", "Q", "Gone")) matches.set(1, SongOnPlatform(platform, item("old")))
        viewModel.openDirect(1)
        assertTrue(shown { it.matches.size == 3 }.matches.first { it.match.platform == "P Music" }.canChange)
        viewModel.search("P Music")
        val found = found()
        assertEquals("P", found.platform)
        viewModel.choose(found.songs.first())
        open { it.search == MatchSearch.None }
        assertEquals("the others stay", setOf("P b", "Q old", "Gone old"), platforms(1).toSet())
    }

    @Test
    fun `with other words, a failure and without a plugin`() = runBlocking {
        viewModel.openDirect(1)
        found()
        viewModel.words.setTextAndPlaceCursorAtEnd("Other words")
        error = PluginException.Kind.TimedOut
        viewModel.search()
        assertEquals(MatchSearch.Failed(PluginException.Kind.TimedOut), open { it.search is MatchSearch.Failed }.search)
        assertEquals("P: Other words", asked.last())
        error = null
        plugins.value = PluginsState()
        viewModel.search()
        open { it.search == MatchSearch.NoPlugin }
        Unit
    }

    @Test
    fun `for one of the many it is ticked, and stored with the others`() = runBlocking {
        val sought = matches.sought(1)!!
        matches.propose(sought, "Q", "Song by", listOf(item("x") to Likeness.Possible, item("y") to Likeness.Possible))
        viewModel.openProposal(1)
        assertEquals(listOf("x", "y"), found().songs.map { it.id })
        assertNull(viewModel.song.value?.chosenId)
        viewModel.words.setTextAndPlaceCursorAtEnd("Song live")
        viewModel.search()
        val again = open { (it.search as? MatchSearch.Found)?.words == "Song live" }.search as MatchSearch.Found
        assertEquals("on the same platform", "Q", again.platform)
        viewModel.choose(again.songs.first())
        val line = waitFor { lines().single().takeIf { it.isTicked } }
        assertEquals(MatchGroup.Unsure to "b", line.group to line.itemId)
        assertEquals(emptyList<String>(), platforms(1))
        waitForClosed()

        viewModel.openProposal(1)
        assertEquals("b", open { it.chosenId != null }.chosenId)
        viewModel.reject()
        waitFor { lines().single().takeIf { it.group == MatchGroup.NotFound } }
        Unit
    }

    @Test
    fun `a song that gets another id keeps its sheet`() = runBlocking {
        viewModel.openDirect(1)
        val found = found()
        db.songDao().deleteByIds(listOf(1L))
        renumbered.emit(mapOf(1L to 2L))
        open { it.sought.id == 2L }
        viewModel.choose(found.songs.first())
        open { it.search == MatchSearch.None }
        assertEquals(listOf("P b"), platforms(2))

        db.songDao().deleteByIds(listOf(2L))
        viewModel.search("P")
        viewModel.choose(found().songs.first())
        waitForClosed()
        Unit
    }
}
