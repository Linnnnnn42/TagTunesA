package io.github.linnnnnn42.tagtunesa.data.library

import android.app.PendingIntent
import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore.Audio.Media
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.SavedSession
import io.github.linnnnnn42.tagtunesa.data.SettingsRepository
import io.github.linnnnnn42.tagtunesa.data.backup.BackupRepository
import io.github.linnnnnn42.tagtunesa.data.backup.Backups
import io.github.linnnnnn42.tagtunesa.data.backup.FakePluginBackup
import io.github.linnnnnn42.tagtunesa.data.backup.SettingsBackup
import io.github.linnnnnn42.tagtunesa.data.backup.ThisPhone
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.PlayRecord
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongTag
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.data.writeSettings
import io.github.linnnnnn42.tagtunesa.domain.AlbumNames
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.DuplicateKind
import io.github.linnnnnn42.tagtunesa.domain.LyricsText
import io.github.linnnnnn42.tagtunesa.domain.NotDuplicates
import io.github.linnnnnn42.tagtunesa.domain.SongRemoval
import io.github.linnnnnn42.tagtunesa.domain.ZenFlow
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenStage
import io.github.linnnnnn42.tagtunesa.domain.addLoop
import io.github.linnnnnn42.tagtunesa.domain.withoutPresets
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowContentResolver
import java.io.File

/** Scans against a MediaStore that does or doesn't answer. */
@RunWith(AndroidJUnit4::class)
class LibraryScanTest {
    private data class Row(val id: Long, val path: String, val size: Long = 1, val modified: Long = 1)

    private class FakeMediaStore : ContentProvider() {
        var answers = true
        var rows = emptyList<Row>()
        var onQuery: () -> Unit = {}

        /** The files the system was last asked about. */
        var askedFor = emptySet<Long>()

        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor? {
            onQuery()
            if (!answers) return null
            val cursor = MatrixCursor(projection!!)
            // Everything it has is music.
            if (Media.IS_MUSIC + " IS NULL" in selection.orEmpty()) return cursor
            val ids = selection?.substringAfter(" IN (", "")?.substringBefore(')')?.split(',')?.mapNotNull { it.toLongOrNull() }
            rows.filter { ids.isNullOrEmpty() || it.id in ids }.forEach { row ->
                cursor.addRow(
                    projection.map {
                        when (it) {
                            Media._ID -> row.id
                            Media.DATA -> row.path
                            Media.DISPLAY_NAME -> row.path.substringAfterLast('/')
                            Media.RELATIVE_PATH -> "Music/"
                            Media.SIZE -> row.size
                            Media.DATE_MODIFIED -> row.modified
                            else -> null
                        }
                    },
                )
            }
            return cursor
        }

        /** The system's dialog, for any files. */
        override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            @Suppress("DEPRECATION")
            val files = extras?.getParcelable<ClipData>("clip_data")
            askedFor = files?.let { clip -> (0 until clip.itemCount).mapTo(HashSet()) { ContentUris.parseId(clip.getItemAt(it).uri) } }.orEmpty()
            return Bundle().apply {
                putParcelable("result", PendingIntent.getActivity(context, 0, Intent(method), PendingIntent.FLAG_IMMUTABLE))
            }
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val mediaStore = FakeMediaStore()
    private val settings = SettingsRepository(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var db: AppDatabase
    private lateinit var library: LibraryRepository

    @Before
    fun setUp() = runBlocking {
        ShadowContentResolver.registerProviderInternal("media", mediaStore)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        library = LibraryRepository(context, db, settings, scope)
    }

    @After
    fun tearDown() {
        // The settings file is one per process: a failed test mustn't leave this to the next.
        writeSettings { settings.setRemovalPlan(null) }
        scope.cancel()
        db.close()
    }

    @Test
    fun `without an answer nothing changes, and one-time jobs stay to be done`() = runBlocking {
        settings.setLyricsSearchVersion(0)
        settings.setAlbumNamesVersion(0)
        mediaStore.answers = false
        // On a card that isn't there.
        val path = "/storage/1234-ABCD/Folder/a.mp3"
        db.songDao().upsert(listOf(Song(id = 1, uri = "content://1", path = path, title = "a", album = "Folder", dateModified = 7)))

        assertNull(library.scan())
        assertEquals(emptyList<Song>(), library.refreshSongs(listOf(1)))
        assertEquals(7L, db.songDao().getStamps().single().dateModified)
        assertEquals(0, settings.lyricsSearchVersion())
        assertEquals(0, settings.albumNamesVersion())

        mediaStore.answers = true
        assertEquals(ScanResult(added = 0, changed = 0, removed = 0, total = 0), library.scan())
        assertEquals("kept, and its album read once the card is back", 0L, db.songDao().getStamps().single().dateModified)
        assertEquals(LyricsText.VERSION, settings.lyricsSearchVersion())
        assertEquals(AlbumNames.VERSION, settings.albumNamesVersion())
    }

    private fun path(name: String) = "/storage/emulated/0/Music/$name.mp3"
    private fun row(id: Long, name: String, size: Long = name.hashCode().toLong()) = Row(id, path(name), size, modified = size)

    private val covers = File(context.filesDir, "covers")

    /** Songs with the tag of the same name each, and a cover. */
    private suspend fun give(vararg songs: Pair<Long, String>) {
        songs.forEach { (id, name) ->
            val cover = File(covers, "${id}_1.img").apply { writeText(name) }
            val stamp = name.hashCode().toLong()
            db.songDao().upsert(
                listOf(
                    Song(
                        id = id, uri = "content://media/external/audio/media/$id", path = path(name), filename = "$name.mp3", title = name,
                        size = stamp, dateModified = stamp, coverPath = cover.path,
                    ),
                ),
            )
            val tag = db.tagDao().insertTag(Tag(name = name))
            db.tagDao().insertLink(SongTag(id, tag))
        }
        settings.saveSession(SavedSession(songs.map { it.first }, index = 0, positionMs = 0, repeatMode = 0, shuffle = false))
    }

    /** The songs by id: the file, the tags, and what the cover file has in it. */
    private suspend fun songs(): Map<Long, List<String?>> {
        val names = db.tagDao().getAllTags().associate { it.id to it.name }
        val tags = db.tagDao().getAllLinks().groupBy({ it.songId }, { names.getValue(it.tagId) })
        return db.songDao().observeAll().first().associate { song ->
            assertEquals("content://media/external/audio/media/${song.id}", song.uri)
            song.id to listOf(song.path) + tags[song.id].orEmpty() + song.coverPath?.let { File(it).readText() }
        }
    }

    private fun song(name: String) = listOf(path(name), name, name)

    @Test
    fun `songs under new ids and new paths keep what they have`() = runBlocking {
        give(10L to "A", 20L to "B", 30L to "C")
        mediaStore.rows = listOf(row(41, "A"), row(20, "B").copy(path = path("X")), row(30, "C"))
        assertEquals(ScanResult(added = 0, changed = 1, removed = 0, total = 3), library.scan())
        val songs = songs()
        assertEquals(setOf(41L, 20L, 30L), songs.keys)
        assertEquals(song("A"), songs[41])
        assertEquals("read anew, and this file has no cover", listOf(path("X"), "B", null), songs[20])
        assertEquals(song("C"), songs[30])
        assertEquals(listOf(41L, 20L, 30L), settings.loadSession()?.queue)
    }

    @Test
    fun `moved songs under new ids keep what they have, and can still be put back`() = runBlocking {
        val journal = File(context.noBackupFilesDir, "last_move.json")
        val target = "/storage/emulated/0/Music/T"
        MoveJournal(journal).set(
            MoveLog(MoveRecord("t", target, listOf(MovedSong(10, path("A")), MovedSong(20, path("V/B"))))),
        )
        // The app was closed before it knew of the first one's move.
        give(10L to "A", 20L to "T/B", 30L to "C")
        val told = mutableListOf<Map<Long, Long>>()
        val listening = launch(start = CoroutineStart.UNDISPATCHED) { library.renumbered.collect { told += it } }
        // Another song has taken its place since.
        mediaStore.rows = listOf(row(41, "A").copy(path = "$target/A.mp3"), row(42, "T/B"), row(30, "C").copy(path = path("A")))

        assertEquals(0, library.scan()?.removed)
        yield()
        assertEquals(mapOf(20L to 42L, 10L to 41L), told.fold(emptyMap<Long, Long>()) { all, new -> all + new })
        val songs = songs()
        assertEquals(listOf("$target/A.mp3", "A"), songs[41]?.take(2))
        assertEquals(song("T/B"), songs[42])
        assertEquals(listOf(41L, 42L, 30L), settings.loadSession()?.queue)
        assertEquals(LastMove("t", target, 2), library.lastMove.first())
        assertEquals(setOf("$target/A.mp3", path("T/B"), path("A")), library.allPaths.first().toSet())
        listening.cancel()
        journal.delete()
        Unit
    }

    @Test
    fun `a new library doesn't take up what the settings say of another phone's`() = runBlocking {
        val marks = setOf(NotDuplicates(DuplicateKind.Certain, setOf(10, 20)))
        val flow = ZenFlow.classic(focus = ZenStage(minutes = 25, presetId = 1)).addLoop()
        suspend fun bring() {
            settings.saveSession(SavedSession(listOf(10, 20), index = 1, positionMs = 5, repeatMode = 0, shuffle = false))
            settings.updateNotDuplicates { marks }
            writeSettings { settings.setRemovalPlan(RemovalPlan(listOf(SongRemoval(10, listOf(20))), createdAt = 1)) }
            settings.setZenFlow(flow)
        }
        bring()
        mediaStore.rows = listOf(row(10, "A"), row(20, "B"))
        mediaStore.answers = false
        library.scan()
        assertEquals(listOf(10L, 20L), settings.loadSession()?.queue)

        mediaStore.answers = true
        assertEquals(2, library.scan()?.added)
        assertNull(settings.loadSession())
        assertEquals(emptySet<NotDuplicates>(), settings.notDuplicates.first())
        assertNull(settings.removalPlan())
        assertEquals("only the preset", flow.withoutPresets(), settings.zenFlow.first())
        assertEquals(listOf(null, null, null, null), settings.zenFlow.first().blocks.filterIsInstance<ZenPhaseBlock>().map { it.stage.presetId })

        // From then on they are this phone's.
        bring()
        library.scan()
        assertEquals(listOf(10L, 20L), settings.loadSession()?.queue)
        assertEquals(marks, settings.notDuplicates.first())
        assertEquals(flow, settings.zenFlow.first())
        settings.forgetSongs(alsoPresets = true)
    }

    @Test
    fun `songs of a backup that turn up get what waited for them`() = runBlocking {
        give(10L to "A")
        val tags = listOf("Calm", "Rain").map { db.tagDao().insertTag(Tag(name = it)) }
        suspend fun wait(id: Long, name: String, tag: Long) {
            db.songDao().upsert(listOf(Song(id = id, uri = "", path = path(name), title = name, size = row(0, name).size)))
            db.tagDao().insertLink(SongTag(id, tag))
        }
        wait(-1, "B", tags[0])
        wait(-2, "C", tags[1])
        // The song under a new id keeps its own; what waits is no song that went.
        mediaStore.rows = listOf(row(41, "A"), row(20, "B").copy(path = path("New/B")))
        assertEquals(ScanResult(added = 1, changed = 0, removed = 0, total = 2), library.scan())
        assertEquals(mapOf(41L to song("A"), 20L to listOf(path("New/B"), "Calm", null)), songs())
        assertEquals(listOf(SongTag(-2, tags[1])), db.tagDao().getAllLinks().filter { it.songId < 0 })

        mediaStore.rows += row(30, "C")
        assertEquals(1, library.scan()?.added)
        assertEquals(listOf(path("C"), "Rain", null), songs()[30])
        assertEquals(false, db.backupDao().hasWaiting())
    }

    @Test
    fun `what waits is forgotten only after the scan that runs has handed over`() = runBlocking {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val backups = Backups(
            scope, BackupRepository(db, SettingsBackup(settings, ThisPhone(context)), lazyOf(FakePluginBackup())), library, FileJobs(), context.contentResolver,
        )
        val hidden = AppTag.HiddenFromTagi
        db.tagDao().insertTag(Tag(id = hidden.id, name = hidden.key, appKey = hidden.key))
        val calm = db.tagDao().insertTag(Tag(name = "Calm"))
        listOf(-1L to "B", -2L to "C").forEach { (id, name) ->
            db.songDao().upsert(listOf(Song(id = id, uri = "", path = path(name), title = name, size = row(0, name).size)))
            db.tagDao().insertLink(SongTag(id, calm))
            db.tagDao().insertLink(SongTag(id, hidden.id))
            db.playDao().insert(PlayRecord(songId = id, startedAt = -id))
        }
        mediaStore.rows = listOf(row(20, "B"))
        var asked = false
        mediaStore.onQuery = {
            if (!asked) {
                asked = true
                backups.forgetWaiting()
            }
        }
        assertEquals(1, library.scan()?.added)
        assertTrue(asked)
        withTimeout(10_000) { db.backupDao().observeWaitingCount().first { it == 0 } }
        assertEquals("C is gone, B has got what is its own", listOf(SongTag(20, calm)), db.tagDao().getAllLinks())
        assertEquals(listOf(20L), db.tagDao().getSongIdsOfTag(hidden.id))
        assertEquals(listOf(20L), db.backupDao().getPlays().map { it.songId })
        assertEquals(false, db.backupDao().hasWaiting())
        scope.cancel()
    }

    @Test
    fun `a trashed song that a scan finds gone is told, others that went aren't`() = runBlocking {
        give(10L to "A", 20L to "B", 30L to "C", 40L to "D")
        writeSettings { settings.setRemovalPlan(RemovalPlan(listOf(SongRemoval(10, listOf(20))), createdAt = System.currentTimeMillis())) }
        val told = mutableListOf<Set<Long>>()
        val listening = launch(start = CoroutineStart.UNDISPATCHED) { library.trashed.collect { told += it } }
        // Two others were renamed to the paths of A and C, which are gone.
        mediaStore.rows = listOf(row(20, "B").copy(path = path("A")), row(40, "D").copy(path = path("C")))

        assertEquals(2, library.scan()?.removed)
        yield()
        assertEquals(listOf(setOf(10L)), told)
        listening.cancel()
        writeSettings { settings.setRemovalPlan(null) }
    }

    @Test
    fun `a song deleted by itself leaves the library with all it has, and the others alone`() = runBlocking {
        give(10L to "A", 20L to "B")
        // Without a path, as every file seems to be there here: only MediaStore tells of this one then.
        db.songDao().upsert(db.songDao().getAll(listOf(10)).map { it.copy(path = "") })
        mediaStore.rows = listOf(row(10, "A").copy(path = ""), row(20, "B"))
        // Calls, unlike queries, are only let through to a provider that knows its name.
        mediaStore.attachInfo(context, ProviderInfo().apply { authority = "media" })
        val jobs = FileJobs()
        val main = CoroutineScope(Dispatchers.Unconfined + SupervisorJob())
        val trash = SongTrash(library, jobs, main, main)
        val told = mutableListOf<Set<Long>>()
        val listening = launch(start = CoroutineStart.UNDISPATCHED) { library.trashed.collect { told += it } }
        val shown = CompletableDeferred<Unit>()
        trash.ask(1, { shown.complete(Unit) }) { library.startTrashingWithTags(mapOf(10L to "")) }
        withTimeout(10_000) { shown.await() }
        assertEquals(FileJob.Trash, jobs.current.value)
        assertEquals("nothing goes while the user is asked", setOf(10L, 20L), songs().keys)

        mediaStore.rows = listOf(row(20, "B"))
        trash.onAnswer(agreed = true)
        assertEquals(TrashEvent.Trashed(count = 1, failed = 0), withTimeout(10_000) { trash.events.first() })
        withTimeout(10_000) { jobs.current.first { it == null } }
        assertEquals(mapOf(20L to song("B")), songs())
        assertEquals("its cover is gone too", false, File(covers, "10_1.img").exists())
        yield()
        assertEquals(listOf(setOf(10L)), told)
        listening.cancel()

        // The file was replaced since: the user isn't even asked, and other jobs can run.
        mediaStore.rows = listOf(row(20, "B").copy(size = 1))
        trash.ask(1, { error("asked") }) { library.startTrashingWithTags(mapOf(20L to path("B"))) }
        assertEquals(TrashEvent.Failed, withTimeout(10_000) { trash.events.first() })
        assertNull(jobs.current.value)
        assertNull(settings.removalPlan())
        main.cancel()
    }

    @Test
    fun `of several songs those that can be deleted go, and the others are told as failed`() = runBlocking {
        give(10L to "A", 20L to "B", 30L to "C", 40L to "D", 50L to "E")
        // Without paths, as every file seems to be there here: only MediaStore tells of these then.
        db.songDao().upsert(db.songDao().getAll(listOf(10, 50)).map { it.copy(path = "") })
        val all = listOf(row(10, "A").copy(path = ""), row(20, "B"), row(40, "D"), row(50, "E").copy(path = ""))
        mediaStore.rows = all
        mediaStore.attachInfo(context, ProviderInfo().apply { authority = "media" })
        val jobs = FileJobs()
        val main = CoroutineScope(Dispatchers.Unconfined + SupervisorJob())
        val trash = SongTrash(library, jobs, main, main)
        // C isn't listed now, and 40 was another song's id when the user picked it.
        val picked = mapOf(10L to "", 20L to path("B"), 30L to path("C"), 40L to path("X"))
        val shown = CompletableDeferred<Unit>()
        trash.ask(picked.size, { shown.complete(Unit) }) { library.startTrashingWithTags(picked) }
        withTimeout(10_000) { shown.await() }
        assertEquals(setOf(10L, 20L), mediaStore.askedFor)
        assertEquals("nothing is planned for the others", setOf(10L, 20L), settings.removalPlan()?.asked)

        // The system couldn't move B.
        mediaStore.rows = all.drop(1)
        trash.onAnswer(agreed = true)
        assertEquals(TrashEvent.Trashed(count = 1, failed = 3), withTimeout(10_000) { trash.events.first() })
        assertEquals(setOf(20L, 30L, 40L, 50L), songs().keys)
        main.cancel()
    }

    @Test
    fun `a no leaves a song that wasn't asked for alone, even with its file gone from where it was`() = runBlocking {
        give(10L to "A", 20L to "B")
        val tag = db.tagDao().insertTag(Tag(name = "keep"))
        db.tagDao().insertLink(SongTag(20, tag))
        // Without a path its file counts as gone here, once MediaStore doesn't list it.
        db.songDao().upsert(db.songDao().getAll(listOf(20)).map { it.copy(path = "") })
        mediaStore.rows = listOf(row(10, "A"))
        mediaStore.attachInfo(context, ProviderInfo().apply { authority = "media" })
        val main = CoroutineScope(Dispatchers.Unconfined + SupervisorJob())
        val jobs = FileJobs()
        val trash = SongTrash(library, jobs, main, main)
        val told = mutableListOf<TrashEvent>()
        val listening = launch(Dispatchers.Unconfined) { trash.events.collect { told += it } }
        val shown = CompletableDeferred<Unit>()
        trash.ask(2, { shown.complete(Unit) }) { library.startTrashingWithTags(mapOf(10L to path("A"), 20L to "")) }
        withTimeout(10_000) { shown.await() }

        trash.onAnswer(agreed = false)
        withTimeout(20_000) { jobs.current.first { it == null } }
        assertEquals(setOf(10L, 20L), songs().keys)
        assertEquals(listOf(20L), db.tagDao().getSongIdsOfTag(tag))
        assertNull(settings.removalPlan())
        assertEquals(emptyList<TrashEvent>(), told)
        listening.cancel()
        main.cancel()
    }

    @Test
    fun `more songs than the system takes at once aren't asked for at all`() = runBlocking {
        val jobs = FileJobs()
        val trash = SongTrash(library, jobs, this, this)
        trash.ask(MediaStoreSource.MAX_PER_REQUEST + 1, { error("asked") }) { error("prepared") }
        assertEquals(TrashEvent.TooMany, trash.events.first())
        assertNull(jobs.current.value)
    }

    @Test
    fun `a song isn't deleted for another one that had its id when the user saw it`() = runBlocking {
        give(10L to "B")
        mediaStore.rows = listOf(row(10, "B"))
        mediaStore.attachInfo(context, ProviderInfo().apply { authority = "media" })
        val jobs = FileJobs()
        val main = CoroutineScope(Dispatchers.Unconfined + SupervisorJob())
        val trash = SongTrash(library, jobs, main, main)
        var asked = 0
        // The panel still shows A, whose id is B's since the last scan, in the library and MediaStore alike.
        trash.ask(1, { asked++ }) { library.startTrashingWithTags(mapOf(10L to path("A"))) }
        assertEquals(TrashEvent.Failed, withTimeout(10_000) { trash.events.first() })
        assertEquals(0, asked)
        assertNull(settings.removalPlan())
        assertNull(jobs.current.value)
        assertEquals(mapOf(10L to song("B")), songs())

        // The song that is shown can be, whatever the capitals.
        val shown = CompletableDeferred<Unit>()
        trash.ask(1, { shown.complete(Unit) }) { library.startTrashingWithTags(mapOf(10L to path("B").uppercase())) }
        withTimeout(10_000) { shown.await() }
        main.cancel()
    }

    @Test
    fun `a song on an absent card is known to be unlisted until it is back`() = runBlocking {
        val onCard = "/storage/1234-ABCD/Music/A.mp3"
        give(10L to "A", 20L to "B")
        db.songDao().upsert(db.songDao().getAll(listOf(10)).map { it.copy(path = onCard) })
        mediaStore.rows = listOf(row(20, "B"))
        assertEquals(ScanResult(added = 0, changed = 0, removed = 0, total = 1), library.scan())
        assertEquals(mapOf(10L to listOf(onCard, "A", "A"), 20L to song("B")), songs())
        assertEquals(setOf(10L), library.unlisted.value)

        mediaStore.rows += row(10, "A").copy(path = onCard)
        library.scan()
        assertEquals(emptySet<Long>(), library.unlisted.value)
    }
}
