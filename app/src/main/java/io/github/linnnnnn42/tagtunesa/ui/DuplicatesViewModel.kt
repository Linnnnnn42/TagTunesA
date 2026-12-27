package io.github.linnnnnn42.tagtunesa.ui

import android.content.IntentSender
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.library.FileJob
import io.github.linnnnnn42.tagtunesa.data.library.MediaStoreSource
import io.github.linnnnnn42.tagtunesa.domain.DuplicateTicks
import io.github.linnnnnn42.tagtunesa.domain.Duplicates
import io.github.linnnnnn42.tagtunesa.domain.NotDuplicates
import io.github.linnnnnn42.tagtunesa.domain.RatedGroup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The duplicates of the library, those the user marked as none ([hidden]) apart. */
data class DuplicatesState(
    val groups: List<RatedGroup>,
    val hidden: List<RatedGroup>,
    /** The songs ticked to be deleted; at least one of each group isn't. */
    val ticked: Set<Long> = emptySet(),
)

sealed interface DuplicatesEvent {
    /** Songs went to the system's trash; [failed] more couldn't be moved. */
    data class Trashed(val count: Int, val failed: Int) : DuplicatesEvent
    data object TooMany : DuplicatesEvent
    data object Failed : DuplicatesEvent
}

/**
 * Songs that are in the library more than once. They are looked for whenever the library changes
 * while someone is looking, which includes the settings' main page with its count.
 */
class DuplicatesViewModel(private val container: AppContainer) : ViewModel() {
    private val library = container.library
    private val ticks = MutableStateFlow<Set<Long>>(emptySet())

    private val found: Flow<DuplicatesState> = combine(
        // Without those on a card that is out: they can neither be deleted now nor counted on as copies.
        library.songs.combine(library.unlisted) { songs, unlisted -> songs.filter { it.id !in unlisted } }
            .distinctUntilChanged().conflate().map { Duplicates.find(it) },
        container.tags.songIdsByTag.map { byTag -> byTag.values.flatten().groupingBy { it }.eachCount() },
        container.playStats.stats.map { stats -> stats.mapValues { it.value.playCount } },
        container.settings.notDuplicates,
    ) { groups, tagCounts, playCounts, marks ->
        val (hidden, shown) = groups.partition { group -> marks.any { it.covers(group) } }
        DuplicatesState(
            groups = shown.map { RatedGroup.of(it, tagCounts, playCounts) },
            hidden = hidden.map { RatedGroup.of(it, tagCounts, playCounts) },
        )
    }

    /** Null until the first search is done. */
    val state: StateFlow<DuplicatesState?> = combine(found, ticks) { found, ticks ->
        found.copy(ticked = DuplicateTicks.valid(ticks, found.groups))
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val jobs = container.fileJobs

    /**
     * The system is being asked to move songs to the trash, or they are being taken out of the
     * library, or songs are being moved to a folder.
     */
    val busy: Flow<Boolean> = jobs.current.map { it != null }

    /** The system's dialog shows, or is about to. */
    private var isAsking = false

    private val _events = Channel<DuplicatesEvent>(Channel.BUFFERED)
    val events: Flow<DuplicatesEvent> = _events.receiveAsFlow()

    /** Ticks or unticks a song; false when it has to stay as the last one of its group. */
    fun toggle(songId: Long): Boolean {
        val groups = state.value?.groups ?: return false
        val ticked = DuplicateTicks.valid(ticks.value, groups)
        if (songId !in ticked && !DuplicateTicks.canTick(songId, ticked, groups)) return false
        ticks.value = if (songId in ticked) ticked - songId else ticked + songId
        return true
    }

    /** Ticks every song but the recommended one in the certain groups. */
    fun tickExtras() {
        val groups = state.value?.groups ?: return
        ticks.update { DuplicateTicks.extras(it, groups) }
    }

    fun clearTicks() {
        ticks.value = emptySet()
    }

    /** Hides a group for good, or brings it back. */
    fun setNotDuplicates(group: RatedGroup, marked: Boolean) {
        // Songs out of sight aren't kept ticked, to come back that way.
        ticks.update { it - group.ids }
        viewModelScope.launch {
            container.settings.updateNotDuplicates { marks ->
                if (marked) NotDuplicates.add(marks, group.group) else NotDuplicates.remove(marks, group.group)
            }
        }
    }

    /**
     * Prepares moving the ticked songs to the system's trash. [onRequest] gets the system's dialog
     * to show, whose answer goes to [onAnswer].
     */
    @RequiresApi(Build.VERSION_CODES.R)
    fun trashTicked(onRequest: (IntentSender) -> Unit) {
        val current = state.value ?: return
        // From the state as it is shown: what the user sees is what goes.
        val removals = DuplicateTicks.removals(current.ticked, current.groups)
        if (removals.isEmpty()) return
        if (removals.size > MediaStoreSource.MAX_PER_REQUEST) {
            _events.trySend(DuplicatesEvent.TooMany)
            return
        }
        if (!jobs.begin(FileJob.Trash)) return
        isAsking = true
        viewModelScope.launch {
            var prepared = false
            try {
                val request = library.startTrashing(removals)
                prepared = true
                onRequest(request.intentSender)
            } catch (e: Exception) {
                stopAsking()
                if (e is CancellationException) throw e
                Log.e(TAG, "Can't ask to move ${removals.size} songs to the trash", e)
                if (prepared) library.cancelTrashing()
                _events.send(DuplicatesEvent.Failed)
            }
        }
    }

    /**
     * The system's dialog is closed. Songs may be gone even without a yes ([agreed]), when the dialog
     * was cut short at its work. Outlives this page: the files are gone already.
     */
    fun onAnswer(agreed: Boolean) {
        isAsking = false
        // It runs already, unless the app was closed behind the dialog.
        jobs.begin(FileJob.Trash)
        container.appScope.launch {
            try {
                val outcome = library.finishTrashing(agreed)
                if (outcome == null) {
                    if (agreed) _events.send(DuplicatesEvent.Failed)
                    return@launch
                }
                ticks.update { it - outcome.removed }
                // The user said no, and that was it.
                if (!agreed && outcome.trashed == 0) return@launch
                _events.send(DuplicatesEvent.Trashed(outcome.trashed, outcome.failed))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // The plan is still written down, so the next scan does what is left.
                Log.e(TAG, "Couldn't finish moving songs to the trash", e)
                _events.send(DuplicatesEvent.Failed)
            } finally {
                jobs.end(FileJob.Trash)
            }
        }
    }

    /** No answer will come any more: the next scan sees to what the system's dialog may have done. */
    override fun onCleared() = stopAsking()

    private fun stopAsking() {
        if (isAsking) jobs.end(FileJob.Trash)
        isAsking = false
    }

    private companion object {
        const val TAG = "DuplicatesViewModel"
    }
}
