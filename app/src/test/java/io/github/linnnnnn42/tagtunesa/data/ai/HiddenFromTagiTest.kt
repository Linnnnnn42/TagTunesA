package io.github.linnnnnn42.tagtunesa.data.ai

import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.AiField
import io.github.linnnnnn42.tagtunesa.data.AiSettings
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.data.library.WaitingSongs
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.LibraryOp
import io.github.linnnnnn42.tagtunesa.domain.PlanIssue
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.playback.PlaybackState
import io.github.linnnnnn42.tagtunesa.ui.AiEditState
import io.github.linnnnnn42.tagtunesa.ui.AiViewModel
import io.github.linnnnnn42.tagtunesa.ui.MixSuggestViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/**
 * What really leaves the phone about songs with the app's tag "Hidden from Tagi", for everything
 * Tagi does: the real app down to the network, with a server on this computer at the other end.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class HiddenFromTagiTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val server = FakeDeepSeek()
    private val container = AppContainer(app, server.client)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val cover = File(app.cacheDir, "cover.png")
    private var calm = 0L
    private var rock = 0L

    /** Every song's information is a word of its own, so that any of it can be found in a request. */
    private fun song(id: Long) = Song(
        id = id,
        uri = "content://$id",
        title = "title${id}x",
        artist = "artist${id}x",
        artists = "artist${id}x",
        album = "album${id}x",
        lyricsSearchText = "lyrics${id}x",
        coverPath = cover.path,
    )

    private val songs = (1L..25L).map(::song)

    @Before
    fun setUp() = runBlocking {
        cover.outputStream().use { Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        container.settings.setAiApiKey("test")
        container.settings.setAiSongFields(AiField.entries.toSet())
        container.settings.setAiLibraryFields(AiSettings.DEFAULT_LIBRARY_FIELDS)
        container.settings.setAiHiddenFields(emptySet())
        container.settings.setAiAutoSuggest(true)
        container.settings.setAiAutoSuggestUntaggedOnly(false)
        container.database.songDao().upsert(songs)
        val tags = container.database.tagDao()
        calm = tags.insertTag(Tag(name = "Calm"))
        rock = tags.insertTag(Tag(name = "Rock"))
        // Enough songs that no example is left out for lack of room.
        container.tags.setTagOnSongs(rock, listOf(1L, 2L, 3L), attached = true)
        Unit
    }

    @After
    fun tearDown() {
        scope.cancel()
        container.appScope.cancel()
        runBlocking {
            container.settings.setAiApiKey("")
            container.settings.setAiHiddenFields(emptySet())
            container.settings.setAiAutoSuggestUntaggedOnly(true)
        }
        container.database.close()
        server.close()
    }

    private suspend fun hide(vararg ids: Long, hidden: Boolean = true) {
        container.tags.setTagOnSongs(AppTag.HiddenFromTagi.id, ids.toList(), hidden)
    }

    /** Lets the app work until [done]; time passes for it at [speed] times the real one. */
    private fun await(what: String, speed: Int = 10, done: () -> Boolean) {
        val end = System.nanoTime() + 30_000_000_000
        while (!done()) {
            check(System.nanoTime() < end) { "Waited for nothing: $what" }
            Thread.sleep(5)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(5L * speed))
        }
    }

    /** Lets [ms] pass for the app. */
    private fun pass(ms: Long) = repeat(10) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms / 10))
        Thread.sleep(20)
    }

    private fun sent(): String = server.requests.joinToString("\n") { it.raw }

    /** Which of the pieces of information about a song are in what was sent. */
    private fun told(id: Long, text: String = sent()): Set<AiField> = buildSet {
        if ("title${id}x" in text) add(AiField.Title)
        if ("artist${id}x" in text) add(AiField.Artist)
        if ("album${id}x" in text) add(AiField.Album)
        if ("lyrics${id}x" in text) add(AiField.Lyrics)
    }

    private fun assertTagUnmentioned() {
        val text = sent()
        assertTrue(text.isNotEmpty())
        assertFalse(AppTag.HiddenFromTagi.key in text)
        assertFalse("hidden from tagi" in text.lowercase())
        assertFalse("不给 Tagi 看" in text)
    }

    /** Gives every song of a request the tag [name]. */
    private fun tagAll(name: String): (SentRequest) -> JSONObject = { request ->
        val answers = request.songs.map { JSONObject().put("id", it.getInt("id")).put("tags", JSONArray().put(name)) }
        JSONObject().put("songs", JSONArray(answers))
    }

    private fun aiViewModel(): AiViewModel = AiViewModel(container, flowOf(songs)).also { vm ->
        // All that a request is made from, each of which is read on its own.
        await("the library") {
            vm.songs.value.size == songs.size && vm.tags.value.size == 2 && vm.tagsBySong.value.isNotEmpty() &&
                vm.songIdsByTag.value.isNotEmpty() && calm in vm.graph.value && rock in vm.graph.value && vm.settings.value.apiKey == "test"
        }
    }

    private fun AiViewModel.finishRun() = await("the run") { songRun.value.total > 0 && !songRun.value.running }

    // ---- Tags for songs ---------------------------------------------------------------------

    @Test
    fun `tags for songs leaves hidden songs out and counts them`() = runBlocking {
        hide(2, 7)
        server.answer = tagAll("Calm")
        val vm = aiViewModel()
        vm.suggestForSongs(songs.take(10))
        vm.finishRun()

        assertEquals(emptySet<AiField>(), told(2) + told(7))
        assertEquals(setOf(AiField.Title, AiField.Artist, AiField.Album, AiField.Lyrics), told(1))
        assertEquals(8, server.requests.sumOf { it.songs.size })
        assertEquals(8, server.requests.sumOf { it.images })
        val run = vm.songRun.value
        assertEquals(10, run.done)
        assertEquals(2, run.hidden)
        assertEquals(emptyList<Song>(), run.failed)
        assertEquals((1L..10L) - setOf(2L, 7L), run.suggestions.map { it.song.id })
        assertTagUnmentioned()
    }

    @Test
    fun `of a hidden song only the ticked fields go, and only those any song would send`() = runBlocking {
        hide(2, 3)
        container.settings.setAiSongFields(setOf(AiField.Title, AiField.Album, AiField.Cover))
        container.settings.setAiHiddenFields(setOf(AiField.Title, AiField.Artist, AiField.Tags))
        server.answer = tagAll("Calm")
        val vm = aiViewModel()
        await("the settings") { vm.settings.value.songFields.size == 3 }
        vm.suggestForSongs(songs.take(5))
        vm.finishRun()

        val request = server.requests.single()
        assertEquals(setOf("id", "title"), request.songs[1].keys().asSequence().toSet())
        assertEquals(setOf("id", "title"), request.songs[2].keys().asSequence().toSet())
        assertEquals(setOf("id", "title", "album"), request.songs[0].keys().asSequence().toSet())
        assertEquals(3, request.images)
        assertEquals(0, vm.songRun.value.hidden)
        assertEquals(5, vm.songRun.value.suggestions.size)
    }

    @Test
    fun `nothing is sent at all when every song is hidden`() = runBlocking {
        hide(1, 2)
        val vm = aiViewModel()
        vm.suggestForSongs(songs.take(2))
        vm.finishRun()
        assertEquals(0, server.requests.size)
        assertEquals(2, vm.songRun.value.hidden)
        assertEquals(null, vm.songRun.value.error)
        assertEquals(emptyList<Song>(), vm.songRun.value.failed)
    }

    @Test
    fun `a song hidden while a run goes on is left out of its later batches`() = runBlocking {
        val hidden by lazy { runBlocking { hide(24) } }
        server.answer = {
            // Nothing is answered before the song is hidden, so its batch, the fifth, can't have begun.
            synchronized(this) { hidden }
            tagAll("Calm")(it)
        }
        val vm = aiViewModel()
        vm.suggestForSongs(songs)
        vm.finishRun()
        assertEquals(5, server.requests.size)
        assertEquals(emptySet<AiField>(), told(24))
        assertEquals(1, vm.songRun.value.hidden)
        assertEquals(24, vm.songRun.value.suggestions.size)
    }

    @Test
    fun `a song hidden before a request is tried again is left out of the second try`() = runBlocking {
        server.answer = { request ->
            if (server.requests.size == 1) {
                runBlocking { hide(2) }
                null
            } else {
                tagAll("Calm")(request)
            }
        }
        val vm = aiViewModel()
        vm.suggestForSongs(songs.take(3))
        vm.finishRun()
        assertEquals(2, server.requests.size)
        assertEquals(emptySet<AiField>(), told(2, server.requests[1].raw))
        assertEquals(1, vm.songRun.value.hidden)
    }

    // ---- Songs for tags -----------------------------------------------------------------------

    @Test
    fun `songs for tags leaves hidden songs out, also as examples`() = runBlocking {
        // Song 1 would be an example of Rock, song 7 one of those asked about.
        hide(1, 7)
        server.answer = tagAll("Rock")
        val vm = aiViewModel()
        vm.findSongsForTags(setOf(rock), songs)
        vm.finishRun()

        assertEquals(emptySet<AiField>(), told(1) + told(7))
        val examples = server.requests.single().user.getJSONArray("targets").getJSONObject(0).getJSONArray("examples")
        assertEquals(setOf("title2x — artist2x", "title3x — artist3x"), List(examples.length(), examples::getString).toSet())
        assertEquals(1, vm.songRun.value.hidden)
        assertEquals(21, vm.songRun.value.found)
        assertTagUnmentioned()
    }

    @Test
    fun `an example that is a hidden song shows only what is ticked`() = runBlocking {
        hide(1, 2, 3)
        container.settings.setAiHiddenFields(setOf(AiField.Title))
        server.answer = tagAll("Rock")
        val vm = aiViewModel()
        vm.findSongsForTags(setOf(rock), songs)
        vm.finishRun()
        for (id in 1L..3L) assertEquals(setOf(AiField.Title), told(id))
    }

    // ---- The playing song ---------------------------------------------------------------------

    private val playback = MutableStateFlow(PlaybackState())

    private fun suggester() = AiAutoSuggester(
        scope,
        container.settings,
        container.tags,
        container.database.aiSuggestionDao(),
        container.ai,
        flowOf(songs),
        playback,
    )

    @Test
    fun `the playing song isn't asked about while it is hidden, by itself or by the button`() = runBlocking {
        hide(5)
        server.answer = tagAll("Calm")
        val suggester = suggester()
        playback.value = PlaybackState(currentSongId = 5, isPlaying = true)
        await("being hidden") { suggester.playing.value == PlayingSuggestion(5, SongSuggestion.Hidden) }
        pass(30_000)
        suggester.request(5)
        pass(30_000)
        assertEquals(0, server.requests.size)
        assertEquals(SongSuggestion.Hidden, suggester.playing.value.state)

        // Shown again, it is asked about like any other.
        hide(5, hidden = false)
        await("a suggestion", speed = 100) { suggester.playing.value.state is SongSuggestion.Ready }
        assertEquals(setOf(calm), (suggester.playing.value.state as SongSuggestion.Ready).tagIds)
        assertEquals(1, server.requests.size)

        // And its answer goes out of sight when it is hidden again.
        hide(5)
        await("being hidden again") { suggester.playing.value.state == SongSuggestion.Hidden }
        assertTagUnmentioned()
    }

    @Test
    fun `the playing song is asked about with the ticked fields only`() = runBlocking {
        hide(5)
        container.settings.setAiHiddenFields(setOf(AiField.Artist))
        server.answer = tagAll("Calm")
        val suggester = suggester()
        playback.value = PlaybackState(currentSongId = 5, isPlaying = false)
        await("the settings") { suggester.playing.value == PlayingSuggestion(5, SongSuggestion.None) }
        // Until it has read the songs and tags too, which don't show.
        pass(1_000)
        suggester.request(5)
        await("a suggestion") { suggester.playing.value.state is SongSuggestion.Ready }
        assertEquals(setOf(AiField.Artist), told(5))
        assertEquals(0, server.requests.single().images)
    }

    // ---- Tidying up the tags --------------------------------------------------------------------

    private fun split(vararg songs: Long) = JSONObject(
        """{"op":"split","tag":"Rock","into":[{"name":"Hard","songs":[${songs.joinToString(",")}]},{"name":"Soft","songs":[3]}]}""",
    )

    private fun splitIds(request: SentRequest, key: String): List<Int> {
        val songs = request.user.getJSONArray(key).getJSONObject(0).getJSONArray("into").getJSONObject(0).getJSONArray("songs")
        return List(songs.length(), songs::getInt)
    }

    @Test
    fun `tidying up leaves hidden songs out, and out of what is sent back for a revision`() = runBlocking {
        hide(9)
        server.answer = { JSONObject().put("operations", JSONArray().put(split(1, 2))) }
        val vm = aiViewModel()
        vm.proposeEdits("Split Rock", "English")
        await("a proposal") { (vm.edit.value as? AiEditState.Done)?.revising == false }
        assertEquals(emptySet<AiField>(), told(9))
        assertEquals(24, server.requests[0].songs.size)
        assertFalse(9 in server.requests[0].songs.map { it.getInt("id") })
        // Neither lyrics nor covers: what the row for the library says still holds.
        assertEquals(setOf(AiField.Title, AiField.Artist, AiField.Album), told(1, server.requests[0].raw))

        hide(2)
        val before = server.requests.size
        vm.reviseEdits("Harder", "English")
        await("the revision") { (vm.edit.value as? AiEditState.Done)?.revising == false }
        val revision = server.requests[before]
        assertEquals(listOf(1), splitIds(revision, "previousProposal"))
        assertEquals(emptySet<AiField>(), told(2, revision.raw))
        assertFalse(2 in revision.songs.map { it.getInt("id") })
        assertTagUnmentioned()
    }

    @Test
    fun `a split leaves hidden songs to the user, and what the user sorted stays through a revision`() = runBlocking {
        hide(2)
        server.answer = { JSONObject().put("operations", JSONArray().put(split(1))) }
        val vm = aiViewModel()
        await("being hidden") { vm.countSkippedForLibrary(songs, vm.disclosure.value, vm.settings.value) == 1 }
        fun done() = vm.edit.value as AiEditState.Done
        fun hard() = (done().ops[0] as LibraryOp.Split).parts[0].songs
        vm.proposeEdits("Split Rock", "English")
        await("a proposal") { vm.edit.value is AiEditState.Done }
        assertEquals("no second look at what Tagi can't change", 1, server.requests.size)
        assertEquals(listOf(PlanIssue.Unsorted("Rock", count = 0, hidden = 1)), done().issues)

        vm.setSplitSong(0, 0, 2, included = true)
        assertEquals(emptyList<PlanIssue>(), done().issues)
        // This time with a problem, so that the revision is looked over as well.
        server.answer = {
            JSONObject().put("operations", JSONArray().put(split(1)).put(JSONObject("""{"op":"delete","tag":"Nope"}""")))
        }
        vm.reviseEdits("Harder", "English")
        await("the revision") { (vm.edit.value as? AiEditState.Done)?.revising == false }
        assertEquals(3, server.requests.size)
        assertEquals(listOf(1), splitIds(server.requests[1], "previousProposal"))
        assertEquals(listOf(1), splitIds(server.requests[2], "yourProposal"))
        assertEquals(emptySet<AiField>(), told(2))
        assertEquals(listOf(1L, 2L), hard())
        assertEquals(emptyList<PlanIssue>(), done().issues)
    }

    @Test
    fun `the check of a proposal doesn't name songs hidden meanwhile`() = runBlocking {
        server.answer = {
            if (server.requests.size == 1) runBlocking { hide(2) }
            // Deleting a tag that isn't there is a problem, which Tagi gets to look over.
            JSONObject().put("operations", JSONArray().put(split(1, 2)).put(JSONObject("""{"op":"delete","tag":"Nope"}""")))
        }
        val vm = aiViewModel()
        vm.proposeEdits("Split Rock", "English")
        await("a proposal") { vm.edit.value is AiEditState.Done }
        val check = server.requests[1]
        val key = check.user.keys().asSequence().single { name ->
            (check.user.opt(name) as? JSONArray)?.optJSONObject(0)?.has("op") == true
        }
        assertEquals(listOf(1), splitIds(check, key))
        assertEquals(emptySet<AiField>(), told(2, check.raw))
    }

    // ---- Songs that wait, and songs that are gone -------------------------------------------------

    @Test
    fun `a song that may be a hidden one of a backup isn't sent before the scan has settled that`() = runBlocking {
        val db = container.database
        // Song 4 has come with a scan that isn't through; its tag still waits with the backup's row.
        db.songDao().upsert(listOf(song(4).copy(durationMs = 200_000), song(4).copy(id = -1, durationMs = 200_000)))
        hide(-1)
        server.answer = tagAll("Calm")
        val vm = aiViewModel()
        vm.suggestForSongs(songs.take(6))
        vm.finishRun()
        assertEquals(emptySet<AiField>(), told(4))
        assertEquals(setOf(AiField.Title, AiField.Artist, AiField.Album, AiField.Lyrics), told(5))
        assertEquals(1, vm.songRun.value.hidden)
        assertEquals(5, vm.songRun.value.suggestions.size)

        val suggester = suggester()
        playback.value = PlaybackState(currentSongId = 4, isPlaying = true)
        await("being hidden") { suggester.playing.value == PlayingSuggestion(4, SongSuggestion.Hidden) }

        WaitingSongs(db).settle()
        assertEquals(listOf(4L), db.tagDao().getSongIdsOfTag(AppTag.HiddenFromTagi.id))
        pass(1_000)
        assertEquals(SongSuggestion.Hidden, suggester.playing.value.state)
        val before = server.requests.size
        vm.suggestForSongs(listOf(songs[3]))
        vm.finishRun()
        assertEquals(before, server.requests.size)

        hide(4, hidden = false)
        vm.suggestForSongs(listOf(songs[3]))
        vm.finishRun()
        assertTrue(AiField.Title in told(4))
    }

    @Test
    fun `a song that is gone isn't sent whatever is ticked, and doesn't count as hidden`() = runBlocking {
        hide(3)
        container.settings.setAiHiddenFields(AiField.entries.toSet())
        server.answer = tagAll("Calm")
        val vm = aiViewModel()
        container.database.songDao().deleteByIds(listOf(2L))
        vm.suggestForSongs(songs.take(3))
        vm.finishRun()
        assertEquals(emptySet<AiField>(), told(2))
        assertTrue(AiField.Title in told(3))
        assertEquals(0, vm.songRun.value.hidden)
        assertEquals(listOf(2L), vm.songRun.value.failed.map { it.id })
    }

    // ---- Mixes ----------------------------------------------------------------------------------

    private fun askForMixes(): MixSuggestViewModel {
        server.answer = { JSONObject("""{"mixes":[{"name":"Loud","include":["Rock"],"reason":"It rocks"}]}""") }
        val vm = MixSuggestViewModel(container, flowOf(songs))
        scope.launch { vm.canSuggest.collect {} }
        scope.launch { vm.hiddenExamples.collect {} }
        await("the library") { vm.canSuggest.value == true && vm.settings.value.apiKey == "test" }
        vm.ask("English")
        await("the mixes") { vm.state.value.answered }
        return vm
    }

    @Test
    fun `mixes leave hidden songs out of the examples, but count them`() = runBlocking {
        hide(2)
        val vm = askForMixes()
        assertEquals(emptySet<AiField>(), told(2))
        assertEquals(setOf(AiField.Title, AiField.Artist), told(1))
        val tags = server.requests.single().user.getJSONArray("tags")
        val sentRock = (0 until tags.length()).map(tags::getJSONObject).single { it.getString("name") == "Rock" }
        assertEquals(3, sentRock.getInt("songs"))
        await("the count") { vm.hiddenExamples.value == 1 }
        assertTagUnmentioned()
    }

    @Test
    fun `an example for mixes shows only what is ticked`() = runBlocking {
        hide(2)
        container.settings.setAiHiddenFields(setOf(AiField.Title, AiField.Lyrics))
        val vm = askForMixes()
        assertEquals(setOf(AiField.Title), told(2))
        assertEquals(0, vm.hiddenExamples.value)
    }

    // ---- Artists in the filter and in presets -------------------------------------------------------

    @Test
    fun `nothing is said of the artists that the filter and presets have`() = runBlocking {
        // Tidying up, suggesting tags and mixes, each asked twice: before there are any artists, and after.
        fun askAll(): List<String> {
            val before = server.requests.size
            askForMixes()
            server.answer = tagAll("Calm")
            val vm = aiViewModel()
            vm.suggestForSongs(songs.take(3))
            vm.finishRun()
            server.answer = { JSONObject().put("operations", JSONArray()) }
            vm.proposeEdits("Sort them", "English")
            await("a proposal") { vm.edit.value is AiEditState.Done }
            // The examples of a tag come in another order each time.
            return server.requests.drop(before).map { it.user.toString().replace(Regex("title\\dx — artist\\dx"), "example") }
        }
        val before = askAll()
        assertTrue(before.size >= 3)

        val some = container.artists.idOf("artist3x")
        // By nobody, so that the name could come from nowhere else.
        val nobody = container.artists.idOf("nobody at all")
        container.tags.setFilterState(some, TagFilterState.Require)
        container.tags.setFilterState(nobody, TagFilterState.Exclude)
        container.presets.create("Theirs", mapOf(some to TagFilterState.Include, nobody to TagFilterState.Exclude, rock to TagFilterState.Include))
        assertEquals(before, askAll())
        assertFalse("nobody" in sent() || nobody.toString() in sent())
    }
}
