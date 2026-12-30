package io.github.linnnnnn42.tagtunesa.ui

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.ai.SongSuggestion
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.library.ScanState
import io.github.linnnnnn42.tagtunesa.domain.SearchField
import io.github.linnnnnn42.tagtunesa.domain.SongSearch
import io.github.linnnnnn42.tagtunesa.ui.components.LyricoEditor
import io.github.linnnnnn42.tagtunesa.ui.components.SongTagsSheet
import io.github.linnnnnn42.tagtunesa.ui.components.TagChipSection
import io.github.linnnnnn42.tagtunesa.ui.player.FullPlayer
import io.github.linnnnnn42.tagtunesa.ui.player.FullPlayerActions
import io.github.linnnnnn42.tagtunesa.ui.player.LyricsStyle
import io.github.linnnnnn42.tagtunesa.ui.player.PlayerAi
import io.github.linnnnnn42.tagtunesa.ui.player.PlayerPalette
import io.github.linnnnnn42.tagtunesa.ui.player.PlayerZen
import io.github.linnnnnn42.tagtunesa.ui.player.Upright
import io.github.linnnnnn42.tagtunesa.ui.screens.AiAssistantScreen
import io.github.linnnnnn42.tagtunesa.ui.screens.AiSettingsActions
import io.github.linnnnnn42.tagtunesa.ui.screens.ArtistNamesPage
import io.github.linnnnnn42.tagtunesa.ui.screens.ArtistSplitSheet
import io.github.linnnnnn42.tagtunesa.ui.screens.BackupPage
import io.github.linnnnnn42.tagtunesa.ui.screens.DuplicatesPage
import io.github.linnnnnn42.tagtunesa.ui.screens.MatchListening
import io.github.linnnnnn42.tagtunesa.ui.screens.MatchPage
import io.github.linnnnnn42.tagtunesa.ui.screens.MatchSheet
import io.github.linnnnnn42.tagtunesa.ui.screens.PlaylistPreviewPage
import io.github.linnnnnn42.tagtunesa.ui.screens.PlaylistsPage
import io.github.linnnnnn42.tagtunesa.ui.screens.SettingsScreen
import io.github.linnnnnn42.tagtunesa.ui.screens.ZenActions
import io.github.linnnnnn42.tagtunesa.ui.screens.ZenControls
import io.github.linnnnnn42.tagtunesa.ui.screens.ZenScreen
import io.github.linnnnnn42.tagtunesa.ui.screens.duplicatesSummary
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

// The pages over the tabs. Each reads what it shows itself, and is always composed: what may only be
// read while its page is open goes inside the page's AnimatedVisibility. MainScaffoldContent puts them
// in order, which decides what is drawn over what and which page Back is for.

/** Tagi, for the song or the tag it was opened for. */
@Composable
internal fun TagiPage(vms: AppViewModels, nav: AppNavigation) {
    AnimatedVisibility(
        visible = nav.aiOpen,
        enter = slideInHorizontally { it } + fadeIn(),
        exit = slideOutHorizontally { it } + fadeOut(),
    ) {
        val currentSong by vms.player.currentSong.collectAsStateWithLifecycle()
        AiAssistantScreen(
            viewModel = vms.ai,
            artistsViewModel = vms.artists,
            initialSong = nav.aiSong,
            initialTag = nav.aiTag,
            currentSong = currentSong,
            onBack = { nav.aiOpen = false },
            onOpenSettings = { nav.settingsOpen = true },
        )
    }
}

@Composable
internal fun SettingsPage(container: AppContainer, vms: AppViewModels, nav: AppNavigation) {
    AnimatedVisibility(
        visible = nav.settingsOpen,
        enter = slideInHorizontally { it } + fadeIn(),
        exit = slideOutHorizontally { it } + fadeOut(),
    ) {
        val settings by vms.library.settings.collectAsStateWithLifecycle()
        val songs by vms.library.songs.collectAsStateWithLifecycle()
        val scanState by vms.library.scanState.collectAsStateWithLifecycle()
        val nowPlaying by vms.nowPlaying()
        SettingsScreen(
            settings = settings,
            songCount = songs.size,
            scanState = scanState,
            onBack = { nav.settingsOpen = false },
            showsPlugins = nav.showsPlugins,
            onPluginsShown = { nav.showsPlugins = false },
            // Collected only while the settings are open: the tree goes through every song.
            folderTree = vms.library.folderTree.collectAsStateWithLifecycle().value,
            onLibraryScope = vms.library::setLibraryScope,
            onLibraryFolders = vms.library::setLibraryFolders,
            onRescan = vms.library::rescan,
            onThemeMode = vms.library::setThemeMode,
            onThemeColorSource = vms.library::setThemeColorSource,
            onThemePreset = vms.library::setThemePreset,
            onSongThemeStyle = vms.library::setSongThemeStyle,
            onMiniLyricsMode = vms.library::setMiniLyricsMode,
            onMiniLyricsWordByWord = vms.library::setMiniLyricsWordByWord,
            onLyricsWordByWord = vms.library::setLyricsWordByWord,
            onLineLyricsWordByWord = vms.library::setLineLyricsWordByWord,
            onLyricsPronunciation = vms.library::setLyricsPronunciation,
            onStatusBarLyrics = vms.library::setStatusBarLyrics,
            onRoundedNotificationIcons = vms.library::setRoundedNotificationIcons,
            onResetSettings = vms.library::resetSettings,
            onLocateFallback = vms.library::setLocateFallback,
            onZenStartPage = vms.library::setZenStartPage,
            onZenRing = vms.library::setZenRing,
            onPresetView = vms.library::setPresetView,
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
                    currentSongId = nowPlaying.songId,
                    isPlaying = nowPlaying.isPlaying,
                    scanning = scanState is ScanState.Scanning,
                    onPlay = vms.player::playQueue,
                    onPlayPause = vms.player::togglePlayPause,
                )
            },
            artistNamesPage = { ArtistNamesPage(vms.artistNames, onOpen = { nav.splitArtist = it }) },
            backupPage = {
                BackupPage(
                    state = container.backups.state.collectAsStateWithLifecycle().value,
                    waitingSongs = remember { container.database.backupDao().observeWaitingCount() }
                        .collectAsStateWithLifecycle(null).value,
                    scanning = scanState is ScanState.Scanning,
                    backups = container.backups,
                )
            },
            plugins = container.plugins,
            matchPage = { onOpenPlugins ->
                val listening = remember(vms, nowPlaying) {
                    MatchListening(vms.match, nowPlaying.songId, nowPlaying.isPlaying, vms.player::playQueue, vms.player::togglePlayPause)
                }
                MatchPage(vms.match, listening, onOpenSong = vms.songMatch::openProposal, onOpenPlugins = onOpenPlugins)
                // Over this page alone: the player has its own, in its colors.
                val open by vms.songMatch.song.collectAsStateWithLifecycle()
                open?.takeIf { !it.isDirect }?.let {
                    MatchSheet(it, vms.coverOf(it.sought.id), vms.songMatch, listening) {
                        vms.songMatch.close()
                        onOpenPlugins()
                    }
                }
            },
            playlistsPage = { onOpenPreview, onOpenPlugins ->
                PlaylistsPage(container.playlists, container.playlistImports, container.plugins.state, onOpenPreview, onOpenPlugins)
            },
            playlistPreviewPage = { onDone ->
                val tags by container.tags.tags.collectAsStateWithLifecycle(emptyList())
                PlaylistPreviewPage(container.playlistImports, tags, onDone)
            },
            onPluginsHttpsOnly = vms.library::setPluginsHttpsOnly,
        )
    }
}

@Composable
internal fun ZenPage(vms: AppViewModels, nav: AppNavigation) {
    val zenState by vms.zen.state.collectAsStateWithLifecycle()
    val presets by vms.presets.loaded.collectAsStateWithLifecycle()
    val currentSong by vms.player.currentSong.collectAsStateWithLifecycle()
    val nowPlaying by vms.nowPlaying()
    val flow by vms.zen.flow.collectAsStateWithLifecycle()
    ZenScreen(
        open = nav.zenOpen,
        flow = flow?.takeIf { it.isReady(presets) },
        totalMs = vms.zen.totalMs.collectAsStateWithLifecycle().value,
        state = zenState,
        display = vms.zen.display.collectAsStateWithLifecycle().value,
        presets = presets.orEmpty(),
        song = currentSong,
        isPlaying = nowPlaying.isPlaying,
        covered = nav.playerOpen,
        leaving = nav.zenLeaving,
        actions = remember(vms.zen) {
            ZenActions(
                onClose = { nav.zenOpen = false },
                onUpdate = vms.zen::update,
                onStart = {
                    vms.zen.start(vms.presets.loaded)
                    if (vms.zenOpensPlayer()) nav.openPlayerFromZen()
                },
                onStyle = vms.zen::setStyle,
                onClock = vms.zen::setClock,
                onChart = vms.zen::setChart,
                controls = vms.zenControls(),
            )
        },
    )
}

private fun AppViewModels.zenOpensPlayer(): Boolean = zen.flow.value?.opensPlayer(
    library.settings.value.zenStartPage,
    song = player.currentSong.value,
    isEmpty = player.playback.value.queue.isEmpty(),
    presets = presets.loaded.value,
) == true

private fun AppViewModels.zenControls() = ZenControls(
    onPause = zen::pause,
    onResume = zen::resume,
    onSkip = zen::skip,
    onEnd = zen::end,
    onMusic = { phase, choice -> zen.changeMusic(phase, choice, presets.loaded.value.orEmpty()) },
    onKeepScreenOn = zen::setKeepScreenOn,
)

/** The full player. It follows the playback's position. */
@Composable
internal fun PlayerPage(
    vms: AppViewModels,
    nav: AppNavigation,
    jumps: AppJumps,
    palette: PlayerPalette,
    tagSections: List<TagChipSection>,
    lyrico: LyricoEditor,
    upright: Upright,
) {
    val settings by vms.library.settings.collectAsStateWithLifecycle()
    val tagGraph by vms.tags.graph.collectAsStateWithLifecycle()
    val playback by vms.player.playback.collectAsStateWithLifecycle()
    val currentSong by vms.player.currentSong.collectAsStateWithLifecycle()
    val lyrics by vms.player.lyrics.collectAsStateWithLifecycle()
    val currentTagIds by vms.player.currentTagIds.collectAsStateWithLifecycle()
    val playQueue by vms.player.queue.collectAsStateWithLifecycle()
    val playingSuggestion by vms.ai.playingSuggestion.collectAsStateWithLifecycle()
    val artistNames by vms.artistNames.names.collectAsStateWithLifecycle()
    val zenState by vms.zen.state.collectAsStateWithLifecycle()
    val zenDisplay by vms.zen.display.collectAsStateWithLifecycle()
    val presets by vms.presets.presets.collectAsStateWithLifecycle()
    val zenControls = remember(vms) { vms.zenControls() }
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
        comments = vms.comments,
        // Without a key there is nothing the AI can do, so the player stays as it was.
        ai = currentSong?.takeIf { settings.ai.apiKey.isNotBlank() }?.let { song ->
            PlayerAi(
                state = if (playingSuggestion.songId == song.id) playingSuggestion.state else SongSuggestion.None,
                onAsk = { vms.ai.suggestForPlaying(song.id) },
                onAccept = { vms.ai.acceptSuggested(song.id, it) },
            )
        },
        actions = remember(vms.player, lyrico.available, artistNames) {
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
                hasLyrico = lyrico.available,
                onEditInLyrico = lyrico::edit,
                onMatch = vms.songMatch::openDirect,
                matchedOn = vms.songMatch::matchedOn,
                onOpenPlugins = nav::openPlugins,
                onPlayAt = vms.player::playAt,
                artistLinks = artistNames::links,
                onArtist = { jumps.searchSongs(SongSearch.quotedArtist(it), SearchField.Artist) },
                onSearchLyrics = { jumps.searchSongs(it, SearchField.Lyrics) },
            )
        },
        zen = remember(zenState, zenDisplay, presets, zenControls, settings.zenRing) {
            PlayerZen(zenState, keepScreenOn = zenDisplay?.keepScreenOn == true, presets, zenControls, settings.zenRing)
        },
        upright = upright,
        onUp = nav::playerIsUp,
    )
}

/**
 * What a song is on platforms, in a sheet over whatever is open: `vms.songMatch.openDirect` with the id of any
 * song opens it. Over the player it has the player's colors, and goes when the player closes.
 */
@Composable
internal fun OneSongMatch(vms: AppViewModels, nav: AppNavigation, palette: PlayerPalette, upright: Upright) {
    val song by vms.songMatch.song.collectAsStateWithLifecycle()
    LaunchedEffect(nav, vms.songMatch) {
        // Only as it closes: the sheet may have been opened without the player.
        snapshotFlow { nav.playerOpen }.drop(1).filter { !it }.collect {
            if (vms.songMatch.song.value?.isDirect == true) vms.songMatch.close()
        }
    }
    song?.takeIf { it.isDirect }?.let {
        val colors = MaterialTheme.colorScheme
        MaterialTheme(colorScheme = if (nav.playerOpen) palette.dialogColorScheme(colors) else colors) {
            MatchSheet(it, vms.coverOf(it.sought.id), vms.songMatch, listening = null) {
                vms.songMatch.close()
                // Over the player on its side: only that is ever seen sideways.
                upright.then(nav::openPlugins)
            }
        }
    }
}

@Composable
private fun AppViewModels.coverOf(songId: Long): String? {
    val (now, covers) = remember(this, songId) {
        fun Map<Long, Song>.cover() = get(songId)?.coverPath
        library.songsById.value.cover() to library.songsById.map { it.cover() }.distinctUntilChanged()
    }
    return covers.collectAsStateWithLifecycle(now).value
}

/** How an artist tag is split into artists, in a sheet over all the rest. */
@Composable
internal fun SplitArtist(vms: AppViewModels, nav: AppNavigation) {
    val names by vms.artistNames.names.collectAsStateWithLifecycle()
    nav.splitArtist?.let { text ->
        ArtistSplitSheet(
            text = text,
            names = names,
            onSave = { vms.artistNames.set(text, it) },
            onRestoreAutomatic = { vms.artistNames.restoreAutomatic(text) },
            onDismiss = { nav.splitArtist = null },
        )
    }
}

/** The tags of the song being edited, in a sheet over all the rest. */
@Composable
internal fun EditedSongTags(
    vms: AppViewModels,
    nav: AppNavigation,
    tagSections: List<TagChipSection>,
    lyrico: LyricoEditor,
) {
    val tagGraph by vms.tags.graph.collectAsStateWithLifecycle()
    val isTrashBusy by vms.deleteSong.busy.collectAsStateWithLifecycle()
    LaunchedEffect(nav, vms.deleteSong) {
        // Opened again before the song was out of the lists: there is nothing left to tag.
        vms.deleteSong.deleted.collect { if (nav.editingSong?.id in it) nav.editingSong = null }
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
            matchedOn = remember(song.id) { vms.songMatch.matchedOn(song.id) }.collectAsStateWithLifecycle(null).value,
            onMatch = {
                nav.editingSong = null
                vms.songMatch.openDirect(song.id)
            },
            hasLyrico = lyrico.available,
            onEditInLyrico = {
                if (lyrico.available) nav.editingSong = null
                lyrico.edit(song)
            },
            onArtist = {
                nav.editingSong = null
                nav.splitArtist = it
            },
            // Asking the system for its trash came with Android 11.
            canTrash = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
            onTrash = {
                nav.editingSong = null
                vms.deleteSong.delete(listOf(song))
            }.takeUnless { isTrashBusy },
        )
    }
}
