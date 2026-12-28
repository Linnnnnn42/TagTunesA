package io.github.linnnnnn42.tagtunesa.ui

import android.content.IntentSender
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.lifecycle.ViewModel
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.library.AudioFile
import io.github.linnnnnn42.tagtunesa.data.library.LastMove
import io.github.linnnnnn42.tagtunesa.data.library.MovePlan
import io.github.linnnnnn42.tagtunesa.data.library.MoveProgress
import io.github.linnnnnn42.tagtunesa.data.library.MoveResult
import io.github.linnnnnn42.tagtunesa.domain.FolderMoving
import io.github.linnnnnn42.tagtunesa.domain.MoveTarget
import io.github.linnnnnn42.tagtunesa.domain.SongLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest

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

/**
 * Moving the songs of a tag into a folder, and undoing the last move. The system asks the user
 * first ([requests], answered with [onAnswer]); moving larger numbers takes several questions, and
 * nothing moves before all of them got a yes.
 */
class MoveViewModel(private val container: AppContainer, private val songs: Flow<List<Song>>) : ViewModel() {
    private val library = container.library
    private val moves = container.songMoves

    val progress: StateFlow<MoveProgress?> = library.moveProgress
    val lastMove: Flow<LastMove?> = library.lastMove

    /** Files are being asked for or changed, by a move or by deleting duplicates. */
    val busy: Flow<Boolean> = container.fileJobs.current.map { it != null }

    /** How the last move or undo went, until the user has seen it ([onResultSeen]). */
    val result: StateFlow<MoveResult?> = moves.result

    private val sheetOpen = MutableStateFlow(false)

    /** Results that came while no sheet was open to show them. */
    val missedResults: Flow<MoveResult> =
        combine(result, sheetOpen) { result, open -> result.takeUnless { open } }.distinctUntilChanged().filterNotNull()

    /** The system's dialogs to show, one at a time. */
    val requests: Flow<IntentSender> = moves.requests

    /** The songs of a tag, its sub-tags' included, as far as the library shows them. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun dataOf(tagId: Long): Flow<MoveData> =
        combine(songs, container.tags.songIdsByAnyTag, container.tags.graph, library.allPaths) { songs, byTag, graph, paths ->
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

    fun onResultSeen() = moves.onResultSeen()

    /**
     * Moves the songs [ids] of the tag called [tagName] into [target], once the system has asked. It
     * doesn't for songs the user has let the app change already.
     */
    fun move(tagName: String, target: String, ids: Set<Long>) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        moves.start(this) {
            val folder = library.checkTarget(target)
            if (folder == null) {
                MovePlan.Refused(MoveResult.TargetHidden)
            } else {
                MovePlan.Go(questionsFor(library.unwritable(ids))) { library.moveSongs(tagName, folder, ids) }
            }
        }
    }

    /** Puts the songs of the last move back, asking only when the system wants to. */
    fun undo() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        moves.start(this) { MovePlan.Go(questionsFor(library.unwritableForUndo())) { library.undoMove() } }
    }

    /** Each made only when it is its turn, as a new one takes back the one before. */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun questionsFor(files: List<List<AudioFile>>): List<suspend () -> IntentSender> =
        files.map { suspend { library.writeRequest(it).intentSender } }

    /** The user answered the system's dialog. */
    fun onAnswer(agreed: Boolean) = moves.onAnswer(agreed)

    override fun onCleared() = moves.drop(this)
}
