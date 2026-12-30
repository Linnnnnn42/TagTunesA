package io.github.linnnnnn42.tagtunesa.ui

import android.content.IntentSender
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.library.SongTrash
import io.github.linnnnnn42.tagtunesa.data.library.TrashEvent
import io.github.linnnnnn42.tagtunesa.domain.DuplicateTicks
import io.github.linnnnnn42.tagtunesa.domain.Duplicates
import io.github.linnnnnn42.tagtunesa.domain.NotDuplicates
import io.github.linnnnnn42.tagtunesa.domain.RatedGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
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
            .distinctUntilChanged().combine(container.shownArtists, ::Pair).conflate().map { (songs, artists) -> Duplicates.find(songs, artists) },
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

    private val trash = SongTrash(library, jobs, viewModelScope, container.appScope) { removed -> ticks.update { it - removed } }
    val events: Flow<TrashEvent> = trash.events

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
        trash.ask(removals.size, onRequest) { library.startTrashing(removals) }
    }

    /** The system's dialog is closed, with a yes ([agreed]) or otherwise. */
    fun onAnswer(agreed: Boolean) = trash.onAnswer(agreed)

    override fun onCleared() = trash.stopAsking()
}
