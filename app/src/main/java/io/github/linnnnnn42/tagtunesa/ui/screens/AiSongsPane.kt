package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.AiApplyMode
import io.github.linnnnnn42.tagtunesa.domain.AiScope
import io.github.linnnnnn42.tagtunesa.domain.AiTagging
import io.github.linnnnnn42.tagtunesa.domain.LoneSong
import io.github.linnnnnn42.tagtunesa.domain.TagFinding
import io.github.linnnnnn42.tagtunesa.ui.AiAsked
import io.github.linnnnnn42.tagtunesa.ui.AiRequest
import io.github.linnnnnn42.tagtunesa.ui.AiSongRun
import io.github.linnnnnn42.tagtunesa.ui.AiViewModel
import io.github.linnnnnn42.tagtunesa.ui.ArtistsViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.PlainProgressBar
import io.github.linnnnnn42.tagtunesa.ui.components.CoverArt
import io.github.linnnnnn42.tagtunesa.ui.components.Tagi
import io.github.linnnnnn42.tagtunesa.ui.components.TagiMood
import io.github.linnnnnn42.tagtunesa.ui.components.TagiOrIcon
import io.github.linnnnnn42.tagtunesa.ui.components.rememberFilterArtists
import io.github.linnnnnn42.tagtunesa.ui.components.rememberSpinnerVerb
import io.github.linnnnnn42.tagtunesa.ui.components.shownArtist

/** How Tagi in the progress card feels about a run of song suggestions. */
private fun AiSongRun.mood(): TagiMood = when {
    running -> TagiMood.Thinking
    error != null -> TagiMood.Oops
    suggestions.isEmpty() -> TagiMood.Puzzled
    else -> TagiMood.Happy
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SongsPane(
    viewModel: AiViewModel,
    artistsViewModel: ArtistsViewModel,
    enabled: Boolean,
    scope: AiScope,
    /** Gets what to do to the scope there is. */
    onScope: ((AiScope) -> AiScope) -> Unit,
    /** Whether only the [checkedTags] are to be put on songs. */
    onlyChecked: Boolean,
    onOnlyChecked: (Boolean) -> Unit,
    checkedTags: Set<Long>,
    onCheckedTags: (Set<Long>) -> Unit,
    initialSong: Song?,
    currentSong: Song?,
) {
    val run by viewModel.songRun.collectAsStateWithLifecycle()
    val tagsBySong by viewModel.tagsBySong.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val graph by viewModel.graph.collectAsStateWithLifecycle()
    val tagNames = remember(tags) { tags.associate { it.id to it.name } }
    var chosenMode by rememberSaveable { mutableStateOf(AiApplyMode.Merge) }
    val started = run.total > 0
    // Sorting songs into tags only ever adds tags.
    val sweeping = if (started) run.isTagRun else onlyChecked
    val mode = if (sweeping) AiApplyMode.Merge else chosenMode

    val loneSong = when (scope.lone) {
        LoneSong.This -> initialSong
        LoneSong.Playing -> currentSong
        null -> null
    }
    val request = AiRequest(scope, loneSong, checkedTags.takeIf { onlyChecked })
    val asked = if (started) null else askedFor(viewModel, request)
    val filterArtists = rememberFilterArtists()
    var pickingArtists by rememberSaveable { mutableStateOf(false) }

    // Final tags per answered song, without the changes the user dropped; only songs whose tags
    // would change. Tags found for tags are added, a child replacing a parent carried directly.
    val changes = remember(run.suggestions, run.targets, run.dropped, tagsBySong, mode, graph) {
        run.suggestions.mapNotNull { s ->
            val current = tagsBySong[s.song.id].orEmpty()
            val dropped = run.droppedFor(s.song.id)
            val final = if (run.isTagRun) {
                TagFinding.withFound(current, s.suggested, dropped, graph)
            } else {
                AiTagging.applied(current, s.suggested, mode, dropped)
            }
            if (final == current) null else Triple(s.song, current, final)
        }
    }
    // Found tags are only ever added, so only additions can be dropped there.
    val dropMode = if (run.isTagRun) AiApplyMode.Merge else mode
    val selectedIds = changes.map { it.first.id }.filter { it !in run.unticked }.toSet()

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Always shown, above the songs, so that what is below doesn't move with what is chosen there.
            item {
                TitledCard(title = stringResource(R.string.ai_apply_mode)) {
                    SingleChoiceSegmentedButtonRow(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        listOf(
                            AiApplyMode.Merge to R.string.ai_mode_merge,
                            AiApplyMode.Overwrite to R.string.ai_mode_overwrite,
                        ).forEachIndexed { index, (option, label) ->
                            SegmentedButton(
                                selected = mode == option,
                                onClick = { chosenMode = option },
                                enabled = !sweeping,
                                shape = SegmentedButtonDefaults.itemShape(index, 2),
                                label = { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                    if (sweeping) {
                        Text(
                            stringResource(R.string.ai_mode_tags_add_only),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        )
                    }
                }
            }
            if (!started) {
                item {
                    SongScopeCard(
                        scope = scope,
                        onScope = onScope,
                        filterArtists = filterArtists,
                        onPickArtists = { pickingArtists = true },
                        tags = tags,
                        graph = graph,
                        initialSong = initialSong,
                        currentSong = currentSong,
                        asked = asked,
                    )
                }
                item {
                    TagChoiceCard(
                        tags = tags,
                        graph = graph,
                        onlyChecked = onlyChecked,
                        onOnlyChecked = onOnlyChecked,
                        checked = checkedTags,
                        onChecked = onCheckedTags,
                        asked = asked,
                    )
                }
            }
            if (started) progressItems(run, onRetry = viewModel::retryFailed, onStop = viewModel::cancelSongs)

            if (started && !run.running && run.isTagRun) {
                val single = run.targets.singleOrNull()?.let(tagNames::get)
                // Counted from what the run found, so applying some of it doesn't change the count.
                val count = run.found
                item {
                    Hint(
                        when {
                            count == 0 && single != null -> stringResource(R.string.ai_sweep_none, single)
                            count == 0 -> stringResource(R.string.ai_find_none)
                            changes.isEmpty() && run.applied > 0 -> stringResource(R.string.ai_find_applied)
                            single != null -> pluralStringResource(R.plurals.ai_sweep_found, count, count, single)
                            else -> pluralStringResource(R.plurals.ai_find_found, count, count)
                        },
                    )
                }
            }
            if (started && !run.running && changes.isEmpty() && run.suggestions.isNotEmpty() && !run.isTagRun) {
                item { Hint(stringResource(R.string.ai_tags_none_changed_hint)) }
            }
            val unchanged = run.suggestions.size - changes.size
            if (unchanged > 0 && changes.isNotEmpty() && !run.isTagRun) {
                item { Hint(pluralStringResource(R.plurals.ai_unchanged, unchanged, unchanged)) }
            }
            if (changes.isNotEmpty() && !run.running) item { Hint(stringResource(R.string.ai_drop_hint)) }
            items(changes, key = { it.first.id }) { (song, current, final) ->
                SongChangeRow(
                    song = song,
                    current = current,
                    final = final,
                    tagNames = tagNames,
                    checked = song.id in selectedIds,
                    onCheckedChange = { on -> viewModel.setSongTicked(song.id, on) },
                    droppable = { AiTagging.droppable(it, current, final, dropMode) },
                    onDrop = { tagId -> viewModel.dropChange(song.id, tagId, kept = tagId in current) },
                )
            }
        }

        BottomBar {
            if (!started) {
                Column {
                    // Without a key the card at the top says what is missing.
                    asked?.nothing?.takeIf { enabled }?.let {
                        Text(
                            it.text(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                        )
                    }
                    Button(
                        onClick = { viewModel.start(request) },
                        enabled = enabled && asked != null && asked.nothing == null,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.ai_start))
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = viewModel::clearSongs,
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.ai_new_run)) }
                    if (run.isTagRun) {
                        Button(
                            onClick = { viewModel.applyFound(selectedIds) },
                            enabled = selectedIds.isNotEmpty(),
                            modifier = Modifier.weight(1.4f),
                        ) {
                            Text(
                                pluralStringResource(R.plurals.ai_apply_all, selectedIds.size, selectedIds.size),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        Button(
                            onClick = { viewModel.applySongs(selectedIds, mode) },
                            enabled = selectedIds.isNotEmpty(),
                            modifier = Modifier.weight(1.4f),
                        ) {
                            Text(
                                pluralStringResource(R.plurals.ai_apply_songs, selectedIds.size, selectedIds.size),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }

    if (pickingArtists && !started) {
        ArtistPickerSheet(
            artistsViewModel,
            states = emptyMap(),
            onMove = { name, long -> onScope { it.movedArtist(name, long) } },
            onDismiss = { pickingArtists = false },
            stateOf = { scope.stateOfArtist(it.name) },
        )
    }
}

/** What [request] comes to, kept up to date; null until that is known. */
@Composable
private fun askedFor(viewModel: AiViewModel, request: AiRequest): AiAsked? {
    val latest by rememberUpdatedState(request)
    val asked by remember(viewModel) { viewModel.scopeSongs.asked(snapshotFlow { latest }) }.collectAsStateWithLifecycle(null)
    return asked
}

private fun LazyListScope.progressItems(run: AiSongRun, onRetry: () -> Unit, onStop: () -> Unit) {
    item {
        TitledCard {
            // The first row always has a button's 48dp height (the Stop button's touch target), so
            // the top padding is small: the text sits in the middle of that row.
            Column(
                Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
                    TagiOrIcon(run.mood(), size = 24.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        if (run.running) {
                            Text(
                                rememberSpinnerVerb(),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            stringResource(R.string.ai_progress, run.done, run.total),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    if (run.running) {
                        TextButton(onClick = onStop) { Text(stringResource(R.string.ai_stop)) }
                    }
                }
                PlainProgressBar(
                    progress = { if (run.total == 0) 0f else run.done.toFloat() / run.total },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp),
                )
                run.error?.let { ErrorLine(it) }
                if (run.hidden > 0) {
                    Text(
                        pluralStringResource(R.plurals.ai_hidden_skipped, run.hidden, run.hidden),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!run.running && run.failed.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            pluralStringResource(R.plurals.ai_failed, run.failed.size, run.failed.size),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onRetry) { Text(stringResource(R.string.ai_retry)) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SongChangeRow(
    song: Song,
    current: Set<Long>,
    final: Set<Long>,
    tagNames: Map<Long, String>,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    droppable: (Long) -> Boolean,
    onDrop: (Long) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange),
    ) {
        Row(Modifier.padding(12.dp)) {
            Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(top = 8.dp, end = 8.dp))
            CoverArt(song.coverPath, Modifier.size(40.dp), decorative = true)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(song.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    shownArtist(song) ?: stringResource(R.string.player_empty_artist),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val ids = (current + final).filter { it in tagNames }
                    if (final.isEmpty()) {
                        Text(
                            stringResource(R.string.ai_no_tags_for_song),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ids.forEach { id ->
                        val kind = when {
                            id in final && id !in current -> ChangeKind.Added
                            id !in final -> ChangeKind.Removed
                            else -> ChangeKind.Kept
                        }
                        ChangePill(
                            name = tagNames.getValue(id),
                            kind = kind,
                            // A tap still ticks or unticks the song, as anywhere on the row.
                            onClick = { onCheckedChange(!checked) },
                            onLongClick = if (droppable(id)) {
                                { onDrop(id) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }
    }
}

private enum class ChangeKind { Added, Removed, Kept }

/** One tag of a song's change; [onLongClick] (when the change can be dropped) drops it. */
@Composable
private fun ChangePill(name: String, kind: ChangeKind, onClick: () -> Unit, onLongClick: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (kind) {
        ChangeKind.Added -> colors.primaryContainer to colors.onPrimaryContainer
        ChangeKind.Removed -> colors.errorContainer to colors.onErrorContainer
        ChangeKind.Kept -> colors.surfaceContainerHighest to colors.onSurfaceVariant
    }
    val description = when (kind) {
        ChangeKind.Added -> stringResource(R.string.ai_tags_will_be_added, name)
        ChangeKind.Removed -> stringResource(R.string.ai_tags_will_be_removed, name)
        ChangeKind.Kept -> name
    }
    val dropLabel = stringResource(if (kind == ChangeKind.Removed) R.string.ai_change_keep_action else R.string.ai_change_drop_action)
    Surface(
        shape = RoundedCornerShape(50),
        color = container,
        contentColor = content,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = dropLabel)
                } else {
                    Modifier
                },
            )
            .semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        Row(
            Modifier.padding(start = if (kind == ChangeKind.Kept) 10.dp else 6.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (kind != ChangeKind.Kept) {
                Icon(
                    if (kind == ChangeKind.Added) Icons.Rounded.Add else Icons.Rounded.Remove,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(2.dp))
            }
            Text(
                name,
                style = MaterialTheme.typography.labelMedium,
                textDecoration = if (kind == ChangeKind.Removed) TextDecoration.LineThrough else null,
            )
        }
    }
}
