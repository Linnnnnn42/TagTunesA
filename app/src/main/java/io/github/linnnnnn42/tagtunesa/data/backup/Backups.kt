package io.github.linnnnnn42.tagtunesa.data.backup

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import io.github.linnnnnn42.tagtunesa.data.library.FileJob
import io.github.linnnnnn42.tagtunesa.data.library.FileJobs
import io.github.linnnnnn42.tagtunesa.data.library.LibraryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

sealed interface BackupState {
    data object Idle : BackupState
    data object Exporting : BackupState
    data object Reading : BackupState

    /** A backup was read, and the user is asked what to restore of it. */
    data class Preview(val data: BackupData, val plugins: List<PluginPreview> = emptyList()) : BackupState
    data object Restoring : BackupState

    /** How it went, until the user has seen it. */
    data class Done(val result: BackupResult) : BackupState
}

sealed interface BackupResult {
    data object Exported : BackupResult
    data object ExportFailed : BackupResult

    /** The file couldn't be read at all. */
    data object Unreadable : BackupResult

    /** The file was read, but [reason] says why it can't be restored. */
    data class Refused(val reason: BackupReadResult) : BackupResult
    data class Restored(val report: RestoreReport) : BackupResult

    /** Songs are being moved or deleted at the moment. */
    data object SongsBusy : BackupResult

    /** Nothing was changed. */
    data object RestoreFailed : BackupResult
}

/**
 * The export or restore under way. One per process, so that it is brought to its end when the app's
 * screen is gone, and the next screen can tell how it went. To be used on the main thread, which
 * [scope] runs on too.
 */
class Backups(
    private val scope: CoroutineScope,
    private val repository: BackupRepository,
    private val library: LibraryRepository,
    private val jobs: FileJobs,
    private val resolver: ContentResolver,
) {
    private val _state = MutableStateFlow<BackupState>(BackupState.Idle)
    val state: StateFlow<BackupState> = _state.asStateFlow()

    /** Writes a backup of [sections] to the new document at [uri]. */
    fun export(uri: Uri, sections: Set<BackupSection>) {
        if (_state.value != BackupState.Idle || sections.isEmpty()) return
        run(BackupState.Exporting, BackupResult.ExportFailed) {
            var isOpen = false
            try {
                // All of it is there before the file is touched.
                val data = repository.collect(sections)
                val out = resolver.openOutputStream(uri, "wt") ?: throw IOException("No stream for the backup")
                isOpen = true
                out.use { BackupFile.write(data, it) }
            } catch (e: Exception) {
                // Half a backup must not lie around as one, nor the empty document the system made for
                // it. What was there before and is untouched stays.
                if (isOpen || isEmpty(uri)) deleteDocument(uri)
                throw e
            }
            BackupState.Done(BackupResult.Exported)
        }
    }

    /** Reads the document at [uri] for the user to see what is in it. */
    fun open(uri: Uri) {
        if (_state.value != BackupState.Idle) return
        run(BackupState.Reading, BackupResult.Unreadable) {
            val input = resolver.openInputStream(uri) ?: throw IOException("No stream for the backup")
            when (val result = input.use { BackupFile.read(it) }) {
                is BackupReadResult.Read -> BackupState.Preview(result.data, repository.previewPlugins(result.data))
                else -> BackupState.Done(BackupResult.Refused(result))
            }
        }
    }

    /** Restores [sections] of the backup that is shown. A scan that runs is waited for. */
    fun restore(sections: Set<BackupSection>) {
        val data = (_state.value as? BackupState.Preview)?.data ?: return
        if (sections.isEmpty()) return
        if (!jobs.begin(FileJob.Restore)) {
            _state.value = BackupState.Done(BackupResult.SongsBusy)
            return
        }
        run(BackupState.Restoring, BackupResult.RestoreFailed) {
            try {
                // The plugins have nothing to do with the songs, so they neither wait for a scan nor hold one up.
                val report = if (sections == setOf(BackupSection.Plugins)) {
                    RestoreReport()
                } else {
                    library.withSongsAtRest { repository.restore(data, sections) }
                }
                val plugins = if (BackupSection.Plugins in sections) repository.restorePlugins(data) else null
                BackupState.Done(BackupResult.Restored(report.copy(plugins = plugins)))
            } finally {
                jobs.end(FileJob.Restore)
            }
        }
    }

    /**
     * Stops waiting for the songs of restored backups that weren't found. A scan that runs is waited
     * for, so that those it finds get what is theirs first.
     */
    fun forgetWaiting() {
        if (_state.value != BackupState.Idle) return
        scope.launch {
            try {
                library.withSongsAtRest { repository.forgetWaiting() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "The songs that wait couldn't be deleted", e)
            }
        }
    }

    /** The user closed the preview, or has seen how it went. */
    fun dismiss() {
        if (_state.value is BackupState.Preview || _state.value is BackupState.Done) _state.value = BackupState.Idle
    }

    private fun run(running: BackupState, failure: BackupResult, block: suspend () -> BackupState) {
        _state.value = running
        scope.launch {
            _state.value = try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "$running failed", e)
                BackupState.Done(failure)
            }
        }
    }

    /** False also when that can't be told. */
    private fun isEmpty(uri: Uri): Boolean = try {
        resolver.openInputStream(uri)?.use { it.read() == -1 } ?: false
    } catch (e: Exception) {
        Log.w(TAG, "The document for the backup can't be read", e)
        false
    }

    private fun deleteDocument(uri: Uri) {
        try {
            DocumentsContract.deleteDocument(resolver, uri)
        } catch (e: Exception) {
            // Not every place files can be saved to lets go of them again.
            Log.w(TAG, "The unfinished backup couldn't be deleted", e)
        }
    }

    private companion object {
        const val TAG = "Backups"
    }
}
