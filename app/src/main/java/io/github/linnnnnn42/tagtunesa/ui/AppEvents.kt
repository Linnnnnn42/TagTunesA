package io.github.linnnnnn42.tagtunesa.ui

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.library.MoveOutcome
import io.github.linnnnnn42.tagtunesa.data.library.MoveResult
import io.github.linnnnnn42.tagtunesa.data.library.TrashEvent
import io.github.linnnnnn42.tagtunesa.ui.components.LyricoEditor
import io.github.linnnnnn42.tagtunesa.ui.components.LyricoError
import io.github.linnnnnn42.tagtunesa.ui.components.rememberLyricoEditor
import io.github.linnnnnn42.tagtunesa.ui.screens.MoveProblemsDialog
import io.github.linnnnnn42.tagtunesa.ui.screens.hasProblems
import io.github.linnnnnn42.tagtunesa.ui.screens.moveOutcomeText
import io.github.linnnnnn42.tagtunesa.ui.screens.trashText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * What happened in the app, whichever page is open: told in the [snackbar], with its undo. Also the
 * system's dialogs for moving and deleting songs, and what went wrong with a move.
 */
@Composable
internal fun AppEvents(vms: AppViewModels, snackbar: SnackbarHostState) {
    val resources = LocalResources.current
    LaunchedEffect(Unit) {
        vms.zen.interrupted.first { it }
        vms.zen.interruptedShown()
        snackbar.showSnackbar(resources.getString(R.string.zen_interrupted), duration = SnackbarDuration.Long)
    }
    LaunchedEffect(Unit) {
        vms.library.events.collect { event ->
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
        vms.presets.events.collect { event ->
            when (event) {
                is PresetEvent.Deleted -> {
                    val result = snackbar.showSnackbar(
                        resources.getString(R.string.presets_deleted, event.deleted.name),
                        actionLabel = resources.getString(R.string.alert_undo),
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) vms.presets.restore(event.deleted)
                }

                is PresetEvent.RestoreFailed ->
                    snackbar.showSnackbar(resources.getString(R.string.presets_restore_failed, event.name))
            }
        }
    }
    LaunchedEffect(Unit) {
        // Tagging by folder: its undo stays on offer after leaving the Tags tab.
        vms.tags.songsTagged.collect { event ->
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
                if (result == SnackbarResult.ActionPerformed) vms.tags.undoSongsTagged(event)
            }
        }
    }
    LaunchedEffect(Unit) {
        vms.selectedSongs.events.collect { event ->
            when (event) {
                is SelectedSongsEvent.Tagged -> launch {
                    val count = event.change.songCount
                    val result = snackbar.showSnackbar(
                        resources.getQuantityString(R.plurals.songs_tags_changed, count, count),
                        actionLabel = resources.getString(R.string.alert_undo),
                        duration = SnackbarDuration.Long,
                        withDismissAction = true,
                    )
                    if (result == SnackbarResult.ActionPerformed) vms.selectedSongs.undo(event.change)
                }

                SelectedSongsEvent.Failed -> launch { snackbar.showSnackbar(resources.getString(R.string.folder_tag_failed)) }
            }
        }
    }
    LaunchedEffect(Unit) {
        // One group is often done right after the other: the last one can be undone, and not each in its turn.
        vms.artists.likelyEvents.collectLatest { event ->
            val message = when (event) {
                is LikelyEvent.Merged -> resources.getString(
                    if (event.ignoresRest) R.string.likely_artists_merged_rest else R.string.likely_artists_merged,
                    event.name,
                )
                is LikelyEvent.Ignored -> resources.getString(R.string.likely_artists_ignored_one, event.name)
                LikelyEvent.UndoFailed -> resources.getString(R.string.likely_artists_undo_failed)
            }
            val canUndo = event != LikelyEvent.UndoFailed
            val result = snackbar.showSnackbar(
                message,
                actionLabel = resources.getString(R.string.alert_undo).takeIf { canUndo },
                duration = SnackbarDuration.Long,
                withDismissAction = canUndo,
            )
            if (result == SnackbarResult.ActionPerformed) vms.artists.undoLikely(event)
        }
    }
    MoveEvents(vms.move, snackbar)
    DeleteEvents(vms.deleteSong, snackbar)
    LaunchedEffect(Unit) {
        vms.player.skipped.collect { title ->
            snackbar.showSnackbar(resources.getString(R.string.player_skip_unplayable, title))
        }
    }
}

/**
 * Moving a tag's songs, whose undo may be asked for from the snackbar too: the system's dialogs come
 * up from here, not from the sheet.
 */
@Composable
private fun MoveEvents(moveVm: MoveViewModel, snackbar: SnackbarHostState) {
    val resources = LocalResources.current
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
}

/**
 * Deleting a song from its panel, or those picked in a list. The panel is closed by the time the system
 * asks, and the answer may come to a new screen: so all of it is here.
 */
@Composable
private fun DeleteEvents(deleteVm: DeleteSongViewModel, snackbar: SnackbarHostState) {
    val resources = LocalResources.current
    val requests = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        deleteVm.onAnswer(it.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(Unit) {
        deleteVm.requests.collect { requests.launch(IntentSenderRequest.Builder(it).build()) }
    }
    LaunchedEffect(Unit) {
        deleteVm.events.collect { event ->
            when (event) {
                // A single song
                TrashEvent.Trashed(count = 1, failed = 0) -> snackbar.showSnackbar(resources.getString(R.string.song_trashed))
                TrashEvent.Trashed(count = 0, failed = 1) ->
                    snackbar.showSnackbar(resources.getString(R.string.duplicates_failed), duration = SnackbarDuration.Long)
                else -> snackbar.showSnackbar(trashText(resources, event), duration = SnackbarDuration.Long)
            }
        }
    }
}

/**
 * Opens songs in Lyrico. A song that was changed is told in the [snackbar]; what went wrong, in a
 * toast, as the player and the sheets it is opened from lie over the snackbar. [scope] has to outlive
 * the page the song is opened from.
 */
@Composable
internal fun rememberEditInLyrico(
    libraryVm: LibraryViewModel,
    snackbar: SnackbarHostState,
    scope: CoroutineScope,
): LyricoEditor {
    val resources = LocalResources.current
    val context = LocalContext.current
    return rememberLyricoEditor(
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
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        },
    )
}
