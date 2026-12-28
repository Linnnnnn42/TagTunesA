package io.github.linnnnnn42.tagtunesa.ui

import io.github.linnnnnn42.tagtunesa.ui.player.PlayerAi
import io.github.linnnnnn42.tagtunesa.data.ai.SongSuggestion
import android.Manifest
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import io.github.linnnnnn42.tagtunesa.ui.theme.seededColorScheme
import io.github.linnnnnn42.tagtunesa.ui.theme.colorScheme
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.SearchField
import io.github.linnnnnn42.tagtunesa.domain.SongSearch
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.domain.ThemeSeed
import io.github.linnnnnn42.tagtunesa.ui.theme.animateColorScheme
import io.github.linnnnnn42.tagtunesa.data.SongThemeStyle
import io.github.linnnnnn42.tagtunesa.data.ThemeColorSource
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import io.github.linnnnnn42.tagtunesa.ui.components.LocateRequest
import io.github.linnnnnn42.tagtunesa.ui.components.nameRes
import io.github.linnnnnn42.tagtunesa.data.LocateFallback
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.ui.components.LyricoError
import io.github.linnnnnn42.tagtunesa.ui.components.SongTagsSheet
import io.github.linnnnnn42.tagtunesa.ui.components.tagChipSections
import io.github.linnnnnn42.tagtunesa.ui.components.rememberLyricoEditor
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import io.github.linnnnnn42.tagtunesa.ui.player.FullPlayer
import io.github.linnnnnn42.tagtunesa.ui.player.FullPlayerActions
import io.github.linnnnnn42.tagtunesa.ui.player.LyricsStyle
import io.github.linnnnnn42.tagtunesa.ui.player.MiniPlayer
import io.github.linnnnnn42.tagtunesa.ui.player.miniLyricText
import io.github.linnnnnn42.tagtunesa.ui.player.PlayerViewModel
import io.github.linnnnnn42.tagtunesa.ui.player.animatedPlayerPalette
import io.github.linnnnnn42.tagtunesa.ui.player.currentLyricLine
import io.github.linnnnnn42.tagtunesa.ui.player.currentSyncedLine
import io.github.linnnnnn42.tagtunesa.ui.player.miniLineSweep
import io.github.linnnnnn42.tagtunesa.ui.screens.AiAssistantScreen
import io.github.linnnnnn42.tagtunesa.ui.screens.AiSettingsActions
import io.github.linnnnnn42.tagtunesa.ui.screens.BackupPage
import io.github.linnnnnn42.tagtunesa.ui.screens.DuplicatesPage
import io.github.linnnnnn42.tagtunesa.ui.screens.duplicatesSummary
import io.github.linnnnnn42.tagtunesa.data.library.MoveOutcome
import io.github.linnnnnn42.tagtunesa.data.library.MoveResult
import io.github.linnnnnn42.tagtunesa.data.library.ScanState
import io.github.linnnnnn42.tagtunesa.ui.screens.StartupSplash
import io.github.linnnnnn42.tagtunesa.ui.screens.PermissionScreen
import io.github.linnnnnn42.tagtunesa.ui.screens.SettingsScreen
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import kotlinx.coroutines.delay
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import io.github.linnnnnn42.tagtunesa.ui.screens.MixSuggestActions
import io.github.linnnnnn42.tagtunesa.ui.screens.MixSuggestSheet
import io.github.linnnnnn42.tagtunesa.ui.screens.MoveProblemsDialog
import io.github.linnnnnn42.tagtunesa.ui.screens.hasProblems
import io.github.linnnnnn42.tagtunesa.ui.screens.moveOutcomeText
import io.github.linnnnnn42.tagtunesa.ui.screens.PlayingScreen
import io.github.linnnnnn42.tagtunesa.ui.screens.PresetDetailActions
import io.github.linnnnnn42.tagtunesa.ui.screens.PresetDetailScreen
import io.github.linnnnnn42.tagtunesa.ui.screens.PresetsScreen
import io.github.linnnnnn42.tagtunesa.data.PresetResult
import io.github.linnnnnn42.tagtunesa.ui.screens.SearchRequest
import io.github.linnnnnn42.tagtunesa.ui.screens.SongsScreen
import io.github.linnnnnn42.tagtunesa.ui.screens.TagsScreen
import io.github.linnnnnn42.tagtunesa.ui.screens.ZenActions
import io.github.linnnnnn42.tagtunesa.ui.screens.ZenScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

private enum class Tab(val label: Int, val icon: ImageVector) {
    Presets(R.string.tab_presets, Icons.Rounded.Layers),
    Playing(R.string.tab_playing, Icons.AutoMirrored.Rounded.QueueMusic),
    Tags(R.string.tab_tags, Icons.Rounded.Sell),
    Songs(R.string.tab_songs, Icons.Rounded.LibraryMusic),
}

/** Space reserved at the bottom of lists for the floating mini player. */
private val MiniPlayerSpace = 92.dp

private val audioPermission =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

@Composable
fun AppRoot(container: AppContainer, openPlayerRequests: Flow<Unit>, openZenRequests: Flow<Unit>) {
    val context = LocalContext.current
    val libraryVm: LibraryViewModel = viewModel { LibraryViewModel(container) }
    val startup by libraryVm.startup.collectAsStateWithLifecycle()

    fun hasPermission() =
        ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        libraryVm.onPermissionResult(it)
    }
    LaunchedEffect(Unit) {
        if (hasPermission()) libraryVm.onPermissionResult(true) else permissionLauncher.launch(audioPermission)
    }
    // Coming back from the system settings after granting the permission there.
    LifecycleResumeEffect(startup) {
        if (startup == StartupState.NeedsPermission && hasPermission()) libraryVm.onPermissionResult(true)
        onPauseOrDispose { }
    }

    Box(Modifier.fillMaxSize()) {
        when (startup) {
            StartupState.Ready -> MainScaffold(container, libraryVm, openPlayerRequests, openZenRequests)
            StartupState.NeedsPermission -> PermissionScreen(onRequest = { permissionLauncher.launch(audioPermission) })
            else -> Unit
        }
        // Over the app for at least a second, while the main screen behind it settles, then a quick
        // fade. Once per launch: not again when the activity is recreated.
        var splashTimeUp by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (!splashTimeUp) {
                delay(1_000)
                splashTimeUp = true
            }
        }
        AnimatedVisibility(
            visible = startup == StartupState.Checking || !splashTimeUp,
            enter = EnterTransition.None,
            exit = fadeOut(tween(250)),
        ) {
            StartupSplash()
        }
    }
}

/**
 * The app in its theme color: a preset, the playing song's cover or the wallpaper (see
 * [ThemeColorSource]). Changes glide from one scheme to the next.
 */
@Composable
private fun MainScaffold(
    container: AppContainer,
    libraryVm: LibraryViewModel,
    openPlayerRequests: Flow<Unit>,
    openZenRequests: Flow<Unit>,
) {
    val playerVm: PlayerViewModel = viewModel { PlayerViewModel(container, libraryVm.songsById) }
    val settings by libraryVm.settings.collectAsStateWithLifecycle()
    val songColors by playerVm.themeColors.collectAsStateWithLifecycle()
    // Light or dark was decided by the theme around us (the app's own, with the user's mode).
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val context = LocalContext.current
    val source = settings.themeColorSource
    val preset = settings.themePreset
    val style = settings.songThemeStyle
    val scheme = remember(source, preset, style, songColors, dark) {
        val song = if (source == ThemeColorSource.Song) {
            ThemeSeed.songTheme(songColors, matchPlayer = style == SongThemeStyle.Player)?.colorScheme(dark)
        } else {
            null
        }
        when {
            source == ThemeColorSource.Wallpaper && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            song != null -> song
            else -> seededColorScheme(preset.seed.toInt(), dark)
        }
    }
    MaterialTheme(colorScheme = animateColorScheme(scheme), typography = MaterialTheme.typography) {
        MainScaffoldContent(container, libraryVm, openPlayerRequests, openZenRequests)
    }
}

@Composable
private fun MainScaffoldContent(
    container: AppContainer,
    libraryVm: LibraryViewModel,
    openPlayerRequests: Flow<Unit>,
    openZenRequests: Flow<Unit>,
) {
    val resources = LocalResources.current
    val tagsVm: TagsViewModel = viewModel { TagsViewModel(container, libraryVm.songs) }
    val playingVm: PlayingViewModel = viewModel { PlayingViewModel(container, libraryVm.songs) }
    val songsVm: SongsViewModel = viewModel { SongsViewModel(container, libraryVm.songs) }
    val playerVm: PlayerViewModel = viewModel { PlayerViewModel(container, libraryVm.songsById) }
    val aiVm: AiViewModel = viewModel { AiViewModel(container, libraryVm.songs) }
    val presetsVm: PresetsViewModel = viewModel { PresetsViewModel(container, libraryVm.songs) }
    val mixSuggestVm: MixSuggestViewModel = viewModel { MixSuggestViewModel(container, libraryVm.songs) }
    val zenVm: ZenViewModel = viewModel { ZenViewModel(container) }
    val duplicatesVm: DuplicatesViewModel = viewModel { DuplicatesViewModel(container) }
    val moveVm: MoveViewModel = viewModel { MoveViewModel(container, libraryVm.songs) }
    val zenState by zenVm.state.collectAsStateWithLifecycle()

    val songs by libraryVm.songs.collectAsStateWithLifecycle()
    val settings by libraryVm.settings.collectAsStateWithLifecycle()
    val scanState by libraryVm.scanState.collectAsStateWithLifecycle()
    val tags by tagsVm.orderedTags.collectAsStateWithLifecycle()
    val tagGraph by tagsVm.graph.collectAsStateWithLifecycle()
    // Group tags only organize sub-tags; they can't be attached to songs.
    // Plain tags to put on songs, under the groups they belong to.
    val tagSections = remember(tags, tagGraph) { tagChipSections(tags, tagGraph) }
    val playback by playerVm.playback.collectAsStateWithLifecycle()
    val currentSong by playerVm.currentSong.collectAsStateWithLifecycle()
    val lyrics by playerVm.lyrics.collectAsStateWithLifecycle()
    val coverColors by playerVm.colors.collectAsStateWithLifecycle()
    val currentTagIds by playerVm.currentTagIds.collectAsStateWithLifecycle()
    val playQueue by playerVm.queue.collectAsStateWithLifecycle()
    val playingSuggestion by aiVm.playingSuggestion.collectAsStateWithLifecycle()
    val presets by presetsVm.presets.collectAsStateWithLifecycle()
    val mixTags by playingVm.filterTags.collectAsStateWithLifecycle()
    // The Mix tab's whole filter, the app's own tags included.
    val mixStates by playingVm.states.collectAsStateWithLifecycle()
    // The preset the Mix tab's filter is, if any.
    val mixPreset = remember(mixStates, presets) { presetsVm.matching(mixStates) }

    var tab by rememberSaveable { mutableStateOf(Tab.Presets) }
    // The preset whose page is open over the Presets tab; [openPresetEdit] opens its tags too.
    var openPresetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var openPresetEdit by rememberSaveable { mutableStateOf(false) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var aiOpen by rememberSaveable { mutableStateOf(false) }
    var zenOpen by rememberSaveable { mutableStateOf(false) }
    // Song the AI helper was opened for, from its tag sheet.
    var aiSong by remember { mutableStateOf<Song?>(null) }
    // Tag the AI helper was opened for, to find songs for it.
    var aiTag by remember { mutableStateOf<Long?>(null) }
    var editingSong by remember { mutableStateOf<Song?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val tabStates = rememberSaveableStateHolder()
    val palette = animatedPlayerPalette(coverColors, MaterialTheme.colorScheme.surfaceContainerHighest)

    LaunchedEffect(Unit) { openPlayerRequests.collect { playerOpen = true } }
    // The full player is drawn over the Zen page, so it steps aside for the Zen notification.
    LaunchedEffect(Unit) {
        openZenRequests.collect {
            zenOpen = true
            playerOpen = false
        }
    }
    LaunchedEffect(Unit) {
        zenVm.interrupted.first { it }
        zenVm.interruptedShown()
        snackbar.showSnackbar(resources.getString(R.string.zen_interrupted), duration = SnackbarDuration.Long)
    }
    // Back on a secondary tab returns to the first one, the Presets, before leaving the app.
    BackHandler(enabled = tab != Tab.Presets && !playerOpen && !settingsOpen && !aiOpen && !zenOpen) { tab = Tab.Presets }

    // Status bar icons: follow the cover color while the full player is open (it is drawn over every
    // other page), the theme otherwise.
    val view = LocalView.current
    val lightTheme = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val lightStatusBar = if (playerOpen) palette.background.luminance() > 0.5f else lightTheme
    SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = lightStatusBar
        }
    }
    LaunchedEffect(Unit) {
        libraryVm.events.collect { event ->
            val message = when (event) {
                is LibraryEvent.Updated -> resources.getString(
                    R.string.library_updated, event.result.added, event.result.changed, event.result.removed,
                )

                LibraryEvent.LoadFailed -> resources.getString(R.string.library_load_failed)
            }
            snackbar.showSnackbar(message)
        }
    }
    LaunchedEffect(Unit) {
        presetsVm.events.collect { event ->
            when (event) {
                is PresetEvent.Deleted -> {
                    val result = snackbar.showSnackbar(
                        resources.getString(R.string.presets_deleted, event.deleted.name),
                        actionLabel = resources.getString(R.string.alert_undo),
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) presetsVm.restore(event.deleted)
                }

                is PresetEvent.RestoreFailed ->
                    snackbar.showSnackbar(resources.getString(R.string.presets_restore_failed, event.name))
            }
        }
    }
    LaunchedEffect(Unit) {
        // Tagging by folder: its undo stays on offer after leaving the Tags tab.
        tagsVm.songsTagged.collect { event ->
            val count = event.songIds.size
            launch {
                val result = snackbar.showSnackbar(
                    resources.getQuantityString(
                        if (event.attached) R.plurals.folder_tag_added else R.plurals.folder_tag_removed,
                        count,
                        count,
                        event.tagName,
                    ),
                    actionLabel = resources.getString(R.string.alert_undo),
                    duration = SnackbarDuration.Long,
                    withDismissAction = true,
                )
                if (result == SnackbarResult.ActionPerformed) tagsVm.undoSongsTagged(event)
            }
        }
    }
    // Moving a tag's songs, whose undo may be asked for from the snackbar too: the system's dialogs
    // come up from here, not from the sheet.
    val moveRequests = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        moveVm.onAnswer(it.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(Unit) {
        moveVm.requests.collect { moveRequests.launch(IntentSenderRequest.Builder(it).build()) }
    }
    var moveProblems by remember { mutableStateOf<MoveOutcome?>(null) }
    LaunchedEffect(Unit) {
        // The sheet, or the whole screen, was closed before the move was done.
        moveVm.missedResults.collect { result ->
            val outcome = (result as? MoveResult.Done)?.outcome
            if (outcome != null && outcome.hasProblems) {
                // Seen once the dialog is closed: until then, a new screen shows it again.
                moveProblems = outcome
                return@collect
            }
            moveVm.onResultSeen()
            launch {
                val action = snackbar.showSnackbar(
                    outcome?.let { moveOutcomeText(resources, it) } ?: resources.getString(R.string.move_error),
                    // Not after a move that did nothing: it would undo the one before.
                    actionLabel = resources.getString(R.string.alert_undo).takeIf { outcome != null && !outcome.undo && outcome.moved > 0 },
                    duration = SnackbarDuration.Long,
                    withDismissAction = true,
                )
                if (action == SnackbarResult.ActionPerformed) moveVm.undo()
            }
        }
    }
    moveProblems?.let { outcome ->
        MoveProblemsDialog(
            outcome,
            onDismiss = {
                moveProblems = null
                moveVm.onResultSeen()
            },
        )
    }
    LaunchedEffect(Unit) {
        playerVm.skipped.collect { title ->
            snackbar.showSnackbar(resources.getString(R.string.player_skip_unplayable, title))
        }
    }

    val scope = rememberCoroutineScope()

    // Long press on the floating player: bring the playing song into view in a list.
    var playingLocate by remember { mutableStateOf<LocateRequest?>(null) }
    var songsLocate by remember { mutableStateOf<LocateRequest?>(null) }
    // From the player (a tap on an artist, words picked from the lyrics): the songs found, in the Songs tab.
    var searchRequest by remember { mutableStateOf<SearchRequest?>(null) }
    fun searchSongs(query: String, field: SearchField) {
        songsVm.search(query, field)
        searchRequest = SearchRequest(query, field)
        playerOpen = false
        tab = Tab.Songs
    }
    fun locateInSongs(songId: Long) {
        if (songs.none { it.id == songId }) {
            scope.launch { snackbar.showSnackbar(resources.getString(R.string.locate_not_in_library)) }
            return
        }
        // A search that hides the song is cleared: the long press asked for this very song.
        if (songsVm.results.value.none { it.id == songId }) songsVm.setQuery("")
        tab = Tab.Songs
        songsLocate = LocateRequest(songId)
    }
    fun locatePlaying() {
        val songId = playback.currentSongId ?: return
        when {
            // Already on the Songs tab: find it right there.
            tab == Tab.Songs -> locateInSongs(songId)
            playingVm.playlist.value.any { it.id == songId } -> {
                tab = Tab.Playing
                playingLocate = LocateRequest(songId)
            }
            settings.locateFallback == LocateFallback.Songs -> locateInSongs(songId)
            else -> scope.launch {
                val result = snackbar.showSnackbar(
                    resources.getString(R.string.locate_not_in_playing),
                    actionLabel = resources.getString(R.string.locate_in_songs),
                    duration = SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) locateInSongs(songId)
            }
        }
    }

    val lyrico = rememberLyricoEditor(
        onEdited = { songId ->
            libraryVm.refreshSong(songId) { song ->
                scope.launch { snackbar.showSnackbar(resources.getString(R.string.lyrico_updated, song.title)) }
            }
        },
        onError = { error ->
            val message = when (error) {
                LyricoError.NotInstalled -> R.string.lyrico_not_installed
                LyricoError.WriteDenied -> R.string.lyrico_write_denied
                LyricoError.Failed -> R.string.lyrico_failed
            }
            scope.launch { snackbar.showSnackbar(resources.getString(message)) }
        },
    )
    val onEditInLyrico: ((Song) -> Unit)? = if (lyrico.available) lyrico::edit else null

    val onPlay: (List<Song>, Int) -> Unit = { list, index -> playerVm.playQueue(list, index) }
    val onEditTags: (Song) -> Unit = { editingSong = it }
    fun openPreset(id: Long, editRule: Boolean) {
        openPresetId = id
        openPresetEdit = editRule
        tab = Tab.Presets
    }
    // Saves the Mix tab's filter as a preset, with a way to go and see it.
    fun saveMixAsPreset(name: String, onResult: (PresetResult) -> Unit) {
        presetsVm.create(name, mixStates) { result ->
            onResult(result)
            if (result is PresetResult.Created) {
                scope.launch {
                    val action = snackbar.showSnackbar(
                        resources.getString(R.string.presets_saved, name.trim()),
                        actionLabel = resources.getString(R.string.presets_view),
                        duration = SnackbarDuration.Short,
                    )
                    if (action == SnackbarResult.ActionPerformed) openPreset(result.id, editRule = false)
                }
            }
        }
    }
    // Sets the Mix tab's filter to [states]; the combination it replaced can come back.
    // With [play], its songs start playing from the first, as a tap on it in the tab would; the
    // undo brings back the combination only, not what was playing.
    fun replaceMix(states: Map<Long, TagFilterState>, message: String, play: Boolean = false) {
        tab = Tab.Playing
        playingVm.apply(states) { previous, playlist ->
            if (play && playlist.isNotEmpty()) playerVm.playQueue(playlist, 0)
            if (previous.isEmpty() || previous == states) return@apply
            scope.launch {
                val result = snackbar.showSnackbar(
                    message,
                    actionLabel = resources.getString(R.string.alert_undo),
                    duration = SnackbarDuration.Long,
                    withDismissAction = true,
                )
                if (result == SnackbarResult.ActionPerformed) playingVm.restoreFilters(previous)
            }
        }
    }
    // From a tag's panel, or a tap on one of the app's own tags: the Mix tab with this tag alone.
    fun viewTagInMix(tagId: Long) {
        val name = AppTag.of(tagId)?.let { resources.getString(it.nameRes) }
            ?: tags.firstOrNull { it.id == tagId }?.name
            ?: return
        replaceMix(mapOf(tagId to TagFilterState.Include), resources.getString(R.string.tag_view_songs_replaced, name))
    }
    val mixSuggestActions = remember(presetsVm, presets) {
        MixSuggestActions(
            onListen = { name, rule -> replaceMix(rule, resources.getString(R.string.mix_suggest_replaced, name), play = true) },
            // The sheet shows the combination as saved; a snackbar would be hidden behind it.
            onSave = { name, rule, onResult -> presetsVm.create(name, rule, onResult) },
            savedAs = { rule -> presetsVm.matching(rule)?.name },
            onOpenSettings = { settingsOpen = true },
        )
    }
    // Kept through the page's exit animation, after its preset is gone from the list.
    val openPresetCard = presets.firstOrNull { it.id == openPresetId }
    var lastPresetCard by remember { mutableStateOf<PresetCard?>(null) }
    SideEffect { if (openPresetCard != null) lastPresetCard = openPresetCard }

    // The pages under the full player handle Back through their own dispatcher, switched off while the
    // player shows over them: Back then reaches the player first, however late a page joined. The
    // player itself stays on the activity's dispatcher.
    val underPlayerBack = rememberNavigationEventDispatcherOwner(enabled = !playerOpen)
    // Likewise the pages under Zen mode, which is always composed: any page under it joined later.
    val underZenBack = rememberNavigationEventDispatcherOwner(enabled = !zenOpen, parent = underPlayerBack)

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides underZenBack) {
            Scaffold(
                contentWindowInsets = WindowInsets(0),
                bottomBar = {
                    NavigationBar(tonalElevation = 0.dp, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Tab.entries.forEach { item ->
                            NavigationBarItem(
                                selected = tab == item,
                                onClick = { tab = item },
                                icon = { Icon(item.icon, contentDescription = null) },
                                label = { Text(stringResource(item.label), fontWeight = FontWeight.Bold) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                ),
                            )
                        }
                    }
                },
            ) { padding ->
                Box(
                    Modifier
                        .padding(padding)
                        .fillMaxSize(),
                ) {
                    tabStates.SaveableStateProvider(tab) {
                        when (tab) {
                            Tab.Presets -> PresetsScreen(
                                viewModel = presetsVm,
                                view = settings.presetView,
                                bottomInset = MiniPlayerSpace,
                                onView = libraryVm::setPresetView,
                                onOpen = ::openPreset,
                                onPlay = playerVm::playAll,
                                zenRunning = zenState != null,
                                onZen = { zenOpen = true },
                            )

                            Tab.Playing -> PlayingScreen(
                                viewModel = playingVm,
                                currentSongId = playback.currentSongId,
                                isPlaying = playback.isPlaying,
                                bottomInset = MiniPlayerSpace,
                                onPlay = onPlay,
                                onEditTags = onEditTags,
                                locate = playingLocate,
                                onLocated = { playingLocate = null },
                                presetName = mixPreset?.name,
                                onSavePreset = ::saveMixAsPreset,
                                suggestSheet = { onDismiss ->
                                    MixSuggestSheet(mixSuggestVm, mixSuggestActions, onDismiss)
                                },
                            )

                            Tab.Tags -> TagsScreen(
                                tagsVm,
                                moveVm,
                                snackbar,
                                bottomInset = MiniPlayerSpace,
                                onOpenAi = {
                                    aiSong = null
                                    aiTag = null
                                    aiOpen = true
                                },
                                onFindSongs = { tagId ->
                                    aiSong = null
                                    aiTag = tagId
                                    aiOpen = true
                                },
                                onViewSongs = ::viewTagInMix,
                            )

                            Tab.Songs -> SongsScreen(
                                viewModel = songsVm,
                                totalSongs = songs.size,
                                settings = settings,
                                scanState = scanState,
                                currentSongId = playback.currentSongId,
                                isPlaying = playback.isPlaying,
                                bottomInset = MiniPlayerSpace,
                                onPlay = onPlay,
                                onEditTags = onEditTags,
                                onSortOrder = libraryVm::setSortOrder,
                                onOpenSettings = { settingsOpen = true },
                                locate = songsLocate,
                                onLocated = { songsLocate = null },
                                searchRequest = searchRequest,
                                onSearchShown = { searchRequest = null },
                                reshuffled = libraryVm.reshuffled,
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = tab == Tab.Presets && openPresetId != null && openPresetCard != null,
                        enter = slideInHorizontally { it } + fadeIn(),
                        exit = slideOutHorizontally { it } + fadeOut(),
                    ) {
                        val preset = openPresetCard ?: lastPresetCard
                        if (preset != null) {
                            PresetDetailScreen(
                                preset = preset,
                                tags = mixTags,
                                currentSongId = playback.currentSongId,
                                isPlaying = playback.isPlaying,
                                bottomInset = MiniPlayerSpace,
                                editRule = openPresetEdit,
                                actions = remember(preset.id) {
                                    PresetDetailActions(
                                        onBack = { openPresetId = null },
                                        onPlay = { list, index -> if (list.isNotEmpty()) playerVm.playQueue(list, index) },
                                        onPlayAll = playerVm::playAll,
                                        onEditTags = { editingSong = it },
                                        onCycle = { presetsVm.cycle(preset.id, it) },
                                        onLongPress = { presetsVm.longPress(preset.id, it) },
                                        onClearRule = { presetsVm.clearRule(preset.id) },
                                        onPinned = { presetsVm.setPinned(preset.id, it) },
                                        onRename = { name, onResult -> presetsVm.rename(preset.id, name, onResult) },
                                        onDelete = {
                                            openPresetId = null
                                            presetsVm.delete(preset.id)
                                        },
                                    )
                                },
                            )
                        }
                    }

                    SnackbarHost(
                        hostState = snackbar,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = MiniPlayerSpace),
                    )

                    MiniPlayer(
                        song = currentSong,
                        playback = playback,
                        lyricLine = miniLyricText(currentLyricLine(lyrics, playback.positionMs), settings.miniLyricsMode),
                        lyricSweep = currentSyncedLine(lyrics, playback.positionMs)
                            ?.takeIf { settings.miniLyricsWordByWord }
                            .let { line -> remember(line, settings.miniLyricsMode) { miniLineSweep(line, settings.miniLyricsMode) } },
                        // Covered by the full player and the full-screen pages.
                        shown = !playerOpen && !settingsOpen && !aiOpen && !zenOpen,
                        palette = palette,
                        onOpen = { playerOpen = true },
                        onLocate = ::locatePlaying,
                        onPlayPause = playerVm::togglePlayPause,
                        onNext = playerVm::next,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        zen = zenState,
                        onOpenZen = { zenOpen = true },
                    )
                }
            }

            AnimatedVisibility(
                visible = aiOpen,
                enter = slideInHorizontally { it } + fadeIn(),
                exit = slideOutHorizontally { it } + fadeOut(),
            ) {
                AiAssistantScreen(
                    viewModel = aiVm,
                    initialSong = aiSong,
                    initialTag = aiTag,
                    currentSong = currentSong,
                    onBack = { aiOpen = false },
                    onOpenSettings = { settingsOpen = true },
                )
            }

            AnimatedVisibility(
                visible = settingsOpen,
                enter = slideInHorizontally { it } + fadeIn(),
                exit = slideOutHorizontally { it } + fadeOut(),
            ) {
                SettingsScreen(
                    settings = settings,
                    songCount = songs.size,
                    scanState = scanState,
                    onBack = { settingsOpen = false },
                    // Collected only while the settings are open: the tree goes through every song.
                    folderTree = libraryVm.folderTree.collectAsStateWithLifecycle().value,
                    onLibraryScope = libraryVm::setLibraryScope,
                    onLibraryFolders = libraryVm::setLibraryFolders,
                    onRescan = libraryVm::rescan,
                    onThemeMode = libraryVm::setThemeMode,
                    onThemeColorSource = libraryVm::setThemeColorSource,
                    onThemePreset = libraryVm::setThemePreset,
                    onSongThemeStyle = libraryVm::setSongThemeStyle,
                    onMiniLyricsMode = libraryVm::setMiniLyricsMode,
                    onMiniLyricsWordByWord = libraryVm::setMiniLyricsWordByWord,
                    onLyricsWordByWord = libraryVm::setLyricsWordByWord,
                    onLineLyricsWordByWord = libraryVm::setLineLyricsWordByWord,
                    onLyricsPronunciation = libraryVm::setLyricsPronunciation,
                    onStatusBarLyrics = libraryVm::setStatusBarLyrics,
                    onRoundedNotificationIcons = libraryVm::setRoundedNotificationIcons,
                    onResetSettings = libraryVm::resetSettings,
                    onLocateFallback = libraryVm::setLocateFallback,
                    onPresetView = libraryVm::setPresetView,
                    aiActions = remember(aiVm) {
                        AiSettingsActions(
                            onApiKey = { aiVm.setApiKey(it) },
                            onModel = { aiVm.setModel(it) },
                            onSpeed = { task, speed -> aiVm.setSpeed(task, speed) },
                            onTagiStyle = { aiVm.setTagiStyle(it) },
                            onAutoSuggest = { aiVm.setAutoSuggest(it) },
                            onAutoSuggestUntaggedOnly = { aiVm.setAutoSuggestUntaggedOnly(it) },
                            onToggleSongField = { aiVm.toggleSongField(it) },
                            onToggleLibraryField = { aiVm.toggleLibraryField(it) },
                            onToggleHiddenField = { aiVm.toggleHiddenField(it) },
                            onSavePrompt = { id, texts -> aiVm.savePrompt(id, texts) },
                            onRestorePrompt = { aiVm.restorePrompt(it) },
                            onRestoreAllPrompts = { aiVm.restoreAllPrompts() },
                            onImportPrompts = { aiVm.importPrompts(it) },
                            onMixCount = { aiVm.setMixCount(it) },
                        )
                    },
                    // Looked for only while the settings are open, like the folder tree.
                    duplicatesSummary = duplicatesSummary(duplicatesVm.state.collectAsStateWithLifecycle().value),
                    duplicatesPage = {
                        DuplicatesPage(
                            viewModel = duplicatesVm,
                            currentSongId = playback.currentSongId,
                            isPlaying = playback.isPlaying,
                            scanning = scanState is ScanState.Scanning,
                            onPlay = playerVm::playQueue,
                            onPlayPause = playerVm::togglePlayPause,
                        )
                    },
                    backupPage = {
                        BackupPage(
                            state = container.backups.state.collectAsStateWithLifecycle().value,
                            waitingSongs = remember { container.database.backupDao().observeWaitingCount() }
                                .collectAsStateWithLifecycle(null).value,
                            scanning = scanState is ScanState.Scanning,
                            backups = container.backups,
                        )
                    },
                )
            }

            // Under the full player: the song notification opens the player over a running Zen page,
            // and Back returns to it.
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides underPlayerBack) {
                ZenScreen(
                    open = zenOpen,
                    flow = zenVm.flow.collectAsStateWithLifecycle().value,
                    totalMs = zenVm.totalMs.collectAsStateWithLifecycle().value,
                    state = zenState,
                    display = zenVm.display.collectAsStateWithLifecycle().value,
                    presets = presets,
                    song = currentSong,
                    isPlaying = playback.isPlaying,
                    covered = playerOpen,
                    actions = remember(zenVm) {
                        ZenActions(
                            onClose = { zenOpen = false },
                            onUpdate = zenVm::update,
                            onStart = { zenVm.start(presetsVm.presets.value) },
                            onPause = zenVm::pause,
                            onResume = zenVm::resume,
                            onSkip = zenVm::skip,
                            onEnd = zenVm::end,
                            onMusic = { phase, preset -> zenVm.changeMusic(phase, preset, presetsVm.presets.value) },
                            onStyle = zenVm::setStyle,
                            onClock = zenVm::setClock,
                            onChart = zenVm::setChart,
                            onKeepScreenOn = zenVm::setKeepScreenOn,
                        )
                    },
                )
            }
        }

        FullPlayer(
            visible = playerOpen,
            song = currentSong,
            playback = playback,
            lyrics = lyrics,
            lyricsStyle = LyricsStyle(
                wordByWord = settings.lyricsWordByWord,
                pronunciation = settings.lyricsPronunciation,
                lineWordByWord = settings.lineLyricsWordByWord,
            ),
            palette = palette,
            tagSections = tagSections,
            attachedTagIds = currentTagIds,
            inheritedTagIds = remember(tagGraph, currentTagIds) { tagGraph.inheritedTagIds(currentTagIds) },
            queue = playQueue,
            // Without a key there is nothing the AI can do, so the player stays as it was.
            ai = currentSong?.takeIf { settings.ai.apiKey.isNotBlank() }?.let { song ->
                PlayerAi(
                    state = if (playingSuggestion.songId == song.id) playingSuggestion.state else SongSuggestion.None,
                    onAsk = { aiVm.suggestForPlaying(song.id) },
                    onAccept = { aiVm.acceptSuggested(song.id, it) },
                )
            },
            actions = remember(playerVm, lyrico.available) {
                FullPlayerActions(
                    onDismiss = { playerOpen = false },
                    onPlayPause = playerVm::togglePlayPause,
                    onPrevious = playerVm::previous,
                    onNext = playerVm::next,
                    onSeek = playerVm::seekTo,
                    onCycleRepeat = playerVm::cycleRepeatMode,
                    onToggleShuffle = playerVm::toggleShuffle,
                    onToggleTag = playerVm::toggleTagOnCurrentSong,
                    onCreateTag = { songId, name, onResult -> tagsVm.addTag(name, songId = songId, onResult = onResult) },
                    onEditInLyrico = onEditInLyrico,
                    onPlayAt = playerVm::playAt,
                    onArtist = { searchSongs(SongSearch.quoted(it), SearchField.Artist) },
                    onSearchLyrics = { searchSongs(it, SearchField.Lyrics) },
                )
            },
        )
    }

    editingSong?.let { song ->
        val attached by remember(song.id) { tagsVm.tagIdsOfSong(song.id) }
            .collectAsStateWithLifecycle(initialValue = emptySet())
        SongTagsSheet(
            song = song,
            sections = tagSections,
            attachedIds = attached,
            inheritedIds = remember(tagGraph, attached) { tagGraph.inheritedTagIds(attached) },
            onToggle = { tagId, attach -> tagsVm.setTagOnSong(song.id, tagId, attach) },
            onCreateTag = { name, onResult -> tagsVm.addTag(name, songId = song.id, onResult = onResult) },
            onDismiss = { editingSong = null },
            onAiSuggest = {
                editingSong = null
                aiSong = song
                aiTag = null
                aiOpen = true
            },
            onEditInLyrico = onEditInLyrico?.let { edit ->
                {
                    editingSong = null
                    edit(song)
                }
            },
        )
    }
}
