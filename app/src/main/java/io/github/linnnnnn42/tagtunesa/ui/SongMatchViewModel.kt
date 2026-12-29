package io.github.linnnnnn42.tagtunesa.ui

import android.util.Log
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.data.db.MatchCheck
import io.github.linnnnnn42.tagtunesa.data.db.MatchProposal
import io.github.linnnnnn42.tagtunesa.data.db.SongMatch
import io.github.linnnnnn42.tagtunesa.data.db.SongSought
import io.github.linnnnnn42.tagtunesa.data.match.MatchGroup
import io.github.linnnnnn42.tagtunesa.data.match.MatchRepository
import io.github.linnnnnn42.tagtunesa.data.match.MusicFreeTag
import io.github.linnnnnn42.tagtunesa.data.match.NoFinderException
import io.github.linnnnnn42.tagtunesa.data.match.SongSearch
import io.github.linnnnnn42.tagtunesa.data.match.facts
import io.github.linnnnnn42.tagtunesa.data.match.isRejected
import io.github.linnnnnn42.tagtunesa.data.match.song
import io.github.linnnnnn42.tagtunesa.data.match.songs
import io.github.linnnnnn42.tagtunesa.domain.SongCandidates
import io.github.linnnnnn42.tagtunesa.plugins.PageFormat
import io.github.linnnnnn42.tagtunesa.plugins.PlatformSong
import io.github.linnnnnn42.tagtunesa.plugins.PluginException
import io.github.linnnnnn42.tagtunesa.plugins.PluginsState
import io.github.linnnnnn42.tagtunesa.plugins.SongOnPlatform
import io.github.linnnnnn42.tagtunesa.plugins.finder
import io.github.linnnnnn42.tagtunesa.plugins.finders
import io.github.linnnnnn42.tagtunesa.plugins.findsSongs
import io.github.linnnnnn42.tagtunesa.plugins.firstOf
import io.github.linnnnnn42.tagtunesa.plugins.pluginFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** What there is to choose from for the open song. */
sealed interface MatchSearch {
    /** Nothing is asked for: the song has its matches. */
    data object None : MatchSearch
    data object Running : MatchSearch

    /** What [platform] has for [words], the likeliest first. */
    data class Found(
        val platform: String,
        val words: String,
        val songs: List<PlatformSong>,
        /** There were some, but the user wanted none of them. */
        val isRejected: Boolean = false,
    ) : MatchSearch
    data class Failed(val error: PluginException.Kind) : MatchSearch
    data object NoPlugin : MatchSearch
}

/** A song of a platform; ids of two platforms may be the same. */
data class ChosenSong(val platform: String, val id: String)

/** The song whose match is being chosen. */
data class SongToChoose(
    val sought: SongSought,
    /** What is chosen becomes the match at once; else it is ticked, to be confirmed with others. */
    val isDirect: Boolean,
    val search: MatchSearch = MatchSearch.None,
    /** Where it is, or was last, searched for. */
    val platform: String? = null,
    /** What is chosen now, of what is to be confirmed. */
    val chosen: ChosenSong? = null,
)

/** A match of the open song. */
data class ShownMatch(
    val match: SongMatch,
    /** Another can be looked for on its platform. */
    val canChange: Boolean,
    /** What the platform adds to its title. */
    val alias: String?,
    /** What the pages of its platform are called is known. */
    val isPageKnown: Boolean,
    /** The address of its page; null if that isn't known, or it lacks what is needed for it. */
    val page: String?,
)

data class SongMatches(
    val matches: List<ShownMatch>,
    /** The platform it can be looked for on as well, as the one that comes first. */
    val more: String?,
)

/** Choosing what one song is on a platform, in a sheet for any song and that of the page for many. */
@OptIn(ExperimentalCoroutinesApi::class)
class SongMatchViewModel(
    private val matches: MatchRepository,
    pluginsState: () -> StateFlow<PluginsState?>,
    /** See `LibraryRepository.renumbered`. */
    renumbered: Flow<Map<Long, Long>>,
    private val newSearch: () -> SongSearch,
    private val setPage: (platform: String, PageFormat) -> Unit,
    private val read: (File, String) -> SongOnPlatform? = MusicFreeTag::read,
) : ViewModel() {
    private val _song = MutableStateFlow<SongToChoose?>(null)

    /** Null while the sheet is closed. */
    val song: StateFlow<SongToChoose?> = _song.asStateFlow()

    /** What is searched for, which the user can change. */
    val words = TextFieldState()

    private val plugins = flow { emitAll(pluginsState()) }.filterNotNull()

    /** The open song's matches; null until they are read. */
    val current: StateFlow<SongMatches?> = _song.map { it?.sought?.id }.distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(null) else combine(matches.ofSong(id), plugins, ::shown) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The platforms the open song can be looked for on, in the user's order. */
    val finders: StateFlow<List<String>> = _song.map { it != null }.distinctUntilChanged()
        .flatMapLatest { isOpen -> if (isOpen) plugins.map { state -> state.finders.map { it.platform } } else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private var search: SongSearch? = null
    private var job: Job? = null

    init {
        viewModelScope.launch {
            renumbered.collect { ids ->
                _song.update { open -> ids[open?.sought?.id]?.let { open?.copy(sought = open.sought.copy(id = it)) } ?: open }
            }
        }
    }

    private fun shown(found: List<SongMatch>, plugins: PluginsState): SongMatches {
        val first = plugins.finder
        return SongMatches(
            matches = found.map {
                val song = it.song()
                val page = plugins.pageOf(it.platform)
                val canChange = plugins.pluginFor(it.platform)?.findsSongs == true
                ShownMatch(it, canChange, song.alias, isPageKnown = page != null, page?.addressOf(song))
            },
            more = first?.platform?.takeIf { platform -> found.none { plugins.pluginFor(it.platform)?.platform == platform } },
        )
    }

    /**
     * For any one song: what is chosen is its match at once. Without any, one is looked for; with one only [on] a
     * platform it is wanted on besides.
     */
    fun openDirect(songId: Long, on: String? = null) = begin(songId) { sought ->
        if (matches.isMatched(songId)) {
            open(sought, isDirect = true, MatchSearch.None)
            if (on != null) find(on)
            return@begin
        }
        open(sought, isDirect = true, MatchSearch.Running)
        // As when many are matched: what the file says needs no search.
        val check = matches.check(songId)
        if (check != MatchCheck.NEVER && check != sought.dateModified) {
            val file = File(sought.path)
            val isMatched = withContext(Dispatchers.IO) { file.canRead() && matches.setFromFile(sought, read(file, sought.title)) }
            if (isMatched) {
                stopChoosing()
                return@begin
            }
        }
        val waiting = matches.proposal(songId)
        if (waiting != null && waiting.state != MatchGroup.NotFound.code) show(waiting) else find(platform = null)
    }

    /** For a song of the many: choosing ticks what is chosen. */
    fun openProposal(songId: Long) = begin(songId) { sought ->
        val waiting = matches.proposal(songId) ?: return@begin
        open(sought, isDirect = false, MatchSearch.None)
        show(waiting)
    }

    private fun begin(songId: Long, open: suspend (SongSought) -> Unit) {
        job?.cancel()
        job = viewModelScope.launch { matches.sought(songId)?.let { open(it) } }
    }

    private fun open(sought: SongSought, isDirect: Boolean, first: MatchSearch) {
        words.setTextAndPlaceCursorAtEnd(SongCandidates.words(sought.facts))
        search = newSearch()
        _song.value = SongToChoose(sought, isDirect, first)
    }

    private fun show(proposal: MatchProposal) {
        words.setTextAndPlaceCursorAtEnd(proposal.words)
        _song.update {
            val isRejected = proposal.isRejected
            it?.copy(
                search = MatchSearch.Found(proposal.platform, proposal.words, if (isRejected) emptyList() else proposal.songs, isRejected),
                platform = proposal.platform,
                chosen = ChosenSong(proposal.platform, proposal.itemId).takeIf { proposal.isTicked },
            )
        }
    }

    /**
     * For a button that opens the sheet with [openDirect]: the platform the song is matched on, or null. Of
     * several the first in the user's order, for which the plugins are read; otherwise nothing of them is.
     */
    fun matchedOn(songId: Long): Flow<String?> = matches.platformsOf(songId).flatMapLatest { platforms ->
        if (platforms.size > 1) plugins.map { it.firstOf(platforms) } else flowOf(platforms.firstOrNull())
    }.distinctUntilChanged()

    fun close() {
        job?.cancel()
        search = null
        _song.value = null
    }

    /**
     * Searches for what is in the field: on [platform], or where it was searched last, or else with the first
     * plugin. A search that is still running is dropped.
     */
    fun search(platform: String? = null) {
        val open = _song.value ?: return
        val isRunning = open.search == MatchSearch.Running
        if (words.text.isBlank() || (isRunning && platform == open.platform)) return
        job?.cancel()
        job = viewModelScope.launch { find(platform ?: open.platform) }
    }

    private suspend fun find(platform: String?) {
        val open = _song.value ?: return
        val asked = words.text.toString().trim()
        if (asked.isEmpty()) return
        val state = plugins.first()
        val asks = (platform?.let(state::pluginFor)?.takeIf { it.findsSongs } ?: state.finder)?.platform
        _song.update { it?.copy(search = MatchSearch.Running, platform = asks) }
        val result = try {
            // It may be another song by now that the words were changed to, so all are shown, however unlike.
            val found = (search ?: return).find(asked, open.sought.facts, asks)
            MatchSearch.Found(found.platform, asked, found.songs.take(MAX_SHOWN).map { it.first })
        } catch (_: NoFinderException) {
            MatchSearch.NoPlugin
        } catch (e: PluginException) {
            Log.w(TAG, "A search failed", e)
            MatchSearch.Failed(e.kind)
        }
        // Whatever a plugin does about being dropped, its answer isn't shown in place of another's.
        currentCoroutineContext().ensureActive()
        _song.update { it?.copy(search = result, platform = (result as? MatchSearch.Found)?.platform ?: asks) }
    }

    /** The song is [chosen]. */
    fun choose(chosen: PlatformSong) {
        val open = _song.value ?: return
        val found = open.search as? MatchSearch.Found ?: return
        viewModelScope.launch {
            // By its id as it is now.
            val id = _song.value?.sought?.id ?: return@launch
            if (open.isDirect) {
                val isStored = matches.set(id, SongOnPlatform(found.platform, chosen))
                if (isStored) stopChoosing() else close()
            } else {
                matches.choose(id, found.platform, found.words, found.songs, chosen)
                close()
            }
        }
    }

    /** None of what was found is the song. */
    fun reject() {
        val open = _song.value ?: return
        val found = open.search as? MatchSearch.Found ?: return
        close()
        viewModelScope.launch { matches.reject(open.sought.id, found.platform, found.words, found.songs) }
    }

    /**
     * Looks in what the user [pasted] for the page of the [match], and remembers from it what the pages of its
     * platform are called.
     */
    fun learnPage(match: SongMatch, pasted: String): PageFormat.Search =
        PageFormat.search(pasted, match.song()).also { if (it is PageFormat.Search.Found) setPage(match.platform, it.format) }

    fun remove(platform: String) {
        val id = _song.value?.sought?.id ?: return
        viewModelScope.launch { matches.remove(id, platform) }
    }

    /** Leaves the search for the matches there are. */
    fun stopChoosing() {
        _song.update { it?.copy(search = MatchSearch.None) }
        job?.cancel()
    }

    private companion object {
        const val TAG = "SongMatchViewModel"
        const val MAX_SHOWN = 20
    }
}
