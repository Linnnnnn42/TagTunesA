package io.github.linnnnnn42.tagtunesa.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.AiSettings
import io.github.linnnnnn42.tagtunesa.data.ai.AiErrorKind
import io.github.linnnnnn42.tagtunesa.data.ai.AiException
import io.github.linnnnnn42.tagtunesa.data.ai.AiMixPrompts
import io.github.linnnnnn42.tagtunesa.data.ai.AiMixSeen
import io.github.linnnnnn42.tagtunesa.data.ai.SongDisclosure
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.MixSuggestion
import io.github.linnnnnn42.tagtunesa.domain.MixSuggestions
import io.github.linnnnnn42.tagtunesa.domain.TagFilter
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

/** A suggested combination as the sheet shows it. */
data class MixCard(
    val name: String,
    val reason: String,
    /** tag id -> state, never neutral. */
    val rule: Map<Long, TagFilterState>,
    /** The tags of [rule] in tree order, with their names. */
    val tags: List<FilterTag>,
    /** How many songs it gives, counted like the Mix tab's list. */
    val songCount: Int,
)

data class MixSuggestState(
    val running: Boolean = false,
    /** The request the shown suggestions were asked for ("" for none). */
    val request: String = "",
    val suggestions: List<MixSuggestion> = emptyList(),
    /** An answer came for [request]: an empty [suggestions] then means none could be used. */
    val answered: Boolean = false,
    /** How many combinations the answer was asked for. */
    val asked: Int = MixSuggestions.DEFAULT_COUNT,
    val error: AiErrorKind? = null,
)

/**
 * Tagi's suggestions of tag combinations for the Mix tab: a few at a time (a setting), for an optional
 * request, each checked against the library (only existing tags, at least one song).
 */
class MixSuggestViewModel(container: AppContainer, songs: Flow<List<Song>>) : ViewModel() {
    private val tagRepo = container.tags
    private val helper = container.ai

    val settings: StateFlow<AiSettings> = container.settings.settings.map { it.ai }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AiSettings())
    private val songs: StateFlow<List<Song>> = songs.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // The tag library is watched only while the sheet shows it (requests start from the sheet).
    private val whileShown = SharingStarted.WhileSubscribed(5_000)
    private val tags: StateFlow<List<TagWithCount>> = tagRepo.tags.stateIn(viewModelScope, whileShown, emptyList())
    private val graph: StateFlow<TagGraph> = tagRepo.graph.stateIn(viewModelScope, whileShown, TagGraph(emptyList()))
    private val songIdsByTag: StateFlow<Map<Long, Set<Long>>> =
        tagRepo.songIdsByTag.stateIn(viewModelScope, whileShown, emptyMap())

    /**
     * Whether a request can give anything: some tag is on a song in the library scope (group tags
     * never are). Otherwise every suggestion would give no songs. Null until the library is read.
     */
    val canSuggest: StateFlow<Boolean?> = combine(this.songs, songIdsByTag) { library, byTag ->
        val visible = library.mapTo(HashSet()) { it.id }
        byTag.values.any { ids -> ids.any { it in visible } }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, whileShown, null)

    /**
     * How many tagged songs of the library Tagi isn't told as examples of their tags, being hidden
     * from it. Their tags' names and song counts are sent all the same.
     */
    val hiddenExamples: StateFlow<Int> =
        combine(this.songs, songIdsByTag, tagRepo.hiddenSongIds, settings) { library, byTag, hidden, ai ->
            val disclosure = SongDisclosure(ai.hiddenFields, hidden::contains)
            val tagged = byTag.values.flatMapTo(HashSet()) { it }
            library.count { it.id in tagged && disclosure.example(it) == null }
        }.flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, whileShown, 0)

    /** What the user typed, kept while the sheet is closed. */
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _state = MutableStateFlow(MixSuggestState())
    val state: StateFlow<MixSuggestState> = _state.asStateFlow()

    /** The suggestions with their tags and song counts, kept up to date as the library changes. */
    val cards: StateFlow<List<MixCard>> =
        combine(_state, this.songs, songIdsByTag, tags, graph) { state, songList, byTag, tagList, graph ->
            val tagsById = tagList.associateBy { it.id }
            val treeOrder = (graph.preorder() + tagList.map { it.id }).distinct()
            state.suggestions.map { s ->
                MixCard(
                    name = s.name,
                    reason = s.reason,
                    rule = s.rule,
                    tags = treeOrder.mapNotNull { id ->
                        val tagState = s.rule[id] ?: return@mapNotNull null
                        val tag = tagsById[id] ?: return@mapNotNull null
                        FilterTag(id, tag.name, tagState, tag.isGroup)
                    },
                    songCount = TagFilter.apply(songList, { it.id }, byTag, s.rule, graph).size,
                )
            }
        }.flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, whileShown, emptyList())

    /** Every combination suggested for the current request, so that "other ones" doesn't repeat them. */
    private val seen = ArrayList<MixSuggestion>()
    private var job: Job? = null

    fun setQuery(text: String) {
        _query.value = text
    }

    /**
     * Asks for combinations for what the user typed. Asking again for the same request gives
     * other ones; a new request starts over. [language] names the app language in English.
     */
    fun ask(language: String) {
        if (canSuggest.value != true) return
        val request = _query.value.trim()
        val current = _state.value
        job?.cancel()
        _state.value = if (request == current.request) {
            current.copy(running = true, error = null)
        } else {
            seen.clear()
            MixSuggestState(running = true, request = request)
        }
        job = viewModelScope.launch {
            try {
                val ai = settings.value
                val found = suggest(ai, request, language)
                seen += found
                _state.value = MixSuggestState(request = request, suggestions = found, answered = true, asked = ai.mixCount)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiException) {
                Log.w(TAG, "Suggesting mixes failed", e)
                _state.update { it.copy(running = false, error = e.kind) }
            }
        }
    }

    private suspend fun suggest(ai: AiSettings, request: String, language: String): List<MixSuggestion> {
        // Read afresh: the flows above are only kept up to date while the sheet is shown.
        val library = songs.value
        val tagList = tagRepo.tags.first()
        val graph = tagRepo.graph.first()
        val direct = tagRepo.songIdsByTag.first()
        val names = tagList.associate { it.id to it.name }
        val seenNow = seen.map { s ->
            fun named(state: TagFilterState) = s.rule.filterValues { it == state }.keys.mapNotNull(names::get)
            AiMixSeen(s.name, named(TagFilterState.Include), named(TagFilterState.Require), named(TagFilterState.Exclude))
        }
        val answers = helper.suggestMixes(
            ai,
            language,
            { disclosure -> AiMixPrompts.describe(tagList, graph, direct, library, disclosure, Random.Default) },
            library.size,
            request,
            seenNow,
        )
        return withContext(Dispatchers.Default) {
            MixSuggestions.validate(
                answers,
                tagIds = tagList.associate { it.name to it.id },
                countSongs = { rule -> TagFilter.apply(library, { it.id }, direct, rule, graph).size },
                seen = seen.map { it.rule },
                count = ai.mixCount,
            )
        }
    }

    private companion object {
        const val TAG = "MixSuggest"
    }
}
