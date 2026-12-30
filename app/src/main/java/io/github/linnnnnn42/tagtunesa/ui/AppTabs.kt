package io.github.linnnnnn42.tagtunesa.ui

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.SearchField
import io.github.linnnnnn42.tagtunesa.domain.SongSearch
import io.github.linnnnnn42.tagtunesa.ui.components.SelectedSongsTagsSheet
import io.github.linnnnnn42.tagtunesa.ui.components.SongSelectionTools
import io.github.linnnnnn42.tagtunesa.ui.components.TagChipSection
import io.github.linnnnnn42.tagtunesa.ui.player.MiniPlayer
import io.github.linnnnnn42.tagtunesa.ui.player.PlayerPalette
import io.github.linnnnnn42.tagtunesa.ui.player.currentLyricLine
import io.github.linnnnnn42.tagtunesa.ui.player.currentSyncedLine
import io.github.linnnnnn42.tagtunesa.ui.player.miniLineSweep
import io.github.linnnnnn42.tagtunesa.ui.player.miniLyricText
import io.github.linnnnnn42.tagtunesa.ui.screens.ArtistsPage
import io.github.linnnnnn42.tagtunesa.ui.screens.MixSuggestActions
import io.github.linnnnnn42.tagtunesa.ui.screens.MixSuggestSheet
import io.github.linnnnnn42.tagtunesa.ui.screens.PlayingScreen
import io.github.linnnnnn42.tagtunesa.ui.screens.PresetDetailActions
import io.github.linnnnnn42.tagtunesa.ui.screens.PresetDetailScreen
import io.github.linnnnnn42.tagtunesa.ui.screens.PresetsScreen
import io.github.linnnnnn42.tagtunesa.ui.screens.SongsScreen
import io.github.linnnnnn42.tagtunesa.ui.screens.TagsScreen

/** Space reserved at the bottom of lists for the floating mini player. */
private val MiniPlayerSpace = 92.dp

/** The tabs with their bar, the pages that open over one of them, the snackbar and the mini player. */
@Composable
internal fun AppTabs(
    vms: AppViewModels,
    nav: AppNavigation,
    jumps: AppJumps,
    snackbar: SnackbarHostState,
    palette: PlayerPalette,
    tagSections: List<TagChipSection>,
) {
    val tabStates = rememberSaveableStateHolder()
    val selectionTools = rememberSelectionTools(vms, tagSections)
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
            TabContent(vms, nav, jumps, snackbar, tabStates, selectionTools)

            OpenPresetPage(vms, nav, selectionTools)
            OpenArtistsPage(vms, nav, jumps)

            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = MiniPlayerSpace),
            )

            AppMiniPlayer(
                vms,
                nav,
                jumps,
                palette,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    }
}

/** What the pages with songs do with those picked there. */
@Composable
private fun rememberSelectionTools(vms: AppViewModels, tagSections: List<TagChipSection>): SongSelectionTools {
    val sections by rememberUpdatedState(tagSections)
    return remember(vms) {
        SongSelectionTools(
            library = vms.library.loadedSongs,
            // Asking the system for its trash came with Android 11.
            onDelete = vms.deleteSong::delete.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.R },
            isDeleteBusy = vms.deleteSong.busy,
            tagsSheet = { songIds, onDone, onDismiss ->
                val counts by remember(songIds) { vms.selectedSongs.tagCounts(songIds) }.collectAsStateWithLifecycle(null)
                SelectedSongsTagsSheet(
                    songCount = songIds.size,
                    counts = counts,
                    sections = sections,
                    onCreateTag = vms.selectedSongs::createTag,
                    onApply = { vms.selectedSongs.changeTags(songIds, it, onDone) },
                    onDismiss = onDismiss,
                )
            },
        )
    }
}

/** The tab that is open. Each keeps its own state, in [tabStates], while another one is. */
@Composable
private fun TabContent(
    vms: AppViewModels,
    nav: AppNavigation,
    jumps: AppJumps,
    snackbar: SnackbarHostState,
    tabStates: SaveableStateHolder,
    selectionTools: SongSelectionTools,
) {
    val songs by vms.library.songs.collectAsStateWithLifecycle()
    val settings by vms.library.settings.collectAsStateWithLifecycle()
    val scanState by vms.library.scanState.collectAsStateWithLifecycle()
    val nowPlaying by vms.nowPlaying()
    val zenState by vms.zen.state.collectAsStateWithLifecycle()
    val presets by vms.presets.presets.collectAsStateWithLifecycle()
    // The Mix tab's whole filter, the app's own tags included.
    val mixStates by vms.playing.states.collectAsStateWithLifecycle()
    // The preset the Mix tab's filter is, if any.
    val mixPreset = remember(mixStates, presets) { vms.presets.matching(mixStates) }
    val mixSuggestActions = remember(vms.presets, presets, jumps) {
        MixSuggestActions(
            onListen = jumps::listenToMix,
            // The sheet shows the combination as saved; a snackbar would be hidden behind it.
            onSave = { name, rule, onResult -> vms.presets.create(name, rule, onResult) },
            savedAs = { rule -> vms.presets.matching(rule)?.name },
            onOpenSettings = { nav.settingsOpen = true },
        )
    }
    val onPlay: (List<Song>, Int) -> Unit = { list, index -> vms.player.playQueue(list, index) }
    val onEditTags: (Song) -> Unit = { nav.editingSong = it }

    tabStates.SaveableStateProvider(nav.tab) {
        when (nav.tab) {
            Tab.Presets -> PresetsScreen(
                viewModel = vms.presets,
                view = settings.presetView,
                bottomInset = MiniPlayerSpace,
                onView = vms.library::setPresetView,
                onOpen = nav::openPreset,
                onPlay = vms.player::playAll,
                zenRunning = zenState != null,
                onZen = { nav.zenOpen = true },
            )

            Tab.Playing -> PlayingScreen(
                viewModel = vms.playing,
                artistsViewModel = vms.artists,
                currentSongId = nowPlaying.songId,
                isPlaying = nowPlaying.isPlaying,
                bottomInset = MiniPlayerSpace,
                onPlay = onPlay,
                onEditTags = onEditTags,
                selectionTools = selectionTools,
                locate = nav.playingLocate,
                onLocated = { nav.playingLocate = null },
                presetName = mixPreset?.name,
                onSavePreset = jumps::saveMixAsPreset,
                suggestSheet = { onDismiss ->
                    MixSuggestSheet(vms.mixSuggest, mixSuggestActions, onDismiss)
                },
            )

            Tab.Tags -> TagsScreen(
                vms.tags,
                vms.move,
                vms.artists,
                snackbar,
                bottomInset = MiniPlayerSpace,
                onOpenAi = { nav.openAi() },
                onFindSongs = { tagId -> nav.openAi(tagId = tagId) },
                onViewSongs = jumps::viewTagInMix,
                onOpenArtists = { nav.artistsOpen = true },
            )

            Tab.Songs -> SongsScreen(
                viewModel = vms.songs,
                totalSongs = songs.size,
                settings = settings,
                scanState = scanState,
                currentSongId = nowPlaying.songId,
                isPlaying = nowPlaying.isPlaying,
                bottomInset = MiniPlayerSpace,
                onPlay = onPlay,
                onEditTags = onEditTags,
                onSortOrder = vms.library::setSortOrder,
                onOpenSettings = { nav.settingsOpen = true },
                locate = nav.songsLocate,
                onLocated = { nav.songsLocate = null },
                searchRequest = nav.searchRequest,
                onSearchShown = { nav.searchRequest = null },
                reshuffled = vms.library.reshuffled,
                selectionTools = selectionTools,
            )
        }
    }
}

/**
 * Keeps what the page of [openId] remembers, the songs picked there and the place in its list, say, while another tab
 * shows: until it is closed (null) or another one opens. The page goes into its `SaveableStateProvider(openId)`.
 */
@Composable
internal fun rememberStatesWhileOpen(openId: Long?): SaveableStateHolder {
    val states = rememberSaveableStateHolder()
    var keptId by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(openId) {
        keptId?.takeIf { it != openId }?.let(states::removeState)
        keptId = openId
    }
    return states
}

/** The page of the preset that is open, over the Presets tab. */
@Composable
private fun OpenPresetPage(vms: AppViewModels, nav: AppNavigation, selectionTools: SongSelectionTools) {
    val presets by vms.presets.presets.collectAsStateWithLifecycle()
    val mixTags by vms.playing.filterTags.collectAsStateWithLifecycle()
    val artists by vms.presets.artists.collectAsStateWithLifecycle()
    val nowPlaying by vms.nowPlaying()
    // Kept through the page's exit animation, after its preset is gone from the list.
    val openPresetCard = presets.firstOrNull { it.id == nav.openPresetId }
    var lastPresetCard by remember { mutableStateOf<PresetCard?>(null) }
    SideEffect { if (openPresetCard != null) lastPresetCard = openPresetCard }
    val states = rememberStatesWhileOpen(nav.openPresetId)

    AnimatedVisibility(
        visible = nav.tab == Tab.Presets && nav.openPresetId != null && openPresetCard != null,
        enter = slideInHorizontally { it } + fadeIn(),
        exit = slideOutHorizontally { it } + fadeOut(),
    ) {
        val preset = openPresetCard ?: lastPresetCard
        if (preset != null) {
            states.SaveableStateProvider(preset.id) {
                PresetDetailScreen(
                    preset = preset,
                    tags = mixTags,
                    artists = artists,
                    artistsViewModel = vms.artists,
                    currentSongId = nowPlaying.songId,
                    isPlaying = nowPlaying.isPlaying,
                    bottomInset = MiniPlayerSpace,
                    editRule = nav.openPresetEdit,
                    selectionTools = selectionTools,
                    actions = remember(preset.id) {
                        PresetDetailActions(
                            onBack = { nav.openPresetId = null },
                            onPlay = { list, index -> if (list.isNotEmpty()) vms.player.playQueue(list, index) },
                            onPlayAll = vms.player::playAll,
                            onEditTags = { nav.editingSong = it },
                            onCycle = { vms.presets.cycle(preset.id, it) },
                            onLongPress = { vms.presets.longPress(preset.id, it) },
                            onMoveArtist = { name, long -> vms.presets.moveArtist(preset.id, name, long) },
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
    }
}

/** The artists' page, over the Tags tab. */
@Composable
private fun OpenArtistsPage(vms: AppViewModels, nav: AppNavigation, jumps: AppJumps) {
    // The search and the place in the list are still there after a look at another tab, until the page is closed.
    val states = rememberSaveableStateHolder()
    AnimatedVisibility(
        visible = nav.tab == Tab.Tags && nav.artistsOpen,
        enter = slideInHorizontally { it } + fadeIn(),
        exit = slideOutHorizontally { it } + fadeOut(),
    ) {
        states.SaveableStateProvider("artists") {
            val mixStates by vms.playing.states.collectAsStateWithLifecycle()
            ArtistsPage(
                viewModel = vms.artists,
                mixStates = mixStates,
                bottomInset = MiniPlayerSpace,
                onBack = {
                    nav.artistsOpen = false
                    states.removeState("artists")
                },
                onViewSongs = { name -> jumps.searchSongs(SongSearch.quotedArtist(name), SearchField.Artist) },
                onAddToMix = jumps::addArtistToMix,
            )
        }
    }
}

/** The floating mini player. It follows the playback's position, so that the tabs needn't. */
@Composable
private fun AppMiniPlayer(
    vms: AppViewModels,
    nav: AppNavigation,
    jumps: AppJumps,
    palette: PlayerPalette,
    modifier: Modifier = Modifier,
) {
    val settings by vms.library.settings.collectAsStateWithLifecycle()
    val currentSong by vms.player.currentSong.collectAsStateWithLifecycle()
    val playback by vms.player.playback.collectAsStateWithLifecycle()
    val lyrics by vms.player.lyrics.collectAsStateWithLifecycle()
    val zenState by vms.zen.state.collectAsStateWithLifecycle()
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
        onLocate = jumps::locatePlaying,
        onPlayPause = vms.player::togglePlayPause,
        onNext = vms.player::next,
        modifier = modifier,
        zen = zenState,
        onOpenZen = { nav.zenOpen = true },
    )
}
