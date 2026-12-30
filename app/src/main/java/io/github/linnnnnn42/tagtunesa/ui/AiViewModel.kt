package io.github.linnnnnn42.tagtunesa.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.AiField
import io.github.linnnnnn42.tagtunesa.data.AiModel
import io.github.linnnnnn42.tagtunesa.data.AiSettings
import io.github.linnnnnn42.tagtunesa.data.AiSpeed
import io.github.linnnnnn42.tagtunesa.data.AiTask
import io.github.linnnnnn42.tagtunesa.data.TagiStyle
import io.github.linnnnnn42.tagtunesa.data.ai.PlayingSuggestion
import io.github.linnnnnn42.tagtunesa.data.ai.describeTags
import io.github.linnnnnn42.tagtunesa.data.TagLibrarySnapshot
import io.github.linnnnnn42.tagtunesa.data.ai.AiErrorKind
import io.github.linnnnnn42.tagtunesa.data.ai.AiPromptId
import io.github.linnnnnn42.tagtunesa.data.ai.AiException
import io.github.linnnnnn42.tagtunesa.data.ai.AiSongDescription
import io.github.linnnnnn42.tagtunesa.data.ai.describeTargets
import io.github.linnnnnn42.tagtunesa.data.ai.AiTagDescription
import io.github.linnnnnn42.tagtunesa.data.ai.AiTagHelper
import io.github.linnnnnn42.tagtunesa.data.ai.SongDisclosure
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.AiApplyMode
import io.github.linnnnnn42.tagtunesa.domain.AiTagInfo
import io.github.linnnnnn42.tagtunesa.domain.AiTagging
import io.github.linnnnnn42.tagtunesa.domain.LibraryOp
import io.github.linnnnnn42.tagtunesa.domain.LibraryPlan
import io.github.linnnnnn42.tagtunesa.domain.LibraryPlanner
import io.github.linnnnnn42.tagtunesa.domain.LibraryTree
import io.github.linnnnnn42.tagtunesa.domain.PlanIssue
import io.github.linnnnnn42.tagtunesa.domain.LibraryStep
import io.github.linnnnnn42.tagtunesa.domain.PlannedEdit
import io.github.linnnnnn42.tagtunesa.domain.TagDelta
import io.github.linnnnnn42.tagtunesa.domain.TagFinding
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Tags suggested for one song (ids of tags it may carry directly). In a run for [AiSongRun.targets],
 * the targets found for it, to be added.
 */
data class AiSongSuggestion(val song: Song, val suggested: Set<Long>)

/** A run of tag suggestions over some songs. */
data class AiSongRun(
    val total: Int = 0,
    val done: Int = 0,
    val running: Boolean = false,
    /** In the order the songs were given. */
    val suggestions: List<AiSongSuggestion> = emptyList(),
    val failed: List<Song> = emptyList(),
    /** Why the last batch failed, or why the run stopped. */
    val error: AiErrorKind? = null,
    /**
     * Set when the run sorts songs into these tags (in tree order), instead of choosing tags for
     * each song: then only songs that fit one get a suggestion, always added to their tags.
     */
    val targets: List<Long> = emptyList(),
    /** Songs the user unticked; every other changed song is applied. */
    val unticked: Set<Long> = emptySet(),
    /** (song, tag) changes the user dropped by a long press: that tag stays as the song has it. */
    val dropped: Set<Pair<Long, Long>> = emptySet(),
    /** In a run for targets: how many songs got a tag, whether applied since or not. */
    val found: Int = 0,
    /** How many songs were tagged from this run so far. */
    val applied: Int = 0,
    /** Songs Tagi skipped, as they are hidden from it and nothing may be sent about them. */
    val hidden: Int = 0,
) {
    val isTagRun: Boolean get() = targets.isNotEmpty()

    /** The tags whose change the user dropped for [songId]. */
    fun droppedFor(songId: Long): Set<Long> = dropped.filterTo(HashSet()) { it.first == songId }.mapTo(HashSet()) { it.second }
}

/** Changes to the tag library proposed by the AI, for the user to review. */
sealed interface AiEditState {
    data object Idle : AiEditState

    /** [checking]: the AI is looking over its own proposal. */
    data class Running(val checking: Boolean = false) : AiEditState

    data class Failed(val error: AiErrorKind) : AiEditState

    data class Done(
        val request: String,
        /** As the AI answered. */
        val ops: List<LibraryOp>,
        /** [ops] checked against the library; operations that can't work are left out. */
        val edits: List<PlannedEdit>,
        /** Op indices the user unticked. */
        val unticked: Set<Int> = emptySet(),
        /** Ticked op indices that are skipped because they depend on unticked ones. */
        val skipped: Set<Int> = emptySet(),
        /** The library after the ticked edits, and what looks odd about it. */
        val preview: LibraryTree,
        val issues: List<PlanIssue>,
        /** How many problems the AI fixed when it checked its proposal (0: none, or not checked). */
        val fixed: Int = 0,
        /** Asking the AI to revise the proposal; [checking] while it looks over the revision. */
        val revising: Boolean = false,
        val checking: Boolean = false,
        /** Why the last revision failed. */
        val error: AiErrorKind? = null,
    ) : AiEditState {
        val applicable: Int get() = edits.count { it.opIndex !in unticked && it.opIndex !in skipped }
    }
}

sealed interface AiEvent {
    data class SongsTagged(val count: Int, val previous: Map<Long, Set<Long>>) : AiEvent

    /** Tags found for songs were added; [deltas] undo just that. */
    data class TagsAdded(val count: Int, val deltas: Map<Long, TagDelta>) : AiEvent

    /** The user dropped the change to [tagName] for a song; [kept]: it was a removal, so the tag stays. */
    data class ChangeDropped(val songId: Long, val tagId: Long, val tagName: String, val kept: Boolean) : AiEvent
    /** [offerTagAll]: a tag system was just built, so tagging every song is the next step. */
    data class LibraryEdited(val count: Int, val snapshot: TagLibrarySnapshot, val offerTagAll: Boolean) : AiEvent
    data object ApplyFailed : AiEvent
}

class AiViewModel(private val container: AppContainer, songs: Flow<List<Song>>) : ViewModel() {
    private val tagRepo = container.tags
    private val helper = container.ai

    val settings: StateFlow<AiSettings> = container.settings.settings.map { it.ai }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AiSettings())
    val songs: StateFlow<List<Song>> = songs.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val tags: StateFlow<List<TagWithCount>> =
        tagRepo.tags.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val graph: StateFlow<TagGraph> =
        tagRepo.graph.stateIn(viewModelScope, SharingStarted.Eagerly, TagGraph(emptyList()))

    /** songId -> tags it carries directly. */
    val tagsBySong: StateFlow<Map<Long, Set<Long>>> = tagRepo.songIdsByTag.map { byTag ->
        val result = HashMap<Long, MutableSet<Long>>()
        byTag.forEach { (tagId, songIds) -> songIds.forEach { result.getOrPut(it) { LinkedHashSet() } += tagId } }
        result as Map<Long, Set<Long>>
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _songRun = MutableStateFlow(AiSongRun())
    val songRun: StateFlow<AiSongRun> = _songRun.asStateFlow()

    private val _edit = MutableStateFlow<AiEditState>(AiEditState.Idle)
    val edit: StateFlow<AiEditState> = _edit.asStateFlow()

    /** Read apart from [tagsBySong], so either may come first; the tests wait for both. */
    internal val songIdsByTag: StateFlow<Map<Long, Set<Long>>> =
        tagRepo.songIdsByTag.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val waitingIdsByTag: StateFlow<Map<Long, Set<Long>>> =
        tagRepo.waitingIdsByTag.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _events = MutableSharedFlow<AiEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<AiEvent> = _events.asSharedFlow()

    private var songJob: Job? = null

    /** Works out the songs of the run that is about to start. */
    private var startJob: Job? = null

    /** Identifies the current song run; results of stopped or replaced runs are ignored. */
    private var runToken = Any()

    /** songId -> position in the song list of the run, to keep suggestions in that order. */
    private var songOrder: Map<Long, Int> = emptyMap()

    /** In a run for targets: song id -> the targets it may get. */
    private var runOpen: Map<Long, Set<Long>> = emptyMap()
    private var editJob: Job? = null

    fun setApiKey(key: String) = viewModelScope.launch { container.settings.setAiApiKey(key) }
    fun setModel(model: AiModel) = viewModelScope.launch { container.settings.setAiModel(model) }
    fun setSpeed(task: AiTask, speed: AiSpeed) = viewModelScope.launch { container.settings.setAiSpeed(task, speed) }

    fun setTagiStyle(style: TagiStyle) = viewModelScope.launch { container.settings.setTagiStyle(style) }
    fun setAutoSuggest(value: Boolean) = viewModelScope.launch { container.settings.setAiAutoSuggest(value) }
    fun setAutoSuggestUntaggedOnly(value: Boolean) =
        viewModelScope.launch { container.settings.setAiAutoSuggestUntaggedOnly(value) }

    // ---- The playing song ----------------------------------------------------------------

    private val suggester = container.aiAutoSuggester

    /** What the AI suggests for the song that is playing, shown in the full player. */
    val playingSuggestion: StateFlow<PlayingSuggestion> = suggester.playing

    fun suggestForPlaying(songId: Long) = suggester.request(songId)

    fun acceptSuggested(songId: Long, tagIds: Set<Long>) = suggester.accept(songId, tagIds)

    /** Toggles a field sent when tagging songs; at least one field stays selected. */
    fun toggleSongField(field: AiField) = viewModelScope.launch {
        val current = settings.value.songFields
        val next = if (field in current) current - field else current + field
        if (next.isNotEmpty()) container.settings.setAiSongFields(next)
    }

    /** Toggles a field sent when suggesting new tags; at least one field stays selected. */
    fun toggleLibraryField(field: AiField) = viewModelScope.launch {
        val current = settings.value.libraryFields
        val next = if (field in current) current - field else current + field
        if (next.isNotEmpty()) container.settings.setAiLibraryFields(next)
    }

    /** Toggles a field sent of songs hidden from Tagi; with none selected, nothing is sent of them. */
    fun toggleHiddenField(field: AiField) = viewModelScope.launch {
        val current = settings.value.hiddenFields
        container.settings.setAiHiddenFields(if (field in current) current - field else current + field)
    }

    /**
     * What may be sent about songs as things stand, to tell beforehand how many Tagi will skip. What
     * is really sent is decided anew each time, by [AiTagHelper].
     */
    val disclosure: StateFlow<SongDisclosure> = combine(tagRepo.hiddenSongIds, settings) { hidden, ai ->
        SongDisclosure(ai.hiddenFields, hidden::contains)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SongDisclosure(emptySet()) { false })

    /** Which songs the user's choice comes to. */
    val scopeSongs =
        AiScopeSongs(this.songs, tags, graph, songIdsByTag, container.artists.index, container.shownArtists, disclosure, settings, helper)

    /** How many of [songs] Tagi won't see when it tidies up the tags. */
    fun countSkippedForLibrary(songs: List<Song>, disclosure: SongDisclosure, settings: AiSettings): Int {
        val fields = helper.libraryFields(settings)
        return songs.count { disclosure.skips(it.id, fields) }
    }

    fun savePrompt(id: AiPromptId, texts: Map<String, String>) =
        viewModelScope.launch { container.settings.setAiPrompt(id, texts) }

    fun setMixCount(count: Int) = viewModelScope.launch { container.settings.setAiMixCount(count) }

    fun restorePrompt(id: AiPromptId) = viewModelScope.launch { container.settings.resetAiPrompts(listOf(id)) }

    fun restoreAllPrompts() = viewModelScope.launch { container.settings.resetAiPrompts() }

    /** Replaces the prompts read from a file; a part the file leaves out goes back to the factory text. */
    fun importPrompts(prompts: Map<AiPromptId, Map<String, String>>) =
        viewModelScope.launch { container.settings.setAiPrompts(prompts) }

    // ---- Tags for songs ------------------------------------------------------------------

    /**
     * Asks what [request] comes to with the songs and tags as they are now, instead of one that is about to
     * start. Nothing happens while a run goes on: what it has sent is paid for.
     */
    fun start(request: AiRequest) {
        if (_songRun.value.running) return
        startJob?.cancel()
        // Never at once, however soon the songs are known, so that what comes right after this still counts.
        startJob = viewModelScope.launch(Dispatchers.Main) {
            val songs = scopeSongs.asked(flowOf(request)).first().songs
            // Through with its work, so that the run doesn't stop it.
            startJob = null
            if (request.tags == null) suggestForSongs(songs) else findSongsForTags(request.tags, songs)
        }
    }

    /** Stops the run, and one that is about to start. */
    private fun stopSongs() {
        startJob?.cancel()
        songJob?.cancel()
    }

    /** Asks for tags for [songs], replacing any previous run. */
    fun suggestForSongs(songs: List<Song>) {
        stopSongs()
        songOrder = songs.withIndex().associate { it.value.id to it.index }
        runOpen = emptyMap()
        if (songs.isEmpty()) {
            runToken = Any()
            _songRun.value = AiSongRun()
            return
        }
        start(songs, AiSongRun(total = songs.size, running = true))
    }

    /**
     * Sorts [among] these songs into the plain tags [tagIds], replacing any previous run.
     * Each song is asked about the targets it is not under yet (see [TagFinding.candidates]).
     */
    fun findSongsForTags(tagIds: Set<Long>, among: List<Song>) {
        val targets = targetsInOrder(tagIds)
        val open = TagFinding.candidates(among.map { it.id }, tagsBySong.value, targets.toSet(), graph.value)
        val songs = among.filter { it.id in open }
        stopSongs()
        songOrder = songs.withIndex().associate { it.value.id to it.index }
        runOpen = open
        if (songs.isEmpty()) {
            runToken = Any()
            _songRun.value = AiSongRun()
            return
        }
        start(songs, AiSongRun(total = songs.size, running = true, targets = targets))
    }

    /** The plain tags of [tagIds] that still exist, in tree order. */
    private fun targetsInOrder(tagIds: Set<Long>): List<Long> {
        val plain = tags.value.filter { it.id in tagIds && !it.isGroup }.mapTo(HashSet()) { it.id }
        return graph.value.preorder().filter { it in plain }
    }

    /**
     * Asks again for the songs that got no answer. Suggestions already received are kept, so
     * they can all be applied together afterwards.
     */
    fun retryFailed() {
        val run = _songRun.value
        if (run.running || run.failed.isEmpty()) return
        start(run.failed, run.copy(done = run.total - run.failed.size, running = true, failed = emptyList(), error = null))
    }

    private fun start(songs: List<Song>, initial: AiSongRun) {
        stopSongs()
        val token = Any()
        runToken = token
        _songRun.value = initial
        songJob = viewModelScope.launch { runSongs(songs, token, initial.targets) }
    }

    /** Stops the run; songs not analyzed yet count as failed, so they can be retried. */
    fun cancelSongs() {
        stopSongs()
    }

    fun clearSongs() {
        stopSongs()
        runToken = Any()
        _songRun.value = AiSongRun()
    }

    /** Updates the run state, unless the run [token] belongs to was stopped or replaced. */
    private inline fun updateRun(token: Any, transform: (AiSongRun) -> AiSongRun) {
        if (token === runToken) _songRun.update(transform)
    }

    /** The suggestions for a batch of songs, those that got no answer, and how many were skipped as hidden. */
    private class BatchOutcome(val answered: List<AiSongSuggestion>, val unanswered: List<Song>, val hidden: Int)

    /** Runs [songs] in batches; with [targets], sorts them into those tags. */
    private suspend fun runSongs(songs: List<Song>, token: Any, targets: List<Long>) {
        val settings = settings.value
        val tagInfos = tagInfos()
        val names = tagNames()
        val graph = graph.value
        val current = tagsBySong.value
        val open = runOpen
        val descriptions = if (targets.isEmpty()) tagDescriptions() else emptyList()
        val sweeping = targets.isNotEmpty()
        val tagsNow = tags.value
        val direct = songIdsByTag.value
        // The whole library, for examples (the parameter is only the songs to ask about).
        val songsNow = this.songs.value
        if (sweeping && targets.none { it in names }) {
            // The tags are gone.
            updateRun(token) { it.copy(running = false, done = it.total, failed = songs) }
            return
        }
        val withCovers = !sweeping && AiField.Cover in helper.songFields(settings)
        val batchSize = when {
            sweeping -> SWEEP_BATCH
            withCovers -> BATCH_WITH_COVERS
            else -> BATCH
        }
        val order = songOrder
        val semaphore = Semaphore(CONCURRENT_REQUESTS)
        // Songs that got an answer or failed; the batches all resume on the main thread.
        val handled = HashSet<Long>()

        /** What came of one batch. Throws when the request fails. */
        suspend fun ask(batch: List<AiSongDescription>): BatchOutcome {
            if (sweeping) {
                val answer = helper.findSongsForTags(
                    settings,
                    { disclosure -> describeTargets(targets, tagsNow, graph, direct, songsNow, disclosure) },
                    batch,
                )
                val found = batch.filter { it.id !in answer.hidden }.mapNotNull { d ->
                    val picked = answer.tags[d.id] ?: return@mapNotNull null
                    TagFinding.resolvePicks(picked, open[d.song.id].orEmpty(), names, graph)
                        .takeIf { it.isNotEmpty() }
                        ?.let { AiSongSuggestion(d.song, it) }
                }
                // Songs the answer leaves out fit none of the targets.
                return BatchOutcome(found, emptyList(), answer.hidden.size)
            }
            val answer = helper.suggestSongTags(settings, descriptions, batch)
            val asked = batch.filter { it.id !in answer.hidden }
            val answered = asked.mapNotNull { d ->
                answer.tags[d.id]?.let { AiSongSuggestion(d.song, AiTagging.resolveSongTags(it, tagInfos, graph)) }
            }
            val unanswered = asked.map { it.song }.filter { s -> answered.none { it.song.id == s.id } }
            return BatchOutcome(answered, unanswered, answer.hidden.size)
        }

        try {
            coroutineScope {
                songs.chunked(batchSize).forEach { batch ->
                    launch {
                        semaphore.withPermit {
                            val described = batch.mapIndexed { i, song ->
                                AiSongDescription(i + 1, song, current[song.id].orEmpty().mapNotNull(names::get))
                            }
                            val outcome = runCatching { ask(described) }
                            outcome.exceptionOrNull()?.let { if (it is CancellationException) throw it }
                            val error = (outcome.exceptionOrNull() as? AiException)?.kind
                                ?: outcome.exceptionOrNull()?.let {
                                    Log.e(TAG, "Tag suggestion failed", it)
                                    AiErrorKind.BadResponse
                                }
                            val answered = outcome.getOrNull()?.answered.orEmpty()
                            val failed = outcome.getOrNull()?.unanswered ?: batch
                            batch.forEach { handled += it.id }
                            updateRun(token) { run ->
                                run.copy(
                                    done = run.done + batch.size,
                                    suggestions = (run.suggestions + answered).sortedBy { order[it.song.id] ?: Int.MAX_VALUE },
                                    found = run.found + if (run.isTagRun) answered.size else 0,
                                    failed = run.failed + failed,
                                    hidden = run.hidden + (outcome.getOrNull()?.hidden ?: 0),
                                    error = error ?: run.error,
                                )
                            }
                            // Without a working key or balance, the other batches would fail the same way.
                            if (error in FATAL) this@coroutineScope.coroutineContext[Job]?.cancel()
                        }
                    }
                }
            }
        } finally {
            // Songs left unanswered by a stop or a fatal error can be retried with the failed ones.
            updateRun(token) { run ->
                val left = songs.filter { it.id !in handled }
                run.copy(running = false, done = run.done + left.size, failed = run.failed + left)
            }
        }
    }

    /**
     * Applies the suggestions for [songIds] in [mode]. Tags are recomputed from the songs' current
     * tags, so edits made meanwhile are kept when merging.
     */
    fun applySongs(songIds: Set<Long>, mode: AiApplyMode) {
        val run = _songRun.value
        val current = tagsBySong.value
        val changes = run.suggestions.filter { it.song.id in songIds }.associate {
            it.song.id to AiTagging.applied(current[it.song.id].orEmpty(), it.suggested, mode, run.droppedFor(it.song.id))
        }
        if (changes.isEmpty()) return
        viewModelScope.launch {
            try {
                val previous = tagRepo.replaceSongTags(changes)
                _songRun.update { r ->
                    r.copy(suggestions = r.suggestions.filter { it.song.id !in songIds }, applied = r.applied + changes.size)
                }
                _events.emit(AiEvent.SongsTagged(changes.size, previous))
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Log.e(TAG, "Applying tags failed", t)
                _events.emit(AiEvent.ApplyFailed)
            }
        }
    }

    /**
     * In a run for targets, adds the tags found for [songIds] to their current tags, a child
     * replacing a parent the song carries directly, leaving out the changes the user dropped.
     * The songs leave the results.
     */
    fun applyFound(songIds: Set<Long>) {
        val run = _songRun.value
        val requested = run.suggestions.filter { it.song.id in songIds }
            .associate { it.song.id to it.suggested - run.droppedFor(it.song.id) }
            .filterValues { it.isNotEmpty() }
        if (requested.isEmpty()) return
        viewModelScope.launch {
            try {
                // Worked out from the database as it is, so quick applies in a row build on each other.
                val deltas = tagRepo.addTagsReplacingAncestors(requested)
                // The songs leave the results, also where nothing changed (the tag was put on by
                // hand meanwhile).
                _songRun.update { r ->
                    r.copy(
                        suggestions = r.suggestions.filter { it.song.id !in requested },
                        applied = r.applied + requested.size,
                    )
                }
                if (deltas.isNotEmpty()) _events.emit(AiEvent.TagsAdded(deltas.size, deltas))
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Log.e(TAG, "Applying found tags failed", t)
                _events.emit(AiEvent.ApplyFailed)
            }
        }
    }

    /** Ticks or unticks a song among per-song suggestions. */
    fun setSongTicked(songId: Long, ticked: Boolean) = _songRun.update {
        it.copy(unticked = if (ticked) it.unticked - songId else it.unticked + songId)
    }

    /**
     * Leaves the change to [tagId] out of the suggestion for [songId] (a long press on it); [kept]:
     * it was a removal, so the tag stays. Announced, so it can be undone with [restoreChange].
     */
    fun dropChange(songId: Long, tagId: Long, kept: Boolean) {
        val name = tagNames()[tagId] ?: return
        _songRun.update { it.copy(dropped = it.dropped + (songId to tagId)) }
        _events.tryEmit(AiEvent.ChangeDropped(songId, tagId, name, kept))
    }

    /** Brings back a change [dropChange] left out. */
    fun restoreChange(songId: Long, tagId: Long) = _songRun.update { it.copy(dropped = it.dropped - (songId to tagId)) }

    /** Undoes one [applyFound], leaving later changes to the same songs as they are. */
    fun undoFound(deltas: Map<Long, TagDelta>) {
        viewModelScope.launch {
            runCatching { tagRepo.undoAddedTags(deltas) }.onFailure { Log.e(TAG, "Undoing found tags failed", it) }
        }
    }

    fun undoSongs(previous: Map<Long, Set<Long>>) {
        viewModelScope.launch { runCatching { tagRepo.replaceSongTags(previous) } }
    }

    // ---- The tag library -----------------------------------------------------------------

    /**
     * Asks for changes to the tag library as the user [request]s (may be empty: the AI decides).
     * [language] names the app language in English.
     */
    fun proposeEdits(request: String, language: String) {
        editJob?.cancel()
        _edit.value = AiEditState.Running()
        editJob = viewModelScope.launch {
            _edit.value = try {
                val ops = helper.suggestLibraryEdits(settings.value, language, tagDescriptions(), describedSongs(), request)
                checked(request, ops, language) { _edit.value = AiEditState.Running(checking = true) }
            } catch (e: AiException) {
                AiEditState.Failed(e.kind)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Log.e(TAG, "Library edit suggestion failed", t)
                AiEditState.Failed(AiErrorKind.BadResponse)
            }
        }
    }

    /** Asks the AI to change its proposal as [feedback] says. */
    fun reviseEdits(feedback: String, language: String) {
        val state = _edit.value as? AiEditState.Done ?: return
        if (feedback.isBlank() || state.revising) return
        editJob?.cancel()
        _edit.value = state.copy(revising = true, error = null)
        editJob = viewModelScope.launch {
            _edit.value = try {
                val ops = helper.suggestLibraryEdits(
                    settings.value, language, tagDescriptions(), describedSongs(), state.request, state.ops, feedback,
                    previousPlan = simulate(state.ops),
                )
                checked(state.request, ops, language) { _edit.value = state.copy(revising = true, checking = true, error = null) }
            } catch (e: AiException) {
                state.copy(revising = false, error = e.kind)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Log.e(TAG, "Library edit revision failed", t)
                state.copy(revising = false, error = AiErrorKind.BadResponse)
            }
        }
    }

    /**
     * Plays [ops] on a copy of the library; when something went wrong there, lets the AI look
     * over its proposal once (calling [onChecking] first) and keeps the fix if it is no worse.
     * A failed check just keeps the first proposal.
     */
    private suspend fun checked(
        request: String,
        ops: List<LibraryOp>,
        language: String,
        onChecking: () -> Unit,
    ): AiEditState.Done {
        var finalOps = ops
        var result = simulate(ops)
        var fixed = 0
        val before = result.problemCount
        if (ops.isNotEmpty() && before > 0) {
            onChecking()
            try {
                val again = helper.checkLibraryEdits(settings.value, language, tagDescriptions(), request, ops, result)
                val retry = simulate(again)
                val after = retry.problemCount
                if (again.isNotEmpty() && after <= before) {
                    finalOps = again
                    result = retry
                    fixed = before - after
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Log.w(TAG, "Checking library edits failed; keeping the first proposal", t)
            }
        }
        return AiEditState.Done(
            request = request,
            ops = finalOps,
            edits = result.edits,
            preview = result.after,
            issues = result.issues,
            fixed = fixed,
        )
    }

    private fun simulate(ops: List<LibraryOp>): LibraryPlan {
        val fields = helper.libraryFields(settings.value)
        val disclosure = disclosure.value
        return LibraryPlanner.simulate(ops, tagInfos(), graph.value, songIdsByTag.value, waitingIdsByTag.value) {
            disclosure.skips(it, fields)
        }
    }

    private fun plan(ops: List<LibraryOp>): List<PlannedEdit> = simulate(ops).edits

    /** Edits that rely, directly or through others, on an unticked one; they are locked. */
    private fun skippedWith(edits: List<PlannedEdit>, unticked: Set<Int>): Set<Int> {
        val skipped = HashSet<Int>()
        // Dependencies always point to earlier operations, so one pass in order is enough.
        for (edit in edits) {
            if (edit.dependsOn.any { it in unticked || it in skipped }) skipped += edit.opIndex
        }
        return skipped
    }

    fun toggleEdit(opIndex: Int) {
        _edit.update { state ->
            if (state !is AiEditState.Done) return@update state
            val unticked = if (opIndex in state.unticked) state.unticked - opIndex else state.unticked + opIndex
            val skipped = skippedWith(state.edits, unticked)
            // The preview follows the ticks.
            val kept = state.edits.map { it.opIndex }.filter { it !in unticked && it !in skipped }.toSet()
            val result = simulate(state.ops.filterIndexed { i, _ -> i in kept })
            state.copy(unticked = unticked, skipped = skipped, preview = result.after, issues = result.issues)
        }
    }

    /** Puts [songId] into the split part [partIndex] of operation [opIndex], or takes it out. */
    fun setSplitSong(opIndex: Int, partIndex: Int, songId: Long, included: Boolean) = updateSplit(opIndex) { op ->
        op.copy(
            parts = op.parts.mapIndexed { i, part ->
                when {
                    i != partIndex -> part
                    included -> part.copy(songs = (part.songs + songId).distinct())
                    else -> part.copy(songs = part.songs - songId)
                }
            },
        )
    }

    /** Whether the tag split by operation [opIndex] stays, as a group, or is deleted. */
    fun setSplitKeep(opIndex: Int, keepAsGroup: Boolean) = updateSplit(opIndex) { it.copy(keepAsGroup = keepAsGroup) }

    /** Changes a split as the user adjusted it, and plans everything again with it. */
    private fun updateSplit(opIndex: Int, change: (LibraryOp.Split) -> LibraryOp.Split) {
        _edit.update { state ->
            if (state !is AiEditState.Done || state.revising) return@update state
            val op = state.ops.getOrNull(opIndex) as? LibraryOp.Split ?: return@update state
            val ops = state.ops.toMutableList().also { it[opIndex] = change(op) }
            val edits = simulate(ops).edits
            val skipped = skippedWith(edits, state.unticked)
            val kept = edits.map { it.opIndex }.filter { it !in state.unticked && it !in skipped }.toSet()
            val result = simulate(ops.filterIndexed { i, _ -> i in kept })
            state.copy(ops = ops, edits = edits, skipped = skipped, preview = result.after, issues = result.issues)
        }
    }

    fun cancelEdits() {
        editJob?.cancel()
        _edit.value = AiEditState.Idle
    }

    /** Applies the ticked changes, planned again against the library as it is now. */
    fun applyEdits() {
        val state = _edit.value as? AiEditState.Done ?: return
        if (state.revising) return
        val chosen = state.edits.map { it.opIndex }.filter { it !in state.unticked && it !in state.skipped }.toSet()
        val kept = state.ops.filterIndexed { i, _ -> i in chosen }
        val steps = plan(kept).map { it.step }
        if (steps.isEmpty()) return
        val hadFewTags = tags.value.size < SETUP_THRESHOLD
        val creates = steps.count { it is LibraryStep.Create }
        viewModelScope.launch {
            try {
                val snapshot = tagRepo.applyLibraryEdits(steps)
                _edit.value = AiEditState.Idle
                _events.emit(AiEvent.LibraryEdited(steps.size, snapshot, offerTagAll = hadFewTags && creates >= SETUP_THRESHOLD))
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Log.e(TAG, "Applying library edits failed", t)
                _events.emit(AiEvent.ApplyFailed)
            }
        }
    }

    fun undoEdits(snapshot: TagLibrarySnapshot) {
        viewModelScope.launch {
            runCatching { tagRepo.restoreLibrary(snapshot) }.onFailure { Log.e(TAG, "Undoing library edits failed", it) }
        }
    }

    /** Whether there are hardly any tags yet, so building a whole tag system is the likely wish. */
    fun hasFewTags(): Boolean = tags.value.size < SETUP_THRESHOLD

    // ---- Helpers -------------------------------------------------------------------------

    private fun tagNames(): Map<Long, String> = tags.value.associate { it.id to it.name }

    private fun describedSongs(): List<AiSongDescription> {
        val names = tagNames()
        val current = tagsBySong.value
        // Songs go by their own ids, so a split names the same songs in every revision.
        return songs.value.map { song ->
            AiSongDescription(song.id.toInt(), song, current[song.id].orEmpty().mapNotNull(names::get))
        }
    }

    private fun tagInfos(): List<AiTagInfo> = tags.value.map { AiTagInfo(it.id, it.name, it.isGroup) }

    private fun tagDescriptions(): List<AiTagDescription> = describeTags(tags.value, graph.value)

    private companion object {
        const val TAG = "AiViewModel"
        const val BATCH = 10
        const val BATCH_WITH_COVERS = 5
        const val SWEEP_BATCH = 30
        const val CONCURRENT_REQUESTS = 3
        const val SETUP_THRESHOLD = 5
        val FATAL = setOf(AiErrorKind.NoApiKey, AiErrorKind.InvalidApiKey, AiErrorKind.InsufficientBalance)
    }
}
