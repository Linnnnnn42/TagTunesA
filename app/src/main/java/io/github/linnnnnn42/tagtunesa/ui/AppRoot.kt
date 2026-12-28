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
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import io.github.linnnnnn42.tagtunesa.ui.components.SongTagsSheet
import io.github.linnnnnn42.tagtunesa.ui.components.tagChipSections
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
import io.github.linnnnnn42.tagtunesa.ui.screens.PlayingScreen
import io.github.linnnnnn42.tagtunesa.ui.screens.PresetDetailActions
import io.github.linnnnnn42.tagtunesa.ui.screens.PresetDetailScreen
import io.github.linnnnnn42.tagtunesa.ui.screens.PresetsScreen
import io.github.linnnnnn42.tagtunesa.data.PresetResult
import io.github.linnnnnn42.tagtunesa.ui.screens.SongsScreen
import io.github.linnnnnn42.tagtunesa.ui.screens.TagsScreen
import io.github.linnnnnn42.tagtunesa.ui.screens.ZenActions
import io.github.linnnnnn42.tagtunesa.ui.screens.ZenScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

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
    val vms = rememberAppViewModels(container, libraryVm)
    val zenState by vms.zen.state.collectAsStateWithLifecycle()

    val songs by libraryVm.songs.collectAsStateWithLifecycle()
    val settings by libraryVm.settings.collectAsStateWithLifecycle()
    val scanState by libraryVm.scanState.collectAsStateWithLifecycle()
    val tags by vms.tags.orderedTags.collectAsStateWithLifecycle()
    val tagGraph by vms.tags.graph.collectAsStateWithLifecycle()
    // Group tags only organize sub-tags; they can't be attached to songs.
    // Plain tags to put on songs, under the groups they belong to.
    val tagSections = remember(tags, tagGraph) { tagChipSections(tags, tagGraph) }
    val playback by vms.player.playback.collectAsStateWithLifecycle()
    val currentSong by vms.player.currentSong.collectAsStateWithLifecycle()
    val lyrics by vms.player.lyrics.collectAsStateWithLifecycle()
    val coverColors by vms.player.colors.collectAsStateWithLifecycle()
    val currentTagIds by vms.player.currentTagIds.collectAsStateWithLifecycle()
    val playQueue by vms.player.queue.collectAsStateWithLifecycle()
    val playingSuggestion by vms.ai.playingSuggestion.collectAsStateWithLifecycle()
    val presets by vms.presets.presets.collectAsStateWithLifecycle()
    val mixTags by vms.playing.filterTags.collectAsStateWithLifecycle()
    // The Mix tab's whole filter, the app's own tags included.
    val mixStates by vms.playing.states.collectAsStateWithLifecycle()
    // The preset the Mix tab's filter is, if any.
    val mixPreset = remember(mixStates, presets) { vms.presets.matching(mixStates) }

    val nav = rememberAppNavigation()
    val snackbar = remember { SnackbarHostState() }
    val tabStates = rememberSaveableStateHolder()
    val palette = animatedPlayerPalette(coverColors, MaterialTheme.colorScheme.surfaceContainerHighest)

    LaunchedEffect(Unit) { openPlayerRequests.collect { nav.playerOpen = true } }
    LaunchedEffect(Unit) { openZenRequests.collect { nav.openZenFromNotification() } }
    // Back on a secondary tab returns to the first one, the Presets, before leaving the app.
    BackHandler(enabled = nav.tab != Tab.Presets && !nav.tabsCovered) { nav.tab = Tab.Presets }

    // Status bar icons: follow the cover color while the full player is open (it is drawn over every
    // other page), the theme otherwise.
    val view = LocalView.current
    val lightTheme = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val lightStatusBar = if (nav.playerOpen) palette.background.luminance() > 0.5f else lightTheme
    SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = lightStatusBar
        }
    }
    AppEvents(vms, snackbar)

    val scope = rememberCoroutineScope()

    fun searchSongs(query: String, field: SearchField) {
        vms.songs.search(query, field)
        nav.showSearch(query, field)
    }
    fun locateInSongs(songId: Long) {
        if (songs.none { it.id == songId }) {
            scope.launch { snackbar.showSnackbar(resources.getString(R.string.locate_not_in_library)) }
            return
        }
        // A search that hides the song is cleared: the long press asked for this very song.
        if (vms.songs.results.value.none { it.id == songId }) vms.songs.setQuery("")
        nav.locateInSongs(songId)
    }
    fun locatePlaying() {
        val songId = playback.currentSongId ?: return
        when {
            // Already on the Songs tab: find it right there.
            nav.tab == Tab.Songs -> locateInSongs(songId)
            vms.playing.playlist.value.any { it.id == songId } -> nav.locateInPlaying(songId)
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

    val onEditInLyrico = rememberEditInLyrico(libraryVm, snackbar, scope)

    val onPlay: (List<Song>, Int) -> Unit = { list, index -> vms.player.playQueue(list, index) }
    val onEditTags: (Song) -> Unit = { nav.editingSong = it }
    // Saves the Mix tab's filter as a preset, with a way to go and see it.
    fun saveMixAsPreset(name: String, onResult: (PresetResult) -> Unit) {
        vms.presets.create(name, mixStates) { result ->
            onResult(result)
            if (result is PresetResult.Created) {
                scope.launch {
                    val action = snackbar.showSnackbar(
                        resources.getString(R.string.presets_saved, name.trim()),
                        actionLabel = resources.getString(R.string.presets_view),
                        duration = SnackbarDuration.Short,
                    )
                    if (action == SnackbarResult.ActionPerformed) nav.openPreset(result.id, editRule = false)
                }
            }
        }
    }
    // Sets the Mix tab's filter to [states]; the combination it replaced can come back.
    // With [play], its songs start playing from the first, as a tap on it in the tab would; the
    // undo brings back the combination only, not what was playing.
    fun replaceMix(states: Map<Long, TagFilterState>, message: String, play: Boolean = false) {
        nav.tab = Tab.Playing
        vms.playing.apply(states) { previous, playlist ->
            if (play && playlist.isNotEmpty()) vms.player.playQueue(playlist, 0)
            if (previous.isEmpty() || previous == states) return@apply
            scope.launch {
                val result = snackbar.showSnackbar(
                    message,
                    actionLabel = resources.getString(R.string.alert_undo),
                    duration = SnackbarDuration.Long,
                    withDismissAction = true,
                )
                if (result == SnackbarResult.ActionPerformed) vms.playing.restoreFilters(previous)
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
    val mixSuggestActions = remember(vms.presets, presets) {
        MixSuggestActions(
            onListen = { name, rule -> replaceMix(rule, resources.getString(R.string.mix_suggest_replaced, name), play = true) },
            // The sheet shows the combination as saved; a snackbar would be hidden behind it.
            onSave = { name, rule, onResult -> vms.presets.create(name, rule, onResult) },
            savedAs = { rule -> vms.presets.matching(rule)?.name },
            onOpenSettings = { nav.settingsOpen = true },
        )
    }
    // Kept through the page's exit animation, after its preset is gone from the list.
    val openPresetCard = presets.firstOrNull { it.id == nav.openPresetId }
    var lastPresetCard by remember { mutableStateOf<PresetCard?>(null) }
    SideEffect { if (openPresetCard != null) lastPresetCard = openPresetCard }

    // The pages under the full player handle Back through their own dispatcher, switched off while the
    // player shows over them: Back then reaches the player first, however late a page joined. The
    // player itself stays on the activity's dispatcher.
    val underPlayerBack = rememberNavigationEventDispatcherOwner(enabled = !nav.playerOpen)
    // Likewise the pages under Zen mode, which is always composed: any page under it joined later.
    val underZenBack = rememberNavigationEventDispatcherOwner(enabled = !nav.zenOpen, parent = underPlayerBack)

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides underZenBack) {
            Scaffold(
                contentWindowInsets = WindowInsets(0),
                bottomBar = {
                    NavigationBar(tonalElevation = 0.dp, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Tab.entries.forEach { item ->
                            NavigationBarItem(
                                selected = nav.tab == item,
                                onClick = { nav.tab = item },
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
                    tabStates.SaveableStateProvider(nav.tab) {
                        when (nav.tab) {
                            Tab.Presets -> PresetsScreen(
                                viewModel = vms.presets,
                                view = settings.presetView,
                                bottomInset = MiniPlayerSpace,
                                onView = libraryVm::setPresetView,
                                onOpen = nav::openPreset,
                                onPlay = vms.player::playAll,
                                zenRunning = zenState != null,
                                onZen = { nav.zenOpen = true },
                            )

                            Tab.Playing -> PlayingScreen(
                                viewModel = vms.playing,
                                currentSongId = playback.currentSongId,
                                isPlaying = playback.isPlaying,
                                bottomInset = MiniPlayerSpace,
                                onPlay = onPlay,
                                onEditTags = onEditTags,
                                locate = nav.playingLocate,
                                onLocated = { nav.playingLocate = null },
                                presetName = mixPreset?.name,
                                onSavePreset = ::saveMixAsPreset,
                                suggestSheet = { onDismiss ->
                                    MixSuggestSheet(vms.mixSuggest, mixSuggestActions, onDismiss)
                                },
                            )

                            Tab.Tags -> TagsScreen(
                                vms.tags,
                                vms.move,
                                snackbar,
                                bottomInset = MiniPlayerSpace,
                                onOpenAi = { nav.openAi() },
                                onFindSongs = { tagId -> nav.openAi(tagId = tagId) },
                                onViewSongs = ::viewTagInMix,
                            )

                            Tab.Songs -> SongsScreen(
                                viewModel = vms.songs,
                                totalSongs = songs.size,
                                settings = settings,
                                scanState = scanState,
                                currentSongId = playback.currentSongId,
                                isPlaying = playback.isPlaying,
                                bottomInset = MiniPlayerSpace,
                                onPlay = onPlay,
                                onEditTags = onEditTags,
                                onSortOrder = libraryVm::setSortOrder,
                                onOpenSettings = { nav.settingsOpen = true },
                                locate = nav.songsLocate,
                                onLocated = { nav.songsLocate = null },
                                searchRequest = nav.searchRequest,
                                onSearchShown = { nav.searchRequest = null },
                                reshuffled = libraryVm.reshuffled,
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = nav.tab == Tab.Presets && nav.openPresetId != null && openPresetCard != null,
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
                                editRule = nav.openPresetEdit,
                                actions = remember(preset.id) {
                                    PresetDetailActions(
                                        onBack = { nav.openPresetId = null },
                                        onPlay = { list, index -> if (list.isNotEmpty()) vms.player.playQueue(list, index) },
                                        onPlayAll = vms.player::playAll,
                                        onEditTags = { nav.editingSong = it },
                                        onCycle = { vms.presets.cycle(preset.id, it) },
                                        onLongPress = { vms.presets.longPress(preset.id, it) },
                                        onClearRule = { vms.presets.clearRule(preset.id) },
                                        onPinned = { vms.presets.setPinned(preset.id, it) },
                                        onRename = { name, onResult -> vms.presets.rename(preset.id, name, onResult) },
                                        onDelete = {
                                            nav.openPresetId = null
                                            vms.presets.delete(preset.id)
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
                        shown = !nav.tabsCovered,
                        palette = palette,
                        onOpen = { nav.playerOpen = true },
                        onLocate = ::locatePlaying,
                        onPlayPause = vms.player::togglePlayPause,
                        onNext = vms.player::next,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        zen = zenState,
                        onOpenZen = { nav.zenOpen = true },
                    )
                }
            }

            AnimatedVisibility(
                visible = nav.aiOpen,
                enter = slideInHorizontally { it } + fadeIn(),
                exit = slideOutHorizontally { it } + fadeOut(),
            ) {
                AiAssistantScreen(
                    viewModel = vms.ai,
                    initialSong = nav.aiSong,
                    initialTag = nav.aiTag,
                    currentSong = currentSong,
                    onBack = { nav.aiOpen = false },
                    onOpenSettings = { nav.settingsOpen = true },
                )
            }

            AnimatedVisibility(
                visible = nav.settingsOpen,
                enter = slideInHorizontally { it } + fadeIn(),
                exit = slideOutHorizontally { it } + fadeOut(),
            ) {
                SettingsScreen(
                    settings = settings,
                    songCount = songs.size,
                    scanState = scanState,
                    onBack = { nav.settingsOpen = false },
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
                    aiActions = remember(vms.ai) {
                        AiSettingsActions(
                            onApiKey = { vms.ai.setApiKey(it) },
                            onModel = { vms.ai.setModel(it) },
                            onSpeed = { task, speed -> vms.ai.setSpeed(task, speed) },
                            onTagiStyle = { vms.ai.setTagiStyle(it) },
                            onAutoSuggest = { vms.ai.setAutoSuggest(it) },
                            onAutoSuggestUntaggedOnly = { vms.ai.setAutoSuggestUntaggedOnly(it) },
                            onToggleSongField = { vms.ai.toggleSongField(it) },
                            onToggleLibraryField = { vms.ai.toggleLibraryField(it) },
                            onToggleHiddenField = { vms.ai.toggleHiddenField(it) },
                            onSavePrompt = { id, texts -> vms.ai.savePrompt(id, texts) },
                            onRestorePrompt = { vms.ai.restorePrompt(it) },
                            onRestoreAllPrompts = { vms.ai.restoreAllPrompts() },
                            onImportPrompts = { vms.ai.importPrompts(it) },
                            onMixCount = { vms.ai.setMixCount(it) },
                        )
                    },
                    // Looked for only while the settings are open, like the folder tree.
                    duplicatesSummary = duplicatesSummary(vms.duplicates.state.collectAsStateWithLifecycle().value),
                    duplicatesPage = {
                        DuplicatesPage(
                            viewModel = vms.duplicates,
                            currentSongId = playback.currentSongId,
                            isPlaying = playback.isPlaying,
                            scanning = scanState is ScanState.Scanning,
                            onPlay = vms.player::playQueue,
                            onPlayPause = vms.player::togglePlayPause,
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
                    open = nav.zenOpen,
                    flow = vms.zen.flow.collectAsStateWithLifecycle().value,
                    totalMs = vms.zen.totalMs.collectAsStateWithLifecycle().value,
                    state = zenState,
                    display = vms.zen.display.collectAsStateWithLifecycle().value,
                    presets = presets,
                    song = currentSong,
                    isPlaying = playback.isPlaying,
                    covered = nav.playerOpen,
                    actions = remember(vms.zen) {
                        ZenActions(
                            onClose = { nav.zenOpen = false },
                            onUpdate = vms.zen::update,
                            onStart = { vms.zen.start(vms.presets.presets.value) },
                            onPause = vms.zen::pause,
                            onResume = vms.zen::resume,
                            onSkip = vms.zen::skip,
                            onEnd = vms.zen::end,
                            onMusic = { phase, preset -> vms.zen.changeMusic(phase, preset, vms.presets.presets.value) },
                            onStyle = vms.zen::setStyle,
                            onClock = vms.zen::setClock,
                            onChart = vms.zen::setChart,
                            onKeepScreenOn = vms.zen::setKeepScreenOn,
                        )
                    },
                )
            }
        }

        FullPlayer(
            visible = nav.playerOpen,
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
                    onAsk = { vms.ai.suggestForPlaying(song.id) },
                    onAccept = { vms.ai.acceptSuggested(song.id, it) },
                )
            },
            actions = remember(vms.player, onEditInLyrico != null) {
                FullPlayerActions(
                    onDismiss = { nav.playerOpen = false },
                    onPlayPause = vms.player::togglePlayPause,
                    onPrevious = vms.player::previous,
                    onNext = vms.player::next,
                    onSeek = vms.player::seekTo,
                    onCycleRepeat = vms.player::cycleRepeatMode,
                    onToggleShuffle = vms.player::toggleShuffle,
                    onToggleTag = vms.player::toggleTagOnCurrentSong,
                    onCreateTag = { songId, name, onResult -> vms.tags.addTag(name, songId = songId, onResult = onResult) },
                    onEditInLyrico = onEditInLyrico,
                    onPlayAt = vms.player::playAt,
                    onArtist = { searchSongs(SongSearch.quoted(it), SearchField.Artist) },
                    onSearchLyrics = { searchSongs(it, SearchField.Lyrics) },
                )
            },
        )
    }

    nav.editingSong?.let { song ->
        val attached by remember(song.id) { vms.tags.tagIdsOfSong(song.id) }
            .collectAsStateWithLifecycle(initialValue = emptySet())
        SongTagsSheet(
            song = song,
            sections = tagSections,
            attachedIds = attached,
            inheritedIds = remember(tagGraph, attached) { tagGraph.inheritedTagIds(attached) },
            onToggle = { tagId, attach -> vms.tags.setTagOnSong(song.id, tagId, attach) },
            onCreateTag = { name, onResult -> vms.tags.addTag(name, songId = song.id, onResult = onResult) },
            onDismiss = { nav.editingSong = null },
            onAiSuggest = {
                nav.editingSong = null
                nav.openAi(song = song)
            },
            onEditInLyrico = onEditInLyrico?.let { edit ->
                {
                    nav.editingSong = null
                    edit(song)
                }
            },
        )
    }
}
