package io.github.linnnnnn42.tagtunesa.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.AppTags
import io.github.linnnnnn42.tagtunesa.domain.TagFilter
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A tag of a filter or a preset's rule. For one of the app's own tags [app] is set and [name] is
 * empty: show [label] instead.
 */
data class FilterTag(
    val id: Long,
    val name: String,
    val state: TagFilterState,
    val isGroup: Boolean = false,
    val app: AppTag? = null,
)

/** The app's own tags in the order they are shown, in their [states] (missing ones neutral). */
fun appFilterTags(states: (AppTag) -> TagFilterState?): List<FilterTag> =
    AppTag.shown.map { FilterTag(it.id, "", states(it) ?: TagFilterState.Neutral, app = it) }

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

    /** The app's own tags ("All songs", "Untagged"), shown in a row of their own before [filterTags]. */
    val appTags: StateFlow<List<FilterTag>> = repo.appTagStates.map { states -> appFilterTags(states::get) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, appFilterTags { null })

    /** The whole filter, the app's own tags included: tag id -> state. */
    val states: StateFlow<Map<Long, TagFilterState>> = combine(appTags, filterTags) { app, tags ->
        (app + tags).associate { it.id to it.state }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val playlist: StateFlow<List<Song>> =
        combine(songs, repo.songIdsByTag, states, graph) { songList, byTag, states, graph ->
            TagFilter.apply(
                songs = songList,
                songId = { it.id },
                songIdsByTag = byTag,
                states = states,
                graph = graph,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun cycle(tag: FilterTag) {
        viewModelScope.launch { repo.setFilterState(tag.id, AppTags.nextState(tag.id, tag.state)) }
    }

    /** Long press: an unused tag becomes required right away, any other goes back to unused. */
    fun longPress(tag: FilterTag) {
        viewModelScope.launch { repo.setFilterState(tag.id, AppTags.longPressState(tag.id, tag.state)) }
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
                val kept = states.filterKeys { it in graph || AppTag.of(it) != null }
                TagFilter.apply(songs.first(), { it.id }, repo.songIdsByTag.first(), kept, graph)
            }
            onDone(previous, list)
        }
    }

    fun restoreFilters(states: Map<Long, TagFilterState>) {
        viewModelScope.launch { repo.restoreFilterStates(states) }
    }
}
