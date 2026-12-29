package io.github.linnnnnn42.tagtunesa.ui

import android.content.IntentSender
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.library.FileJob
import io.github.linnnnnn42.tagtunesa.data.library.ScanState
import io.github.linnnnnn42.tagtunesa.data.library.SongTrash
import io.github.linnnnnn42.tagtunesa.data.library.TrashEvent
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn

/**
 * Deletes a single song with all that is known of it, from its panel. The system asks the user first
 * ([requests], answered with [onAnswer]), by when the panel is closed.
 */
class DeleteSongViewModel(container: AppContainer) : ViewModel() {
    private val library = container.library
    private val jobs = container.fileJobs
    private val trash = SongTrash(library, jobs, viewModelScope, container.appScope)

    /** Files are being asked for or changed, or the library is being scanned: no song can be deleted now. */
    val busy: StateFlow<Boolean> = combine(jobs.current, library.scanState, ::isBusy)
        .stateIn(viewModelScope, SharingStarted.Eagerly, isBusy(jobs.current.value, library.scanState.value))

    private val _requests = Channel<IntentSender>(Channel.BUFFERED)

    /** The system's dialogs to show. */
    val requests: Flow<IntentSender> = _requests.receiveAsFlow()

    /** How it went; nothing when the user said no. */
    val events: Flow<TrashEvent> = trash.events

    /** Songs that were deleted, here or as duplicates. */
    val deleted: SharedFlow<Set<Long>> = library.trashed

    private fun isBusy(job: FileJob?, scan: ScanState) = job != null || scan is ScanState.Scanning

    /** [song] as the user sees it: when its id has become another song's, nothing is deleted. */
    fun delete(song: Song) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        trash.ask(1, onRequest = { _requests.trySend(it) }) { library.startTrashingWithTags(song.id, song.path) }
    }

    /** The user answered the system's dialog. */
    fun onAnswer(agreed: Boolean) = trash.onAnswer(agreed)

    override fun onCleared() = trash.stopAsking()
}
