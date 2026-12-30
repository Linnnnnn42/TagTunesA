package io.github.linnnnnn42.tagtunesa.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.SearchField
import io.github.linnnnnn42.tagtunesa.domain.ShownArtists
import io.github.linnnnnn42.tagtunesa.domain.SongSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SongsViewModel(private val container: AppContainer, songs: Flow<List<Song>>) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    val searchFields: StateFlow<Set<SearchField>> = container.settings.settings
        .map { it.searchFields }
        .stateIn(viewModelScope, SharingStarted.Eagerly, setOf(SearchField.Title))

    /** The latest search: the query, the fields searched, the songs found and the songs searched ([library]). */
    data class Search(
        val query: String,
        val fields: Set<SearchField>,
        val songs: List<Song>,
        val library: List<Song> = emptyList(),
    )

    private data class Asked(val query: String, val fields: Set<SearchField>, val library: List<Song>, val artists: ShownArtists)

    @OptIn(ExperimentalCoroutinesApi::class)
    val search: StateFlow<Search> =
        combine(songs, _query, searchFields, container.shownArtists) { list, q, fields, artists -> Asked(q, fields, list, artists) }
            .mapLatest { (q, fields, list, artists) ->
                // Going through all songs takes a while; without a query they are just there, with no moment of an empty list.
                val found = if (q.isBlank()) list else withContext(Dispatchers.Default) { SongSearch.filter(list, q, fields, artists) }
                Search(q, fields, found, library = list)
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, Search("", emptySet(), emptyList()))

    /** Songs matching the query; the query keeps filtering while the search panel is tucked away. */
    val results: StateFlow<List<Song>> =
        search.map { it.songs }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Waits until [results] has the songs of a search that [fits]. */
    suspend fun awaitResults(fits: (Search) -> Boolean) = awaitShown(search, results, fits)

    fun setQuery(value: String) {
        _query.value = value
    }

    /** Searches for [query], adding [field] to the fields searched when it's left out. */
    fun search(query: String, field: SearchField) {
        _query.value = query
        val current = searchFields.value
        if (field !in current) {
            viewModelScope.launch { container.settings.setSearchFields(current + field) }
        }
    }

    /** Toggles a search field; at least one field always stays selected. */
    fun toggleField(field: SearchField) {
        val current = searchFields.value
        val next = if (field in current) current - field else current + field
        if (next.isEmpty()) return
        viewModelScope.launch { container.settings.setSearchFields(next) }
    }
}

/**
 * Waits until the songs of a [search] that [fits] are the ones [shown]. Equal ones, not the same list: a state
 * flow skips a list equal to the one it holds, and so goes on with that when a search finds the same songs as the
 * one before.
 */
internal suspend fun awaitShown(
    search: Flow<SongsViewModel.Search>,
    shown: Flow<List<Song>>,
    fits: (SongsViewModel.Search) -> Boolean,
) {
    combine(search, shown) { latest, songs -> fits(latest) && songs == latest.songs }.first { it }
}
