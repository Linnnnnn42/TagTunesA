package io.github.linnnnnn42.tagtunesa.data.ai

import android.util.Log
import io.github.linnnnnn42.tagtunesa.data.AiSettings
import io.github.linnnnnn42.tagtunesa.data.AiTask
import io.github.linnnnnn42.tagtunesa.data.SettingsRepository
import io.github.linnnnnn42.tagtunesa.data.TagRepository
import io.github.linnnnnn42.tagtunesa.data.db.AiSuggestionCache
import io.github.linnnnnn42.tagtunesa.data.db.AiSuggestionDao
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.AiTagInfo
import io.github.linnnnnn42.tagtunesa.domain.AiTagging
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import io.github.linnnnnn42.tagtunesa.playback.PlaybackState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where the AI stands on one song's tags. */
sealed interface SongSuggestion {
    /** Nothing asked yet. */
    data object None : SongSuggestion

    data object Loading : SongSuggestion

    /** All the tags the AI would give the song (some may be on it already). */
    data class Ready(val tagIds: Set<Long>) : SongSuggestion

    data class Failed(val error: AiErrorKind) : SongSuggestion

    /** The song is hidden from Tagi and nothing may be sent about it: it isn't asked about. */
    data object Hidden : SongSuggestion
}

/** The AI's suggestion for the song that is playing. */
data class PlayingSuggestion(val songId: Long?, val state: SongSuggestion)

/** Tag descriptions for prompts, parents before children. */
fun describeTags(tags: List<TagWithCount>, graph: TagGraph): List<AiTagDescription> {
    val names = tags.associate { it.id to it.name }
    val order = graph.preorder().withIndex().associate { it.value to it.index }
    return tags.sortedBy { order[it.id] ?: Int.MAX_VALUE }.map { tag ->
        AiTagDescription(tag.name, tag.isGroup, graph.parents(tag.id).mapNotNull(names::get), tag.songCount)
    }
}

/**
 * Suggests tags for the song that is playing, so they are ready when the user opens the tags in
 * the full player. A song is asked about after it has played for [PLAY_BEFORE_ASKING_MS] without
 * a pause (skipped songs cost nothing); a request still running when the song changes is
 * dropped. Answers are kept in the database for as long as the tag library stays the same.
 * Lives as long as the app process, so it also works while the player plays in the background.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AiAutoSuggester(
    private val scope: CoroutineScope,
    private val settings: SettingsRepository,
    private val tagRepo: TagRepository,
    private val dao: AiSuggestionDao,
    private val helper: AiTagHelper,
    songs: Flow<List<Song>>,
    playback: StateFlow<PlaybackState>,
) {
    private val songsById: StateFlow<Map<Long, Song>> =
        songs.map { list -> list.associateBy { it.id } }.stateIn(scope, SharingStarted.Eagerly, emptyMap())
    private val tags: StateFlow<List<TagWithCount>> = tagRepo.tags.stateIn(scope, SharingStarted.Eagerly, emptyList())
    private val graph: StateFlow<TagGraph> = tagRepo.graph.stateIn(scope, SharingStarted.Eagerly, TagGraph(emptyList()))
    private val songIdsByTag: StateFlow<Map<Long, Set<Long>>> =
        tagRepo.songIdsByTag.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** songId -> state, for songs asked about while the app runs (and cached answers loaded). */
    private val states = MutableStateFlow<Map<Long, SongSuggestion>>(emptyMap())

    private val currentSongId: StateFlow<Long?> =
        playback.map { it.currentSongId }.stateIn(scope, SharingStarted.Eagerly, null)

    private val aiSettings: Flow<AiSettings> = settings.settings.map { it.ai }.distinctUntilChanged()

    /** Being hidden from Tagi comes before any answer there is from earlier. */
    val playing: StateFlow<PlayingSuggestion> =
        combine(currentSongId, states, aiSettings, tagRepo.hiddenSongIds) { id, all, ai, hidden ->
            val state = when {
                id == null -> SongSuggestion.None
                isLeftOut(id, ai, hidden) -> SongSuggestion.Hidden
                else -> all[id] ?: SongSuggestion.None
            }
            PlayingSuggestion(id, state)
        }.stateIn(scope, SharingStarted.Eagerly, PlayingSuggestion(null, SongSuggestion.None))

    /** Whether nothing may be sent about a song as things stand; [helper] looks again before it sends. */
    private fun isLeftOut(songId: Long, ai: AiSettings, hidden: Set<Long>): Boolean =
        SongDisclosure(ai.hiddenFields, hidden::contains).skips(songId, helper.songFields(ai))

    /** What decides whether the playing song is asked about; [leftOut]: nothing may be sent about it. */
    private data class Situation(val songId: Long?, val isPlaying: Boolean, val ai: AiSettings, val leftOut: Boolean)

    /** Request started automatically, and the song it is for; dropped when another song plays. */
    private var autoJob: Job? = null
    private var autoSongId: Long? = null

    /** Fingerprint of the song-tagging prompt the answers in [states] were made with. */
    private var promptKey: String? = null

    /**
     * songId -> the request whose Loading [states] shows for it. A request only ever replaces or
     * clears its own Loading, so one that ends late can't touch a newer one's. Used on the main
     * thread only, like [scope].
     */
    private val loadingOwners = HashMap<Long, Any>()

    init {
        scope.launch {
            combine(
                playback.map { it.currentSongId to it.isPlaying }.distinctUntilChanged(),
                aiSettings,
                tagRepo.hiddenSongIds,
            ) { (songId, isPlaying), ai, hidden ->
                Situation(songId, isPlaying, ai, leftOut = songId != null && isLeftOut(songId, ai, hidden))
            }
                // Hiding another song doesn't start the wait over.
                .distinctUntilChanged()
                .collectLatest(::onPlayback)
        }
    }

    private suspend fun onPlayback(situation: Situation) {
        val (songId, isPlaying, ai, leftOut) = situation
        val prompt = ai.prompts.fingerprint(AiPromptId.SongTags)
        if (promptKey != null && prompt != promptKey) {
            // The user changed the prompt: answers made with the old one go, so the playing song
            // is asked about again. Those kept in the database no longer match its key.
            autoJob?.cancel()
            autoJob = null
            autoSongId = null
            loadingOwners.clear()
            states.value = emptyMap()
        }
        promptKey = prompt
        if (autoSongId != null && (songId != autoSongId || leftOut)) {
            // Dropped: [ask] clears its Loading state, so the song is asked about next time.
            autoJob?.cancel()
            autoJob = null
            autoSongId = null
        }
        if (songId == null || leftOut) return
        loadCached(songId, prompt)
        if (!isPlaying || !ai.autoSuggest || ai.apiKey.isBlank()) return
        if (states.value[songId] != null && states.value[songId] != SongSuggestion.None) return
        if (ai.autoSuggestUntaggedOnly && tagIdsOf(songId).isNotEmpty()) return
        delay(PLAY_BEFORE_ASKING_MS)
        if (autoJob?.isActive == true) return
        autoSongId = songId
        autoJob = scope.launch { ask(songId) }
    }

    /** Asks now for [songId], even if there is an answer already (the user tapped the button). */
    fun request(songId: Long) {
        if (states.value[songId] == SongSuggestion.Loading) return
        scope.launch { ask(songId) }
    }

    /** Puts [tagIds] on the song, keeping its other tags. */
    fun accept(songId: Long, tagIds: Set<Long>) {
        if (tagIds.isEmpty()) return
        scope.launch {
            runCatching { tagRepo.replaceSongTags(mapOf(songId to tagIdsOf(songId) + tagIds)) }
                .onFailure { Log.e(TAG, "Attaching suggested tags failed", it) }
        }
    }

    private fun tagIdsOf(songId: Long): Set<Long> =
        songIdsByTag.value.filterValues { songId in it }.keys

    private fun infos(): List<AiTagInfo> = tags.value.map { AiTagInfo(it.id, it.name, it.isGroup) }

    /**
     * Shows the stored answer for [songId] if it was made for the current tag library and with
     * the prompt whose fingerprint is [prompt].
     */
    private suspend fun loadCached(songId: Long, prompt: String) {
        if (states.value[songId] is SongSuggestion.Ready) return
        val cached = runCatching { dao.get(songId) }.getOrNull() ?: return
        if (cached.libraryKey != AiTagging.libraryKey(infos(), graph.value, prompt)) return
        val ids = cached.tagIds.split(',').mapNotNullTo(LinkedHashSet()) { it.toLongOrNull() }
        states.update { it + (songId to SongSuggestion.Ready(ids)) }
    }

    private suspend fun ask(songId: Long) {
        val song = songsById.value[songId] ?: return
        val ai = settings.current().ai
        if (ai.apiKey.isBlank()) return
        val owner = Any()
        loadingOwners[songId] = owner
        states.update { it + (songId to SongSuggestion.Loading) }

        // Shows [state] for the song in place of this request's Loading, if it is still this request's.
        fun settle(state: SongSuggestion?) {
            if (loadingOwners[songId] !== owner) return
            loadingOwners.remove(songId)
            states.update { if (state == null) it - songId else it + (songId to state) }
        }

        val tags = tags.value
        val graph = graph.value
        val names = tags.associate { it.id to it.name }
        val infos = infos()
        val prompt = ai.prompts.fingerprint(AiPromptId.SongTags)
        val key = AiTagging.libraryKey(infos, graph, prompt)
        val result = try {
            val described = listOf(AiSongDescription(1, song, tagIdsOf(songId).mapNotNull(names::get)))
            val answer = helper.suggestSongTags(ai, describeTags(tags, graph), described, AiTask.Playing)
            val chosen = answer.tags[1]
            when {
                // Nothing was sent: [playing] tells why, and the song is asked about once it may be.
                1 in answer.hidden -> null
                chosen == null -> SongSuggestion.Failed(AiErrorKind.BadResponse)
                else -> {
                    val ids = AiTagging.resolveSongTags(chosen, infos, graph)
                    runCatching { dao.upsert(AiSuggestionCache(songId, ids.joinToString(","), key, System.currentTimeMillis())) }
                    SongSuggestion.Ready(ids)
                }
            }
        } catch (e: AiException) {
            SongSuggestion.Failed(e.kind)
        } catch (e: CancellationException) {
            settle(null)
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Suggesting tags for the playing song failed", t)
            SongSuggestion.Failed(AiErrorKind.BadResponse)
        }
        // A changed prompt clears the owners, so an answer made with the old one (stored under its
        // key) isn't shown. Should the request have read a prompt [onPlayback] hasn't seen yet, the
        // answer waits for it: it is dropped then, or found in the database under the new key.
        settle(if (prompt == (promptKey ?: prompt)) result else null)
    }

    private companion object {
        const val TAG = "AiAutoSuggester"
        const val PLAY_BEFORE_ASKING_MS = 10_000L
    }
}
