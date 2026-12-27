package io.github.linnnnnn42.tagtunesa.ui

import android.content.IntentSender
import android.os.Build
import android.util.Log
import androidx.lifecycle.ViewModel
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.library.AudioFile
import io.github.linnnnnn42.tagtunesa.data.library.LastMove
import io.github.linnnnnn42.tagtunesa.data.library.MoveOutcome
import io.github.linnnnnn42.tagtunesa.data.library.MoveProgress
import io.github.linnnnnn42.tagtunesa.domain.FolderMoving
import io.github.linnnnnn42.tagtunesa.domain.MoveTarget
import io.github.linnnnnn42.tagtunesa.domain.SongLocation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** What there is to choose from when the songs of a tag are moved. */
data class MoveData(
    val songs: List<SongLocation>,
    /** The storage volume the songs move on. */
    val volume: String,
    /** The folders there already are to move to. */
    val targets: List<MoveTarget>,
    /** Songs with an `.lrc` file beside them, which stays behind. */
    val withLyricsFile: Set<Long> = emptySet(),
)

sealed interface MoveResult {
    data class Done(val outcome: MoveOutcome) : MoveResult

    /** The target is hidden from music apps. */
    data object TargetHidden : MoveResult
    data object Failed : MoveResult
}

/**
 * Moving the songs of a tag into a folder, and undoing the last move. The system asks the user
 * first ([requests], answered with [onAnswer]); moving larger numbers takes several questions, and
 * nothing moves before all of them got a yes.
 */
class MoveViewModel(private val container: AppContainer, private val songs: Flow<List<Song>>) : ViewModel() {
    private val library = container.library

    /** The questions still to ask, and what to do after the last one. */
    private class Pending(val questions: ArrayDeque<List<AudioFile>>, val action: suspend () -> MoveOutcome?)

    private var pending: Pending? = null

    val progress: StateFlow<MoveProgress?> = library.moveProgress
    val lastMove: Flow<LastMove?> = library.lastMove

    private val _busy = MutableStateFlow(false)

    /** Something is being asked or moved. */
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _result = MutableStateFlow<MoveResult?>(null)

    /** How the last move or undo went, until the user has seen it ([onResultSeen]). */
    val result: StateFlow<MoveResult?> = _result.asStateFlow()

    private val sheetOpen = MutableStateFlow(false)

    /** Results that came while no sheet was open to show them. */
    val missedResults: Flow<MoveResult> =
        combine(_result, sheetOpen) { result, open -> result.takeUnless { open } }.distinctUntilChanged().filterNotNull()

    private val _requests = Channel<IntentSender>(Channel.BUFFERED)

    /** The system's dialogs to show, one at a time. */
    val requests: Flow<IntentSender> = _requests.receiveAsFlow()

    /** The songs of a tag, its sub-tags' included, as far as the library shows them. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun dataOf(tagId: Long): Flow<MoveData> =
        combine(songs, container.tags.songIdsByTag, container.tags.graph, library.allPaths) { songs, byTag, graph, paths ->
            val ids = graph.songIdsOf(tagId, byTag)
            val mine = songs.filter { it.id in ids }.map { SongLocation(it.id, it.path) }
            val volume = FolderMoving.volumeFor(mine.map { it.path })
            MoveData(mine, volume, FolderMoving.targets(volume, paths))
        }.distinctUntilChanged()
            .mapLatest { it.copy(withLyricsFile = library.withSidecarLyrics(it.songs)) }
            .flowOn(Dispatchers.Default)

    fun onSheet(open: Boolean) {
        sheetOpen.value = open
    }

    fun onResultSeen() {
        _result.value = null
    }

    /**
     * Moves the songs [ids] of the tag called [tagName] into [target], once the system has asked. It
     * doesn't for songs the user has let the app change already.
     */
    fun move(tagName: String, target: String, ids: Set<Long>) = start {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@start null
        val folder = library.checkTarget(target)
        if (folder == null) {
            _result.value = MoveResult.TargetHidden
            return@start null
        }
        Pending(ArrayDeque(library.unwritable(ids))) { library.moveSongs(tagName, folder, ids) }
    }

    /** Puts the songs of the last move back, asking only when the system wants to. */
    fun undo() = start {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@start null
        Pending(ArrayDeque(library.unwritableForUndo())) { library.undoMove() }
    }

    /** The user answered the system's dialog. */
    fun onAnswer(agreed: Boolean) {
        // None when the app was closed behind the dialog: nothing has moved then.
        val current = pending ?: return
        if (agreed) {
            launch { proceed(current) }
        } else {
            finish()
        }
    }

    /** [prepare] gives what to ask and do, null when there is nothing to. */
    private fun start(prepare: suspend () -> Pending?) {
        if (_busy.value || progress.value != null) return
        _busy.value = true
        // What went well stays in sight while the system asks.
        if (_result.value !is MoveResult.Done) _result.value = null
        launch {
            val next = prepare()
            pending = next
            if (next == null) finish() else proceed(next)
        }
    }

    private suspend fun proceed(current: Pending) {
        val question = current.questions.removeFirstOrNull()
        if (question != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            _requests.send(library.writeRequest(question).intentSender)
            return
        }
        pending = null
        _result.value = null
        val outcome = current.action()
        finish()
        _result.value = outcome?.let { MoveResult.Done(it) }
    }

    private fun finish() {
        pending = null
        _busy.value = false
    }

    /** Outlives the app's screen, as files are being moved. */
    private fun launch(block: suspend () -> Unit) {
        container.appScope.launch {
            try {
                block()
            } catch (e: Exception) {
                finish()
                if (e is CancellationException) throw e
                Log.e(TAG, "Moving songs failed", e)
                _result.value = MoveResult.Failed
            }
        }
    }

    private companion object {
        const val TAG = "MoveViewModel"
    }
}
