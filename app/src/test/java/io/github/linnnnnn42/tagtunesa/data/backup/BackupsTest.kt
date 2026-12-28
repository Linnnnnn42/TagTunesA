package io.github.linnnnnn42.tagtunesa.data.backup

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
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
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.io.FileNotFoundException

/** One plugin in every backup; what is restored of it is counted as added. */
internal class FakePluginBackup : PluginBackup {
    override suspend fun collect() =
        BackupPlugins(listOf(BackupPlugin("Somewhere", "1.0", isEnabled = true, links = emptyList(), code = "x")), emptyList())

    override suspend fun preview(backup: BackupPlugins) =
        backup.plugins.map { PluginPreview(it.platform, it.version, installed = null, isTaken = true) }

    override suspend fun restore(backup: BackupPlugins) = RestoredPlugins(added = backup.plugins.map { it.platform })
}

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
        BackupRepository(db, SettingsBackup(settings, ThisPhone(context)), lazyOf(FakePluginBackup())),
        LibraryRepository(context, db, settings, scope),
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
    fun `plugins are restored when they are asked for, alone or with the rest`() = runBlocking {
        db.tagDao().insertTag(Tag(name = "Calm"))
        suspend fun restored(kept: Set<BackupSection>, wanted: Set<BackupSection>): RestoreReport {
            backups.export(uri, kept)
            assertEquals(BackupResult.Exported, result())
            backups.open(uri)
            backups.state.first { it is BackupState.Preview }
            backups.restore(wanted)
            return (result() as BackupResult.Restored).report
        }
        val both = setOf(BackupSection.Tags, BackupSection.Plugins)
        assertEquals(listOf("Somewhere"), restored(both, both).plugins?.added)
        assertNull(restored(both, setOf(BackupSection.Tags)).plugins)
        val alone = restored(setOf(BackupSection.Plugins), setOf(BackupSection.Plugins))
        assertEquals(listOf("Somewhere"), alone.plugins?.added)
        assertNull(alone.tags)
    }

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

    /** A place that can be read, but not written to. */
    private class FullPlace(private val file: File) : ContentProvider() {
        var deleted = 0

        override fun onCreate() = true
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            if ('w' in mode) throw FileNotFoundException("No room")
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
            deleted++
            return null
        }

        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor? = null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }

    @Test
    fun `an export that can't begin takes the empty document away, but no older backup`() = runBlocking {
        val place = FullPlace(file).apply { attachInfo(this@BackupsTest.context, ProviderInfo().apply { authority = "full" }) }
        ShadowContentResolver.registerProviderInternal("full", place)
        val document = Uri.parse("content://full/document/1")
        file.writeText("an older backup")
        backups.export(document, setOf(BackupSection.Tags))
        assertEquals(BackupResult.ExportFailed, result())
        assertEquals(0, place.deleted)

        file.writeText("")
        backups.export(document, setOf(BackupSection.Tags))
        assertEquals(BackupResult.ExportFailed, result())
        assertEquals(1, place.deleted)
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
