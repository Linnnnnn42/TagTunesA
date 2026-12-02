package io.github.linnnnnn42.tagtunesa.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.SearchField
import io.github.linnnnnn42.tagtunesa.domain.SongSearch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SongsViewModel(private val container: AppContainer, songs: Flow<List<Song>>) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    val searchFields: StateFlow<Set<SearchField>> = container.settings.settings
        .map { it.searchFields }
        .stateIn(viewModelScope, SharingStarted.Eagerly, setOf(SearchField.Title))

    /** The latest search: the query, the fields searched and the songs found. */
    data class Search(val query: String, val fields: Set<SearchField>, val songs: List<Song>)

    val search: StateFlow<Search> =
        combine(songs, _query, searchFields) { list, q, fields ->
            Search(q, fields, SongSearch.filter(list, q, fields))
        }.stateIn(viewModelScope, SharingStarted.Eagerly, Search("", emptySet(), emptyList()))

    /** Songs matching the query; the query keeps filtering while the search panel is tucked away. */
    val results: StateFlow<List<Song>> =
        search.map { it.songs }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun setQuery(value: String) {
        _query.value = value
    }

    /**
     * Searches for exactly this artist, adding the artist field to the search when it's left out.
     * Returns the query.
     */
    fun searchArtist(name: String): String {
        val query = SongSearch.quoted(name)
        _query.value = query
        val current = searchFields.value
        if (SearchField.Artist !in current) {
            viewModelScope.launch { container.settings.setSearchFields(current + SearchField.Artist) }
        }
        return query
    }

    /** Toggles a search field; at least one field always stays selected. */
    fun toggleField(field: SearchField) {
        val current = searchFields.value
        val next = if (field in current) current - field else current + field
        if (next.isEmpty()) return
        viewModelScope.launch { container.settings.setSearchFields(next) }
    }
}
