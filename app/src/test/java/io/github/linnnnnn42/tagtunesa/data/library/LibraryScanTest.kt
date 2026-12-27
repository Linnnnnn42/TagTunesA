package io.github.linnnnnn42.tagtunesa.data.library

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.SettingsRepository
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.AlbumNames
import io.github.linnnnnn42.tagtunesa.domain.LyricsText
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowContentResolver

/** A scan against a MediaStore that does or doesn't answer. */
@RunWith(AndroidJUnit4::class)
class LibraryScanTest {
    private class FakeMediaStore : ContentProvider() {
        var answers = false

        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor? =
            if (answers) MatrixCursor(projection!!) else null

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }

    @Test
    fun `without an answer nothing changes, and one-time jobs stay to be done`() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val mediaStore = FakeMediaStore()
        ShadowContentResolver.registerProviderInternal("media", mediaStore)
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val settings = SettingsRepository(context)
        settings.setLyricsSearchVersion(0)
        settings.setAlbumNamesVersion(0)
        val library = LibraryRepository(context, db, settings)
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
        db.close()
    }
}
