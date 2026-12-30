package io.github.linnnnnn42.tagtunesa.ui

import android.app.Application
import android.os.Looper
import android.os.Parcel
import androidx.compose.runtime.saveable.SaverScope
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.AiField
import io.github.linnnnnn42.tagtunesa.data.ai.FakeDeepSeek
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.data.db.TagParent
import io.github.linnnnnn42.tagtunesa.data.writeSettings
import io.github.linnnnnn42.tagtunesa.domain.AiScope
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.LoneSong
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.ui.screens.AiScopeSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.Serializable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Which songs a choice on the assistant's page comes to, and what a run asks about. Without an API key nothing is sent. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class AiScopeSongsTest {
    private val server = FakeDeepSeek()
    private val container = AppContainer(ApplicationProvider.getApplicationContext<Application>(), server.client)
    private val songs = (1L..8L).map { id ->
        val artist = if (id % 2 == 0L) "Zard" else "Beyond"
        Song(id = id, uri = "content://$id", title = "Song $id", artist = artist, path = "/m/$id.mp3", inMusicDir = true)
    }
    private lateinit var viewModel: AiViewModel
    private var chinese = 0L
    private var cantonese = 0L
    private var live = 0L

    // 1, 2: Chinese; 3, 4: Cantonese, under Chinese; 4, 5: Live; 6 to 8: none.
    @Before
    fun setUp() {
        runBlocking {
            container.database.songDao().upsert(songs)
            val tags = container.database.tagDao()
            chinese = tags.insertTag(Tag(name = "Chinese"))
            cantonese = tags.insertTag(Tag(name = "Cantonese"))
            live = tags.insertTag(Tag(name = "Live"))
            tags.insertTagEdge(TagParent(chinese, cantonese))
            container.tags.setTagOnSongs(chinese, listOf(1L, 2L), attached = true)
            container.tags.setTagOnSongs(cantonese, listOf(3L, 4L), attached = true)
            container.tags.setTagOnSongs(live, listOf(4L, 5L), attached = true)
        }
        viewModel = AiViewModel(container, flowOf(songs))
        waitFor("the library") {
            viewModel.songs.value.size == songs.size && viewModel.tags.value.size == 3 && viewModel.tagsBySong.value.size == 5 &&
                viewModel.songIdsByTag.value.size == 3 && cantonese in viewModel.graph.value.children(chinese)
        }
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        container.appScope.cancel()
        container.database.close()
        server.close()
    }

    private fun waitFor(what: String, done: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000L
        while (!done()) {
            check(System.nanoTime() < end) { "Not done in time: $what" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(2)
        }
    }

    private fun ask(scope: AiScope, loneSong: Song? = null, tags: Set<Long>? = null): AiAsked {
        val asked = viewModel.viewModelScope.async(Dispatchers.Default) {
            viewModel.scopeSongs.asked(flowOf(AiRequest(scope, loneSong, tags))).first()
        }
        waitFor("the songs") { asked.isCompleted }
        return runBlocking { asked.await() }
    }

    private fun scope(vararg states: Pair<Long, TagFilterState>) = AiScope(states.toMap())

    private val AiAsked.ids get() = songs.map { it.id }

    /** What the last run was to ask about: without a key all of it fails. */
    private fun run(request: AiRequest): AiSongRun {
        viewModel.start(request)
        waitFor("the run") { viewModel.songRun.value.total > 0 && !viewModel.songRun.value.running }
        assertEquals(0, server.requests.size)
        return viewModel.songRun.value
    }

    @Test
    fun `the chips choose songs as in the Mix tab`() {
        assertEquals(listOf(6L, 7L, 8L), ask(AiScope.Untagged).ids)
        assertEquals(songs.map { it.id }, ask(AiScope.AllSongs).ids)
        assertEquals(listOf(1L, 2L, 3L), ask(scope(chinese to TagFilterState.Include, live to TagFilterState.Exclude)).ids)
        assertEquals(listOf(4L), ask(scope(chinese to TagFilterState.Require, live to TagFilterState.Require)).ids)
        assertEquals(
            listOf(1L, 2L, 3L, 4L, 6L, 7L, 8L),
            ask(scope(chinese to TagFilterState.Include, AppTag.Untagged.id to TagFilterState.Include)).ids,
        )
    }

    @Test
    fun `it says why there is nothing to ask`() {
        assertEquals(AiNothingToAsk.NothingChosen, ask(AiScope()).nothing)
        assertEquals(AiNothingToAsk.NothingChosen, ask(scope(live to TagFilterState.Exclude)).nothing)
        assertEquals("a deleted tag has no chip", AiNothingToAsk.NothingChosen, ask(scope(999L to TagFilterState.Include)).nothing)
        assertEquals(AiNothingToAsk.NoSongs, ask(scope(live to TagFilterState.Require, chinese to TagFilterState.Require, cantonese to TagFilterState.Exclude)).nothing)
        assertEquals("nothing plays any more", AiNothingToAsk.NoSongs, ask(AiScope(lone = LoneSong.Playing)).nothing)
        assertEquals(AiNothingToAsk.NoTags, ask(AiScope.AllSongs, tags = emptySet()).nothing)
        assertEquals(AiNothingToAsk.AllTagged, ask(scope(cantonese to TagFilterState.Include), tags = setOf(chinese)).nothing)
        assertEquals(null, ask(AiScope.AllSongs).nothing)
    }

    @Test
    fun `songs hidden from Tagi are counted, and all of them are nothing to ask`() {
        runBlocking { container.tags.setTagOnSongs(AppTag.HiddenFromTagi.id, listOf(1L, 6L, 7L), attached = true) }
        waitFor("the hidden songs") { viewModel.disclosure.value.skips(7L, setOf(AiField.Title)) }
        val untagged = ask(AiScope.Untagged)
        assertEquals(listOf(3, 2, 1), listOf(untagged.songs.size, untagged.hidden, untagged.toCheck))
        // Of the songs without Live, 1, 6 and 7 are hidden.
        val all = ask(AiScope.AllSongs, tags = setOf(live))
        assertEquals(listOf(8, 3, 3), listOf(all.songs.size, all.hidden, all.toCheck))
        assertEquals(AiNothingToAsk.AllHidden, ask(AiScope(lone = LoneSong.This), songs[0]).nothing)
    }

    @Test
    fun `a song alone is all that is asked about`() {
        assertEquals(listOf(3L), ask(AiScope(lone = LoneSong.Playing), songs[2]).ids)
        val run = run(AiRequest(AiScope(lone = LoneSong.Playing), songs[2]))
        assertEquals(listOf(3L), run.failed.map { it.id })
        assertEquals(emptyList<Long>(), run.targets)
    }

    @Test
    fun `ticked tags are looked for within the scope, among songs that don't have them`() {
        val scope = scope(chinese to TagFilterState.Include, AppTag.Untagged.id to TagFilterState.Include)
        val asked = ask(scope, tags = setOf(cantonese, live))
        assertEquals(7, asked.songs.size)
        // 4 has both.
        assertEquals(6, asked.toCheck)

        val run = run(AiRequest(scope, tags = setOf(cantonese, live)))
        assertEquals(listOf(1L, 2L, 3L, 6L, 7L, 8L), run.failed.map { it.id })
        assertEquals(listOf(cantonese, live), run.targets)
    }

    @Test
    fun `an artist in the scope is stored nowhere and leaves the Mix filter alone`() {
        val zard = AiScope().movedArtist("Zard", long = false)
        assertEquals(listOf(2L, 4L, 6L, 8L), ask(zard).ids)
        val withoutLive = zard.moved(live, long = true).moved(AiScope.artistId(0), long = false)
        assertEquals("both required", listOf(4L), ask(withoutLive).ids)
        val others = AiScope.AllSongs.movedArtist("Beyond", long = false).movedArtist("Beyond", long = false).movedArtist("Beyond", long = false)
        assertEquals("excluded", listOf(2L, 4L, 6L, 8L), ask(others).ids)
        assertEquals("one no song has any more", AiNothingToAsk.NoSongs, ask(AiScope().movedArtist("Queen", long = false)).nothing)

        runBlocking {
            assertEquals(emptyList<Any>(), container.artists.stored.first())
            val table = container.tags.tagTable.first()
            assertEquals(emptyMap<Long, TagFilterState>(), table.artistStates)
            assertEquals(setOf(TagFilterState.Neutral), table.appStates.values.toSet())
        }
    }

    @Test
    fun `an artist with two names has the songs of both, once and with one state`() {
        val alias = AiScope().movedArtist("Beyond", long = false)
        val both = AiScope().movedArtist("Zard", long = false).movedArtist("Beyond", long = true).movedArtist("Beyond", long = false)
        assertEquals("apart, one is chosen and the other excluded", listOf(2L, 4L, 6L, 8L), ask(both).ids)
        // Those who look go on looking while the names are put together and taken apart.
        var latest: AiAsked? = null
        viewModel.viewModelScope.launch { viewModel.scopeSongs.asked(flowOf(AiRequest(alias))).collect { latest = it } }
        waitFor("the songs of one") { latest?.ids == listOf(1L, 3L, 5L, 7L) }

        runBlocking(Dispatchers.Default) { container.artists.putUnder("Zard", listOf("Beyond")) }
        waitFor("the songs of both") { latest?.ids == songs.map { it.id } }
        assertEquals("the parent's state counts", songs.map { it.id }, ask(both).ids)
        val run = run(AiRequest(both))
        assertEquals("each is asked about once", songs.map { it.id }, run.failed.map { it.id })
        assertEquals("Tagi gets what the file has", setOf("Beyond", "Zard"), run.failed.map { it.artist }.toSet())

        runBlocking(Dispatchers.Default) { container.artists.takeOut("Beyond") }
        waitFor("the songs of one again") { latest?.ids == listOf(1L, 3L, 5L, 7L) }
    }

    @Test
    fun `a quick double tap starts one run`() {
        val totals = mutableSetOf<Int>()
        viewModel.viewModelScope.launch(Dispatchers.Unconfined) { viewModel.songRun.collect { totals += it.total } }
        viewModel.start(AiRequest(AiScope.AllSongs))
        viewModel.start(AiRequest(AiScope.Untagged))
        waitFor("the run") { viewModel.songRun.value.total > 0 }
        letStartsThrough()
        assertEquals("only the second", setOf(0, 3), totals)
    }

    @Test
    fun `a tap while a run goes on sends nothing more`() {
        val answered = CountDownLatch(1)
        writeSettings { container.settings.setAiApiKey("test") }
        try {
            waitFor("the key") { viewModel.settings.value.apiKey == "test" }
            server.answer = { request ->
                answered.await(15, TimeUnit.SECONDS)
                val answers = request.songs.map { JSONObject().put("id", it.getInt("id")).put("tags", JSONArray().put("Live")) }
                JSONObject().put("songs", JSONArray(answers))
            }
            val request = AiRequest(AiScope.Untagged)
            viewModel.start(request)
            waitFor("the request") { server.requests.size == 1 }
            viewModel.start(request)
            letStartsThrough()
            answered.countDown()
            waitFor("the answer") { !viewModel.songRun.value.running }
            assertEquals(3, viewModel.songRun.value.suggestions.size)
            assertEquals(1, server.requests.size)
        } finally {
            answered.countDown()
            writeSettings { container.settings.setAiApiKey("") }
        }
    }

    @Test
    fun `what is about to start can be stopped, and gives way to another run`() {
        val request = AiRequest(AiScope.AllSongs)
        for (stop in listOf(viewModel::clearSongs, viewModel::cancelSongs)) {
            viewModel.start(request)
            stop()
            letStartsThrough()
            assertEquals(AiSongRun(), viewModel.songRun.value)
        }
        viewModel.start(request)
        viewModel.suggestForSongs(songs.take(1))
        letStartsThrough()
        assertEquals(1, viewModel.songRun.value.total)
    }

    /** Gives a start that wasn't stopped the time to begin its run: the same work is done twice after it. */
    private fun letStartsThrough() = repeat(2) { ask(AiScope.AllSongs) }

    @Test
    fun `the scope is kept when the app is closed in the background`() {
        val filter = AiScope.Untagged.moved(live, long = true).movedArtist("Zard", long = false)
        for (scope in listOf(filter, AiScope(lone = LoneSong.Playing), AiScope())) {
            val saved = with(AiScopeSaver) { SaverScope { true }.save(scope) } as Serializable
            val parcel = Parcel.obtain()
            parcel.writeSerializable(saved)
            parcel.setDataPosition(0)
            @Suppress("DEPRECATION")
            val restored = parcel.readSerializable()!!
            parcel.recycle()
            assertEquals(scope, AiScopeSaver.restore(restored))
        }
    }

    @Test
    fun `an artist that is in a filter too is the same one, with the scope's own state`() {
        val stored = runBlocking(Dispatchers.Default) { container.artists.idOf("Beyond") }
        runBlocking { container.tags.setFilterState(stored, TagFilterState.Exclude) }
        // The first artist of the scope has the id that Beyond is stored with.
        val zard = AiScope().movedArtist("Zard", long = false)
        assertEquals(setOf(stored), zard.states.keys)
        assertEquals(listOf(2L, 4L, 6L, 8L), ask(zard).ids)
        assertEquals(songs.map { it.id }, ask(zard.movedArtist("BEYOND", long = false)).ids)
        assertEquals(mapOf(stored to TagFilterState.Exclude), runBlocking { container.tags.tagTable.first() }.artistStates)
    }
}
