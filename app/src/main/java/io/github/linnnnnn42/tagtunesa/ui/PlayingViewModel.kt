package io.github.linnnnnn42.tagtunesa.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.TagFilter
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FilterTag(val id: Long, val name: String, val state: TagFilterState)

/**
 * The "Playing" tab: a playlist built from tag filters. Filter states are stored with the tags in
 * Room, so they survive restarts (like the original's persisted tag states).
 */
class PlayingViewModel(container: AppContainer, songs: Flow<List<Song>>) : ViewModel() {
    private val repo = container.tags

    val filterTags: StateFlow<List<FilterTag>> = repo.tags.map { tags ->
        tags.map { FilterTag(it.id, it.name, TagFilterState.fromCode(it.filterState)) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val playlist: StateFlow<List<Song>> =
        combine(songs, repo.songIdsByTag, filterTags) { songList, byTag, tags ->
            TagFilter.apply(
                songs = songList,
                songId = { it.id },
                songIdsByTag = byTag,
                states = tags.associate { it.id to it.state },
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun cycle(tag: FilterTag) {
        viewModelScope.launch { repo.setFilterState(tag.id, tag.state.next()) }
    }

    fun resetFilters() {
        viewModelScope.launch { repo.resetFilterStates() }
    }
}
