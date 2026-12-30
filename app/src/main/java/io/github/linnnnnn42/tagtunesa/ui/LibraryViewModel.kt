package io.github.linnnnnn42.tagtunesa.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.AppSettings
import io.github.linnnnnn42.tagtunesa.data.LibraryScope
import io.github.linnnnnn42.tagtunesa.data.LocateFallback
import io.github.linnnnnn42.tagtunesa.data.PresetView
import io.github.linnnnnn42.tagtunesa.data.ThemeColorSource
import io.github.linnnnnn42.tagtunesa.data.SongThemeStyle
import io.github.linnnnnn42.tagtunesa.data.ThemePreset
import io.github.linnnnnn42.tagtunesa.data.MiniLyricsMode
import io.github.linnnnnn42.tagtunesa.data.ThemeMode
import io.github.linnnnnn42.tagtunesa.data.ZenStartPage
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.library.ScanResult
import io.github.linnnnnn42.tagtunesa.data.library.ScanState
import io.github.linnnnnn42.tagtunesa.domain.FolderNode
import io.github.linnnnnn42.tagtunesa.domain.LibraryFolders
import io.github.linnnnnn42.tagtunesa.domain.ShownArtists
import io.github.linnnnnn42.tagtunesa.domain.SongSearch
import io.github.linnnnnn42.tagtunesa.domain.SortOrder
import io.github.linnnnnn42.tagtunesa.domain.ZenRingStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

enum class StartupState {
    /** Waiting for the permission check. */
    Checking,
    NeedsPermission,
    Ready,
}

sealed interface LibraryEvent {
    data class Updated(val result: ScanResult) : LibraryEvent
    data object LoadFailed : LibraryEvent
}

class LibraryViewModel(private val container: AppContainer) : ViewModel() {
    private val library = container.library
    private val settingsRepo = container.settings

    private val _startup = MutableStateFlow(StartupState.Checking)
    val startup: StateFlow<StartupState> = _startup.asStateFlow()

    val scanState: StateFlow<ScanState> = library.scanState

    val settings: StateFlow<AppSettings> =
        settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    /**
     * The seed of [SortOrder.Shuffle]: kept in memory only, so each time the app is opened the
     * shuffled order is a new one, while it stays put as the library changes. Picking Shuffle
     * again while it is the order draws a new one (see [setSortOrder]).
     */
    private val shuffleSeed = MutableStateFlow(Random.nextLong())

    private val _reshuffled = MutableSharedFlow<List<Song>>(extraBufferCapacity = 1)

    /**
     * The first list of [songs] in each new shuffled order: on picking Shuffle, or picking it
     * again, but not the order the app opens with. The Songs tab goes back to the top for it.
     */
    val reshuffled: SharedFlow<List<Song>> = _reshuffled.asSharedFlow()

    /** Whether [songs] has been sorted yet, so the order the app opens with isn't [reshuffled]. */
    private var sortedOnce = false

    /**
     * All visible songs, sorted by the user's sort order. Play counts are only followed when
     * sorting by them, so other orders don't re-sort after every play. Null until they are read, to
     * tell that from an empty library.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val loadedSongs: StateFlow<List<Song>?> = settingsRepo.settings.map { it.sortOrder }
        .combine(shuffleSeed) { order, seed -> order to seed }
        .distinctUntilChanged()
        .flatMapLatest { (order, seed) ->
            var announce = order == SortOrder.Shuffle && sortedOnce
            sortedOnce = true
            val stats = if (order == SortOrder.PlayCount) container.playStats.stats else flowOf(emptyMap())
            // Likewise, only sorting by artist goes by what artists are shown as.
            val artists = if (order == SortOrder.Artist) container.shownArtists else flowOf(ShownArtists.Plain)
            combine(library.songs, stats, artists) { songs, stats, artists ->
                SongSearch.sort(songs, order, stats, shuffleSeed = seed, artists = artists)
            }.flowOn(Dispatchers.Default).conflate().onEach { sorted ->
                if (announce) {
                    announce = false
                    _reshuffled.tryEmit(sorted)
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** [loadedSongs], empty until they are read. */
    val songs: StateFlow<List<Song>> =
        loadedSongs.map { it.orEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Every folder holding scanned songs, for choosing the library's folders. */
    val folderTree: StateFlow<List<FolderNode>> = library.allPaths
        .map { LibraryFolders.tree(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val songsById: StateFlow<Map<Long, Song>> = songs
        .map { list -> list.associateBy { it.id } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _events = MutableSharedFlow<LibraryEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<LibraryEvent> = _events.asSharedFlow()

    private var started = false
    private var watchJob: Job? = null

    init {
        // Keep the player's queue metadata fresh and restore the last session once songs exist.
        viewModelScope.launch {
            songsById.collect { byId ->
                if (byId.isEmpty() || _startup.value != StartupState.Ready) return@collect
                container.player.restoreSessionIfIdle(byId)
                container.player.refreshMetadata(byId)
            }
        }
        viewModelScope.launch {
            container.shownArtists.drop(1).collectLatest { artists ->
                val byId = songsById.value
                // What is shown is worked out here once, so that neither the queue nor the rows on screen wait for it.
                withContext(Dispatchers.Default) { artists.changedLines(byId.values) }
                container.player.refreshMetadata(songsById.value)
            }
        }
    }

    fun onPermissionResult(granted: Boolean) {
        if (!granted) {
            if (_startup.value != StartupState.Ready) _startup.value = StartupState.NeedsPermission
            return
        }
        if (started) return
        started = true
        viewModelScope.launch {
            // Show the library at once and scan in the background: the cached library gets
            // refreshed; on the first launch an empty one fills up as the songs are read (the
            // Songs tab shows the progress). Only later scans report what changed.
            val firstScan = !library.hasCachedSongs()
            markReady()
            // A scan that gets no answer just waits for the next one, unless there is nothing to show
            // until then, or the user asked for it.
            runScan(reportChanges = !firstScan, reportFailure = firstScan)
            watchMediaStore()
        }
    }

    private fun markReady() {
        _startup.value = StartupState.Ready
        songsById.value.takeIf { it.isNotEmpty() }?.let {
            container.player.restoreSessionIfIdle(it)
            // Playback may have gone on without the app's window while something changed.
            container.player.refreshMetadata(it)
        }
    }

    fun rescan() {
        viewModelScope.launch { runScan(reportChanges = true, always = true) }
    }

    /** Reads a song's file again after another app edited it. */
    fun refreshSong(id: Long, onDone: (Song) -> Unit = {}) {
        viewModelScope.launch {
            try {
                library.refreshSongs(listOf(id)).firstOrNull()?.let(onDone)
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                Log.e("LibraryViewModel", "Refreshing song $id failed", t)
                _events.emit(LibraryEvent.LoadFailed)
            }
        }
    }

    /** Sorts the songs by [order]; picking Shuffle while it is already the order reshuffles. */
    fun setSortOrder(order: SortOrder) {
        if (order == SortOrder.Shuffle && settings.value.sortOrder == SortOrder.Shuffle) {
            shuffleSeed.value = Random.nextLong()
            return
        }
        viewModelScope.launch { settingsRepo.setSortOrder(order) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepo.setThemeMode(mode) }
    }

    fun setMiniLyricsMode(mode: MiniLyricsMode) {
        viewModelScope.launch { settingsRepo.setMiniLyricsMode(mode) }
    }

    fun setLyricsWordByWord(value: Boolean) {
        viewModelScope.launch { settingsRepo.setLyricsWordByWord(value) }
    }

    fun setLineLyricsWordByWord(value: Boolean) {
        viewModelScope.launch { settingsRepo.setLineLyricsWordByWord(value) }
    }

    fun setMiniLyricsWordByWord(value: Boolean) {
        viewModelScope.launch { settingsRepo.setMiniLyricsWordByWord(value) }
    }

    fun setLyricsPronunciation(value: Boolean) {
        viewModelScope.launch { settingsRepo.setLyricsPronunciation(value) }
    }

    fun setStatusBarLyrics(value: Boolean) {
        viewModelScope.launch { settingsRepo.setStatusBarLyrics(value) }
    }

    fun resetSettings() {
        viewModelScope.launch { settingsRepo.resetToDefaults() }
    }

    fun setRoundedNotificationIcons(value: Boolean) {
        viewModelScope.launch { settingsRepo.setRoundedNotificationIcons(value) }
    }

    fun setThemeColorSource(source: ThemeColorSource) {
        viewModelScope.launch { settingsRepo.setThemeColorSource(source) }
    }

    fun setThemePreset(preset: ThemePreset) {
        viewModelScope.launch { settingsRepo.setThemePreset(preset) }
    }

    fun setSongThemeStyle(style: SongThemeStyle) {
        viewModelScope.launch { settingsRepo.setSongThemeStyle(style) }
    }

    fun setPresetView(value: PresetView) {
        viewModelScope.launch { settingsRepo.setPresetView(value) }
    }

    fun setPluginsHttpsOnly(value: Boolean) {
        viewModelScope.launch { settingsRepo.setPluginsHttpsOnly(value) }
    }

    fun setLocateFallback(value: LocateFallback) {
        viewModelScope.launch { settingsRepo.setLocateFallback(value) }
    }

    fun setZenStartPage(value: ZenStartPage) {
        viewModelScope.launch { settingsRepo.setZenStartPage(value) }
    }

    fun setZenRing(value: ZenRingStyle) {
        viewModelScope.launch { settingsRepo.setZenRing(value) }
    }

    fun setLibraryScope(scope: LibraryScope) {
        viewModelScope.launch { settingsRepo.setLibraryScope(scope) }
    }

    fun setLibraryFolders(folders: Set<String>) {
        viewModelScope.launch { settingsRepo.setLibraryFolders(folders) }
    }

    private suspend fun runScan(reportChanges: Boolean, always: Boolean = false, reportFailure: Boolean = always) {
        try {
            val result = library.scan()
            when {
                result == null -> if (reportFailure) _events.emit(LibraryEvent.LoadFailed)
                reportChanges && (result.hasChanges || always) -> _events.emit(LibraryEvent.Updated(result))
            }
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            Log.e("LibraryViewModel", "Scan failed", t)
            _events.emit(LibraryEvent.LoadFailed)
        }
    }

    @OptIn(FlowPreview::class)
    private fun watchMediaStore() {
        if (watchJob != null) return
        watchJob = viewModelScope.launch {
            library.mediaStoreChanges()
                .debounce(2_000)
                .collect { runScan(reportChanges = true) }
        }
    }
}
