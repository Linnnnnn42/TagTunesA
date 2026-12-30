package io.github.linnnnnn42.tagtunesa.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.AppTags
import io.github.linnnnnn42.tagtunesa.domain.ArtistIds
import io.github.linnnnnn42.tagtunesa.domain.StoredArtist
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
 * A tag of a filter or a preset's rule, or an artist in one ([isArtist]). For one of the app's own tags
 * [app] is set and [name] is empty: show [label] instead.
 */
data class FilterTag(
    val id: Long,
    val name: String,
    val state: TagFilterState,
    val isGroup: Boolean = false,
    val app: AppTag? = null,
) {
    val isArtist: Boolean get() = ArtistIds.isArtist(id)
}

/** [artists] in their [states] (missing ones neutral). */
fun artistFilterTags(artists: List<StoredArtist>, states: (Long) -> TagFilterState?): List<FilterTag> =
    artists.map { FilterTag(it.id, it.name, states(it.id) ?: TagFilterState.Neutral) }

/** The app's own tags in the order they are shown, in their [states] (missing ones neutral). */
fun appFilterTags(states: (AppTag) -> TagFilterState?): List<FilterTag> =
    AppTag.shown.map { FilterTag(it.id, "", states(it) ?: TagFilterState.Neutral, app = it) }

/**
 * The "Playing" tab: a playlist built from tag filters. Filter states are stored with the tags in
 * Room, so they survive restarts (like the original's persisted tag states).
 */
class PlayingViewModel(container: AppContainer, private val songs: Flow<List<Song>>) : ViewModel() {
    private val repo = container.tags
    private val artistRepo = container.artists
    private val songIdsByRuleTag = container.songIdsByRuleTag

    private val graph: StateFlow<TagGraph> =
        repo.graph.stateIn(viewModelScope, SharingStarted.Eagerly, TagGraph(emptyList()))

    /** The app's own tags, the user's and the artists, worked out together from one read of the tags table. */
    private class Filter(val appTags: List<FilterTag>, val tags: List<FilterTag>, val artistStates: Map<Long, TagFilterState>) {
        val states: Map<Long, TagFilterState> = (appTags + tags).associate { it.id to it.state } + artistStates
    }

    // Setting or resetting the whole filter changes both kinds of rows at once: reading them in
    // one emission keeps the list from passing through a mix of old and new states.
    private val filter: StateFlow<Filter> = combine(repo.tagTable, graph) { table, graph ->
        val tags = table.tags
        val byId = tags.associateBy { it.id }
        val ordered = graph.preorder().mapNotNull(byId::get)
        // The graph may lag one emission behind the tag list; never drop a tag meanwhile.
        val userTags = (ordered + tags.filter { it.id !in graph }).map {
            FilterTag(it.id, it.name, TagFilterState.fromCode(it.filterState), isGroup = it.isGroup)
        }
        Filter(appFilterTags(table.appStates::get), userTags, table.artistStates)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Filter(appFilterTags { null }, emptyList(), emptyMap()))

    /** Filter tags in tree order, so sub-tags follow their parent. */
    val filterTags: StateFlow<List<FilterTag>> =
        filter.map { it.tags }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The app's own tags ("All songs", "Untagged", …), shown in a row of their own before [filterTags]. */
    val appTags: StateFlow<List<FilterTag>> =
        filter.map { it.appTags }.stateIn(viewModelScope, SharingStarted.Eagerly, appFilterTags { null })

    /** The artists that are in the filter, and those that were since the app was started, neutral. */
    val artists: StateFlow<List<FilterTag>> =
        combine(artistRepo.stored, filter) { artists, filter -> artistFilterTags(artists, filter.artistStates::get) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The whole filter, the app's own tags and artists included: tag id -> state. */
    val states: StateFlow<Map<Long, TagFilterState>> =
        filter.map { it.states }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val playlist: StateFlow<List<Song>> =
        combine(songs, songIdsByRuleTag, states, graph) { songList, byTag, states, graph ->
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

    /** Moves the artist called [name] on as a tap ([cycle]) or a [long] press on a tag does. */
    fun moveArtist(name: String, long: Boolean) {
        viewModelScope.launch {
            val id = artistRepo.idOf(name)
            val state = states.value[id] ?: TagFilterState.Neutral
            repo.setFilterState(id, if (long) AppTags.longPressState(id, state) else AppTags.nextState(id, state))
        }
    }

    /** Includes the artist called [name], the rest of the filter staying as it is. */
    fun includeArtist(name: String, onDone: () -> Unit) {
        viewModelScope.launch {
            repo.setFilterState(artistRepo.idOf(name), TagFilterState.Include)
            onDone()
        }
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
                val kept = states.filterKeys { it in graph || AppTag.of(it) != null || ArtistIds.isArtist(it) }
                TagFilter.apply(songs.first(), { it.id }, songIdsByRuleTag.first(), kept, graph)
            }
            onDone(previous, list)
        }
    }

    fun restoreFilters(states: Map<Long, TagFilterState>) {
        viewModelScope.launch { repo.restoreFilterStates(states) }
    }
}
