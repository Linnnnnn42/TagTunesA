package io.github.linnnnnn42.tagtunesa.data.playlist

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.TagRepository
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.ImportedPlaylist
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongMatch
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.data.library.RemovalJournal
import io.github.linnnnnn42.tagtunesa.data.library.RemovalPlan
import io.github.linnnnnn42.tagtunesa.data.library.SongRemover
import io.github.linnnnnn42.tagtunesa.data.library.handOver
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.Finding
import io.github.linnnnnn42.tagtunesa.domain.ImportedState
import io.github.linnnnnn42.tagtunesa.plugins.InstalledPlugin
import io.github.linnnnnn42.tagtunesa.plugins.MusicPlugin
import io.github.linnnnnn42.tagtunesa.plugins.PluginEngine
import io.github.linnnnnn42.tagtunesa.plugins.PluginException
import io.github.linnnnnn42.tagtunesa.plugins.PluginMethod
import io.github.linnnnnn42.tagtunesa.plugins.PluginScript
import io.github.linnnnnn42.tagtunesa.plugins.PluginsState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLog
import java.util.concurrent.CopyOnWriteArrayList

/** Importing and updating playlists from the link to the tags, with a real database and made up plugins. */
@RunWith(AndroidJUnit4::class)
class PlaylistImportsTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: PlaylistRepository
    private lateinit var imports: PlaylistImports
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))

    @Volatile
    private var plugins = PluginsState()

    /** What a platform answers for a link. */
    private val answers = HashMap<String, () -> String>()
    private val asked = CopyOnWriteArrayList<String>()
    private var gate: CompletableDeferred<Unit>? = null

    private val engine = object : PluginEngine {
        override suspend fun load(script: PluginScript) = script.source
        override suspend fun call(script: PluginScript, method: PluginMethod, arguments: String, timeoutMs: Long): String {
            val platform = JSONObject(script.source).getString("platform")
            asked += "$platform ${JSONArray(arguments).getString(0)}"
            gate?.await()
            return answers[platform]?.invoke() ?: throw PluginException(PluginException.Kind.Failed, "no\nsuch list")
        }
        override fun unload(id: String) = Unit
        override fun close() = Unit
    }

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(AppDatabase.AppTagRows)
            .build()
        db.songDao().upsert((1L..6L).map(::song))
        repository = PlaylistRepository(db, db.songDao().observeAll(), { plugins }, { ArtistNames.Automatic })
        imports = PlaylistImports(scope, repository, { plugins }, open = { id ->
            MusicPlugin.load(engine, PluginScript(id, code(plugins.plugin(id)!!.platform)))
        })
        install("P")
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
    }

    /** Song 1 is "Song A" and so on. */
    private fun name(id: Long) = "Song ${'A' + (id - 1).toInt()}"
    private fun song(id: Long) =
        Song(id = id, uri = "content://$id", path = "/m/$id.mp3", title = name(id), artist = "Someone", durationMs = 100_000 + 10_000 * id)

    private fun code(platform: String, methods: Set<PluginMethod> = setOf(PluginMethod.ImportPlaylist)) =
        JSONObject().put("platform", platform).put("methods", JSONArray(methods.map { it.jsName })).toString()

    private suspend fun install(platform: String, methods: Set<PluginMethod> = setOf(PluginMethod.ImportPlaylist)) {
        val info = MusicPlugin.load(engine, PluginScript("x", code(platform, methods))).info
        plugins = plugins.copy(plugins = plugins.plugins + InstalledPlugin("id-$platform", info, hash = "1"))
    }

    private fun item(id: Long, title: String = name(id), seconds: Long? = 100 + 10 * id) =
        JSONObject().put("id", "i$id").put("title", title).put("artist", "Someone").putOpt("duration", seconds)

    private fun answer(vararg items: JSONObject, platform: String = "P") {
        answers[platform] = { JSONArray(items.toList()).toString() }
    }

    private suspend fun <T> settled(select: (ImportState) -> T?): T =
        withTimeout(10_000) { select(imports.state.first { select(it) != null })!! }

    private suspend fun ready() = settled { it as? ImportState.Ready }

    private suspend fun end(): ImportEnd = settled { (it as? ImportState.Idle)?.end }.also { imports.dismiss() }

    private suspend fun ready(isSo: (ImportState.Ready) -> Boolean) = settled { state -> (state as? ImportState.Ready)?.takeIf(isSo) }

    private suspend fun apply(): PlaylistApplied.Done {
        imports.apply()
        return (end() as ImportEnd.Applied).result
    }

    private suspend fun import(link: String = LINK, tag: String = "pop", platform: String? = null): PlaylistApplied.Done {
        imports.read(link, platform)
        ready()
        imports.setTag(TagChoice.New(tag))
        return apply()
    }

    private suspend fun tagId(name: String = "pop") = db.tagDao().getAllTags().single { it.name == name }.id
    private suspend fun tagged(name: String = "pop") = db.tagDao().getSongIdsOfTag(tagId(name)).toSet()
    private suspend fun untag(songId: Long) = TagRepository(db).setTagOnSong(songId, tagId(), attached = false)
    private suspend fun put(songId: Long, tag: Long) = TagRepository(db).setTagOnSong(songId, tag, attached = true)
    private suspend fun importId() = db.playlistDao().getAll().single().id
    private suspend fun states() = db.playlistDao().getSongs(importId()).associate { it.itemId to ImportedState.of(it.state) }

    private suspend fun update(): ImportState.Ready {
        imports.update(importId())
        return ready()
    }

    @Test
    fun `nothing changes before the user confirms`() = runBlocking {
        answer(item(1), item(2), item(9, "Elsewhere"))
        imports.read("  $LINK ")
        val ready = ready()
        assertEquals(listOf("P $LINK"), asked)
        assertEquals(2, ready.outcome.addCount)
        assertEquals(1, ready.preview.items.count { it.finding is Finding.Missing })
        assertEquals(emptyList<Tag>(), db.tagDao().getAllTags())
        imports.apply()
        assertTrue("without a tag there is nothing to confirm", imports.state.value is ImportState.Ready)

        imports.setTag(TagChoice.New(" pop "))
        assertEquals(PlaylistApplied.Done("pop", 2, 0), apply())
        assertEquals(setOf(1L, 2L), tagged())
        val line = repository.playlists.first().single()
        assertEquals(listOf("P", "pop", 3, 2), listOf(line.platform, line.tagName, line.songCount, line.foundCount))
    }

    @Test
    fun `an existing tag is used, and its songs stay the user's`() = runBlocking {
        val tag = db.tagDao().insertTag(Tag(name = "pop"))
        put(1, tag)
        answer(item(1), item(2))
        imports.read(LINK)
        ready()
        imports.setTag(TagChoice.Existing(tag, "pop"))
        ready { it.outcome.addCount == 1 }
        apply()
        assertEquals(setOf(1L, 2L), tagged())
        answer(item(3), item(4), item(5), item(6))
        assertEquals(listOf(2L), update().outcome.removed.map { it.id })
    }

    @Test
    fun `an update puts the tag on what is new and takes only its own off`() = runBlocking {
        answer(item(1), item(2), item(3), item(4), item(7))
        import()
        // The user takes it off 3, and puts it on 5. Song 7 has come since.
        untag(3)
        put(5, tagId())
        db.songDao().upsert(listOf(song(7)))
        answer(item(2), item(3), item(4), item(6), item(7))
        val ready = update()
        assertEquals("pop", (ready.decisions.tag as TagChoice.Existing).name)
        assertEquals(setOf(6L, 7L), ready.outcome.plan.add)
        assertEquals(setOf(3L), ready.outcome.plan.takenOff)
        assertEquals(listOf(1L), ready.outcome.removed.map { it.id })
        assertTrue(ready.outcome.removes)
        assertEquals(PlaylistApplied.Done("pop", 2, 1), apply())
        assertEquals(setOf(2L, 4L, 5L, 6L, 7L), tagged())
        assertEquals(ImportedState.TakenOff, states()["i3"])

        // Once more there is nothing to do.
        val again = update()
        assertEquals(0 to 0, again.outcome.addCount to again.outcome.removeCount)
    }

    @Test
    fun `a tag the user took off and put on again stays when the song leaves the playlist`() = runBlocking {
        answer(item(1), item(2), item(3))
        import()
        untag(1)
        put(1, tagId())
        answer(item(3))
        assertEquals(listOf(2L), update().outcome.removed.map { it.id })
        assertEquals(PlaylistApplied.Done("pop", 0, 1), apply())
        assertEquals(setOf(1L, 3L), tagged())
    }

    @Test
    fun `a song that is downloaded again doesn't get the tag back that the user took off`() = runBlocking {
        answer(item(1), item(2), item(3))
        import()
        untag(1)
        SongRemover(db, NoPlan).removeGone(setOf(1, 2))
        db.songDao().upsert(listOf(song(1).copy(id = 11), song(2).copy(id = 12)))
        assertEquals(setOf(12L), update().outcome.plan.add)
        assertEquals("but it can be put on", listOf(11L), ready().outcome.takenOff.map { it.id })
        apply()
        assertEquals(setOf(3L, 12L), tagged())
        assertEquals(ImportedState.TakenOff, states()["i1"])
    }

    @Test
    fun `a tag that was taken off doesn't come back with another playlist`() = runBlocking {
        val second = "https://music.example.com/playlist?id=2"
        answer(item(1), item(2))
        import()
        untag(1)
        answer(item(1), item(3))
        imports.read(second)
        ready()
        imports.setTag(TagChoice.Existing(tagId(), "pop"))
        assertEquals(setOf(1L), ready { it.outcome.addCount == 1 }.outcome.plan.takenOff)
        assertEquals(PlaylistApplied.Done("pop", 1, 0), apply())
        assertEquals(setOf(2L, 3L), tagged())
        // Nor once the first isn't there any more.
        repository.remove(db.playlistDao().getByLink(LINK)!!.id)
        assertEquals(0, update().outcome.addCount)
    }

    @Test
    fun `a tag that was taken off by mistake can be put on again`() = runBlocking {
        answer(item(1), item(2), item(3))
        import()
        untag(3)
        untag(1)
        val ready = update()
        assertEquals("in the playlist's order", listOf(1L, 3L), ready.outcome.takenOff.map { it.id })
        assertEquals(emptySet<Long>() to 0, ready.decisions.restored to ready.outcome.addCount)
        assertEquals(PlaylistApplied.Done("pop", 0, 0), apply())
        assertEquals(setOf(2L), tagged())

        update()
        imports.setRestored(1, true)
        imports.setRestored(3, true)
        ready { it.outcome.addCount == 2 }
        imports.setRestored(3, false)
        ready { it.outcome.addCount == 1 }
        // The page was left and opened again.
        imports.refresh()
        assertEquals(listOf(1L, 3L), ready { it.decisions.restored == setOf(1L) }.outcome.takenOff.map { it.id })
        assertEquals(PlaylistApplied.Done("pop", 1, 0), apply())
        assertEquals(setOf(1L, 2L), tagged())
        assertEquals(mapOf("i1" to ImportedState.Placed, "i2" to ImportedState.Placed, "i3" to ImportedState.TakenOff), states())

        // It is the playlist's: taken off by hand that is known again, and otherwise it goes with the song.
        untag(1)
        assertEquals(listOf(1L, 3L), update().outcome.takenOff.map { it.id })
        imports.setRestored(1, true)
        ready { it.outcome.addCount == 1 }
        apply()
        answer(item(2), item(3))
        assertEquals(listOf(1L), update().outcome.removed.map { it.id })
        assertEquals(PlaylistApplied.Done("pop", 0, 1), apply())
        assertEquals(setOf(2L), tagged())
    }

    @Test
    fun `put on again, no other playlist with the tag holds against it`() = runBlocking {
        val second = "https://music.example.com/playlist?id=2"
        answer(item(1), item(2))
        import()
        val first = importId()
        untag(1)
        untag(2)
        answer(item(1), item(2), item(3))
        imports.read(second)
        assertEquals("not without a tag", 0, ready().outcome.takenOff.size)
        imports.setTag(TagChoice.New("pop"))
        assertEquals(1, ready { it.outcome.takenOff.size == 2 }.outcome.addCount)
        imports.setRestored(1, true)
        ready { it.outcome.addCount == 2 }
        assertEquals(PlaylistApplied.Done("pop", 2, 0), apply())
        assertEquals(setOf(1L, 3L), tagged())

        suspend fun statesOf(id: Long) = db.playlistDao().getSongs(id).associate { it.itemId to ImportedState.of(it.state) }
        assertEquals(mapOf("i1" to ImportedState.Placed, "i2" to ImportedState.TakenOff), statesOf(first))
        // Gone from the second, it is still in the first.
        answer(item(2), item(3))
        imports.update(repository.getByLink(second).single().id)
        assertEquals(0, ready().outcome.removeCount)
        apply()
        answer(item(1), item(2))
        imports.update(first)
        assertEquals(setOf(1L) to listOf(2L), ready().outcome.let { it.plan.kept to it.takenOff.map { song -> song.id } })
        apply()
        assertEquals(setOf(1L, 3L), tagged())
    }

    @Test
    fun `putting on again follows new ids, and what has changed since is left alone`() = runBlocking {
        answer(item(1), item(2), item(3))
        import()
        listOf(1L, 2L, 3L).forEach { untag(it) }
        update()
        (1L..3L).forEach { imports.setRestored(it, true) }
        ready { it.outcome.addCount == 3 }
        db.songDao().upsert(listOf(song(1).copy(id = 11, uri = "content://11")))
        db.handOver(1, 11)
        db.songDao().deleteByIds(listOf(1))
        imports.renumber(mapOf(1L to 11L))
        ready { it.decisions.restored == setOf(11L, 2L, 3L) && 11L in it.outcome.plan.add }
        // Meanwhile 2 gets it by hand, and 3 is deleted.
        put(2, tagId())
        SongRemover(db, NoPlan).removeGone(setOf(3))
        assertEquals(PlaylistApplied.Done("pop", 1, 0), apply())
        assertEquals(setOf(2L, 11L), tagged())
        assertEquals(mapOf("i1" to ImportedState.Placed, "i2" to ImportedState.Own, "i3" to ImportedState.TakenOff), states())
    }

    @Test
    fun `what is to be put on again is said of one tag`() = runBlocking {
        answer(item(1))
        import()
        untag(1)
        import("https://example.com/2", "rock")
        TagRepository(db).setTagOnSong(1, tagId("rock"), attached = false)
        imports.read("https://example.com/3")
        ready()
        imports.setTag(TagChoice.New("pop"))
        imports.setRestored(1, true)
        ready { it.outcome.addCount == 1 }
        imports.setTag(TagChoice.New("rock"))
        val ready = ready { (it.decisions.tag as? TagChoice.New)?.name == "rock" && it.outcome.addCount == 0 }
        assertEquals(listOf(1L), ready.outcome.takenOff.map { it.id })
        assertEquals(emptySet<Long>(), ready.decisions.restored)
    }

    @Test
    fun `a song with another id that the user has to say something of keeps the tag`() = runBlocking {
        answer(item(1), item(2))
        import()
        fun changed(id: Long) = item(id, seconds = null).put("id", "new$id")
        answer(item(2), changed(1))
        assertEquals(1 to 0, update().let { it.lackingLength().size to it.outcome.removeCount })
        assertEquals(PlaylistApplied.Done("pop", 0, 0), apply())
        assertEquals(mapOf("i1" to ImportedState.Placed, "i2" to ImportedState.Placed), states())

        // Said to be none of them, it has left.
        update()
        imports.reject("new1")
        ready { it.outcome.removeCount == 1 }
        imports.pick("new1", 1)
        ready { it.outcome.removeCount == 0 }
        apply()
        assertEquals(setOf(1L, 2L), tagged())
        assertEquals(mapOf("new1" to ImportedState.Placed, "i2" to ImportedState.Placed), states())
    }

    @Test
    fun `none of them is remembered while there is nothing to choose from`() = runBlocking {
        answer(item(1), item(2, seconds = null))
        imports.read(LINK)
        ready()
        imports.reject("i2")
        imports.setTag(TagChoice.New("pop"))
        apply()
        SongRemover(db, NoPlan).removeGone(setOf(2))
        assertTrue(update().preview.items[1].finding is Finding.Missing)
        apply()
        db.songDao().upsert(listOf(song(2)))
        assertEquals(setOf("i2"), update().decisions.rejected)
        // Until the user takes it back.
        imports.clearPick("i2")
        ready { it.decisions.rejected.isEmpty() }
        apply()
        assertEquals(emptySet<String>(), update().decisions.rejected)
    }

    @Test
    fun `the same link pasted again is an update`() = runBlocking {
        answer(item(1))
        import()
        answer(item(1), item(2))
        imports.read(LINK)
        assertEquals(importId(), ready().preview.importId)
        apply()
        assertEquals(1, db.playlistDao().getAll().size)
        assertEquals(setOf(1L, 2L), tagged())
    }

    @Test
    fun `what looks cut short takes nothing off unless the user says so`() = runBlocking {
        answer(*(1L..6L).map { item(it) }.toTypedArray())
        import()
        answer(item(1))
        val ready = update()
        assertTrue(ready.outcome.looksCutShort)
        assertFalse(ready.outcome.removes)
        assertEquals(5, ready.outcome.removed.size)
        assertEquals(PlaylistApplied.Done("pop", 0, 0), apply())
        assertEquals(6, tagged().size)

        // They are still known as the playlist's: now the user says so.
        update()
        imports.setRemoves(true)
        ready { it.outcome.removeCount == 5 }
        assertEquals(PlaylistApplied.Done("pop", 0, 5), apply())
        assertEquals(setOf(1L), tagged())
    }

    @Test
    fun `a playlist that is too long to be read says so, the first time too`() = runBlocking {
        // One is in it twice, so that fewer are left than were read.
        fun items(count: Int) = (0 until count).map { JSONObject().put("id", "i${it.coerceAtLeast(1)}").put("title", name(1)) }.toTypedArray()
        answer(*items(9_999))
        imports.read(LINK)
        assertFalse(ready().outcome.looksCutShort)
        imports.cancel()
        answer(*items(10_000))
        imports.read(LINK)
        val ready = ready()
        assertEquals(9_999, ready.preview.items.size)
        assertTrue(ready.preview.isTooLong && ready.outcome.looksCutShort)
    }

    @Test
    fun `an empty answer or an error changes nothing`() = runBlocking {
        answer(item(1), item(2))
        import()
        val before = states()
        answer()
        imports.update(importId())
        assertEquals(ImportEnd.Unread(listOf(ReadFailure("P", null))), end())
        answers.clear()
        imports.update(importId())
        assertEquals(ImportEnd.Unread(listOf(ReadFailure("P", PluginException.Kind.Failed, "no such list"))), end())
        assertEquals(before, states())
        assertEquals(setOf(1L, 2L), tagged())
    }

    @Test
    fun `what the user said of unsure songs is remembered`() = runBlocking {
        // Without lengths all three are unsure.
        answer(item(1, seconds = null), item(2, seconds = null), item(3, seconds = null))
        imports.read(LINK)
        assertEquals(3, ready().lackingLength().size)
        imports.setTag(TagChoice.New("pop"))
        imports.pick("i1", 1)
        imports.reject("i2")
        assertEquals(1, ready().lackingLength().size)
        assertEquals("a pick of the last moment counts", PlaylistApplied.Done("pop", 1, 0), apply())
        assertEquals(mapOf("i1" to ImportedState.Placed, "i2" to ImportedState.Rejected), states())

        val again = update()
        assertEquals(setOf("i2"), again.decisions.rejected)
        assertEquals(listOf("i3"), again.lackingLength().map { it.song.id })
        assertTrue(again.preview.items[0].finding is Finding.Found)
        imports.pickAllLackingLength()
        ready { it.outcome.addCount == 1 }
        apply()
        assertEquals(setOf(1L, 3L), tagged())
    }

    @Test
    fun `songs are found by their ids there, under any name of the platform`() = runBlocking {
        plugins = plugins.withAlias("p-old", "P")
        db.matchDao().upsert(SongMatch(4, "p-old", "i9", "x", "", "", null, 1, "{}"))
        db.matchDao().upsert(SongMatch(5, "Q", "i8", "x", "", "", null, 1, "{}"))
        answer(item(9, "Called otherwise"), item(8, "Not on this platform"))
        import()
        assertEquals(setOf(4L), tagged())
    }

    @Test
    fun `the plugins are tried one after another, the one of the link's site first`() = runBlocking {
        install("Q")
        install("Nothing", methods = setOf(PluginMethod.Search))
        answer(item(1), platform = "Q")
        import()
        assertEquals(listOf("P $LINK", "Q $LINK"), asked)
        asked.clear()
        import("see https://m.example.com/list?id=2 there", "rock")
        assertEquals("the last one from there was read by Q", 1, asked.size)
        assertEquals(setOf(1L), tagged("rock"))

        answers.clear()
        imports.read("https://elsewhere.org/3")
        assertEquals(listOf("P", "Q"), (end() as ImportEnd.Unread).failures.map { it.platform })
    }

    @Test
    fun `only the plugin of the chosen platform gets the link`() = runBlocking {
        install("Q")
        install("Off")
        plugins = plugins.changed("id-Off") { it.copy(isEnabled = false) }
        answer(item(1), platform = "P")
        imports.read(LINK, "Q")
        assertEquals(listOf("Q"), (end() as ImportEnd.Unread).failures.map { it.platform })
        assertEquals(listOf("Q $LINK"), asked)
        imports.read(LINK, "Off")
        assertEquals(ImportEnd.Unread(listOf(ReadFailure("Off", PluginException.Kind.Off))), end())
        imports.read(LINK, "None")
        assertEquals(ImportEnd.Unread(listOf(ReadFailure("None", PluginException.Kind.NotLoaded))), end())
        assertEquals(1, asked.size)

        // Nor does it matter who has read it before.
        import()
        answer(item(2), platform = "Q")
        asked.clear()
        import(tag = "rock", platform = "Q")
        assertEquals(listOf("Q $LINK"), asked)
        assertEquals(setOf(1L) to setOf(2L), tagged() to tagged("rock"))
        assertEquals(2, db.playlistDao().getAll().size)
    }

    @Test
    fun `a mere number is only read when it is clear whose it is`() = runBlocking {
        answer(item(1))
        import(" 12 3 ")
        assertEquals("by the only plugin that can", listOf("P 123"), asked)

        install("Q")
        asked.clear()
        for (number in listOf("123", " 456\n")) {
            imports.read(number)
            assertEquals(ImportEnd.PlatformNeeded, end())
        }
        assertEquals(emptyList<String>(), asked)
        answer(item(2), platform = "Q")
        imports.read("456", "Q")
        ready()
        assertEquals(listOf("Q 456"), asked)
    }

    @Test
    fun `the same number on another platform is another playlist`() = runBlocking {
        install("Q")
        answer(item(1), item(2), platform = "P")
        answer(item(2), item(3), platform = "Q")
        import("123", platform = "P")
        imports.read("123", "Q")
        assertNull(ready().preview.importId)
        imports.setTag(TagChoice.New("rock"))
        assertEquals(PlaylistApplied.Done("rock", 2, 0), apply())
        assertEquals(setOf(1L, 2L) to setOf(2L, 3L), tagged() to tagged("rock"))

        // Each is updated by its own plugin, whether from the list or with the number.
        val (p, q) = db.playlistDao().getAll()
        assertEquals(listOf("P", "Q"), listOf(p.platform, q.platform))
        asked.clear()
        for (imported in listOf(p, q)) {
            imports.update(imported.id)
            assertEquals(imported.id, ready().preview.importId)
            imports.cancel()
            imports.read("123", imported.platform)
            assertEquals(imported.id, ready().preview.importId)
            assertEquals(PlaylistApplied.Done(imported.tagName, 0, 0), apply())
        }
        assertEquals(listOf("P 123", "P 123", "Q 123", "Q 123"), asked)
        assertEquals(listOf(p, q), db.playlistDao().getAll())
    }

    @Test
    fun `a number that was stored without its platform is still that platform's`() = runBlocking {
        plugins = plugins.withAlias("p-old", "P")
        val old = db.playlistDao().insert(ImportedPlaylist(link = "123", platform = "p-old", tagId = null, tagName = "pop", songCount = 1, createdAt = 1))
        install("Q")
        answer(item(1), platform = "P")
        answer(item(2), platform = "Q")
        imports.read("123", "P")
        assertEquals(old, ready().preview.importId)
        imports.cancel()
        import("123", "rock", platform = "Q")
        assertEquals(listOf("p-old", "Q"), db.playlistDao().getAll().map { it.platform })
        imports.update(old)
        assertEquals("i1", ready().preview.items.single().song.id)
        assertEquals(listOf("P 123", "Q 123", "P 123"), asked)
    }

    @Test
    fun `without its plugin a playlist can't be updated, and says why`() = runBlocking {
        answer(item(1))
        import()
        install("Q")
        plugins = plugins.changed("id-P") { it.copy(isEnabled = false) }
        imports.update(importId())
        assertEquals(ImportEnd.PlatformGone("P", PluginException.Kind.Off), end())
        plugins = plugins.copy(plugins = plugins.plugins.filter { it.platform != "P" })
        imports.update(importId())
        assertEquals(ImportEnd.PlatformGone("P", PluginException.Kind.NotLoaded), end())
        plugins = PluginsState()
        imports.read("https://example.com/other")
        assertEquals(ImportEnd.NoPlugin, end())
    }

    @Test
    fun `with its tag gone the user chooses another, but not for what they took off`() = runBlocking {
        answer(item(1), item(2))
        import()
        untag(2)
        TagRepository(db).deleteTags(listOf(tagId()))
        val ready = update()
        assertNull(ready.decisions.tag)
        imports.setTag(TagChoice.New("rock"))
        apply()
        assertEquals(setOf(1L), tagged("rock"))
        assertEquals("rock", repository.playlists.first().single().tagName)
    }

    @Test
    fun `a tag that goes while the preview is open is asked for again`() = runBlocking {
        val tag = db.tagDao().insertTag(Tag(name = "pop"))
        answer(item(1))
        imports.read(LINK)
        ready()
        imports.setTag(TagChoice.Existing(tag, "pop"))
        db.tagDao().deleteTag(tag)
        imports.apply()
        assertNull(ready { it.lostTag == PlaylistApplied.TagGone(isGroup = false) }.decisions.tag)

        val group = db.tagDao().insertTag(Tag(name = "rock"))
        imports.setTag(TagChoice.Existing(group, "rock"))
        ready { it.lostTag == null }
        TagRepository(db).setGroup(group, true)
        imports.apply()
        assertNull(ready { it.lostTag == PlaylistApplied.TagGone(isGroup = true) }.decisions.tag)
        assertEquals(0, db.playlistDao().getAll().size)
    }

    @Test
    fun `only what was shown is done, to songs that are still the same`() = runBlocking {
        answer(item(1), item(2), item(3))
        import()
        answer(item(1), item(2), item(3), item(4), item(5))
        val ready = update()
        assertEquals(setOf(4L, 5L), ready.outcome.plan.add)
        // Meanwhile 4 becomes another song, 5 gets the tag by hand, and 1 loses it.
        db.songDao().upsert(listOf(song(4).copy(path = "/m/new.mp3", title = "New")))
        put(5, tagId())
        untag(1)
        assertEquals(PlaylistApplied.Done("pop", 0, 0), apply())
        assertEquals(setOf(2L, 3L, 5L), tagged())
        assertEquals(ImportedState.Own, states()["i5"])
        assertEquals(ImportedState.TakenOff, states()["i1"])
        assertNull(states()["i4"])
    }

    @Test
    fun `an open preview follows songs that get other ids`() = runBlocking {
        answer(item(1), item(2, seconds = null))
        imports.read(LINK)
        ready()
        imports.pick("i2", 2)
        imports.setTag(TagChoice.New("pop"))
        for ((from, to) in mapOf(1L to 11L, 2L to 12L)) {
            db.songDao().upsert(listOf(song(from).copy(id = to, uri = "content://$to")))
            db.handOver(from, to)
            db.songDao().deleteByIds(listOf(from))
        }
        imports.renumber(mapOf(1L to 11L, 2L to 12L))
        ready { it.outcome.plan.add == setOf(11L, 12L) }
        apply()
        assertEquals(setOf(11L, 12L), tagged())
    }

    @Test
    fun `reading can be stopped, and the link is never logged`() = runBlocking {
        val gate = CompletableDeferred<Unit>().also { gate = it }
        answer(item(1))
        imports.read(LINK)
        settled { state -> (state as? ImportState.Reading)?.takeIf { it.platform == "P" } }
        imports.cancel()
        assertEquals(ImportState.Idle(), imports.state.value)
        gate.complete(Unit)
        imports.read("x".repeat(PlaylistLimits.MAX_LINK + 1))
        assertEquals(ImportState.Idle(), imports.state.value)
        answers["P"] = { throw PluginException(PluginException.Kind.Failed, "can't read $LINK") }
        imports.read(LINK)
        end()
        assertFalse(ShadowLog.getLogs().any { LINK in it.msg.orEmpty() || LINK in it.throwable?.message.orEmpty() })
    }

    @Test
    fun `the site of a link is told by the end of its host`() {
        assertEquals("example.com", PlaylistImports.siteOf("look: https://y.music.example.com/m/list?id=1 (from it)"))
        assertEquals("example.com", PlaylistImports.siteOf("https://example.com/song/{id}"))
        assertNull(PlaylistImports.siteOf("12345"))
    }

    private object NoPlan : RemovalJournal {
        override suspend fun removalPlan(): RemovalPlan? = null
        override suspend fun setRemovalPlan(plan: RemovalPlan?) = Unit
        override suspend fun renumberSongs(newIds: Map<Long, Long>) = Unit
    }

    private companion object {
        const val LINK = "https://music.example.com/playlist?id=1"
    }
}
