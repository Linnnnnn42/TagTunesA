package io.github.linnnnnn42.tagtunesa.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.TagFilter
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class FilterTag(val id: Long, val name: String, val state: TagFilterState, val isGroup: Boolean = false)

/**
 * The "Playing" tab: a playlist built from tag filters. Filter states are stored with the tags in
 * Room, so they survive restarts (like the original's persisted tag states).
 */
class PlayingViewModel(container: AppContainer, private val songs: Flow<List<Song>>) : ViewModel() {
    private val repo = container.tags

    private val graph: StateFlow<TagGraph> =
        repo.graph.stateIn(viewModelScope, SharingStarted.Eagerly, TagGraph(emptyList()))

    /** Filter tags in tree order, so sub-tags follow their parent. */
    val filterTags: StateFlow<List<FilterTag>> = combine(repo.tags, graph) { tags, graph ->
        val byId = tags.associateBy { it.id }
        val ordered = graph.preorder().mapNotNull(byId::get)
        // The graph may lag one emission behind the tag list; never drop a tag meanwhile.
        (ordered + tags.filter { it.id !in graph }).map {
            FilterTag(it.id, it.name, TagFilterState.fromCode(it.filterState), isGroup = it.isGroup)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val playlist: StateFlow<List<Song>> =
        combine(songs, repo.songIdsByTag, filterTags, graph) { songList, byTag, tags, graph ->
            TagFilter.apply(
                songs = songList,
                songId = { it.id },
                songIdsByTag = byTag,
                states = tags.associate { it.id to it.state },
                graph = graph,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun cycle(tag: FilterTag) {
        viewModelScope.launch { repo.setFilterState(tag.id, tag.state.next()) }
    }

    /** Long press: an unused tag becomes required right away, any other goes back to unused. */
    fun longPress(tag: FilterTag) {
        val next = if (tag.state == TagFilterState.Neutral) TagFilterState.Require else TagFilterState.Neutral
        viewModelScope.launch { repo.setFilterState(tag.id, next) }
    }

    fun resetFilters() {
        viewModelScope.launch { repo.resetFilterStates() }
    }

    /**
     * Sets the filter to exactly [states] (tag id -> state, every other tag neutral). [onDone]
     * gets the filter as it was, for [restoreFilters], and the list the tab now shows, in its
     * order (worked out right away: [playlist] follows a moment later).
     */
    fun apply(
        states: Map<Long, TagFilterState>,
        onDone: (previous: Map<Long, TagFilterState>, playlist: List<Song>) -> Unit,
    ) {
        viewModelScope.launch {
            val previous = repo.setFilter(states)
            val graph = repo.graph.first()
            // Tags deleted meanwhile were skipped, as the tab skips them.
            val list = withContext(Dispatchers.Default) {
                TagFilter.apply(songs.first(), { it.id }, repo.songIdsByTag.first(), states.filterKeys { it in graph }, graph)
            }
            onDone(previous, list)
        }
    }

    fun restoreFilters(states: Map<Long, TagFilterState>) {
        viewModelScope.launch { repo.restoreFilterStates(states) }
    }
}
