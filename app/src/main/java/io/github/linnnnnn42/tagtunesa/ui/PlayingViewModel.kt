package io.github.linnnnnn42.tagtunesa.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.TagFilter
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FilterTag(val id: Long, val name: String, val state: TagFilterState, val isGroup: Boolean = false)

/**
 * The "Playing" tab: a playlist built from tag filters. Filter states are stored with the tags in
 * Room, so they survive restarts (like the original's persisted tag states).
 */
class PlayingViewModel(container: AppContainer, songs: Flow<List<Song>>) : ViewModel() {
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
     * Sets the filter to [tagId] alone (included, every other tag neutral). [onDone] gets the
     * filter as it was (tagId -> state, neutral ones left out), for [restoreFilters].
     */
    fun solo(tagId: Long, onDone: (previous: Map<Long, TagFilterState>) -> Unit) {
        viewModelScope.launch { onDone(repo.soloFilter(tagId)) }
    }

    /**
     * Sets the filter to exactly [states] (tag id -> state, every other tag neutral). [onDone]
     * gets the filter as it was, for [restoreFilters].
     */
    fun apply(states: Map<Long, TagFilterState>, onDone: (previous: Map<Long, TagFilterState>) -> Unit) {
        viewModelScope.launch { onDone(repo.setFilter(states)) }
    }

    fun restoreFilters(states: Map<Long, TagFilterState>) {
        viewModelScope.launch { repo.restoreFilterStates(states) }
    }
}
