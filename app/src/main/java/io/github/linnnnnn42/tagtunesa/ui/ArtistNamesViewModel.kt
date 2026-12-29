package io.github.linnnnnn42.tagtunesa.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.data.SettingsRepository
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.ArtistTag
import io.github.linnnnnn42.tagtunesa.domain.ArtistTags
import io.github.linnnnnn42.tagtunesa.domain.ArtistTagsOverview
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the page shows: the [overview], or what was [found] for a query. */
data class ArtistNamesState(val overview: ArtistTagsOverview, val found: List<ArtistTag>?)

/** How the artist tags of the library are split into artists, and the user's word on it. */
class ArtistNamesViewModel(
    artistNames: Flow<ArtistNames>,
    private val settings: SettingsRepository,
    private val songs: Flow<List<Song>>,
    /** Outlives this, so that nothing the user said is lost. */
    private val appScope: CoroutineScope,
) : ViewModel() {
    val names: StateFlow<ArtistNames> = artistNames.stateIn(viewModelScope, SharingStarted.Eagerly, ArtistNames.Automatic)

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /** Null until the songs have been gone through, which is only done while someone is looking. */
    val state: StateFlow<ArtistNamesState?> = combine(
        songs.conflate().map(ArtistTags::of).combine(artistNames) { tags, names -> Triple(tags, names, tags.overview(names)) },
        _query,
    ) { (tags, names, overview), query ->
        ArtistNamesState(overview, query.trim().ifEmpty { null }?.let { tags.find(it, names) })
    }.conflate().flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setQuery(text: String) {
        _query.value = text
    }

    /** Splits [text] where [cuts] says so, see [ArtistNames.with]. */
    fun set(text: String, cuts: List<Boolean>) {
        appScope.launch {
            val library = songs.first()
            val isJoined = withContext(Dispatchers.Default) { ArtistTags.isJoined(text, library) }
            settings.updateArtistNames { it.with(text, cuts, isJoined) }
        }
    }

    fun restoreAutomatic(text: String) {
        appScope.launch { settings.updateArtistNames { it.without(text) } }
    }
}
