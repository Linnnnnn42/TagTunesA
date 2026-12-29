package io.github.linnnnnn42.tagtunesa.data.match

import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.MatchCheck
import io.github.linnnnnn42.tagtunesa.data.db.MatchProposalLine
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongSought
import io.github.linnnnnn42.tagtunesa.data.library.AudioFile
import io.github.linnnnnn42.tagtunesa.data.library.RemovalJournal
import io.github.linnnnnn42.tagtunesa.data.library.RemovalPlan
import io.github.linnnnnn42.tagtunesa.data.library.SongRemover
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.Likeness
import io.github.linnnnnn42.tagtunesa.domain.SongCandidates
import io.github.linnnnnn42.tagtunesa.domain.SongRemoval
import io.github.linnnnnn42.tagtunesa.plugins.InstalledPlugin
import io.github.linnnnnn42.tagtunesa.plugins.PlatformSong
import io.github.linnnnnn42.tagtunesa.plugins.PluginInfo
import io.github.linnnnnn42.tagtunesa.plugins.PluginMethod
import io.github.linnnnnn42.tagtunesa.plugins.PluginsState
import io.github.linnnnnn42.tagtunesa.plugins.SongOnPlatform
import io.github.linnnnnn42.tagtunesa.ui.unhurried
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/** The matches of songs and what is to be confirmed, against a real database. */
@RunWith(AndroidJUnit4::class)
class MatchRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var matches: MatchRepository
    private var time = 0L
    private var plugins = PluginsState()

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java)
            .allowMainThreadQueries().addCallback(AppDatabase.AppTagRows).build()
        matches = MatchRepository(db, plugins = { plugins }, artistNames = { ArtistNames.Automatic }, now = { ++time })
        db.songDao().upsert((1L..4L).map(::song))
    }

    @After
    fun tearDown() = db.close()

    private fun plugin(platform: String) =
        InstalledPlugin("id-$platform", PluginInfo(platform, "1", null, null, null, setOf(PluginMethod.Search), null, emptyList(), emptyList(), emptyList()), hash = "1")

    private fun song(id: Long, title: String = "Song $id") = Song(
        id = id, uri = "content://$id", path = "/m/$id.mp3", title = title, artist = "A", durationMs = 200_000, dateModified = 7,
    )

    private fun found(id: String, title: String, artist: String = "A", seconds: Int? = 200, more: String = "") = PlatformSong(
        id, title, artist, album = "", durationMs = seconds?.let { it * 1000L }, coverUrl = null, alias = null,
        raw = JSONObject().put("id", id).put("title", title).put("artist", artist).putOpt("duration", seconds).put("private", more).toString(),
    )

    private suspend fun sought(id: Long): SongSought = db.matchDao().getSought(id)!!

    private suspend fun propose(id: Long, vararg found: PlatformSong, platform: String = "P"): Boolean {
        val sought = sought(id)
        return matches.propose(sought, platform, "words", SongCandidates.rank(sought.facts, found.toList(), ArtistNames.Automatic, PlatformSong::facts))
    }

    private suspend fun lines() = matches.proposals.first().sortedBy { it.songId }

    private suspend fun ids(song: Long) = db.matchDao().get(song).associate { it.platform to it.itemId }

    @Test
    fun `a song has one match per platform, and a bounded number of them`() = runBlocking {
        assertTrue(matches.set(1, SongOnPlatform("P", found("a", "Song 1", more = "x"))))
        assertTrue(matches.set(1, SongOnPlatform("Q", found("b", "Song 1"))))
        assertTrue(matches.set(1, SongOnPlatform("P", found("c", "Other", more = "y"))))
        assertEquals(mapOf("P" to "c", "Q" to "b"), ids(1))
        val stored = db.matchDao().get(1).first { it.platform == "P" }.song()
        assertEquals("Other", stored.title)
        assertEquals("y", JSONObject(stored.raw).getString("private"))
        assertFalse("a song that is gone", matches.set(99, SongOnPlatform("P", found("a", "x"))))

        repeat(MatchRepository.MAX_PLATFORMS + 5) { matches.set(2, SongOnPlatform("P$it", found("$it", "Song 2"))) }
        assertEquals(MatchRepository.MAX_PLATFORMS, ids(2).size)
        assertTrue("P${MatchRepository.MAX_PLATFORMS + 4}" in ids(2))
    }

    @Test
    fun `what a plugin gave is cut down to its short fields when it is long`() = runBlocking {
        val title = "\"".repeat(500)
        matches.set(1, SongOnPlatform("P", found("a", title, more = "x".repeat(20_000))))
        val stored = db.matchDao().get(1).single()
        assertTrue("${stored.raw.length}", stored.raw.length <= MatchLimits.MAX_RAW)
        assertEquals("a", JSONObject(stored.raw).getString("id"))
        assertEquals(title, stored.song().title)
        propose(2, found("b", "Song 2", seconds = null, more = "x".repeat(20_000)))
        assertEquals(listOf("b"), matches.proposal(2)!!.songs.map { it.id })
    }

    @Test
    fun `only what is certain is ticked, and nothing is a match before it is confirmed`() = runBlocking {
        propose(1, found("live", "Song 1 (Live)"), found("a", "Song 1"))
        propose(2, *Array(8) { found("$it", "Song 2 (Live)") })
        propose(3, found("x", "Something"))
        assertEquals(
            listOf(Triple(1L, MatchGroup.Certain, true), Triple(2L, MatchGroup.Unsure, false), Triple(3L, MatchGroup.NotFound, false)),
            lines().map { Triple(it.songId, it.group, it.isTicked) },
        )
        assertEquals(MatchRepository.MAX_CANDIDATES, matches.proposal(2)!!.songs.size)
        assertEquals(emptyList<Long>(), db.matchDao().getMatchedIds())

        // Not ticked, or shown as something else.
        assertEquals(0, matches.confirm(mapOf(2L to "0", 1L to "live")))
        matches.setTicked(mapOf(1L to "a"), false)
        assertEquals(0, matches.confirm(mapOf(1L to "a")))
        matches.setTicked(mapOf(1L to "live"), true)
        assertFalse("shown as something else", lines().first().isTicked)
        matches.setTicked(mapOf(1L to "a", 3L to ""), true)
        assertFalse("there is nothing to tick", lines().last().isTicked)
        assertEquals(1, matches.confirm(mapOf(1L to "a", 3L to "")))
        assertEquals(mapOf("P" to "a"), ids(1))
        assertEquals(listOf(2L, 3L), lines().map { it.songId })
    }

    @Test
    fun `the user can choose another, or say that it is none`() = runBlocking {
        propose(1, found("a", "Song 1 (Live)"), found("b", "Song 1 (Remix)"))
        val songs = matches.proposal(1)!!.songs
        assertTrue(matches.choose(1, "P", "words", songs, songs.last()))
        assertEquals(songs.last().id to true, lines().single().let { it.itemId to it.isTicked })
        assertEquals(songs.map { it.id }, matches.proposal(1)!!.songs.map { it.id })
        assertEquals(1, matches.confirm(mapOf(1L to songs.last().id)))

        propose(2, found("c", "Song 2 (Live)"))
        assertFalse(matches.proposal(2)!!.isRejected)
        matches.reject(2, "P", "words", matches.proposal(2)!!.songs)
        assertEquals(MatchGroup.NotFound to "", lines().single().let { it.group to it.itemId })
        assertTrue("not the same as finding nothing", matches.proposal(2)!!.isRejected)
        propose(3)
        assertFalse(matches.proposal(3)!!.isRejected)
        propose(3, found("c", "Song 3 (Live)"), platform = "Q")
        matches.reject(3, "P", "words", songs)
        assertEquals("what another platform has stays", "c", matches.proposal(3)!!.itemId)
        db.matchDao().deleteProposal(3)
        assertFalse("found with other words", matches.choose(99, "P", "x", songs, songs.first()))
        assertTrue(matches.choose(2, "P", "other words", songs, songs.first()))
        assertEquals("other words" to MatchGroup.Unsure.code, matches.proposal(2)!!.let { it.words to it.state })
    }

    @Test
    fun `what was found before is put in the new order, but for what the user or the song has changed`() = runBlocking {
        db.songDao().upsert((5L..8L).map(::song))
        // As an earlier version stored them: the one of another length first.
        suspend fun store(id: Long, likeness: Likeness = Likeness.Possible) {
            val songs = listOf(found("short", "Song $id", seconds = 100), found("dj", "Song $id (DJ版)", more = "x"))
            assertTrue(matches.propose(sought(id), "P", "words", songs.map { it to likeness }))
        }
        for (id in 1L..7L) store(id, if (id == 4L) Likeness.Certain else Likeness.Possible)
        propose(8)
        matches.setTicked(mapOf(2L to "short"), true)
        // Chosen by hand and unticked again: not the first of them.
        val songs = matches.proposal(3)!!.songs
        val three = songs + found("same", "Song 3 (Live)")
        matches.choose(3, "P", "words", three, three[1])
        matches.setTicked(mapOf(3L to "dj"), false)
        matches.setTicked(mapOf(4L to "short"), false)
        matches.reject(5, "P", "words", songs)
        db.songDao().upsert(listOf(song(6, "Corrected")))
        suspend fun all() = (1L..8L).associateWith { matches.proposal(it) }
        val before = all()

        matches.reorderUnsure()
        val after = all()
        for (id in listOf(1L, 7L)) {
            val proposal = after.getValue(id)!!
            assertEquals(listOf("dj", "short"), proposal.songs.map { it.id })
            assertEquals("x", JSONObject(proposal.songs.first().raw).getString("private"))
            assertEquals(listOf("dj", "Song $id (DJ版)", 200_000L, false), listOf(proposal.itemId, proposal.title, proposal.durationMs, proposal.isTicked))
            assertEquals(before.getValue(id)!!.let { Triple(it.platform, it.words, it.state) }, proposal.let { Triple(it.platform, it.words, it.state) })
        }
        assertEquals(before - setOf(1L, 7L), after - setOf(1L, 7L))
        db.songDao().upsert(listOf(song(6)))
        assertEquals("another song's, and left as it was", "short", matches.proposal(6)!!.itemId)

        // As after it was cut short.
        val again = all() - 6L
        matches.reorderUnsure()
        assertEquals(again, all() - 6L)
    }

    @Test
    fun `a search that ends late changes nothing`() = runBlocking {
        val before = sought(1)
        db.songDao().upsert(listOf(song(1, "Another")))
        assertFalse("the id is another song's now", matches.propose(before, "P", "w", emptyList()))
        matches.set(2, SongOnPlatform("Q", found("q", "Song 2")))
        assertFalse("matched by hand meanwhile", propose(2, found("a", "Song 2")))
        propose(3, found("a", "Song 3"))
        assertFalse("there is something to confirm", propose(3, found("b", "Song 3")))
        propose(4)
        assertTrue("not found there, but elsewhere", propose(4, found("b", "Song 4"), platform = "Q"))
        assertEquals("Q", lines().last().platform)
    }

    @Test
    fun `what was found for a song that has changed since isn't confirmed, but looked for again`() = runBlocking {
        for (id in 1L..3L) propose(id, found("a$id", "Song $id"))
        propose(4)
        val shown = lines().filter { it.isTicked }.associate { it.songId to it.itemId }
        assertEquals(setOf(1L, 2L, 3L), shown.keys)
        // Nothing of the tags changed for the third, and the fourth wasn't found by its old title.
        db.songDao().upsert(
            listOf(song(1, "Corrected"), song(2).copy(artists = "A\u0000B"), song(3).copy(dateModified = 8, lyrics = "la"), song(4, "Right")),
        )
        assertEquals(listOf(3L), lines().map { it.songId })
        assertEquals(listOf(1L, 2L, 4L), matches.unsearched(listOf(1, 2, 3, 4)))
        assertEquals(1, matches.confirm(shown))
        assertEquals(setOf(3L), matches.matchedIds())
        assertTrue(propose(1, found("b", "Corrected (Live)")))
        assertEquals("b" to false, lines().single().let { it.itemId to it.isTicked })
    }

    @Test
    fun `a song that isn't on the first platform isn't looked for there again, whatever others have`() = runBlocking {
        fun first(platform: String) {
            plugins = PluginsState(listOf(plugin(platform)))
        }
        first("P")
        val ids = listOf(1L, 2L, 3L, 4L)
        ids.forEach { propose(it) }
        propose(1, platform = "Q")
        propose(2, found("a", "Song 2 (Live)"), platform = "Q")
        matches.reject(2, "Q", "words", matches.proposal(2)!!.songs)
        assertEquals("to try them again", ids, matches.unsearched(ids, isMatchedToo = true, retriedOn = "P"))
        assertEquals("not on either", listOf("Q", "Q", "P", "P"), lines().map { it.platform })
        assertEquals(emptyList<Long>(), matches.unsearched(ids))
        assertEquals(ids, matches.missedIdsOn("P").first().sorted())
        first("Q")
        assertEquals("nor there, now that it comes first", listOf(3L, 4L), matches.unsearched(ids))
        first("R")
        assertEquals(ids, matches.unsearched(ids))

        // Not the same song any more, or matched and then not any more.
        first("P")
        db.songDao().upsert(listOf(song(1, "Corrected")))
        matches.set(2, SongOnPlatform("Q", found("b", "Song 2")))
        assertEquals(listOf(1L), matches.unsearched(ids))
        matches.remove(2, "Q")
        assertEquals(listOf(1L, 2L), matches.unsearched(ids))
    }

    @Test
    fun `what the platform adds to the title is kept to be shown`() = runBlocking {
        val musicBox = found("a", "Song 1").let { it.copy(alias = "八音盒版", raw = JSONObject(it.raw).put("alias", "八音盒版").toString()) }
        propose(1, musicBox)
        assertEquals(Triple(MatchGroup.Unsure, "八音盒版", false), lines().single().let { Triple(it.group, it.alias, it.isTicked) })
        assertEquals("八音盒版", matches.proposal(1)!!.songs.single().alias)
    }

    @Test
    fun `what a file says is taken once, and not again when the user took it away`() = runBlocking {
        val sought = sought(1)
        assertTrue(matches.setFromFile(sought, SongOnPlatform("P", found("a", "Song 1"))))
        assertEquals(listOf(MatchCheck(1, 7)), db.matchDao().getChecks())
        matches.remove(1, "P")
        assertEquals(listOf(MatchCheck(1, MatchCheck.NEVER)), db.matchDao().getChecks())
        assertEquals(emptyMap<String, String>(), ids(1))

        matches.set(2, SongOnPlatform("Q", found("q", "Song 2")))
        assertFalse(matches.setFromFile(sought(2), SongOnPlatform("P", found("a", "Song 2"))))
        val changed = sought(3).copy(dateModified = 6)
        assertFalse("the file changed since", matches.setFromFile(changed, SongOnPlatform("P", found("a", "Song 3"))))
        assertEquals(mapOf("Q" to "q"), ids(2))
        assertEquals(emptyMap<String, String>(), ids(3))
    }

    @Test
    fun `a copy that stays takes the matches over, but keeps its own`() = runBlocking {
        val journal = object : RemovalJournal {
            var plan: RemovalPlan? = null
            override suspend fun removalPlan() = plan
            override suspend fun setRemovalPlan(plan: RemovalPlan?) {
                this.plan = plan
            }
            override suspend fun renumberSongs(newIds: Map<Long, Long>) = Unit
        }
        val remover = SongRemover(db, journal)
        matches.set(1, SongOnPlatform("P", found("own", "Song 1")))
        matches.set(2, SongOnPlatform("P", found("other", "Song 1")))
        matches.set(2, SongOnPlatform("Q", found("q", "Song 1")))
        propose(3, found("c", "Song 3"))
        remover.begin(listOf(SongRemoval(2, listOf(1)), SongRemoval(3, listOf(4))))
        remover.removeGone(setOf(2, 3))
        assertEquals(mapOf("P" to "own", "Q" to "q"), ids(1))
        assertNull("only what is confirmed", matches.proposal(4))

        // The same song under another id takes everything along.
        propose(4, found("d", "Song 4"))
        matches.setFromFile(sought(4), null)
        fun file(id: Long) = AudioFile(
            id = id, uri = Uri.parse("content://$id"), path = "/m/new$id.mp3", filename = "new$id.mp3", inMusicDir = true, title = null,
            artist = null, album = null, albumId = null, durationMs = 1, dateModified = 7, dateAdded = 1, size = 1,
        )
        remover.renumber(mapOf(1L to file(10), 4L to file(40)))
        assertEquals(mapOf("P" to "own", "Q" to "q"), ids(10))
        assertEquals("d", matches.proposal(40)?.itemId)
        assertEquals(listOf(MatchCheck(40, 7)), db.matchDao().getChecks())
        assertEquals(1, matches.confirm(mapOf(4L to "d", 40L to "d")))
    }

    @Test
    fun `while a run stores one result after another they are read now and then, but what the user does at once`() = runBlocking {
        db.songDao().upsert((1L..40L).map(::song))
        val isRunning = MutableStateFlow(true)
        val read = MutableStateFlow<List<MatchProposalLine>>(emptyList())
        val reads = AtomicInteger()
        val gap = 1_500L
        val reading = launch(Dispatchers.Default) {
            matches.proposals.onEach { reads.incrementAndGet() }.unhurried(isRunning, matches.changes, gap).collect { read.value = it }
        }
        suspend fun until(condition: (List<MatchProposalLine>) -> Boolean) = withTimeout(20_000) { read.first(condition) }
        val start = System.nanoTime()
        for (id in 1L..40L) propose(id, found("a$id", "Song $id"))
        until { it.size == 40 }
        val spans = (System.nanoTime() - start) / 1_000_000 / gap
        assertTrue("${reads.get()} times in $spans gaps", reads.get() <= spans + 3)

        delay(gap / 5)
        val before = System.nanoTime()
        matches.setTicked(mapOf(1L to "a1"), false)
        until { lines -> lines.any { !it.isTicked } }
        assertTrue("shown at once", (System.nanoTime() - before) / 1_000_000 < gap / 2)
        db.matchDao().deleteProposal(40)
        isRunning.value = false
        until { it.size == 39 }
        reading.cancel()
    }
}
