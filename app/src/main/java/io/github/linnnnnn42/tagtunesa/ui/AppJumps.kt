package io.github.linnnnnn42.tagtunesa.ui

import android.content.res.Resources
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.LocateFallback
import io.github.linnnnnn42.tagtunesa.data.PresetResult
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.SearchField
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.ui.components.nameRes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The jumps between pages that need more than [nav]: they look a song or a tag up, change what the
 * page they go to shows, or offer a step in the [snackbar]. [scope] is the main screen's, so that an
 * offer outlasts the page it was made from.
 */
@Stable
internal class AppJumps(
    private val vms: AppViewModels,
    private val nav: AppNavigation,
    private val snackbar: SnackbarHostState,
    private val scope: CoroutineScope,
    private val resources: Resources,
) {
    fun searchSongs(query: String, field: SearchField) {
        vms.songs.search(query, field)
        nav.showSearch(query, field)
    }

    private fun locateInSongs(songId: Long) {
        if (vms.library.songs.value.none { it.id == songId }) {
            scope.launch { snackbar.showSnackbar(resources.getString(R.string.locate_not_in_library)) }
            return
        }
        // A search that hides the song is cleared: the long press asked for this very song.
        if (vms.songs.results.value.none { it.id == songId }) vms.songs.setQuery("")
        nav.locateInSongs(songId)
    }

    fun locatePlaying() {
        val songId = vms.player.playback.value.currentSongId ?: return
        when {
            // Already on the Songs tab: find it right there.
            nav.tab == Tab.Songs -> locateInSongs(songId)
            vms.playing.playlist.value.any { it.id == songId } -> nav.locateInPlaying(songId)
            vms.library.settings.value.locateFallback == LocateFallback.Songs -> locateInSongs(songId)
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

    /** Saves the Mix tab's filter as a preset, with a way to go and see it. */
    fun saveMixAsPreset(name: String, onResult: (PresetResult) -> Unit) {
        vms.presets.create(name, vms.playing.states.value) { result ->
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

    /** Sets the Mix tab's filter to a combination Tagi suggested, called [name], and plays its songs. */
    fun listenToMix(name: String, rule: Map<Long, TagFilterState>) =
        replaceMix(rule, resources.getString(R.string.mix_suggest_replaced, name), play = true)

    /** From a tag's panel, or a tap on one of the app's own tags: the Mix tab with this tag alone. */
    fun viewTagInMix(tagId: Long) {
        val name = AppTag.of(tagId)?.let { resources.getString(it.nameRes) }
            ?: vms.tags.orderedTags.value.firstOrNull { it.id == tagId }?.name
            ?: return
        replaceMix(mapOf(tagId to TagFilterState.Include), resources.getString(R.string.tag_view_songs_replaced, name))
    }

    /** Includes the artist called [name] in the Mix tab's filter, with a way to go there. */
    fun addArtistToMix(name: String) = vms.playing.includeArtist(name) {
        scope.launch {
            val result = snackbar.showSnackbar(
                resources.getString(R.string.artist_added_to_mix, name),
                actionLabel = resources.getString(R.string.presets_view),
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) nav.tab = Tab.Playing
        }
    }

    // Sets the Mix tab's filter to [states]; the combination it replaced can come back.
    // With [play], its songs start playing from the first, as a tap on it in the tab would; the
    // undo brings back the combination only, not what was playing.
    private fun replaceMix(states: Map<Long, TagFilterState>, message: String, play: Boolean = false) {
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
}

@Composable
internal fun rememberAppJumps(
    vms: AppViewModels,
    nav: AppNavigation,
    snackbar: SnackbarHostState,
    scope: CoroutineScope,
): AppJumps {
    val resources = LocalResources.current
    return remember(vms, nav, snackbar, scope, resources) { AppJumps(vms, nav, snackbar, scope, resources) }
}
