package io.github.linnnnnn42.tagtunesa.data.match

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongMatch
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.plugins.InstalledPlugin
import io.github.linnnnnn42.tagtunesa.plugins.MusicPlugin
import io.github.linnnnnn42.tagtunesa.plugins.PlatformSong
import io.github.linnnnnn42.tagtunesa.plugins.PluginEngine
import io.github.linnnnnn42.tagtunesa.plugins.PluginException
import io.github.linnnnnn42.tagtunesa.plugins.PluginMethod
import io.github.linnnnnn42.tagtunesa.plugins.PluginScript
import io.github.linnnnnn42.tagtunesa.plugins.PluginsState
import io.github.linnnnnn42.tagtunesa.plugins.SongOnPlatform
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Matching many songs, with a real database and plugins that are made of [answer] here. */
@RunWith(AndroidJUnit4::class)
class MatchRunnerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var matches: MatchRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var plugins = PluginsState()

    /** What was searched for, with the plugin's code. */
    private val asked = CopyOnWriteArrayList<Pair<String, String>>()
    private val atOnce = AtomicInteger()
    private val mostAtOnce = AtomicInteger()

    /** The songs found for some words; by default the very song. */
    @Volatile
    private var answer: suspend (words: String, code: String) -> String = { words, _ -> found(words.substringBefore(" by")) }

    private val engine = object : PluginEngine {
        override suspend fun load(script: PluginScript) = info(script.source)
        override suspend fun call(script: PluginScript, method: PluginMethod, arguments: String, timeoutMs: Long): String {
            val words = JSONArray(arguments).getString(0)
            asked += words to script.source
            mostAtOnce.accumulateAndGet(atOnce.incrementAndGet(), ::maxOf)
            try {
                return answer(words, script.source)
            } finally {
                atOnce.decrementAndGet()
            }
        }
        override fun unload(id: String) = Unit
        override fun close() = Unit
    }

    private fun info(platform: String) = """{"platform":"$platform","methods":["search"]}"""

    private fun plugin(platform: String): InstalledPlugin = runBlocking {
        InstalledPlugin("id-$platform", MusicPlugin.load(engine, PluginScript("x", platform)).info, hash = "1")
    }

    /** Songs are called "Song 1", their artist "by". */
    private fun found(title: String, artist: String = "by") =
        """{"data":[{"id":"of $title","title":"$title","artist":"$artist","duration":200}]}"""

    /** What the files of songs say, by their names. */
    private val tags = HashMap<String, SongOnPlatform>()
    private val reads = CopyOnWriteArrayList<String>()

    private fun runner(order: (List<Long>) -> List<Long> = { it }) = MatchRunner(
        scope, matches,
        songsOf = { what ->
            db.songDao().getStamps().map { SongToMatch(it.id, it.dateModified) }.filter { what !is MatchScope.Again || it.id in what.ids }
        },
        search = {
            SongSearch({ plugins }, { ArtistNames.Automatic }) { id ->
                val plugin = plugins.plugin(id)!!
                MusicPlugin.load(engine, PluginScript(id, plugin.platform))
            }
        },
        read = { file, _ ->
            reads += file.name
            tags[file.name]
        },
        order = order,
        pauseMs = 0,
    )

    private fun song(id: Long, title: String = "Song $id", hasFile: Boolean = false) = Song(
        id = id, uri = "content://$id", title = title, artist = "by", durationMs = 200_000, dateModified = 7,
        path = if (hasFile) File(folder.root, "$id.mp3").apply { writeText("") }.path else "/none/$id.mp3",
    )

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java)
            .allowMainThreadQueries().addCallback(AppDatabase.AppTagRows).build()
        matches = MatchRepository(db, plugins = { plugins }, artistNames = { ArtistNames.Automatic })
        plugins = PluginsState(listOf(plugin("P")))
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
    }

    private suspend fun MatchRunner.end(): MatchRun.Ended = withTimeout(20_000) { state.first { it is MatchRun.Ended } as MatchRun.Ended }

    private suspend fun MatchRunner.run(what: MatchScope = MatchScope.All): MatchRun.Ended {
        start(what)
        return end()
    }

    private suspend fun groups() = matches.proposals.first().sortedBy { it.songId }.map { it.songId to it.group }

    @Test
    fun `what files say is a match at once, the others are searched for, and neither twice`() = runBlocking {
        db.songDao().upsert((1L..4L).map { song(it, hasFile = it != 4L) })
        tags["1.mp3"] = SongOnPlatform("Gone", PlatformSong("7", "Song 1", "by", "", null, null, null, """{"id":"7"}"""))
        answer = { words, _ ->
            when {
                "2" in words -> found("Song 2")
                "3" in words -> found("Song 3", artist = "someone")
                else -> """{"data":[]}"""
            }
        }
        val runner = runner()
        assertEquals(MatchRun.Ended(MatchEnd.Done, fromFiles = 1, searched = 3), runner.run())
        assertEquals(listOf("1.mp3", "2.mp3", "3.mp3"), reads.sorted())
        assertEquals(setOf(1L), matches.matchedIds())
        assertEquals(listOf(2L to MatchGroup.Certain, 3L to MatchGroup.Unsure, 4L to MatchGroup.NotFound), groups())
        assertEquals(3, asked.size)

        assertEquals(MatchRun.Ended(MatchEnd.Done), runner.run())
        assertEquals(3 to 3, asked.size to reads.size)

        // A file that changed is read again; one whose match the user took away isn't, but is searched for.
        db.songDao().upsert(listOf(song(2, hasFile = true).copy(dateModified = 8)))
        matches.remove(1, "Gone")
        runner.run()
        assertEquals("2.mp3", reads.last())
        assertEquals(4, reads.size)
        assertEquals("Song 1 by", asked.last().first)
    }

    @Test
    fun `it is stopped at any time and goes on from there`() = runBlocking {
        db.songDao().upsert((1L..20L).map { song(it) })
        val gate = CompletableDeferred<Unit>()
        answer = { words, _ ->
            if (asked.size > 6) gate.await()
            found(words.substringBefore(" by"))
        }
        val runner = runner()
        runner.start(MatchScope.All)
        // The sixth is held back too when the seventh is asked for at the same time.
        withTimeout(20_000) { runner.state.first { it is MatchRun.Running && it.phase == MatchPhase.Searching && it.done >= 5 } }
        runner.stop()
        assertEquals(MatchEnd.Stopped, runner.end().end)
        val kept = groups().size
        assertTrue("$kept", kept in 5..7)
        gate.complete(Unit)
        asked.clear()
        assertEquals(MatchEnd.Done, runner.run().end)
        assertEquals(20 - kept, asked.size)
        assertEquals(20, groups().count { it.second == MatchGroup.Certain })
        assertTrue("${mostAtOnce.get()} at once", mostAtOnce.get() <= 2)
    }

    @Test
    fun `after several failures in a row it stops, and tries none of them twice`() = runBlocking {
        db.songDao().upsert((1L..30L).map { song(it) })
        answer = { _, _ -> throw PluginException(PluginException.Kind.TimedOut) }
        val ended = runner().run()
        assertEquals(MatchEnd.PluginFailed to PluginException.Kind.TimedOut, ended.end to ended.error)
        assertTrue("${asked.size}", asked.size in 5..6)
        assertEquals(asked.size, asked.map { it.first }.toSet().size)
        assertEquals("they are looked for next time", emptyList<Any>(), groups())

        asked.clear()
        answer = { words, _ ->
            if (words.startsWith("Song 1")) throw PluginException(PluginException.Kind.Failed) else found(words.substringBefore(" by"))
        }
        db.songDao().deleteByIds((12L..19L).toList())
        val more = runner().run()
        assertEquals("some may fail", MatchEnd.Done, more.end)
        assertEquals(3 to 19, more.failed to more.searched)
        assertEquals(22, asked.size)
    }

    @Test
    fun `a platform that only gives empty answers doesn't have the library marked as not found`() = runBlocking {
        db.songDao().upsert((1L..60L).map { song(it) })
        val isTired = AtomicBoolean()
        // It works for a while, with a few songs in a row it doesn't have, and then gives nothing any more.
        answer = { words, _ ->
            val id = words.removePrefix("Song ").removeSuffix(" by").toInt()
            if (id > 20) untilKept(20)
            if (id > 20) isTired.set(true)
            if (id in 3..12 || isTired.get()) empty else found("Song $id")
        }
        val ended = runner().run()
        assertEquals(MatchEnd.OnlyEmpty, ended.end)
        val kept = groups()
        assertEquals((3L..12L).toList(), kept.filter { it.second == MatchGroup.NotFound }.map { it.first })
        assertEquals((1L..20L).toList(), kept.map { it.first })
        assertEquals(20, ended.searched)
        val twice = asked.groupBy { it.first }.filterValues { it.size > 1 }.keys
        assertTrue("asked for what it had before: ${asked.map { it.first }}", twice.isNotEmpty() && twice.all { it in ((1..2) + (13..20)).map { id -> "Song $id by" } })
        // One song more may have been asked for, and without a pause that one may check too before the run has ended.
        assertTrue("${asked.size}", asked.size in 41..43)

        // Too few are left to tell: they aren't there.
        db.songDao().deleteByIds((30L..60L).toList())
        asked.clear()
        assertEquals(MatchRun.Ended(MatchEnd.Done, searched = 9), runner().run())
        assertEquals((21L..29L).toList(), groups().filter { it.second == MatchGroup.NotFound }.map { it.first }.drop(10))
    }

    private val empty = """{"data":[]}"""

    /**
     * Waits until something is kept for [count] songs. Two are searched for at the same time, and either may be
     * held up for as long as the other takes for many: for answers that depend on what came before.
     */
    private suspend fun untilKept(count: Int) {
        while (groups().size < count) delay(1)
    }

    /** Only knows the songs with a number that [isThere]. */
    private fun knowing(isThere: suspend (Int) -> Boolean): suspend (String, String) -> String = { words, _ ->
        val id = words.removePrefix("Song ").removeSuffix(" by").toInt()
        if (isThere(id)) found("Song $id") else empty
    }

    @Test
    fun `however many songs in a row a good platform doesn't have, the ones after them are searched for`() = runBlocking {
        db.songDao().upsert((1L..60L).map { song(it) })
        answer = knowing {
            if (it > 4) untilKept(4)
            it !in 5..49
        }
        assertEquals(MatchRun.Ended(MatchEnd.Done, searched = 60), runner().run())
        assertEquals((5L..49L).toList(), groups().filter { it.second == MatchGroup.NotFound }.map { it.first })
        assertEquals("it was checked twice", 62, asked.size)
        assertTrue("${mostAtOnce.get()} at once", mostAtOnce.get() <= 2)

        // None of a later run is there, but it is known what was.
        db.songDao().upsert((61L..85L).map { song(it) })
        assertEquals(MatchRun.Ended(MatchEnd.Done, searched = 25), runner().run())
    }

    @Test
    fun `a song that is matched on the platform tells whether it answers`() = runBlocking {
        db.songDao().upsert((1L..25L).map { song(it) } + song(100))
        db.backupDao().insertMatches(listOf(SongMatch(100, "P", "x", "Song 100", "by", "", null, 1, "{}")))
        answer = knowing { false }
        assertEquals(MatchRun.Ended(MatchEnd.OnlyEmpty), runner().run())
        assertEquals(emptyList<Any>(), groups())
        answer = knowing { it == 100 }
        assertEquals(MatchRun.Ended(MatchEnd.Done, searched = 25), runner().run())
        assertEquals(25, groups().count { it.second == MatchGroup.NotFound })
    }

    @Test
    fun `when checking the platform fails, nothing is kept as not found`() = runBlocking {
        db.songDao().upsert((1L..22L).map { song(it) } + song(100))
        db.backupDao().insertMatches(listOf(SongMatch(100, "P", "x", "Song 100", "by", "", null, 1, "{}")))
        val none = knowing { false }
        answer = { words, code -> if ("100" in words) throw PluginException(PluginException.Kind.TimedOut) else none(words, code) }
        assertEquals("too few are left for it to give up", MatchRun.Ended(MatchEnd.Done, failed = 3, error = PluginException.Kind.TimedOut), runner().run())
        assertEquals(emptyList<Any>(), groups())
        db.songDao().upsert((23L..60L).map { song(it) })
        val ended = runner().run()
        assertEquals(MatchEnd.PluginFailed, ended.end)
        // The other search may have been about to check it as well.
        assertTrue("${ended.failed}", ended.failed in 5..6)
        assertEquals(emptyList<Any>(), groups())
    }

    @Test
    fun `with nothing known to check with, later runs still get to the other songs`() = runBlocking {
        db.songDao().upsert((1L..60L).map { song(it) })
        answer = knowing { it > 50 }
        assertEquals("in their order they would be in the way each time", MatchRun.Ended(MatchEnd.OnlyEmpty), runner().run())
        assertEquals(emptyList<Any>(), groups())
        // By chance each time, but a run ends at its beginning in about one of ninety.
        val runs = generateSequence { runBlocking { runner { it.shuffled() }.run().end } }.take(30).takeWhile { it != MatchEnd.Done }.toList()
        assertTrue("$runs", runs.all { it == MatchEnd.OnlyEmpty } && runs.size < 30)
        assertEquals(50, groups().count { it.second == MatchGroup.NotFound })
        assertEquals((51L..60L).toList(), groups().filter { it.second == MatchGroup.Certain }.map { it.first })
    }

    @Test
    fun `without a plugin files are read all the same`() = runBlocking {
        db.songDao().upsert(listOf(song(1, hasFile = true), song(2)))
        tags["1.mp3"] = SongOnPlatform("Gone", PlatformSong("7", "Song 1", "by", "", null, null, null, """{"id":"7"}"""))
        plugins = PluginsState()
        assertEquals(MatchRun.Ended(MatchEnd.NoPlugin, fromFiles = 1), runner().run())
        plugins = PluginsState(listOf(plugin("P").copy(isEnabled = false)))
        assertEquals(MatchEnd.NoPlugin, runner().run().end)
        assertEquals(0, asked.size)
    }

    @Test
    fun `a plugin that is replaced or deleted meanwhile isn't asked any more`() = runBlocking {
        db.songDao().upsert((1L..10L).map { song(it) })
        // Not made in the answer below: that waits for one of the threads it is given on.
        val onlyQ = PluginsState(listOf(plugin("Q")))
        plugins = PluginsState(listOf(plugin("P"), plugin("Q")))
        val askedOfP = AtomicInteger()
        answer = { words, code ->
            if (asked.size >= 4) plugins = onlyQ
            if (code == "P") askedOfP.incrementAndGet()
            found(words.substringBefore(" by"))
        }
        assertEquals(MatchEnd.Done, runner().run().end)
        val platforms = matches.proposals.first().groupBy { it.platform }.mapValues { it.value.size }
        assertEquals(10, platforms.values.sum())
        // One more may have been under way.
        assertTrue("${askedOfP.get()}", askedOfP.get() in 4..5)
        assertEquals(askedOfP.get(), platforms["P"])

        db.songDao().upsert((11L..20L).map { song(it) })
        asked.clear()
        answer = { words, _ ->
            if (asked.size >= 3) plugins = PluginsState()
            found(words.substringBefore(" by"))
        }
        assertEquals(MatchEnd.NoPlugin, runner().run().end)
        assertTrue("${asked.size}", asked.size <= 4)
    }

    @Test
    fun `a call that ends as the plugin is changed is made once more`() = runBlocking {
        db.songDao().upsert(listOf(song(1)))
        answer = { words, _ ->
            if (asked.size == 1) throw PluginException(PluginException.Kind.Unloaded) else found(words.substringBefore(" by"))
        }
        assertEquals(MatchRun.Ended(MatchEnd.Done, searched = 1), runner().run())
        assertEquals(2, asked.size)
    }

    @Test
    fun `songs that get other ids or are gone meanwhile don't get another's match`() = runBlocking {
        db.songDao().upsert((1L..6L).map { song(it) })
        val isRenumbered = AtomicBoolean()
        answer = { words, _ ->
            if (asked.size >= 2 && isRenumbered.compareAndSet(false, true)) {
                // As after the phone rebuilt its index: every id is another song's.
                db.songDao().deleteByIds((1L..6L).toList())
                db.songDao().upsert((1L..5L).map { song(it, title = "Song ${it + 1}") } + song(7, "Song 1"))
            }
            found(words.substringBefore(" by"))
        }
        assertEquals(MatchEnd.Done, runner().run().end)
        val titles = db.songDao().getAll((1L..7L).toList()).associate { it.id to it.title }
        val shown = matches.proposals.first()
        shown.forEach { assertEquals(titles[it.songId], it.title) }
        assertTrue("those with a new id are found in the end", shown.any { it.songId == 7L })
    }

    @Test
    fun `a backup restored meanwhile goes first`() = runBlocking {
        db.songDao().upsert((1L..4L).map { song(it) })
        answer = { words, _ ->
            if (asked.size >= 1) {
                db.backupDao().insertMatches((1L..4L).map { SongMatch(it, "Q", "restored", "x", "", "", null, 1, "{}") })
            }
            found(words.substringBefore(" by"))
        }
        assertEquals(MatchEnd.Done, runner().run().end)
        assertEquals(emptyList<Any>(), groups())
        assertEquals(setOf(1L, 2L, 3L, 4L), matches.matchedIds())
    }

    @Test
    fun `songs of a platform without a plugin can be found on another as well`() = runBlocking {
        db.songDao().upsert((1L..3L).map { song(it) })
        db.backupDao().insertMatches(listOf(1L, 2L).map { SongMatch(it, "Gone", "$it", "x", "", "", null, 1, "{}") })
        runner().run()
        assertEquals("they are matched", listOf(3L to MatchGroup.Certain), groups())
        runner().run(MatchScope.OnPlatform("Gone"))
        assertEquals(listOf(1L, 2L, 3L), groups().map { it.first })
        assertEquals(2, matches.confirm(mapOf(1L to "of Song 1", 2L to "of Song 2")))
        assertEquals(listOf("Gone", "P"), db.matchDao().get(1).map { it.platform }.sorted())
        asked.clear()
        runner().run(MatchScope.OnPlatform("Gone"))
        assertEquals(0, asked.size)
    }

    private suspend fun platforms() = matches.proposals.first().associate { it.songId to it.platform }

    @Test
    fun `songs that weren't found are tried on another platform, and not on the first again`() = runBlocking {
        plugins = PluginsState(listOf(plugin("P"), plugin("Q")))
        db.songDao().upsert((1L..6L).map { song(it) })
        db.backupDao().insertMatches(listOf(SongMatch(1, "Gone", "1", "x", "", "", null, 1, "{}")))
        answer = { words, code -> if (code == "Q" && ("2" in words || "3" in words)) found(words.substringBefore(" by")) else empty }
        runner().run()
        runner().run(MatchScope.OnPlatform("Gone"))
        assertEquals((1L..6L).map { it to MatchGroup.NotFound }, groups())
        assertEquals("the first only", setOf("P"), asked.map { it.second }.toSet())
        db.songDao().upsert(listOf(song(7)))
        asked.clear()
        val again = MatchScope.Again((1L..5L).toSet(), "Q")
        assertEquals(MatchRun.Ended(MatchEnd.Done, searched = 5, isRetry = true), runner().run(again))
        assertEquals((1..5).map { "Song $it by" to "Q" }, asked.sortedBy { it.first })
        assertEquals(setOf(2L, 3L), groups().filter { it.second == MatchGroup.Certain }.map { it.first }.toSet())
        assertEquals(mapOf(1L to "Q", 2L to "Q", 3L to "Q", 4L to "Q", 5L to "Q", 6L to "P"), platforms())

        // The user wants none of what was found for one, and an ordinary run follows.
        matches.reject(2, "Q", "words", matches.proposal(2)!!.songs)
        asked.clear()
        assertEquals(MatchRun.Ended(MatchEnd.Done, searched = 1), runner().run())
        assertEquals(listOf("Song 7 by" to "P"), asked.toList())
        assertEquals("nothing goes on to the next one by itself", "P", platforms()[7L])
    }

    @Test
    fun `a retry that is stopped or can't go on leaves the songs where they were`() = runBlocking {
        plugins = PluginsState(listOf(plugin("P"), plugin("Q")))
        db.songDao().upsert((1L..4L).map { song(it) })
        answer = { _, _ -> empty }
        runner().run()
        val before = groups()
        asked.clear()
        val gate = CompletableDeferred<Unit>()
        answer = { words, _ ->
            gate.await()
            found(words.substringBefore(" by"))
        }
        val again = MatchScope.Again((1L..4L).toSet(), "Q")
        val runner = runner()
        runner.start(again)
        withTimeout(20_000) { runner.state.first { it is MatchRun.Running && it.phase == MatchPhase.Searching && it.platform == "Q" } }
        runner.stop()
        assertEquals(MatchRun.Ended(MatchEnd.Stopped, isRetry = true), runner.end())
        assertEquals(before, groups())

        asked.clear()
        plugins = PluginsState(listOf(plugin("P"), plugin("Q").copy(isEnabled = false)))
        val ended = runner().run(again)
        assertEquals(MatchEnd.PluginFailed to PluginException.Kind.NotLoaded, ended.end to ended.error)
        assertEquals("no other is asked in its place", emptyList<Any>(), asked)
        assertEquals(before, groups())
    }

    @Test
    fun `songs of other platforms tell whether one that was never asked answers`() = runBlocking {
        plugins = PluginsState(listOf(plugin("P"), plugin("Q")))
        db.songDao().upsert((1L..45L).map { song(it) } + song(100))
        answer = knowing {
            if (it != 100) untilKept(1)
            it == 100
        }
        assertEquals(MatchRun.Ended(MatchEnd.Done, searched = 46), runner { it.sortedDescending() }.run())
        val again = MatchScope.Again((1L..45L).toSet(), "Q")
        asked.clear()
        assertEquals(MatchRun.Ended(MatchEnd.Done, searched = 45, isRetry = true), runner().run(again))
        assertTrue("Song 100 by" to "Q" in asked)
        answer = { _, _ -> empty }
        assertEquals(MatchRun.Ended(MatchEnd.OnlyEmpty, isRetry = true), runner().run(again))
    }

    // --- Whether two names are one platform

    private fun trial(methods: String, more: suspend (PluginMethod, JSONObject) -> String): TrialResult = runBlocking {
        val given = CopyOnWriteArrayList<JSONObject>()
        val engine = object : PluginEngine {
            override suspend fun load(script: PluginScript) = """{"platform":"P","methods":$methods}"""
            override suspend fun call(script: PluginScript, method: PluginMethod, arguments: String, timeoutMs: Long): String {
                val item = JSONArray(arguments).getJSONObject(0)
                given += item
                return more(method, item)
            }
            override fun unload(id: String) = Unit
            override fun close() = Unit
        }
        val some = listOf("晴天", "Rain").mapIndexed { i, title ->
            SongMatch(i + 1L, "A", "$i", title, "by", "", 200_000, 1, """{"id":"$i","title":"$title","artist":"by","private":"$i"}""")
        }
        AliasTrial.run(MusicPlugin.load(engine, PluginScript("x", "x")), some).also {
            assertTrue("the plugin isn't told what they are called", given.none { it.has("title") || it.has("artist") })
            assertTrue(given.all { it.getString("private") == it.getString("id") })
        }
    }

    @Test
    fun `a plugin is another platform's when it calls the songs something else`() {
        fun titled(vararg titles: String) = trial("""["getMusicInfo"]""") { _, item -> """{"title":"${titles[item.getInt("id")]}"}""" }
        assertEquals(TrialResult.Verdict.Same, titled("晴天 (Live)", "rain").verdict)
        assertEquals(TrialResult.Verdict.Different, titled("晴天", "Sea").verdict)
        assertEquals(listOf("晴天" to "晴天", "Rain" to "Sea"), titled("晴天", "Sea").songs.map { it.title to it.answer })
        assertEquals("it says nothing", TrialResult.Verdict.Unknown, trial("""["getMusicInfo"]""") { _, _ -> """{"artwork":"x"}""" }.verdict)
        assertEquals(TrialResult.Verdict.Unknown, trial("""["search"]""") { _, _ -> "null" }.verdict)
        assertEquals(TrialResult.Verdict.Unknown, trial("""["getMusicInfo"]""") { _, _ -> throw PluginException(PluginException.Kind.Failed) }.verdict)
    }

    @Test
    fun `lyrics tell it where nothing else does`() {
        fun lyrics(text: String) = trial("""["getMusicInfo","getLyric"]""") { method, _ ->
            if (method == PluginMethod.Lyrics) JSONObject().put("rawLrc", text).toString() else "null"
        }
        assertEquals(TrialResult.Verdict.Same, lyrics("[00:00.00]晴天 - by\n[00:01.00]la").verdict)
        assertEquals("not both can be right", TrialResult.Verdict.Different, lyrics("[ti:晴天]\n[00:01.00]la").verdict)
        assertEquals(TrialResult.Verdict.Unknown, lyrics("[00:01.00]la\n[00:02.00]la").verdict)
    }
}
