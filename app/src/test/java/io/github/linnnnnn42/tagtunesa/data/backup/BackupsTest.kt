package io.github.linnnnnn42.tagtunesa.data.backup

import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linnnnnn42.tagtunesa.data.SettingsRepository
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.data.library.FileJob
import io.github.linnnnnn42.tagtunesa.data.library.FileJobs
import io.github.linnnnnn42.tagtunesa.data.library.LibraryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The steps from a file to its result, with real files. */
@RunWith(AndroidJUnit4::class)
class BackupsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val settings = SettingsRepository(context)
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val jobs = FileJobs()
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val backups = Backups(
        scope,
        BackupRepository(db, SettingsBackup(settings, ThisPhone(context))),
        LibraryRepository(context, db, settings),
        jobs,
        context.contentResolver,
    )
    private val file = File(context.cacheDir, "some file")
    private val uri = Uri.fromFile(file)

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
        file.delete()
    }

    private suspend fun result(): BackupResult = (backups.state.first { it is BackupState.Done } as BackupState.Done).result.also { backups.dismiss() }

    @Test
    fun `out to a file and back`() = runBlocking {
        val tag = db.tagDao().insertTag(Tag(name = "Calm"))
        file.writeText("something longer that was here before ".repeat(500))
        backups.export(uri, setOf(BackupSection.Tags))
        assertEquals(BackupResult.Exported, result())
        db.tagDao().deleteTag(tag)

        backups.open(uri)
        val preview = backups.state.first { it is BackupState.Preview } as BackupState.Preview
        assertEquals(setOf(BackupSection.Tags), preview.data.sections)
        assertEquals(emptyList<String>(), db.tagDao().getAllNames())
        backups.restore(setOf(BackupSection.Tags))
        assertEquals(1, (result() as BackupResult.Restored).report.tags?.added)
        assertEquals(listOf("Calm"), db.tagDao().getAllNames())
        assertNull(jobs.current.value)
        assertEquals(BackupState.Idle, backups.state.value)
    }

    @Test
    fun `other files, and songs that are being moved, change nothing`() = runBlocking {
        backups.open(uri)
        assertEquals("there is none", BackupResult.Unreadable, result())
        file.writeText("hello")
        backups.open(uri)
        assertEquals(BackupResult.Refused(BackupReadResult.NotBackup), result())

        file.writeText("""{"format":"tagtunes-backup","version":1,"tags":[{"name":"Calm"}]}""")
        backups.open(uri)
        backups.state.first { it is BackupState.Preview }
        jobs.begin(FileJob.Move)
        backups.restore(setOf(BackupSection.Tags))
        assertEquals(BackupResult.SongsBusy, result())
        assertEquals(FileJob.Move, jobs.current.value)
        assertEquals(emptyList<String>(), db.tagDao().getAllNames())
    }
}
