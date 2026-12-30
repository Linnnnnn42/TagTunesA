package io.github.linnnnnn42.tagtunesa

import android.app.Application
import android.os.Build
import android.os.Process
import android.util.Log
import io.github.linnnnnn42.tagtunesa.data.ArtistRepository
import io.github.linnnnnn42.tagtunesa.data.PlayStatsRepository
import io.github.linnnnnn42.tagtunesa.data.PresetRepository
import io.github.linnnnnn42.tagtunesa.data.SettingsRepository
import io.github.linnnnnn42.tagtunesa.data.TagRepository
import io.github.linnnnnn42.tagtunesa.data.ai.AiAutoSuggester
import io.github.linnnnnn42.tagtunesa.data.ai.AiTagHelper
import io.github.linnnnnn42.tagtunesa.data.ai.DeepSeekClient
import io.github.linnnnnn42.tagtunesa.data.ai.SongDisclosure
import io.github.linnnnnn42.tagtunesa.data.backup.BackupRepository
import io.github.linnnnnn42.tagtunesa.data.backup.Backups
import io.github.linnnnnn42.tagtunesa.data.backup.SettingsBackup
import io.github.linnnnnn42.tagtunesa.data.backup.ThisPhone
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.library.FileJobs
import io.github.linnnnnn42.tagtunesa.data.library.LibraryRepository
import io.github.linnnnnn42.tagtunesa.data.library.SongMoves
import io.github.linnnnnn42.tagtunesa.data.match.MatchRepository
import io.github.linnnnnn42.tagtunesa.data.match.MatchRunner
import io.github.linnnnnn42.tagtunesa.data.match.MatchScope
import io.github.linnnnnn42.tagtunesa.data.match.SongSearch
import io.github.linnnnnn42.tagtunesa.data.match.SongToMatch
import io.github.linnnnnn42.tagtunesa.data.playlist.PlaylistImports
import io.github.linnnnnn42.tagtunesa.data.playlist.PlaylistRepository
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.ShownArtists
import io.github.linnnnnn42.tagtunesa.domain.SongCandidates
import io.github.linnnnnn42.tagtunesa.playback.PlayerController
import io.github.linnnnnn42.tagtunesa.playback.ZenHub
import io.github.linnnnnn42.tagtunesa.plugins.PluginEnvironment
import io.github.linnnnnn42.tagtunesa.plugins.PluginLibrary
import io.github.linnnnnn42.tagtunesa.plugins.PluginManager
import io.github.linnnnnn42.tagtunesa.plugins.PluginNetwork
import io.github.linnnnnn42.tagtunesa.plugins.PluginStore
import io.github.linnnnnn42.tagtunesa.plugins.ScriptPluginEngine
import io.github.linnnnnn42.tagtunesa.plugins.ScriptProcess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import java.io.File
import java.util.Locale

/** Manual dependency container, one per process. [deepSeek] is only set by tests. */
class AppContainer(app: Application, deepSeek: DeepSeekClient = DeepSeekClient()) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val database: AppDatabase = AppDatabase.build(app)
    val settings = SettingsRepository(app)

    /** How artist tags are split, with what the user said of some; never empty for long, and kept in memory. */
    val artistNames: SharedFlow<ArtistNames> =
        // Off the main thread, so that what waits for them in the background doesn't wait for that too.
        settings.artistNames.shareIn(appScope + Dispatchers.Default, SharingStarted.Eagerly, replay = 1)
    val library = LibraryRepository(app, database, settings, appScope)
    val tags = TagRepository(database)
    val presets = PresetRepository(database)
    val artists = ArtistRepository(database, library.songs, artistNames, appScope)

    /**
     * What artists are shown as wherever a song is, and which names are one artist. Not for what compares a song
     * with a platform's or is sent anywhere: that goes by the [artistNames] and what the file has.
     */
    val shownArtists: StateFlow<ShownArtists> =
        combine(artistNames, artists.stored.map { stored -> stored.filter { it.names.size > 1 } }.distinctUntilChanged(), ::ShownArtists)
            .stateIn(appScope + Dispatchers.Default, SharingStarted.Eagerly, ShownArtists.Plain)

    /**
     * What the filter and presets' rules go by: the songs of each tag that songs can carry, and of each artist
     * that is in one. For nothing else: anywhere else, and to Tagi above all, an artist is no tag.
     */
    val songIdsByRuleTag: Flow<Map<Long, Set<Long>>> =
        combine(tags.songIdsByAnyTag, artists.songIdsByArtist) { byTag, byArtist -> byTag + byArtist }
    val playStats = PlayStatsRepository(database)
    val player = PlayerController(app, settings, appScope) { shownArtists.value }
    val zen = ZenHub(app, settings, appScope)
    val ai = AiTagHelper(
        disclosure = {
            SongDisclosure(settings.current().ai.hiddenFields, tags.hiddenBySong()::get)
        },
        client = deepSeek,
    )
    val fileJobs = FileJobs()
    val songMoves = SongMoves(appScope, fileJobs)

    /** The user's plugins; nothing of it is started before the settings are opened or a plugin is needed. */
    private val lazyPlugins = lazy { pluginManager(app) }
    val plugins: PluginManager by lazyPlugins

    /** Which songs of platforms the library's are, for all that is looked up with plugins. */
    val matches = MatchRepository(database, { plugins.current() }, { artistNames.first() })
    val matchRunner = MatchRunner(appScope, matches, ::songsToMatch, ::songSearch)

    /** The playlists of platforms whose songs carry a tag, and the import or update under way. */
    val playlists = PlaylistRepository(database, library.songs, { plugins.current() }, { artistNames.first() })
    val playlistImports = PlaylistImports(appScope, playlists, { plugins.current() }, { plugins.open(it) })
    val backups = Backups(
        appScope,
        BackupRepository(database, SettingsBackup(settings, ThisPhone(app)), lazyPlugins),
        library,
        fileJobs,
        app.contentResolver,
    )

    fun songSearch() = SongSearch({ plugins.current() }, { artistNames.first() }, { plugins.open(it) })

    /** Only ids are kept of the library's songs, as a run may take an hour. */
    private suspend fun songsToMatch(scope: MatchScope): List<SongToMatch> {
        val ids = when (scope) {
            MatchScope.All -> null
            is MatchScope.Tagged -> tags.graph.first().songIdsOf(scope.id, tags.songIdsByAnyTag.first())
            is MatchScope.Again -> scope.ids
            is MatchScope.OnPlatform -> matches.idsOn(scope.platform)
        }
        return library.songs.first().filter { ids == null || it.id in ids }.map { SongToMatch(it.id, it.dateModified) }
    }

    /** Puts what was found in order again when the user says otherwise of artist names, once nothing more comes. */
    private suspend fun reorderByArtistNames() {
        artistNames.drop(1).collectLatest {
            delay(REORDER_DELAY_MS)
            try {
                matches.reorderUnsure()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Couldn't reorder what was found", e)
            }
        }
    }

    /** Puts what was found by an earlier version in the order of this one, once. Cut short, it starts over with the app. */
    private suspend fun reorderMatches() {
        try {
            if (settings.matchOrderVersion() >= SongCandidates.ORDER_VERSION) return
            matches.reorderUnsure()
            settings.setMatchOrderVersion(SongCandidates.ORDER_VERSION)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "Couldn't reorder what was found", e)
        }
    }

    private fun pluginManager(app: Application): PluginManager {
        val version = app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()
        val directory = File(app.filesDir, "plugins")
        val store = PluginStore(File(directory, "data")) { appScope.launch(Dispatchers.IO) { it() } }
        // The safe way until the settings are read.
        val isHttpsOnly = settings.settings.map { it.pluginsHttpsOnly }.stateIn(appScope, SharingStarted.Eagerly, true)
        val network = PluginNetwork("TagTunes/$version", onHost = store::contacted, httpsOnly = isHttpsOnly::value)
        val engine = ScriptPluginEngine(
            scope = appScope,
            connector = ScriptProcess(app),
            network = network,
            store = store,
            environment = { PluginEnvironment(version, Locale.getDefault().toLanguageTag()) },
        )
        return PluginManager(appScope, PluginLibrary(directory), engine, network, store, isHttpsOnly::value)
    }

    init {
        appScope.launch(Dispatchers.IO) { reorderMatches() }
        appScope.launch(Dispatchers.IO) { reorderByArtistNames() }
        appScope.launch {
            library.renumbered.collect {
                if (!zen.renumber(it)) player.renumber(it)
                playlistImports.renumber(it)
            }
        }
        appScope.launch {
            library.trashed.collect {
                zen.removeDeleted(it)
                player.removeDeleted(it)
            }
        }
    }

    /** Started by the UI the first time it is needed. */
    val aiAutoSuggester: AiAutoSuggester by lazy {
        AiAutoSuggester(appScope, settings, tags, database.aiSuggestionDao(), ai, library.songs, player.state)
    }

    private companion object {
        const val TAG = "AppContainer"

        /** Names are often set one after the other. */
        const val REORDER_DELAY_MS = 1_000L
    }
}

class TagTunesApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // The plugins' process (ScriptService) has nothing of the app but its code: no files, no
        // database, and so no container.
        if (isIsolated()) return
        container = AppContainer(this)
    }

    private fun isIsolated(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Process.isIsolated()
        } else {
            // Isolated processes have user ids of their own, the last of each user's.
            Process.myUid() % 100_000 >= 99_000
        }
}
