package io.github.linnnnnn42.tagtunesa.ui.screens

import android.app.Activity
import android.content.res.Resources
import android.os.Build
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LibraryAddCheck
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.library.MediaStoreSource
import io.github.linnnnnn42.tagtunesa.data.library.TrashEvent
import io.github.linnnnnn42.tagtunesa.domain.DuplicateKind
import io.github.linnnnnn42.tagtunesa.domain.DuplicateRanking
import io.github.linnnnnn42.tagtunesa.domain.KeepReason
import io.github.linnnnnn42.tagtunesa.domain.RatedGroup
import io.github.linnnnnn42.tagtunesa.domain.SongCopy
import io.github.linnnnnn42.tagtunesa.ui.DuplicatesState
import io.github.linnnnnn42.tagtunesa.ui.DuplicatesViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.CoverArt
import io.github.linnnnnn42.tagtunesa.ui.components.EmptyState
import io.github.linnnnnn42.tagtunesa.ui.components.PlayingBars
import io.github.linnnnnn42.tagtunesa.ui.components.formatDuration
import io.github.linnnnnn42.tagtunesa.ui.components.shownArtist
import io.github.linnnnnn42.tagtunesa.ui.components.songSubtitle

/** One line on the settings page: how many groups there are. */
@Composable
internal fun duplicatesSummary(state: DuplicatesState?): String = when {
    state == null -> stringResource(R.string.duplicates_searching)
    state.groups.isEmpty() -> stringResource(R.string.duplicates_none)
    else -> pluralStringResource(R.plurals.duplicates_found, state.groups.size, state.groups.size)
}

/** How moving songs to the system's trash went, in a line or two. */
internal fun trashText(resources: Resources, event: TrashEvent): String = when (event) {
    is TrashEvent.Trashed -> listOfNotNull(
        event.count.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.duplicates_trashed, it, it) },
        event.failed.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.duplicates_trash_failed, it, it) },
    ).joinToString("\n").ifEmpty { resources.getString(R.string.duplicates_failed) }

    TrashEvent.TooMany -> resources.getString(R.string.duplicates_too_many, MediaStoreSource.MAX_PER_REQUEST)
    TrashEvent.Failed -> resources.getString(R.string.duplicates_failed)
}

/**
 * The duplicates sub-page of the settings: the groups found, to listen to and to tick songs of for
 * the system's trash. A tap on a song plays its group from there, or pauses the one playing.
 * [scanning] holds deleting back, as the library is busy then.
 */
@Composable
internal fun DuplicatesPage(
    viewModel: DuplicatesViewModel,
    currentSongId: Long?,
    isPlaying: Boolean,
    scanning: Boolean,
    onPlay: (List<Song>, Int) -> Unit,
    onPlayPause: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val state = viewModel.state.collectAsStateWithLifecycle().value
    val busy by viewModel.busy.collectAsStateWithLifecycle(initialValue = false)
    val snackbar = remember { SnackbarHostState() }
    // Asking the system for its trash came with Android 11.
    val canDelete = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        viewModel.onAnswer(it.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            snackbar.showSnackbar(trashText(resources, event), duration = SnackbarDuration.Long)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
    ) {
        Box(Modifier.weight(1f)) {
            if (state != null) {
                val rows = SongRowActions(
                    currentSongId = currentSongId,
                    isPlaying = isPlaying,
                    onClick = { group, song ->
                        if (song.id == currentSongId) onPlayPause() else onPlay(group.group.songs, group.group.songs.indexOf(song))
                    },
                    onTick = { song ->
                        if (!viewModel.toggle(song.id)) {
                            Toast.makeText(context, R.string.duplicates_keep_one, Toast.LENGTH_SHORT).show()
                        }
                    },
                )
                Groups(state, rows, canDelete, viewModel::tickExtras, viewModel::setNotDuplicates)
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
        val ticked = state?.ticked.orEmpty()
        AnimatedVisibility(
            visible = canDelete && ticked.isNotEmpty(),
            enter = expandVertically(),
            exit = shrinkVertically(),
        ) {
            val bytes = remember(state) {
                state?.groups.orEmpty().flatMap { it.group.songs }.distinctBy { it.id }.filter { it.id in ticked }.sumOf { it.size }
            }
            TrashBar(
                count = ticked.size,
                bytes = bytes,
                enabled = !busy && !scanning,
                onClear = viewModel::clearTicks,
                onTrash = {
                    // Checked again for lint: the bar doesn't show on older versions.
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        viewModel.trashTicked { launcher.launch(IntentSenderRequest.Builder(it).build()) }
                    }
                },
            )
        }
    }
}

/** What the songs' rows show of the player, and what they do. */
private class SongRowActions(
    val currentSongId: Long?,
    val isPlaying: Boolean,
    val onClick: (RatedGroup, Song) -> Unit,
    val onTick: (Song) -> Unit,
)

@Composable
private fun Groups(
    state: DuplicatesState,
    rows: SongRowActions,
    canDelete: Boolean,
    onTickExtras: () -> Unit,
    onNotDuplicates: (RatedGroup, Boolean) -> Unit,
) {
    var hiddenOpen by rememberSaveable { mutableStateOf(false) }
    val (certain, versions) = state.groups.partition { it.kind == DuplicateKind.Certain }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.groups.isEmpty()) {
            item(key = "none") { EmptyState(stringResource(R.string.duplicates_none), icon = Icons.Rounded.LibraryAddCheck) }
        } else {
            item(key = "intro") {
                Column {
                    SmallNote(stringResource(R.string.duplicates_intro))
                    if (!canDelete) SmallNote(stringResource(R.string.duplicates_needs_android_11))
                }
            }
        }
        if (certain.isNotEmpty()) {
            item(key = "certain") {
                Heading(stringResource(R.string.duplicates_certain), certain.size) {
                    if (canDelete) {
                        TextButton(onClick = onTickExtras) {
                            Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.duplicates_tick_extras))
                        }
                    }
                }
            }
            groups(certain, state.ticked, rows, canDelete, R.string.duplicates_not) { onNotDuplicates(it, true) }
        }
        if (versions.isNotEmpty()) {
            item(key = "versions") {
                Column {
                    Heading(stringResource(R.string.duplicates_versions), versions.size)
                    SmallNote(stringResource(R.string.duplicates_versions_desc))
                }
            }
            groups(versions, state.ticked, rows, canDelete, R.string.duplicates_not) { onNotDuplicates(it, true) }
        }
        if (state.hidden.isNotEmpty()) {
            item(key = "hidden") {
                TextButton(onClick = { hiddenOpen = !hiddenOpen }) {
                    Text(pluralStringResource(R.plurals.duplicates_hidden, state.hidden.size, state.hidden.size))
                    Spacer(Modifier.width(8.dp))
                    Icon(if (hiddenOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
                }
            }
            if (hiddenOpen) {
                groups(state.hidden, emptySet(), rows, canTick = false, R.string.duplicates_restore) { onNotDuplicates(it, false) }
            }
        }
    }
}

private fun LazyListScope.groups(
    groups: List<RatedGroup>,
    ticked: Set<Long>,
    rows: SongRowActions,
    canTick: Boolean,
    actionLabel: Int,
    onAction: (RatedGroup) -> Unit,
) {
    items(groups, key = { it.kind.key + it.ids.joinToString(",", ":") }, contentType = { "group" }) { group ->
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .animateItem(),
        ) {
            Column(Modifier.padding(vertical = 4.dp)) {
                // Songs that share a folder needn't name it.
                val folders = group.copies.mapTo(HashSet()) { folderOf(it.song) }
                group.copies.forEach { copy ->
                    CopyRow(
                        copy = copy,
                        keep = keepLabel(group).takeIf { copy.song.id == group.recommended.songId },
                        folder = folderOf(copy.song).takeIf { folders.size > 1 },
                        ticked = (copy.song.id in ticked).takeIf { canTick },
                        rows = rows,
                        onClick = { rows.onClick(group, copy.song) },
                    )
                }
                TextButton(
                    onClick = { onAction(group) },
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(horizontal = 8.dp),
                ) {
                    Text(stringResource(actionLabel))
                }
            }
        }
    }
}

/** A song of a group; [ticked] is null where songs can't be ticked. */
@Composable
private fun CopyRow(
    copy: SongCopy,
    keep: String?,
    folder: String?,
    ticked: Boolean?,
    rows: SongRowActions,
    onClick: () -> Unit,
) {
    val song = copy.song
    val isCurrent = song.id == rows.currentSongId
    val highlight = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isCurrent) Modifier.background(highlight.copy(alpha = 0.08f)) else Modifier)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = if (ticked == null) 16.dp else 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(path = song.coverPath, modifier = Modifier.size(48.dp), decorative = true)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isCurrent) {
                    PlayingBars(playing = rows.isPlaying, color = highlight)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    song.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isCurrent) highlight else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                songSubtitle(shownArtist(song), song.album, stringResource(R.string.player_empty_artist)),
                style = MaterialTheme.typography.bodyMedium,
                color = muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(detailsOf(copy), style = MaterialTheme.typography.bodySmall, color = muted)
            if (folder != null) {
                Text(
                    folder,
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
            }
            if (keep != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ThumbUp, contentDescription = null, tint = highlight, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(keep, style = MaterialTheme.typography.labelMedium, color = highlight)
                }
            }
        }
        if (ticked != null) {
            val label = stringResource(R.string.duplicates_tick, song.title)
            Checkbox(
                checked = ticked,
                onCheckedChange = { rows.onTick(song) },
                modifier = Modifier.semantics { contentDescription = label },
            )
        }
    }
}

/** Format, size and length, then the tags and plays it has: what tells it from the other copies. */
@Composable
private fun detailsOf(copy: SongCopy): String {
    val context = LocalContext.current
    val song = copy.song
    return listOfNotNull(
        DuplicateRanking.format(song).uppercase().ifEmpty { null },
        remember(song.size) { Formatter.formatShortFileSize(context, song.size) },
        formatDuration(song.durationMs),
        pluralStringResource(R.plurals.duplicates_tags, copy.tagCount, copy.tagCount),
        pluralStringResource(R.plurals.duplicates_plays, copy.playCount, copy.playCount),
    ).joinToString(" · ")
}

@Composable
private fun keepLabel(group: RatedGroup): String {
    val reasons = group.recommended.reasons.map {
        stringResource(
            when (it) {
                KeepReason.Lossless -> R.string.duplicates_keep_lossless
                KeepReason.Bitrate -> R.string.duplicates_keep_bitrate
                KeepReason.Tags -> R.string.duplicates_keep_tags
                KeepReason.Plays -> R.string.duplicates_keep_plays
                KeepReason.Oldest -> R.string.duplicates_keep_oldest
            },
        )
    }
    return if (reasons.isEmpty()) {
        stringResource(R.string.duplicates_keep_any)
    } else {
        stringResource(R.string.duplicates_keep, reasons.joinToString(stringResource(R.string.library_folder_separator)))
    }
}

/** The song's folder, without the path of the internal storage. */
private fun folderOf(song: Song): String =
    song.path.substringBeforeLast('/', "").removePrefix("/storage/emulated/0/")

@Composable
private fun Heading(text: String, count: Int, action: @Composable () -> Unit = {}) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "$text · $count",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        action()
    }
}

@Composable
private fun SmallNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

/** What is ticked, and the button that asks the system to move it to its trash. */
@Composable
private fun TrashBar(count: Int, bytes: Long, enabled: Boolean, onClear: () -> Unit, onTrash: () -> Unit) {
    val size = Formatter.formatShortFileSize(LocalContext.current, bytes)
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 4.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClear) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.duplicates_untick))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    pluralStringResource(R.plurals.duplicates_ticked, count, count, size),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    stringResource(R.string.duplicates_handed_over),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Button(onClick = onTrash, enabled = enabled) {
                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.duplicates_trash))
            }
        }
    }
}
