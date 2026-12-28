package io.github.linnnnnn42.tagtunesa.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.MatchProposalLine
import io.github.linnnnnn42.tagtunesa.data.db.PlatformCount
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.data.match.AliasTrial
import io.github.linnnnnn42.tagtunesa.data.match.MatchGroup
import io.github.linnnnnn42.tagtunesa.data.match.MatchRun
import io.github.linnnnnn42.tagtunesa.data.match.MatchScope
import io.github.linnnnnn42.tagtunesa.data.match.TrialResult
import io.github.linnnnnn42.tagtunesa.data.match.group
import io.github.linnnnnn42.tagtunesa.plugins.PluginException
import io.github.linnnnnn42.tagtunesa.plugins.finder
import io.github.linnnnnn42.tagtunesa.plugins.finders
import io.github.linnnnnn42.tagtunesa.plugins.pluginFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A song of the library with what was found for it. */
data class MatchRow(val line: MatchProposalLine, val title: String, val artist: String?, val album: String?, val durationMs: Long)

data class MatchPageState(
    /** The platforms whose plugins can look for songs, in the user's order. */
    val finders: List<String>,
    val hasPlugins: Boolean,
    /** Songs in question without a match or a result, whether or not they are to be asked for again. */
    val left: Int,
    val matched: Int,
    val certain: List<MatchRow>,
    val unsure: List<MatchRow>,
    val notFound: List<MatchRow>,
    /** Platforms that songs are matched on, but there is no plugin for. */
    val strangers: List<PlatformCount>,
) {
    /** The one that does unless another is asked for; null if there is none. */
    val finder: String? = finders.firstOrNull()

    /** What the user would confirm now: song -> id of what was found. */
    val ticked: Map<Long, String> = (certain + unsure).filter { it.line.isTicked }.associate { it.line.songId to it.line.itemId }

    /** The group a song is shown in; null if it has left them. */
    fun groupOf(songId: Long): List<MatchRow>? = listOf(certain, unsure, notFound).find { group -> group.any { it.line.songId == songId } }
}

/** The user is saying which plugin knows the songs of a [platform] there is none for. */
data class AliasQuestion(
    val platform: String,
    val songCount: Int,
    /** The names of the plugins that are on. */
    val plugins: List<String>,
    val chosen: String?,
    /** Null while it is being tried. */
    val trial: TrialResult? = null,
)

/** Matching the songs of the library with those of platforms, many at once. */
@OptIn(ExperimentalCoroutinesApi::class)
class MatchViewModel(private val container: AppContainer) : ViewModel() {
    private val matches = container.matches
    private val runner = container.matchRunner

    private val _scope = MutableStateFlow<MatchScope>(MatchScope.All)
    val scope: StateFlow<MatchScope> = _scope.asStateFlow()
    val run: StateFlow<MatchRun> = runner.state

    // Only once the page is open, as this is what starts the plugins.
    private val plugins = flow { emitAll(container.plugins.state) }.filterNotNull()
    val tags: Flow<List<TagWithCount>> = container.tags.tags

    /** The songs in question; null for all. */
    private val inScope: Flow<Set<Long>?> =
        combine(_scope, container.tags.graph, container.tags.songIdsByAnyTag) { scope, graph, byTag ->
            (scope as? MatchScope.Tagged)?.let { graph.songIdsOf(it.id, byTag) }
        }.distinctUntilChanged()

    /** [missed] are the songs that aren't on the platform that is searched first. */
    private class Found(val lines: List<MatchProposalLine>, val matched: Set<Long>, val missed: Set<Long>)

    private fun <T> Flow<T>.unhurried(): Flow<T> = unhurried(run.map { it is MatchRun.Running }, matches.changes)

    private val found = combine(
        matches.proposals.unhurried(),
        matches.matchedIds.unhurried().map { it.toHashSet() }.distinctUntilChanged(),
        plugins.map { it.finder?.platform }.distinctUntilChanged().flatMapLatest { finder ->
            if (finder == null) flowOf(emptySet()) else matches.missedIdsOn(finder).unhurried().map { it.toHashSet() }.distinctUntilChanged()
        },
        ::Found,
    ).conflate()

    /** Null until it has been read. Nothing is while the page isn't open. */
    val state: StateFlow<MatchPageState?> =
        combine(container.library.songs, inScope, found, matches.platforms.unhurried().distinctUntilChanged(), plugins) { songs, ids, found, platforms, plugins ->
            val byId = songs.associateBy { it.id }
            val rows = found.lines
                .mapNotNull { line -> byId[line.songId]?.let { MatchRow(line, it.title, it.artist, it.album, it.durationMs) } }
                .sortedWith(compareBy({ it.title.lowercase() }, { it.line.songId })).groupBy { it.line.group }
            val finder = plugins.finder?.platform
            // As the run does: what one platform doesn't have is looked for on the next one that comes first.
            val done = found.lines.filter { it.group != MatchGroup.NotFound || finder == null }.mapTo(HashSet(found.missed)) { it.songId }
            MatchPageState(
                finders = plugins.finders.map { it.platform },
                hasPlugins = plugins.plugins.isNotEmpty(),
                left = songs.count { it.id !in found.matched && it.id !in done && (ids == null || it.id in ids) },
                matched = songs.count { it.id in found.matched },
                certain = rows[MatchGroup.Certain].orEmpty(),
                unsure = rows[MatchGroup.Unsure].orEmpty(),
                notFound = rows[MatchGroup.NotFound].orEmpty(),
                strangers = platforms.filter { plugins.pluginFor(it.platform) == null },
            )
        }.conflate().flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** How many were confirmed just now, or null when they couldn't be stored. */
    private val _confirmed = Channel<Int?>(Channel.BUFFERED)
    val confirmed: Flow<Int?> = _confirmed.receiveAsFlow()

    private val _isConfirming = MutableStateFlow(false)
    val isConfirming: StateFlow<Boolean> = _isConfirming.asStateFlow()

    private val _question = MutableStateFlow<AliasQuestion?>(null)
    val question: StateFlow<AliasQuestion?> = _question.asStateFlow()
    private var trying: Job? = null

    init {
        // Without its tag, a scope has no songs, and nothing to be called by.
        viewModelScope.launch {
            _scope.flatMapLatest { chosen ->
                if (chosen is MatchScope.Tagged) tags.filter { all -> all.none { it.id == chosen.id } }.map { chosen } else emptyFlow()
            }.collect { gone -> _scope.compareAndSet(gone, MatchScope.All) }
        }
    }

    fun setScope(scope: MatchScope) {
        _scope.value = scope
    }

    fun start() = runner.start(_scope.value)

    fun stop() = runner.stop()

    fun dismissEnd() = runner.dismiss()

    fun setTicked(rows: List<MatchRow>, isTicked: Boolean) {
        viewModelScope.launch { matches.setTicked(rows.associate { it.line.songId to it.line.itemId }, isTicked) }
    }

    /** Has [play] play the group of a song, in the order shown, from that song on; the song alone if it has no group any more. */
    fun playFrom(songId: Long, play: (List<Song>, Int) -> Unit) {
        val ids = state.value?.groupOf(songId)?.map { it.line.songId } ?: listOf(songId)
        viewModelScope.launch {
            // Only looked up now: rows that kept their songs would hold on to a library that has been read anew.
            val wanted = ids.toHashSet()
            val byId = container.library.songs.first().filter { it.id in wanted }.associateBy { it.id }
            val songs = ids.mapNotNull(byId::get)
            val index = songs.indexOfFirst { it.id == songId }
            if (index >= 0) play(songs, index)
        }
    }

    /** Stores what is ticked, as it is shown. It goes on if the page is left. */
    fun confirm() {
        val shown = state.value?.ticked.orEmpty()
        if (shown.isEmpty() || !_isConfirming.compareAndSet(false, true)) return
        container.appScope.launch {
            try {
                _confirmed.trySend(matches.confirm(shown))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Couldn't store ${shown.size} matches", e)
                _confirmed.trySend(null)
            } finally {
                _isConfirming.value = false
            }
        }
    }

    /** Looks once more for all the songs that weren't found, on [platform]. */
    fun retryNotFound(platform: String) {
        val ids = state.value?.notFound.orEmpty().map { it.line.songId }
        if (ids.isNotEmpty()) runner.start(MatchScope.Again(ids.toSet(), platform))
    }

    // --- Platforms of another name

    fun ask(stranger: PlatformCount) {
        viewModelScope.launch {
            val names = container.plugins.current().plugins.filter { it.isEnabled }.map { it.platform }
            _question.value = AliasQuestion(stranger.platform, stranger.songCount, names, chosen = null)
            // With several the user says which first: trying one asks its platform for songs.
            names.singleOrNull()?.let(::tryPlugin)
        }
    }

    /** Asks the plugin of [name] for a few of the songs. */
    fun tryPlugin(name: String) {
        val asked = _question.value ?: return
        if (asked.chosen == name) return
        trying?.cancel()
        _question.value = asked.copy(chosen = name, trial = null)
        trying = viewModelScope.launch {
            val some = matches.someOn(asked.platform, AliasTrial.COUNT)
            val result = try {
                val plugin = container.plugins.current().ofPlatform(name) ?: throw PluginException(PluginException.Kind.NotLoaded)
                AliasTrial.run(container.plugins.open(plugin.id), some)
            } catch (e: PluginException) {
                Log.w(TAG, "The plugin can't be tried", e)
                TrialResult(emptyList())
            }
            _question.update { if (it?.platform == asked.platform && it.chosen == name) it.copy(trial = result) else it }
        }
    }

    fun closeQuestion() {
        trying?.cancel()
        _question.value = null
    }

    /** From now on the platform is looked up with the chosen plugin. */
    fun acceptAlias() {
        val question = _question.value ?: return
        val chosen = question.chosen?.takeIf { question.trial != null } ?: return
        closeQuestion()
        container.plugins.addAlias(question.platform, chosen)
    }

    /** Looks for the platform's songs on the first plugin's as well. */
    fun searchStrangers() {
        val question = _question.value ?: return
        closeQuestion()
        runner.start(MatchScope.OnPlatform(question.platform))
    }

    private companion object {
        const val TAG = "MatchViewModel"
    }
}

/**
 * No more than about one a second while songs are matched ([isRunning]): a run stores several results in that
 * time, and each has all of them read and sorted anew. What Room reads for this flow isn't read again before the
 * next is asked for. What the user does ([changes]) is shown at once all the same, and so is the end of the run.
 */
internal fun <T> Flow<T>.unhurried(isRunning: Flow<Boolean>, changes: StateFlow<Int>, gapMs: Long = 1_000): Flow<T> = flow {
    var seen = changes.value
    collect { value ->
        emit(value)
        withTimeoutOrNull(gapMs) { combine(isRunning, changes) { runs, count -> !runs || count != seen }.first { it } }
        seen = changes.value
    }
}
