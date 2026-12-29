package io.github.linnnnnn42.tagtunesa.data.library

import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.SavedSession
import io.github.linnnnnn42.tagtunesa.data.SettingsRepository
import io.github.linnnnnn42.tagtunesa.data.db.AiSuggestionCache
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.PlayRecord
import io.github.linnnnnn42.tagtunesa.data.db.Preset
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongComment
import io.github.linnnnnn42.tagtunesa.data.db.SongMatch
import io.github.linnnnnn42.tagtunesa.data.db.SongStamp
import io.github.linnnnnn42.tagtunesa.data.db.SongTag
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.domain.DuplicateKind
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.NotDuplicates
import io.github.linnnnnn42.tagtunesa.domain.SongRemoval
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLog

/** Deleted duplicates hand over their tags, plays, comments and preset covers, against a real database. */
@RunWith(AndroidJUnit4::class)
class SongRemoverTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: AppDatabase
    private lateinit var remover: SongRemover
    private var now = 1_000L
    private var waits = 0

    private val journal = object : RemovalJournal {
        var plan: RemovalPlan? = null
        override suspend fun removalPlan() = plan
        override suspend fun setRemovalPlan(plan: RemovalPlan?) {
            this.plan = plan
        }
        override suspend fun renumberSongs(newIds: Map<Long, Long>) {
            plan = plan?.renumbered(newIds)
        }
    }

    private var preset = 0L

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(AppDatabase.AppTagRows)
            .build()
        remover = SongRemover(db, journal, now = { now },waitForSystem = { waits++ })
        db.songDao().upsert((1L..4L).map { Song(id = it, uri = "content://$it", title = "song $it") })
        listOf(10L to "a", 11L to "b", 12L to "c").forEach { (id, name) -> db.tagDao().insertTag(Tag(id = id, name = name)) }
        listOf(1L to 10L, 1L to 11L, 2L to 11L, 2L to 12L, 3L to 12L).forEach { (s, t) -> db.tagDao().insertLink(SongTag(s, t)) }
        listOf(1L, 1L, 2L, 2L, 2L, 3L).forEach { db.playDao().insert(PlayRecord(songId = it, startedAt = 5, counted = true)) }
        listOf(1L to "1a", 2L to "2a", 2L to "2b", 3L to "3a").forEachIndexed { i, (song, text) ->
            db.commentDao().insert(SongComment(songId = song, text = text, createdAt = i + 1L))
        }
        preset = db.presetDao().insertPreset(Preset(name = "p", coverSongId = 2))
    }

    @After
    fun tearDown() = db.close()

    private data class Library(
        val songs: Set<Long>,
        val tags: Map<Long, Set<Long>>,
        val plays: Map<Long, Int>,
        /** Each song's, the newest first. */
        val comments: Map<Long, List<String>>,
        val cover: Long?,
    )

    private suspend fun library() = Library(
        songs = db.songDao().getStamps().mapTo(HashSet()) { it.id },
        tags = db.tagDao().getAllLinks().groupBy({ it.songId }, { it.tagId }).mapValues { it.value.toSet() },
        plays = db.playDao().observeStats().first().associate { it.songId to it.playCount },
        comments = db.songDao().getStamps().associate { song -> song.id to db.commentDao().observe(song.id).first().map { it.text } }
            .filterValues { it.isNotEmpty() },
        cover = db.presetDao().getPreset(preset)?.coverSongId,
    )

    private val merged = Library(
        songs = setOf(1, 3, 4),
        tags = mapOf(1L to setOf(10L, 11L, 12L), 3L to setOf(12L)),
        plays = mapOf(1L to 5, 3L to 1),
        comments = mapOf(1L to listOf("2b", "2a", "1a"), 3L to listOf("3a")),
        cover = 1,
    )

    @Test
    fun `tags and comments join, plays add up and the cover moves`() = runBlocking {
        remover.begin(listOf(SongRemoval(2, listOf(1, 3))))
        assertEquals(RemovalOutcome(setOf(2), 1, 0), remover.finish(lookFor = gone(2)))
        assertEquals(merged, library())
        assertNull(journal.plan)
    }

    /** The files of [ids] are gone, those of the other songs there. */
    private fun gone(vararg ids: Long): suspend (Set<Long>) -> Map<Long, FileState> =
        { all -> all.associateWith { if (it in ids) FileState.Gone else FileState.There } }

    @Test
    fun `a scan that notices first hands over the same`() = runBlocking {
        remover.begin(listOf(SongRemoval(2, listOf(1))))
        remover.removeGone(setOf(2))
        assertEquals(merged, library())
        // The answer then finds it done, and still tells what went.
        assertEquals(RemovalOutcome(setOf(2), 1, 0), remover.finish(lookFor = gone(2)))
        assertEquals(merged, library())
    }

    @Test
    fun `a request turned down changes nothing`() = runBlocking {
        val before = library()
        remover.begin(listOf(SongRemoval(2, listOf(1))))
        assertEquals("nothing moves while the user is asked", before, library())
        assertEquals(RemovalOutcome(emptySet(), 0, 0), remover.finish(agreed = false, lookFor = gone()))
        assertEquals(before, library())
        assertNull(journal.plan)

        // Later the file goes for another reason: that is no longer this app's doing.
        remover.removeGone(setOf(2))
        assertEquals(before.tags - 2L, library().tags)
        assertEquals(before.plays - 2L, library().plays)
        assertEquals(before.comments - 2L, library().comments)
    }

    @Test
    fun `without a yes, what is gone still hands over`() = runBlocking {
        remover.begin(listOf(SongRemoval(2, listOf(1)), SongRemoval(4, listOf(1))))
        assertNull("can't tell", remover.finish(agreed = false) { null })
        assertEquals(2, journal.plan?.removals?.size)
        // On a card that is out: that doesn't tell either.
        remover.finish(agreed = false) { ids -> ids.associateWith { if (it == 2L) FileState.Unknown else FileState.There } }
        assertEquals(2, journal.plan?.removals?.size)

        assertEquals(RemovalOutcome(setOf(2), 1, 1), remover.finish(agreed = false, lookFor = gone(2)))
        assertEquals(merged, library())
        assertEquals("the other one may still go", listOf(4L), journal.plan?.removals?.map { it.songId })
    }

    @Test
    fun `a new request leaves an open one alone`() = runBlocking {
        remover.begin(listOf(SongRemoval(2, listOf(1))))
        remover.finish { null }

        remover.begin(listOf(SongRemoval(4, listOf(3))))
        remover.cancel()
        assertEquals(listOf(SongRemoval(2, listOf(1))), journal.plan?.removals)

        remover.begin(listOf(SongRemoval(4, listOf(3))))
        assertEquals(RemovalOutcome(emptySet(), 0, 0), remover.finish(agreed = false, lookFor = gone()))
        assertEquals(listOf(SongRemoval(2, listOf(1))), journal.plan?.removals)

        // The song that was to take over goes itself.
        remover.begin(listOf(SongRemoval(1, listOf(3))))
        assertEquals(RemovalOutcome(setOf(1, 2), trashed = 1, failed = 0), remover.finish(lookFor = gone(1, 2)))
        assertEquals(mapOf(3L to setOf(10L, 11L, 12L)), library().tags)
        assertEquals(mapOf(3L to 6), library().plays)
        assertNull(journal.plan)

        remover.begin(listOf(SongRemoval(3, listOf(4))))
        now += 25 * 60 * 60_000L
        remover.begin(listOf(SongRemoval(4, listOf(3))))
        assertEquals("an old one is void", listOf(4L), journal.plan?.removals?.map { it.songId })
    }

    @Test
    fun `a no is looked into twice`() = runBlocking {
        remover.begin(listOf(SongRemoval(2, listOf(1))))
        assertEquals(RemovalOutcome(setOf(2), 1, 0), remover.finish(agreed = false) { ids -> gone(*(if (waits == 0) longArrayOf() else longArrayOf(2)))(ids) })
        assertEquals(merged, library())
        assertEquals(1, waits)

        // Not after a yes, nor when something is gone at once.
        remover.begin(listOf(SongRemoval(1, listOf(3))))
        remover.finish(lookFor = gone())
        remover.finish(agreed = false, lookFor = gone(1))
        assertEquals(1, waits)
    }

    @Test
    fun `only songs just asked for count, but all that are gone are told`() = runBlocking {
        remover.begin(listOf(SongRemoval(2, listOf(1))))
        remover.finish { null }
        remover.begin(listOf(SongRemoval(4, listOf(3))))
        assertEquals(RemovalOutcome(setOf(2), trashed = 0, failed = 0), remover.finish(agreed = false, lookFor = gone(2)))
        assertEquals(merged, library())
        assertNull(journal.plan)

        // One a scan has seen to is done with.
        remover.begin(listOf(SongRemoval(4, listOf(3))))
        remover.removeGone(setOf(4))
        remover.begin(listOf(SongRemoval(1, listOf(3))))
        assertEquals(listOf(SongRemoval(1, listOf(3))), journal.plan?.removals)
        assertEquals(RemovalOutcome(emptySet(), 0, 0), remover.finish(agreed = false, lookFor = gone(4)))
    }

    @Test
    fun `tags go on to whoever takes over from a copy that goes too`() = runBlocking {
        remover.begin(listOf(SongRemoval(1, listOf(4))))
        remover.finish { null }
        remover.begin(listOf(SongRemoval(2, listOf(1))))
        remover.finish { null }
        remover.begin(listOf(SongRemoval(3, listOf(2))))
        remover.removeGone(setOf(1, 2, 3))
        assertEquals(
            Library(
                songs = setOf(4),
                tags = mapOf(4L to setOf(10L, 11L, 12L)),
                plays = mapOf(4L to 6),
                comments = mapOf(4L to listOf("3a", "2b", "2a", "1a")),
                cover = 4,
            ),
            library(),
        )
    }

    @Test
    fun `copies that name each other don't go round in circles`() = runBlocking {
        remover.begin(listOf(SongRemoval(1, listOf(2))))
        remover.finish { null }
        remover.begin(listOf(SongRemoval(2, listOf(1, 3))))
        assertEquals(listOf(SongRemoval(1, listOf(2, 3)), SongRemoval(2, listOf(1, 3))), journal.plan?.removals)
        // The first is gone from the library before the next request, and what leads on from it isn't lost.
        remover.removeGone(setOf(1))
        remover.begin(listOf(SongRemoval(4, listOf(3))))
        remover.removeGone(setOf(2, 4))
        assertEquals(mapOf(3L to setOf(10L, 11L, 12L)), library().tags)
    }

    @Test
    fun `a copy with its file takes over before one without`() = runBlocking {
        remover.begin(listOf(SongRemoval(2, listOf(4, 1))))
        remover.finish(lookFor = gone(2, 4))
        assertEquals(merged, library())
        // With no better one, the row is better than nothing.
        remover.begin(listOf(SongRemoval(1, listOf(4))))
        remover.finish(lookFor = gone(1, 4))
        assertEquals(setOf(10L, 11L, 12L), library().tags[4])
    }

    @Test
    fun `only the files the library knows are asked for`() = runBlocking {
        val folder = "/storage/emulated/0/Music"
        val there = mutableSetOf("$folder/1.mp3", "$folder/2.mp3", "$folder/3.mp3")
        val storage = object : StorageCheck {
            override fun fileAt(path: String) = if (path in there) FileState.There else FileState.Gone
            override fun isMounted(volume: String) = false
            override fun hasNoMedia(folder: String) = false
            override fun notMusic(ids: Collection<Long>) = emptySet<Long>()
        }
        val stamps = (1L..4L).associateWith { SongStamp(it, 0, 0, "$folder/$it.mp3", true, null) }
        val listed = (1L..3L).associateWith { file(it, "$folder/$it.mp3") }
        // 3 is a certain copy, 1 may be another version.
        fun verify(files: Map<Long, AudioFile>, keepers: List<Long> = listOf(3, 1)) =
            runCatching { storage.verify(listOf(SongRemoval(2, keepers)), stamps, files) }

        assertTrue(verify(listed).isSuccess)
        assertTrue("no copy at all", verify(listed, keepers = emptyList()).isFailure)
        // A song that is meant to go with its tags needs none, but has to be the file the library knows.
        fun verifyAlone(files: Map<Long, AudioFile>) = runCatching { storage.verifyFiles(listOf(2), stamps, files) }
        assertTrue(verifyAlone(listed).isSuccess)
        assertTrue(verifyAlone(listed + (2L to file(2, "$folder/x.mp3"))).isFailure)
        assertTrue(verifyAlone(listed + (2L to file(2, "$folder/2.mp3").copy(size = 5))).isFailure)
        assertTrue(verifyAlone(listed - 2L).isFailure)
        assertTrue("one of three not listed", verify(listed, keepers = listOf(4, 3, 1)).isFailure)
        assertTrue("another file", verify(listed + (2L to file(2, "$folder/x.mp3"))).isFailure)
        assertTrue("replaced", verify(listed + (2L to file(2, "$folder/2.mp3").copy(size = 5))).isFailure)
        assertTrue("not listed", verify(listed - 2L).isFailure)
        assertTrue("the certain copy isn't listed", verify(listed - 3L).isFailure)
        there -= "$folder/3.mp3"
        assertTrue("only another version has its file", verify(listed).isFailure)
        there -= "$folder/1.mp3"

        assertEquals(
            "moved as MediaStore says, unlisted, and gone from a card that is out",
            mapOf(1L to FileState.There, 2L to FileState.There, 3L to FileState.Unknown, 9L to FileState.Gone),
            storage.lookFor(listOf(1, 2, 3, 9), stamps, mapOf(1L to file(1, "$folder/2.mp3"))),
        )
    }

    private fun alone(songId: Long) = listOf(SongRemoval(songId, keepers = emptyList()))

    @Test
    fun `a song deleted by itself takes all it has along`() = runBlocking {
        db.matchDao().upsert(SongMatch(2, "P", "x", "song 2", "", "", null, createdAt = 1, raw = "{}"))
        db.matchDao().upsert(SongMatch(1, "P", "y", "song 1", "", "", null, createdAt = 1, raw = "{}"))
        val before = library()

        remover.begin(alone(2))
        assertEquals("a no changes nothing", RemovalOutcome(emptySet(), 0, 0), remover.finish(agreed = false, lookFor = gone()))
        assertEquals(before, library())
        assertEquals(1, db.matchDao().get(2).size)
        assertNull(journal.plan)

        ShadowLog.clear()
        remover.begin(alone(2))
        assertEquals(RemovalOutcome(setOf(2), 1, 0), remover.finish(lookFor = gone(2)))
        val after = library()
        assertEquals(before.songs - 2L, after.songs)
        assertEquals(before.tags - 2L, after.tags)
        assertEquals(before.plays - 2L, after.plays)
        assertEquals(before.comments - 2L, after.comments)
        assertEquals(emptyList<SongMatch>(), db.matchDao().get(2))
        assertEquals("y", db.matchDao().get(1).single().itemId)
        assertNull(journal.plan)
        assertEquals("nothing went wrong", emptyList<Any>(), ShadowLog.getLogsForTag("SongRemover"))
    }

    @Test
    fun `a song deleted by itself hands nothing over, whatever an earlier request said`() = runBlocking {
        val before = library()
        // No answer came to this one, and the file is still there.
        remover.begin(listOf(SongRemoval(2, listOf(1))))
        remover.begin(alone(2))
        assertEquals(alone(2), journal.plan?.removals)
        // A scan comes first.
        assertEquals(setOf(2L), remover.removeGone(setOf(2)))
        assertEquals(before.tags - 2L, library().tags)
        assertEquals(before.plays - 2L, library().plays)
    }

    @Test
    fun `an earlier duplicate goes to its next copy when the first is deleted by itself`() = runBlocking {
        val before = library()
        remover.begin(listOf(SongRemoval(2, listOf(1, 4))))
        remover.finish { null }
        remover.begin(alone(1))
        assertEquals(RemovalOutcome(emptySet(), 0, 0), remover.finish(agreed = false, lookFor = gone()))
        assertEquals("the earlier one is still open", listOf(SongRemoval(2, listOf(1, 4))), journal.plan?.removals)

        remover.begin(alone(1))
        assertEquals(RemovalOutcome(setOf(1, 2), trashed = 1, failed = 0), remover.finish(lookFor = gone(1, 2)))
        val after = library()
        assertEquals(setOf(3L, 4L), after.songs)
        assertEquals("only what 2 had", mapOf(3L to before.tags[3], 4L to before.tags[2]), after.tags)
        assertEquals(mapOf(3L to before.plays[3], 4L to before.plays[2]), after.plays)
        assertNull(journal.plan)
    }

    @Test
    fun `an earlier duplicate that is still there keeps its own when its copy is deleted by itself`() = runBlocking {
        val before = library()
        remover.begin(listOf(SongRemoval(2, listOf(1))))
        remover.finish { null }
        remover.begin(alone(1))
        assertEquals(RemovalOutcome(setOf(1), 1, 0), remover.finish(lookFor = gone(1)))
        assertEquals(before.tags - 1L, library().tags)
        assertEquals(before.plays - 1L, library().plays)
        assertEquals(before.comments - 1L, library().comments)
    }

    @Test
    fun `files that couldn't be moved keep everything`() = runBlocking {
        val before = library()
        remover.begin(listOf(SongRemoval(1, listOf(4)), SongRemoval(2, listOf(4))))
        assertEquals("can't tell: wait for the scan", null, remover.finish { null })
        assertEquals(before, library())

        assertEquals(RemovalOutcome(setOf(1), 1, 1), remover.finish(lookFor = gone(1)))
        val after = library()
        assertEquals(setOf(2L, 3L, 4L), after.songs)
        assertEquals(before.tags[1], after.tags[4])
        assertEquals(before.tags[2], after.tags[2])
        assertEquals(before.plays[2], after.plays[2])

        // It went after all, a little later.
        remover.removeGone(setOf(2))
        assertEquals(setOf(10L, 11L, 12L), library().tags[4])
        assertEquals(5, library().plays[4])
        assertEquals(4L, library().cover)
    }

    @Test
    fun `the next copy steps in, and an old plan is void`() = runBlocking {
        remover.begin(listOf(SongRemoval(2, listOf(99, 1, 4))))
        // 99 doesn't exist, and 1 vanished along with it.
        remover.removeGone(setOf(1, 2))
        assertEquals(setOf(11L, 12L), library().tags[4])

        journal.plan = null
        remover.begin(listOf(SongRemoval(3, listOf(4))))
        now += 25 * 60 * 60_000L
        remover.removeGone(setOf(3))
        assertEquals(3, library().plays[4])
        assertEquals(setOf(4L), library().songs)
    }

    private fun file(id: Long, path: String) = AudioFile(
        id = id, uri = Uri.parse("content://$id"), path = path, filename = path.substringAfterLast('/'),
        inMusicDir = true, title = null, artist = null, album = null, albumId = 7, durationMs = 0,
        dateModified = 0, dateAdded = 99, size = 0,
    )

    @Test
    fun `a song under a new id keeps everything`() = runBlocking {
        val before = library()
        val song = db.songDao().getAll(listOf(2)).single().copy(lyrics = "la", dateAdded = 5, coverPath = "cover")
        db.songDao().upsert(listOf(song))
        db.aiSuggestionDao().upsert(AiSuggestionCache(songId = 2, tagIds = "10", libraryKey = "k", createdAt = 1))

        remover.renumber(mapOf(2L to file(20, "/storage/emulated/0/Music/a.mp3")))

        val after = library()
        assertEquals(setOf(1L, 3L, 4L, 20L), after.songs)
        assertEquals(before.tags - 2L + (20L to before.tags[2]), after.tags)
        assertEquals(before.plays - 2L + (20L to before.plays[2]), after.plays)
        assertEquals(before.comments - 2L + (20L to before.comments[2]), after.comments)
        assertEquals(20L, after.cover)
        assertEquals("10", db.aiSuggestionDao().get(20)?.tagIds)
        assertEquals(
            song.copy(id = 20, uri = "content://20", path = "/storage/emulated/0/Music/a.mp3", filename = "a.mp3", albumId = 7),
            db.songDao().getAll(listOf(20)).single(),
        )
    }

    @Test
    fun `a song hidden from Tagi stays hidden under a new id, and so does the copy that is kept`() = runBlocking {
        val hidden = AppTag.HiddenFromTagi.id
        db.tagDao().insertLink(SongTag(2, hidden))
        remover.renumber(mapOf(2L to file(20, "/storage/emulated/0/Music/a.mp3")))
        assertEquals(listOf(20L), db.tagDao().getSongIdsOfTag(hidden))

        remover.begin(listOf(SongRemoval(20, listOf(1))))
        remover.removeGone(setOf(20))
        assertEquals(listOf(1L), db.tagDao().getSongIdsOfTag(hidden))
    }

    @Test
    fun `a second row of the same file gets the tags on top`() = runBlocking {
        val path = "/storage/emulated/0/Music/a.mp3"
        db.songDao().upsert(db.songDao().getAll(listOf(1, 2)).map { it.copy(path = path) })
        val row = db.songDao().getAll(listOf(1)).single()
        remover.renumber(mapOf(2L to file(1, path)))
        assertEquals(merged, library())
        assertEquals(row, db.songDao().getAll(listOf(1)).single())
    }

    @Test
    fun `a trashed duplicate's tags find its copy under a new id`() = runBlocking {
        val folder = "/storage/emulated/0/Music"
        db.songDao().upsert((1L..4L).map { Song(id = it, uri = "content://$it", path = "$folder/$it.mp3", title = "song $it") })
        remover.begin(listOf(SongRemoval(2, listOf(1, 3))))
        // The index is being rebuilt meanwhile: 1 is listed as 100, 3 not yet, and 4 was deleted.
        val storage = object : StorageCheck {
            override fun fileAt(path: String) = if (path == "$folder/3.mp3") FileState.There else FileState.Gone
            override fun isMounted(volume: String) = true
            override fun hasNoMedia(folder: String) = false
            override fun notMusic(ids: Collection<Long>) = emptySet<Long>()
        }
        val missing = MissingSongs.sort(db.songDao().getStamps(), listOf(file(100, "$folder/1.mp3")), storage)!!
        remover.renumber(missing.renumbered)
        remover.removeGone(missing.gone)

        assertEquals(
            Library(
                songs = setOf(100, 3),
                tags = mapOf(100L to setOf(10L, 11L, 12L), 3L to setOf(12L)),
                plays = mapOf(100L to 5, 3L to 1),
                comments = mapOf(100L to listOf("2b", "2a", "1a"), 3L to listOf("3a")),
                cover = 100,
            ),
            library(),
        )
    }

    // One test for the store: the settings file is one per process.
    @Test
    fun `the plan and the marks are kept`() = runBlocking {
        val settings = SettingsRepository(context)
        assertNull(settings.removalPlan())
        val plan = RemovalPlan(listOf(SongRemoval(2, listOf(1, 3)), SongRemoval(5, listOf(4))), createdAt = 7, asked = setOf(2))
        settings.setRemovalPlan(plan)
        assertEquals(plan, settings.removalPlan()?.let { it.copy(removals = it.removals.sortedBy { r -> r.songId }) })
        settings.setRemovalPlan(null)
        assertNull(settings.removalPlan())

        assertEquals(emptySet<NotDuplicates>(), settings.notDuplicates.first())
        val marks = setOf(NotDuplicates(DuplicateKind.Certain, setOf(1, 2)), NotDuplicates(DuplicateKind.Versions, setOf(1, 2, 3)))
        settings.updateNotDuplicates { it + marks }
        settings.resetToDefaults()
        assertEquals(marks, settings.notDuplicates.first())

        // Songs that get new ids take all of it along.
        settings.setRemovalPlan(plan.copy(removals = plan.removals.take(1)))
        settings.saveSession(SavedSession(listOf(3, 2, 9), index = 1, positionMs = 4, repeatMode = 0, shuffle = false))
        settings.renumberSongs(mapOf(2L to 20L, 3L to 30L))
        assertEquals(
            setOf(NotDuplicates(DuplicateKind.Certain, setOf(1, 20)), NotDuplicates(DuplicateKind.Versions, setOf(1, 20, 30))),
            settings.notDuplicates.first(),
        )
        assertEquals(RemovalPlan(listOf(SongRemoval(20, listOf(1, 30))), createdAt = 7), settings.removalPlan())
        assertEquals(listOf(30L, 20L, 9L), settings.loadSession()?.queue)
        settings.setRemovalPlan(null)

        settings.updateNotDuplicates { emptySet() }
        assertEquals(emptySet<NotDuplicates>(), settings.notDuplicates.first())
    }
}
