package io.github.linnnnnn42.tagtunesa.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.DeletedPreset
import io.github.linnnnnn42.tagtunesa.data.PresetResult
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.AppTags
import io.github.linnnnnn42.tagtunesa.domain.PresetIndex
import io.github.linnnnnn42.tagtunesa.domain.PresetRules
import io.github.linnnnnn42.tagtunesa.domain.TagFilter
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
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
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.random.Random

/** A preset as the Presets tab shows it. */
data class PresetCard(
    val id: Long,
    val name: String,
    /** Its place in the A to Z bar, see [PresetIndex]. */
    val letter: String,
    /** tag id -> state, never neutral. */
    val rule: Map<Long, TagFilterState>,
    /** The tags of [rule] in tree order, with their names. */
    val ruleTags: List<FilterTag>,
    /** The songs it picks out of the library, in library order. */
    val songs: List<Song>,
    /** The song whose cover goes on top of its stack, when one was picked. */
    val coverSongId: Long?,
    val pinned: Boolean,
)

sealed interface PresetEvent {
    data class Deleted(val deleted: DeletedPreset) : PresetEvent
    data class RestoreFailed(val name: String) : PresetEvent
}

/**
 * Presets: saved tag combinations that work like playlists filling themselves. They are sorted
 * A to Z, Chinese names by pinyin, and each one's songs are worked out from its rule like the
 * Mix tab's list, [songs] being null until the library is read.
 */
class PresetsViewModel(container: AppContainer, songs: Flow<List<Song>?>) : ViewModel() {
    private val repo = container.presets
    private val tags = container.tags
    private val artistRepo = container.artists

    /** The artists that rules can have, all of them neutral here: those in one, and others chosen before. */
    val artists: StateFlow<List<FilterTag>> = artistRepo.stored.map { artists -> artistFilterTags(artists) { null } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Drawn once per run of the app, so the covers change between runs but not meanwhile. */
    val coverSeed = Random.nextLong()

    private class Cards(val list: List<PresetCard>, val isLoaded: Boolean)

    private val cards: StateFlow<Cards> =
        combine(
            repo.presets, songs, container.songIdsByRuleTag, combine(tags.tags, artistRepo.stored, ::Pair), tags.graph,
        ) { presets, songList, byTag, (tagList, artists), graph ->
            val tagsById = tagList.associateBy { it.id }
            val treeOrder = (graph.preorder() + tagList.map { it.id }).distinct()
            val list = presets.map { preset ->
                PresetCard(
                    id = preset.id,
                    name = preset.name,
                    letter = if (preset.pinned) PresetIndex.PINNED else Alphabet.letterOf(preset.name),
                    rule = preset.rule,
                    // The app's own tags first and then the artists, as in the filter panel.
                    ruleTags = (appFilterTags { preset.rule[it.id] } + artistFilterTags(artists, preset.rule::get))
                        .filter { it.state != TagFilterState.Neutral } +
                        treeOrder.mapNotNull { id ->
                            val state = preset.rule[id] ?: return@mapNotNull null
                            val tag = tagsById[id] ?: return@mapNotNull null
                            FilterTag(id, tag.name, state, tag.isGroup)
                        },
                    songs = TagFilter.apply(songList.orEmpty(), { it.id }, byTag, preset.rule, graph),
                    coverSongId = preset.coverSongId,
                    pinned = preset.pinned,
                )
            }.sortedWith(cardOrder)
            Cards(list, isLoaded = songList != null)
        }.flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, Cards(emptyList(), isLoaded = false))

    val presets: StateFlow<List<PresetCard>> =
        cards.map { it.list }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** [presets] with their songs, null until both are read: a preset not in it is really gone. */
    val loaded: StateFlow<List<PresetCard>?> =
        cards.map { it.list.takeIf { _ -> it.isLoaded } }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** A preset to bring into view, e.g. one just created or renamed (it may have moved). */
    private val _focus = MutableStateFlow<Long?>(null)
    val focus: StateFlow<Long?> = _focus.asStateFlow()

    fun focused() {
        _focus.value = null
    }

    private val _events = MutableSharedFlow<PresetEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<PresetEvent> = _events.asSharedFlow()

    /** The preset whose rule is exactly [states] (neutral ones left out), if any. */
    fun matching(states: Map<Long, TagFilterState>): PresetCard? {
        val rule = PresetRules.ruleOf(states)
        if (rule.isEmpty()) return null
        return presets.value.firstOrNull { it.rule == rule }
    }

    fun create(name: String, rule: Map<Long, TagFilterState>, onResult: (PresetResult) -> Unit) {
        viewModelScope.launch {
            val result = repo.create(name, rule)
            if (result is PresetResult.Created) _focus.value = result.id
            onResult(result)
        }
    }

    fun rename(id: Long, name: String, onResult: (PresetResult) -> Unit) {
        viewModelScope.launch {
            val result = repo.rename(id, name)
            if (result is PresetResult.Created) _focus.value = id
            onResult(result)
        }
    }

    /**
     * A tap on a tag of a preset's rule: neutral -> include -> require -> exclude -> neutral (the
     * app's own tags may go through fewer states, see [AppTag]).
     */
    fun cycle(presetId: Long, tag: FilterTag) {
        viewModelScope.launch { repo.setTagState(presetId, tag.id, AppTags.nextState(tag.id, tag.state)) }
    }

    /** Long press: an unused tag becomes required right away, any other goes back to unused. */
    fun longPress(presetId: Long, tag: FilterTag) {
        viewModelScope.launch { repo.setTagState(presetId, tag.id, AppTags.longPressState(tag.id, tag.state)) }
    }

    /** Puts the cover of [songId] on top of the preset's stack from now on. */
    fun setCover(presetId: Long, songId: Long) {
        viewModelScope.launch { repo.setCover(presetId, songId) }
    }

    /**
     * Pins a preset to the top of the list or unpins it. With [follow] the list scrolls after it
     * as it moves; a swipe in the list leaves the list where it is, to pin several in a row.
     */
    fun setPinned(presetId: Long, pinned: Boolean, follow: Boolean = true) {
        viewModelScope.launch {
            repo.setPinned(presetId, pinned)
            if (follow) _focus.value = presetId
        }
    }

    /** Moves the artist called [name] on in a preset's rule as a tap ([cycle]) or a [long] press on a tag does. */
    fun moveArtist(presetId: Long, name: String, long: Boolean) {
        viewModelScope.launch {
            val id = artistRepo.idOf(name)
            val state = presets.value.firstOrNull { it.id == presetId }?.rule?.get(id) ?: TagFilterState.Neutral
            repo.setTagState(presetId, id, if (long) AppTags.longPressState(id, state) else AppTags.nextState(id, state))
        }
    }

    fun clearRule(presetId: Long) {
        viewModelScope.launch { repo.clearRule(presetId) }
    }

    fun delete(id: Long) {
        viewModelScope.launch { repo.delete(id)?.let { _events.emit(PresetEvent.Deleted(it)) } }
    }

    fun restore(deleted: DeletedPreset) {
        viewModelScope.launch {
            if (repo.restore(deleted)) _focus.value = deleted.id
            else _events.emit(PresetEvent.RestoreFailed(deleted.name))
        }
    }
}

/** A to Z, see [Alphabet]. */
private val cardOrder: Comparator<PresetCard> =
    compareBy<PresetCard> { PresetIndex.rank(it.letter) }
        .then(Alphabet.byName { it.name })
        .thenBy { it.id }
