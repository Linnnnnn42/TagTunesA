package io.github.linnnnnn42.tagtunesa.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.match.PlatformCommentSource
import io.github.linnnnnn42.tagtunesa.ui.player.CommentsViewModel
import io.github.linnnnnn42.tagtunesa.ui.player.PlayerViewModel

/** The view models of the app's tabs and pages, which live as long as the activity. */
@Stable
internal class AppViewModels(
    val library: LibraryViewModel,
    val tags: TagsViewModel,
    val playing: PlayingViewModel,
    val songs: SongsViewModel,
    val player: PlayerViewModel,
    val comments: CommentsViewModel,
    val ai: AiViewModel,
    val presets: PresetsViewModel,
    val mixSuggest: MixSuggestViewModel,
    val zen: ZenViewModel,
    val duplicates: DuplicatesViewModel,
    val deleteSong: DeleteSongViewModel,
    val selectedSongs: SelectedSongsViewModel,
    val move: MoveViewModel,
    val match: MatchViewModel,
    val songMatch: SongMatchViewModel,
    val artistNames: ArtistNamesViewModel,
    val artists: ArtistsViewModel,
)

/** Every one that reads the songs shares the list of [libraryVm]. */
@Composable
internal fun rememberAppViewModels(container: AppContainer, libraryVm: LibraryViewModel): AppViewModels {
    val tagsVm: TagsViewModel = viewModel { TagsViewModel(container, libraryVm.songs) }
    val playingVm: PlayingViewModel = viewModel { PlayingViewModel(container, libraryVm.songs) }
    val songsVm: SongsViewModel = viewModel { SongsViewModel(container, libraryVm.songs) }
    val playerVm: PlayerViewModel = viewModel { PlayerViewModel(container, libraryVm.songsById) }
    val commentsVm: CommentsViewModel = viewModel {
        val platforms = PlatformCommentSource(container.matches, { container.plugins.state }, { container.plugins.open(it) })
        CommentsViewModel(platforms, container.library.renumbered, createSavedStateHandle())
    }
    val aiVm: AiViewModel = viewModel { AiViewModel(container, libraryVm.songs) }
    val presetsVm: PresetsViewModel = viewModel { PresetsViewModel(container, libraryVm.loadedSongs) }
    val mixSuggestVm: MixSuggestViewModel = viewModel { MixSuggestViewModel(container, libraryVm.songs) }
    val zenVm: ZenViewModel = viewModel { ZenViewModel(container) }
    val duplicatesVm: DuplicatesViewModel = viewModel { DuplicatesViewModel(container) }
    val deleteSongVm: DeleteSongViewModel = viewModel { DeleteSongViewModel(container) }
    val selectedSongsVm: SelectedSongsViewModel = viewModel { SelectedSongsViewModel(container.tags) }
    val moveVm: MoveViewModel = viewModel { MoveViewModel(container, libraryVm.songs) }
    val matchVm: MatchViewModel = viewModel { MatchViewModel(container) }
    val songMatchVm: SongMatchViewModel = viewModel {
        SongMatchViewModel(
            container.matches,
            { container.plugins.state },
            container.library.renumbered,
            container::songSearch,
            setPage = { platform, page -> container.plugins.setPage(platform, page) },
        )
    }
    val artistNamesVm: ArtistNamesViewModel = viewModel {
        ArtistNamesViewModel(container.artistNames, container.settings, libraryVm.songs, container.appScope)
    }
    val artistsVm: ArtistsViewModel = viewModel { ArtistsViewModel(container, createSavedStateHandle()) }
    // They all come from the one store of the activity, so they only ever change together.
    return remember(libraryVm) {
        AppViewModels(
            library = libraryVm,
            tags = tagsVm,
            playing = playingVm,
            songs = songsVm,
            player = playerVm,
            comments = commentsVm,
            ai = aiVm,
            presets = presetsVm,
            mixSuggest = mixSuggestVm,
            zen = zenVm,
            duplicates = duplicatesVm,
            deleteSong = deleteSongVm,
            selectedSongs = selectedSongsVm,
            move = moveVm,
            match = matchVm,
            songMatch = songMatchVm,
            artistNames = artistNamesVm,
            artists = artistsVm,
        )
    }
}

/** The song that plays, without its position. */
internal data class NowPlaying(val songId: Long?, val isPlaying: Boolean)

/**
 * For the lists that mark the playing song: the whole playback state changes many times a second,
 * and reading this out of it only when it changes keeps them from being composed again each time.
 */
@Composable
internal fun AppViewModels.nowPlaying(): State<NowPlaying> {
    val playback = player.playback.collectAsStateWithLifecycle()
    return remember(playback) {
        derivedStateOf { NowPlaying(playback.value.currentSongId, playback.value.isPlaying) }
    }
}
