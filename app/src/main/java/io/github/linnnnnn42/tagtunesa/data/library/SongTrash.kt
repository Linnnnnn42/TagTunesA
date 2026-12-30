package io.github.linnnnnn42.tagtunesa.data.library

import android.app.PendingIntent
import android.content.IntentSender
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** How moving songs to the system's trash went. */
sealed interface TrashEvent {
    /** Songs went to the system's trash; [failed] more couldn't be moved. */
    data class Trashed(val count: Int, val failed: Int) : TrashEvent
    data object TooMany : TrashEvent
    data object Failed : TrashEvent
}

/** The system's dialog for songs to move to its trash; [leftOut] more were to go, but it can't be asked about them. */
class TrashRequest(val dialog: PendingIntent, val leftOut: Int)

/**
 * Moves songs to the system's trash for one of the app's pages: has the system ask the user, and takes
 * what is gone out of the library. To be used on the main thread, which both scopes run on too.
 */
class SongTrash(
    private val library: LibraryRepository,
    private val jobs: FileJobs,
    /** The page's own: nothing is asked any more once it has gone. */
    private val scope: CoroutineScope,
    /** Outlives the page: what follows the answer has to be done, as the files are gone already. */
    private val appScope: CoroutineScope,
    /** Gets the songs that are gone from the library, those of earlier requests included. */
    private val onRemoved: (Set<Long>) -> Unit = {},
) {
    /** The system's dialog shows, or is about to. */
    private var isAsking = false

    /** Of the songs last asked for, see [TrashRequest]. Forgotten when the app is closed behind the dialog. */
    private var leftOut = 0

    private val _events = Channel<TrashEvent>(Channel.BUFFERED)
    val events: Flow<TrashEvent> = _events.receiveAsFlow()

    /**
     * Has [start], one of [LibraryRepository]'s, get ready to move [count] songs. [onRequest] gets the
     * system's dialog to show, whose answer goes to [onAnswer]. Not while another [FileJob] runs.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    fun ask(count: Int, onRequest: (IntentSender) -> Unit, start: suspend () -> TrashRequest) {
        if (count > MediaStoreSource.MAX_PER_REQUEST) {
            _events.trySend(TrashEvent.TooMany)
            return
        }
        if (!jobs.begin(FileJob.Trash)) return
        isAsking = true
        leftOut = 0
        scope.launch {
            var prepared = false
            try {
                val request = start()
                prepared = true
                leftOut = request.leftOut
                onRequest(request.dialog.intentSender)
            } catch (e: Exception) {
                stopAsking()
                if (e is CancellationException) throw e
                Log.e(TAG, "Can't ask to move $count songs to the trash", e)
                if (prepared) library.cancelTrashing()
                _events.send(TrashEvent.Failed)
            }
        }
    }

    /**
     * The system's dialog is closed. Songs may be gone even without a yes ([agreed]), when the dialog
     * was cut short at its work.
     */
    fun onAnswer(agreed: Boolean) {
        isAsking = false
        // It runs already, unless the app was closed behind the dialog.
        jobs.begin(FileJob.Trash)
        val alsoLeft = if (agreed) leftOut else 0
        appScope.launch {
            try {
                val outcome = library.finishTrashing(agreed)
                if (outcome == null) {
                    if (agreed) _events.send(TrashEvent.Failed)
                    return@launch
                }
                onRemoved(outcome.removed)
                // The user said no, and that was it.
                if (!agreed && outcome.trashed == 0) return@launch
                _events.send(TrashEvent.Trashed(outcome.trashed, outcome.failed + alsoLeft))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // The plan is still written down, so the next scan does what is left.
                Log.e(TAG, "Couldn't finish moving songs to the trash", e)
                _events.send(TrashEvent.Failed)
            } finally {
                jobs.end(FileJob.Trash)
            }
        }
    }

    /** No answer will come any more: the next scan sees to what the system's dialog may have done. */
    fun stopAsking() {
        if (isAsking) jobs.end(FileJob.Trash)
        isAsking = false
    }

    private companion object {
        const val TAG = "SongTrash"
    }
}
