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

    private val _searchVisible = MutableStateFlow(false)
    val searchVisible: StateFlow<Boolean> = _searchVisible.asStateFlow()

    val searchFields: StateFlow<Set<SearchField>> = container.settings.settings
        .map { it.searchFields }
        .stateIn(viewModelScope, SharingStarted.Eagerly, setOf(SearchField.Title))

    val results: StateFlow<List<Song>> =
        combine(songs, _query, searchFields, _searchVisible) { list, q, fields, visible ->
            if (visible) SongSearch.filter(list, q, fields) else list
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun setQuery(value: String) {
        _query.value = value
    }

    fun setSearchVisible(visible: Boolean) {
        _searchVisible.value = visible
        if (!visible) _query.value = ""
    }

    /** Toggles a search field; at least one field always stays selected. */
    fun toggleField(field: SearchField) {
        val current = searchFields.value
        val next = if (field in current) current - field else current + field
        if (next.isEmpty()) return
        viewModelScope.launch { container.settings.setSearchFields(next) }
    }
}
