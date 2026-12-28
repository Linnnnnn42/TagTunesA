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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import io.github.linnnnnn42.tagtunesa.ui.theme.seededColorScheme
import io.github.linnnnnn42.tagtunesa.ui.theme.colorScheme
import io.github.linnnnnn42.tagtunesa.domain.SearchField
import io.github.linnnnnn42.tagtunesa.domain.SongSearch
import io.github.linnnnnn42.tagtunesa.domain.ThemeSeed
import io.github.linnnnnn42.tagtunesa.ui.theme.animateColorScheme
import io.github.linnnnnn42.tagtunesa.data.SongThemeStyle
import io.github.linnnnnn42.tagtunesa.data.ThemeColorSource
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.ui.components.SongTagsSheet
import io.github.linnnnnn42.tagtunesa.ui.components.tagChipSections
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import io.github.linnnnnn42.tagtunesa.ui.player.FullPlayer
import io.github.linnnnnn42.tagtunesa.ui.player.FullPlayerActions
import io.github.linnnnnn42.tagtunesa.ui.player.LyricsStyle
import io.github.linnnnnn42.tagtunesa.ui.player.PlayerViewModel
import io.github.linnnnnn42.tagtunesa.ui.player.animatedPlayerPalette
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
import io.github.linnnnnn42.tagtunesa.ui.screens.ZenActions
import io.github.linnnnnn42.tagtunesa.ui.screens.ZenScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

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
    val nav = rememberAppNavigation()
    val snackbar = remember { SnackbarHostState() }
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

    val jumps = rememberAppJumps(vms, nav, snackbar, scope)
    val onEditInLyrico = rememberEditInLyrico(libraryVm, snackbar, scope)

    // The pages under the full player handle Back through their own dispatcher, switched off while the
    // player shows over them: Back then reaches the player first, however late a page joined. The
    // player itself stays on the activity's dispatcher.
    val underPlayerBack = rememberNavigationEventDispatcherOwner(enabled = !nav.playerOpen)
    // Likewise the pages under Zen mode, which is always composed: any page under it joined later.
    val underZenBack = rememberNavigationEventDispatcherOwner(enabled = !nav.zenOpen, parent = underPlayerBack)

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides underZenBack) {
            AppTabs(vms, nav, jumps, snackbar, palette)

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
                    onArtist = { jumps.searchSongs(SongSearch.quoted(it), SearchField.Artist) },
                    onSearchLyrics = { jumps.searchSongs(it, SearchField.Lyrics) },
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
