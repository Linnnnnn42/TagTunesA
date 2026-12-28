package io.github.linnnnnn42.tagtunesa.data.library

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.LibraryScope
import io.github.linnnnnn42.tagtunesa.data.SettingsRepository
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongPlace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** The one list of the library's songs, and what is read of them besides. */
@RunWith(AndroidJUnit4::class)
class LibrarySongsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val settings = SettingsRepository(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val journal = File(context.noBackupFilesDir, "last_move.json")
    private val reads = AtomicInteger()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .setQueryCallback({ sql, _ -> if ("NULL AS lyrics" in sql) reads.incrementAndGet() }, { it.run() })
        .build()
    private val library by lazy { LibraryRepository(context, db, settings, scope) }

    private fun path(name: String) = "/storage/emulated/0/Music/$name.mp3"

    private fun song(id: Long, name: String = "$id", inMusic: Boolean = true) = Song(
        id = id, uri = "content://$id", path = path(name), filename = "$name.mp3", inMusicDir = inMusic, title = "Song $id",
        lyrics = "[00:01.00]la $id", lyricsSearchText = "la $id",
    )

    @Before
    fun setUp() = runBlocking {
        settings.setLibraryScope(LibraryScope.Folders)
        db.songDao().upsert(listOf(song(1), song(2), song(3, inMusic = false)))
    }

    @After
    fun tearDown() = runBlocking {
        scope.cancel()
        settings.setLibraryScope(LibraryScope.Folders)
        db.close()
        journal.delete()
        Unit
    }

    /** What a collector has got last, and how often it got something. */
    private inner class Collector<T>(flow: Flow<T>) {
        val latest = MutableStateFlow<Pair<Int, T?>>(0 to null)
        val job: Job = scope.launch { flow.collect { latest.value = latest.value.first + 1 to it } }
        val value get() = latest.value.second
        suspend fun await(what: (T) -> Boolean): T =
            withTimeout(10_000) { requireNotNull(latest.first { (_, value) -> value != null && what(value) }.second) }
    }

    private fun List<Song>.ids() = map { it.id }.toSet()

    @Test
    fun `all collectors share one list, read once per change`() = runBlocking {
        val collectors = List(4) { Collector(library.songs) }
        val first = collectors.map { it.await { true } }
        assertEquals(setOf(1L, 2L), first[0].ids())
        first.forEach { assertSame(first[0], it) }
        assertEquals(1, reads.get())
        assertNull("the raw lyrics stay in the database", first[0][0].lyrics)
        assertEquals("la 1", first[0][0].lyricsSearchText)
        assertEquals("[00:01.00]la 1", db.songDao().observeLyrics(1).first())

        db.songDao().setAlbum(1, "Album")
        val second = collectors.map { c -> c.await { list -> list.any { it.album == "Album" } } }
        second.forEach { assertSame(second[0], it) }
        assertEquals(2, reads.get())
        assertSame("what is the same stays the same object", first[0].first { it.id == 2L }, second[0].first { it.id == 2L })

        // A row that waits for its file comes and goes: read, but nobody is bothered.
        db.songDao().upsert(listOf(song(-1)))
        withTimeout(10_000) { while (reads.get() < 3) delay(10) }
        db.backupDao().deleteWaiting()
        withTimeout(10_000) { while (reads.get() < 4) delay(10) }
        delay(200)
        assertEquals(4, reads.get())
        collectors.forEach {
            assertSame(second[0], it.value)
            assertEquals(2, it.latest.value.first)
        }

        settings.setLibraryScope(LibraryScope.All)
        collectors.forEach { c -> c.await { it.size == 3 } }
        assertEquals("the scope alone needs no reading", 4, reads.get())
    }

    @Test
    fun `after a pause the list is read anew, never an old one first`() = runBlocking {
        val before = library.songs.first()
        assertEquals(setOf(1L, 2L), before.ids())
        delay(2_500)
        db.songDao().upsert(listOf(song(4)))
        val next = Collector(library.songs)
        assertEquals(setOf(1L, 2L, 4L), next.await { true }.ids())
        assertEquals("nothing came before that", 1, next.latest.value.first)
        assertNotSame(before, next.value)
        assertEquals(2, reads.get())
    }

    @Test
    fun `an empty library is told as one, once it is read`() = runBlocking {
        db.songDao().deleteByIds(listOf(1, 2, 3))
        assertEquals(emptyList<Song>(), withTimeout(10_000) { library.songs.first() })
    }

    @Test
    fun `folders and the last move follow a move and a new song, and nothing else`() = runBlocking {
        MoveJournal(journal).set(MoveLog(MoveRecord("t", "/storage/emulated/0/Music/T", listOf(MovedSong(1, path("1")), MovedSong(2, path("2"))))))
        val paths = Collector(library.allPaths)
        val lastMove = Collector(library.lastMove)
        assertEquals("whatever the scope", setOf(path("1"), path("2"), path("3")), paths.await { true }.toSet())

        db.songDao().setPlaces(listOf(SongPlace(1, path("T/1"), "1.mp3", true), SongPlace(2, path("T/2"), "2.mp3", true)))
        assertEquals(2, lastMove.await { it != null }?.count)
        assertEquals(setOf(path("T/1"), path("T/2"), path("3")), paths.await { path("T/2") in it }.toSet())
        db.songDao().upsert(listOf(song(4)))
        paths.await { path("4") in it }
        val told = paths.latest.value.first

        db.songDao().setAlbum(1, "Album")
        settings.setLibraryScope(LibraryScope.All)
        delay(300)
        assertEquals(told, paths.latest.value.first)
        db.songDao().setPlaces(listOf(SongPlace(1, path("1"), "1.mp3", true)))
        assertEquals(1, lastMove.await { it?.count == 1 }?.count)
        listOf(paths.job, lastMove.job).onEach { it.cancel() }.joinAll()
        assertEquals("the shared list isn't needed for it", 0, reads.get())
    }
}
