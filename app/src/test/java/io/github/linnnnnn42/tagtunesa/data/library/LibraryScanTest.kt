package io.github.linnnnnn42.tagtunesa.data.library

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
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
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongTag
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.domain.AlbumNames
import io.github.linnnnnn42.tagtunesa.domain.LyricsText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowContentResolver
import java.io.File

/** Scans against a MediaStore that does or doesn't answer, and that may number its files anew. */
@RunWith(AndroidJUnit4::class)
class LibraryScanTest {
    private data class Row(val id: Long, val path: String, val size: Long = 1, val modified: Long = 1)

    private class FakeMediaStore : ContentProvider() {
        var answers = true
        var version = "1:old"
        var rows = emptyList<Row>()

        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor? {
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

        override fun call(method: String, arg: String?, extras: Bundle?): Bundle =
            Bundle().apply { putString(Intent.EXTRA_TEXT, version) }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val mediaStore = FakeMediaStore()
    private val settings = SettingsRepository(context)
    private lateinit var db: AppDatabase
    private lateinit var library: LibraryRepository

    @Before
    fun setUp() = runBlocking {
        ShadowContentResolver.registerProviderInternal("media", mediaStore)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        library = LibraryRepository(context, db, settings)
        settings.setMediaStoreVersion(null)
    }

    @After
    fun tearDown() = db.close()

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
        assertNull(settings.mediaStoreVersion())

        mediaStore.answers = true
        assertEquals(ScanResult(added = 0, changed = 0, removed = 0, total = 0), library.scan())
        assertEquals("kept, and its album read once the card is back", 0L, db.songDao().getStamps().single().dateModified)
        assertEquals(LyricsText.VERSION, settings.lyricsSearchVersion())
        assertEquals(AlbumNames.VERSION, settings.albumNamesVersion())
        assertEquals("1:old", settings.mediaStoreVersion())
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
    fun `ids that mean other files don't mix up the songs`() = runBlocking {
        val rebuilt = listOf(row(20, "A"), row(7, "B"), row(10, "C"), row(8, "D"))
        for (stored in listOf(null, "1:old")) {
            db.clearAllTables()
            give(10L to "A", 20L to "B", 5000L to "C")
            settings.setMediaStoreVersion(stored)
            mediaStore.version = "1:new"
            mediaStore.rows = rebuilt

            assertEquals(ScanResult(added = 1, changed = 0, removed = 0, total = 4), library.scan())
            val expected = mapOf(20L to song("A"), 7L to song("B"), 10L to song("C"), 8L to listOf(path("D"), null))
            assertEquals(expected, songs())
            assertEquals(listOf(20L, 7L, 10L), settings.loadSession()?.queue)
            assertEquals("1:new", settings.mediaStoreVersion())

            assertEquals(ScanResult(added = 0, changed = 0, removed = 0, total = 4), library.scan())
            assertEquals(expected, songs())
        }
    }

    @Test
    fun `reading one song again doesn't write over another`() = runBlocking {
        give(10L to "A", 20L to "B")
        settings.setMediaStoreVersion("1:old")
        mediaStore.version = "1:new"
        mediaStore.rows = listOf(row(10, "B"), row(20, "A"))

        assertEquals("the song asked for, by its new id", listOf(20L to path("A")), library.refreshSongs(listOf(10)).map { it.id to it.path })
        assertEquals(song("B"), songs()[10])
        assertEquals("read anew, and this file has no cover", listOf(path("A"), "A", null), songs()[20])
    }

    @Test
    fun `renamed songs keep their tags, also with a new version and the same ids`() = runBlocking {
        give(10L to "A", 20L to "B")
        settings.setMediaStoreVersion("1:old")
        val a = row(10, "A")
        mediaStore.rows = listOf(a.copy(path = path("X")), row(20, "B"))
        assertEquals(ScanResult(added = 0, changed = 1, removed = 0, total = 2), library.scan())
        assertEquals(listOf(path("X"), "A"), songs()[10]?.take(2))

        mediaStore.version = "2:old"
        mediaStore.rows = listOf(a.copy(path = path("Y")), row(20, "B"))
        assertEquals(ScanResult(added = 0, changed = 1, removed = 0, total = 2), library.scan())
        assertEquals(listOf(path("Y"), "A"), songs()[10]?.take(2))
        assertEquals(song("B"), songs()[20])
    }

    @Test
    fun `a song on an absent card gives up its id, and gets the one it has when it is back`() = runBlocking {
        val onCard = "/storage/1234-ABCD/Music/A.mp3"
        give(10L to "A", 20L to "B")
        db.songDao().upsert(db.songDao().getAll(listOf(10)).map { it.copy(path = onCard) })
        settings.setMediaStoreVersion("1:old")
        mediaStore.version = "1:new"
        mediaStore.rows = listOf(row(10, "B"))
        assertEquals(ScanResult(added = 0, changed = 0, removed = 0, total = 1), library.scan())
        assertEquals(mapOf(-1L to listOf(onCard, "A", "A"), 10L to song("B")), songs())
        assertEquals(setOf(-1L), library.unlisted.value)

        mediaStore.rows += row(11, "A").copy(path = onCard)
        assertEquals(ScanResult(added = 0, changed = 0, removed = 0, total = 2), library.scan())
        assertEquals(emptySet<Long>(), library.unlisted.value)
        assertEquals(mapOf(11L to listOf(onCard, "A", "A"), 10L to song("B")), songs())
        assertEquals(listOf(11L, 10L), settings.loadSession()?.queue)
    }

    @Test
    fun `only covers no song has are deleted`() = runBlocking {
        give(10L to "A", 20L to "B")
        settings.setMediaStoreVersion("1:old")
        mediaStore.rows = listOf(row(10, "A", size = 5), row(20, "B"))
        library.scan()
        assertFalse(File(covers, "10_1.img").exists())
        assertTrue(File(covers, "20_1.img").exists())
        assertEquals(song("B"), songs()[20])
    }
}
