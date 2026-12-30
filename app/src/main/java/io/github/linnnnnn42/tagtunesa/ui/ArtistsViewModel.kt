package io.github.linnnnnn42.tagtunesa.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.ArtistOrder
import io.github.linnnnnn42.tagtunesa.domain.ArtistHints
import io.github.linnnnnn42.tagtunesa.domain.ArtistIndex
import io.github.linnnnnn42.tagtunesa.domain.NotSameArtists
import io.github.linnnnnn42.tagtunesa.domain.PresetIndex
import io.github.linnnnnn42.tagtunesa.domain.StoredArtist
import io.github.linnnnnn42.tagtunesa.domain.TitleText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** One of several names of an artist. */
data class ArtistNameRow(
    /** See `LibraryArtist.key`. */
    val key: String,
    val name: String,
    /** The songs that have the artist by this name; there may be none (any more). */
    val songCount: Int,
)

/** An artist in a list of them. */
data class ArtistRow(
    /** See `LibraryArtist.key`; of several [names] that of the first. */
    val key: String,
    /** What the artist is shown as. */
    val name: String,
    /** Each song once, whatever names it has. */
    val songCount: Int,
    /** Its place in the A to Z bar, see [PresetIndex]. */
    val letter: String,
    /** All names of an artist who has several, first the one that is shown. Empty for one with a single name. */
    val names: List<ArtistNameRow> = emptyList(),
) {
    /** The other names, which are under this one. */
    val aliases: List<ArtistNameRow> get() = names.drop(1)

    /** The names the artist goes by, also when it is only one. */
    val allNames: List<String> get() = if (names.isEmpty()) listOf(name) else names.map { it.name }

    /** The keys of [allNames]. */
    val keys: Set<String> get() = if (names.isEmpty()) setOf(key) else names.mapTo(HashSet()) { it.key }

    /** Whether the artist goes by the name with this [key]. */
    fun hasKey(key: String): Boolean = key == this.key || names.any { it.key == key }

    /** The other name that a search for [query] finds, when it doesn't find the one that is shown. */
    fun aliasFoundBy(query: String): String? {
        val text = query.trim()
        if (names.isEmpty() || text.isEmpty()) return null
        val key = TitleText.key(text)
        return names.firstOrNull { matches(it.name, it.key, text, key) }?.takeIf { it.key != this.key }?.name
    }

    internal fun matches(text: String, key: String): Boolean =
        matches(name, this.key, text, key) || names.any { matches(it.name, it.key, text, key) }

    private fun matches(name: String, nameKey: String, text: String, key: String) =
        name.contains(text, ignoreCase = true) || nameKey.contains(key)
}

/** All artists, sorted by [order]. */
class ArtistRows(val order: ArtistOrder, val list: List<ArtistRow>) {
    /** Those with [query] in one of their names, however that is written. */
    fun find(query: String): List<ArtistRow> {
        val text = query.trim()
        if (text.isEmpty()) return list
        val key = TitleText.key(text)
        return list.filter { it.matches(text, key) }
    }
}

/** The artists of the library, for their page and for picking one for a filter. */
class ArtistsViewModel(container: AppContainer, private val savedState: SavedStateHandle = SavedStateHandle()) : ViewModel() {
    private companion object {
        // The names in the groups of artists that may be the same, see [LikelyChoices].
        const val UNTICKED = "likely_unticked"
        const val SHOWN = "likely_shown"
    }

    private val settings = container.settings
    private val artists = container.artists

    /** The artists with several names. */
    private val merged: Flow<List<StoredArtist>> =
        artists.stored.map { stored -> stored.filter { it.keys.size > 1 } }.distinctUntilChanged()

    /** By name; the other order follows from it quickly. */
    private val byName: Flow<List<ArtistRow>> = combine(artists.index, merged, ::sorted)

    /** Null until the songs have been gone through, which is only done while someone is looking. */
    val rows: StateFlow<ArtistRows?> =
        combine(byName, settings.settings.map { it.artistOrder }.distinctUntilChanged()) { rows, order ->
            ArtistRows(order, if (order == ArtistOrder.Name) rows else rows.sortedByDescending { it.songCount })
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** How many there are; null until that is known. It takes no sorting. */
    val count: StateFlow<Int?> =
        combine(artists.index, merged) { index, merged -> index.countWith(merged) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The ids of the artists that are stored, by their [ArtistRow.key]: with those a filter's states can be told. */
    val storedIds: StateFlow<Map<String, Long>> = artists.stored
        .map { stored -> stored.flatMap { artist -> artist.keys.map { it to artist.id } }.toMap() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun setOrder(order: ArtistOrder) {
        viewModelScope.launch { settings.setArtistOrder(order) }
    }

    /** Puts [others] with all their names under [parent]. */
    fun putUnder(parent: ArtistRow, others: List<ArtistRow>) {
        viewModelScope.launch { artists.putUnder(parent.name, others.map { it.name }) }
    }

    /** Makes one of an artist's names an artist of its own again. */
    fun takeOut(name: ArtistNameRow) {
        viewModelScope.launch { artists.takeOut(name.name) }
    }

    /** Has the artist who goes by [name] shown with it. */
    fun showAs(name: ArtistNameRow) {
        viewModelScope.launch { artists.showAs(name.name) }
    }

    /** Those of [rows] that may be the same as [artist], going by how the names are written, see [ArtistHints]. */
    suspend fun likelySame(artist: ArtistRow, rows: ArtistRows): List<ArtistRow> = withContext(Dispatchers.Default) {
        val keys = ArtistHints.of(artist.allNames, rows.list.flatMap { it.allNames })
        if (keys.isEmpty()) emptyList() else rows.list.filter { row -> !row.hasKey(artist.key) && keys.any(row::hasKey) }
    }

    /** All artists that may be the same, group by group. Null until they are worked out, only while someone is looking. */
    val likely: StateFlow<LikelyArtists?> = combine(
        // The order of the rows is all the same here.
        rows.filterNotNull().map { LikelyArtists.groupsOf(it.list) }.distinctUntilChanged(),
        settings.notSameArtists,
        LikelyArtists::of,
    ).flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** They outlive the process with the page that shows them. */
    private val _likelyChoices = MutableStateFlow(
        LikelyChoices(
            unticked = savedState.get<Array<String>>(UNTICKED).orEmpty().toSet(),
            shown = savedState.get<Array<String>>(SHOWN).orEmpty().toSet(),
        ),
    )
    val likelyChoices: StateFlow<LikelyChoices> = _likelyChoices.asStateFlow()

    private val _likelyEvents = MutableSharedFlow<LikelyEvent>(extraBufferCapacity = 4)
    val likelyEvents: SharedFlow<LikelyEvent> = _likelyEvents.asSharedFlow()

    /** The groups are opened anew: everything is ticked, as nothing was chosen yet. */
    fun openLikely() = choose { LikelyChoices() }

    /** Ticks [artist] as one of those that are the same, or unticks it. */
    fun tickLikely(artist: ArtistRow, isTicked: Boolean) = choose { it.tick(artist, isTicked) }

    /** Has all of [group] that are put together shown with the name of [artist]. */
    fun showLikely(group: LikelyGroup, artist: ArtistRow) = choose { it.show(group, artist) }

    private fun choose(change: (LikelyChoices) -> LikelyChoices) {
        val choices = _likelyChoices.updateAndGet(change)
        savedState[UNTICKED] = choices.unticked.toTypedArray()
        savedState[SHOWN] = choices.shown.toTypedArray()
    }

    /** One thing is done with the groups after the other: names and marks are stored apart, and a second tap comes while the first is at it. */
    private val likelyLock = Mutex()

    private fun change(block: suspend () -> Unit) {
        viewModelScope.launch { likelyLock.withLock { block() } }
    }

    /** Puts the ticked ones of [group] together. Those that aren't ticked are not the same, so what is left is ignored with it. */
    fun mergeLikely(group: LikelyGroup) {
        val choices = _likelyChoices.value
        val ticked = choices.tickedOf(group)
        val shown = choices.shownOf(group)?.takeIf { ticked.size > 1 } ?: return
        change {
            // First, and seen by the list: what is left would come up as a group of its own for a moment.
            val rest = if (ticked.size < group.artists.size) mark(group) else null
            if (rest != null) awaitLikely { now -> now.groups.none { it.key == group.key } }
            val merged = artists.putUnder(shown.name, ticked.filter { it != shown }.map { it.name })
            if (merged != null) {
                _likelyEvents.emit(LikelyEvent.Merged(shown.name, merged, rest))
            } else if (rest != null) {
                // They were together already.
                unmark(rest)
            }
        }
    }

    /** Doesn't show [group] any more, until someone else is in it. */
    fun ignoreLikely(group: LikelyGroup) = change {
        mark(group)?.let { _likelyEvents.emit(LikelyEvent.Ignored(group.artists.first().name, it)) }
    }

    /** Shows an ignored group again. */
    fun bringBackLikely(group: LikelyGroup) = change {
        settings.updateNotSameArtists { NotSameArtists.remove(it, group.artists.map(ArtistRow::keys)) }
    }

    fun undoLikely(event: LikelyEvent) = change {
        when (event) {
            is LikelyEvent.Merged -> if (!artists.takeApart(event.merged)) {
                _likelyEvents.emit(LikelyEvent.UndoFailed)
            } else if (event.rest != null) {
                // As above, the other way round.
                val names = event.merged.names.mapTo(HashSet(), TitleText::key)
                awaitLikely { now -> (now.groups + now.ignored).none { group -> group.artists.any { it.keys.containsAll(names) } } }
                unmark(event.rest)
            }
            is LikelyEvent.Ignored -> unmark(event.mark)
            LikelyEvent.UndoFailed -> Unit
        }
    }

    /** Null when that was said of [group] already. */
    private suspend fun mark(group: LikelyGroup): LikelyMark? {
        val mark = group.asNotSame
        var replaced: Set<NotSameArtists>? = null
        settings.updateNotSameArtists { marks -> NotSameArtists.add(marks, mark).also { replaced = if (it == marks) null else marks - it } }
        return replaced?.let { LikelyMark(mark, it) }
    }

    private suspend fun unmark(made: LikelyMark) = settings.updateNotSameArtists { it - made.mark + made.replaced }

    /** Until the groups are as [expected], but not for long: it is only so that none flashes up. */
    private suspend fun awaitLikely(expected: (LikelyArtists) -> Boolean) {
        withTimeoutOrNull(2_000) { likely.first { it == null || expected(it) } }
    }

    /** What was [sorted] last, which stays the same until there is something else to sort. */
    private class Sorted(val index: ArtistIndex, val merged: List<StoredArtist>, val rows: List<ArtistRow>)

    @Volatile
    private var last: Sorted? = null

    private fun sorted(index: ArtistIndex, merged: List<StoredArtist>): List<ArtistRow> {
        last?.let { if (it.index === index && it.merged == merged) return it.rows }
        val several = merged.flatMapTo(HashSet()) { it.keys }
        val single = index.artists.filter { it.key !in several }.map { ArtistRow(it.key, it.name, it.songCount, Alphabet.letterOf(it.name)) }
        return (single + merged.mapNotNull { rowOf(it, index) })
            .sortedWith(compareBy<ArtistRow> { PresetIndex.rank(it.letter) }.then(Alphabet.byName { it.name }).thenBy { it.key })
            .also { last = Sorted(index, merged, it) }
    }

    /** Null when no song has any of the artist's names, as artists without songs aren't listed. */
    private fun rowOf(artist: StoredArtist, index: ArtistIndex): ArtistRow? {
        val shown = TitleText.key(artist.name)
        val names = artist.names
            .map { name -> TitleText.key(name).let { ArtistNameRow(it, name, index[it]?.songCount ?: 0) } }
            .sortedWith(compareByDescending<ArtistNameRow> { it.key == shown }.thenByDescending { it.songCount }.thenBy { it.key })
        if (names.all { it.songCount == 0 }) return null
        return ArtistRow(shown, artist.name, index.songIdsOf(artist.keys).size, Alphabet.letterOf(artist.name), names)
    }
}
