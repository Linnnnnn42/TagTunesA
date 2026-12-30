package io.github.linnnnnn42.tagtunesa.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.ArtistOrder
import io.github.linnnnnn42.tagtunesa.domain.ArtistIndex
import io.github.linnnnnn42.tagtunesa.domain.PresetIndex
import io.github.linnnnnn42.tagtunesa.domain.TitleText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** An artist in a list of them. */
data class ArtistRow(
    /** See `LibraryArtist.key`. */
    val key: String,
    val name: String,
    val songCount: Int,
    /** Its place in the A to Z bar, see [PresetIndex]. */
    val letter: String,
)

/** All artists, sorted by [order]. */
class ArtistRows(val order: ArtistOrder, val list: List<ArtistRow>) {
    /** Those with [query] in their names, however that is written. */
    fun find(query: String): List<ArtistRow> {
        val text = query.trim()
        if (text.isEmpty()) return list
        val key = TitleText.key(text)
        return list.filter { it.name.contains(text, ignoreCase = true) || it.key.contains(key) }
    }
}

/** The artists of the library, for their page and for picking one for a filter. */
class ArtistsViewModel(container: AppContainer) : ViewModel() {
    private val settings = container.settings

    /** By name; the other order follows from it quickly. */
    private val byName: Flow<List<ArtistRow>> = container.artists.index.map(::sorted)

    /** Null until the songs have been gone through, which is only done while someone is looking. */
    val rows: StateFlow<ArtistRows?> =
        combine(byName, settings.settings.map { it.artistOrder }.distinctUntilChanged()) { rows, order ->
            ArtistRows(order, if (order == ArtistOrder.Name) rows else rows.sortedByDescending { it.songCount })
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** How many there are; null until that is known. It takes no sorting. */
    val count: StateFlow<Int?> =
        container.artists.index.map { it.artists.size }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The ids of the artists that are stored, by their [ArtistRow.key]: with those a filter's states can be told. */
    val storedIds: StateFlow<Map<String, Long>> = container.artists.stored
        .map { artists -> artists.flatMap { artist -> artist.keys.map { it to artist.id } }.toMap() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun setOrder(order: ArtistOrder) {
        viewModelScope.launch { settings.setArtistOrder(order) }
    }

    /** The last ones [sorted], which stay the same until there is another index. */
    @Volatile
    private var last: Pair<ArtistIndex, List<ArtistRow>>? = null

    private fun sorted(index: ArtistIndex): List<ArtistRow> {
        last?.let { (of, rows) -> if (of === index) return rows }
        return index.artists
            .map { ArtistRow(it.key, it.name, it.songCount, Alphabet.letterOf(it.name)) }
            .sortedWith(compareBy<ArtistRow> { PresetIndex.rank(it.letter) }.then(Alphabet.byName { it.name }).thenBy { it.key })
            .also { last = index to it }
    }
}
