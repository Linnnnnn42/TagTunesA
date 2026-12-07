package io.github.linnnnnn42.tagtunesa.ui.screens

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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.AiApplyMode
import io.github.linnnnnn42.tagtunesa.domain.AiTagging
import io.github.linnnnnn42.tagtunesa.domain.TagFinding
import io.github.linnnnnn42.tagtunesa.ui.AiSongRun
import io.github.linnnnnn42.tagtunesa.ui.AiViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.PlainProgressBar
import io.github.linnnnnn42.tagtunesa.ui.components.CoverArt
import io.github.linnnnnn42.tagtunesa.ui.components.Tagi
import io.github.linnnnnn42.tagtunesa.ui.components.TagiMood
import io.github.linnnnnn42.tagtunesa.ui.components.TagiOrIcon
import io.github.linnnnnn42.tagtunesa.ui.components.rememberSpinnerVerb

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
    enabled: Boolean,
    scope: AiSongScope,
    onScope: (AiSongScope) -> Unit,
    checkedTags: Set<Long>,
    onToggleTag: (Long) -> Unit,
    initialSong: Song?,
    currentSong: Song?,
) {
    val run by viewModel.songRun.collectAsStateWithLifecycle()
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val tagsBySong by viewModel.tagsBySong.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val graph by viewModel.graph.collectAsStateWithLifecycle()
    val tagNames = remember(tags) { tags.associate { it.id to it.name } }
    var chosenMode by rememberSaveable { mutableStateOf(AiApplyMode.Merge) }
    // Sorting songs into tags only ever adds tags.
    val sweeping = if (run.total > 0) run.isTagRun else scope == AiSongScope.Tags
    val mode = if (sweeping) AiApplyMode.Merge else chosenMode
    // Song id -> the checked tags it may get.
    val tagCandidates = remember(checkedTags, songs, tagsBySong, tags, graph) {
        if (checkedTags.isEmpty()) emptyMap() else viewModel.findCandidates(checkedTags)
    }
    // Songs under each tag, its sub-tags included.
    val counts = remember(songs, tagsBySong, graph) {
        val direct = HashMap<Long, MutableSet<Long>>()
        songs.forEach { song -> tagsBySong[song.id].orEmpty().forEach { direct.getOrPut(it) { HashSet() } += song.id } }
        graph.songIdsByTag(direct).mapValues { it.value.size }
    }
    // Songs the user unticked; every other changed song is applied.
    var unticked by remember { mutableStateOf(emptySet<Long>()) }
    // In a run for tags: (tag, song) pairs the user unticked, and the tags whose songs are shown.
    var untickedFound by remember { mutableStateOf(emptySet<Pair<Long, Long>>()) }
    var openGroups by remember { mutableStateOf(emptySet<Long>()) }

    val untagged = remember(songs, tagsBySong) { songs.filter { tagsBySong[it.id].isNullOrEmpty() } }
    fun songsOf(scope: AiSongScope): List<Song> = when (scope) {
        AiSongScope.Single -> listOfNotNull(initialSong)
        AiSongScope.Playing -> listOfNotNull(currentSong)
        AiSongScope.Untagged -> untagged
        AiSongScope.All -> songs
        AiSongScope.Tags -> songs.filter { it.id in tagCandidates }
    }

    fun startRun() {
        unticked = emptySet()
        untickedFound = emptySet()
        openGroups = emptySet()
        if (scope == AiSongScope.Tags) viewModel.findSongsForTags(checkedTags) else viewModel.suggestForSongs(songsOf(scope))
    }

    // In a run for tags: the songs found for each target, in tree order, and the ticked targets per song.
    val found = remember(run.targets, run.suggestions) {
        run.targets.mapNotNull { tag ->
            run.suggestions.filter { tag in it.suggested }.map { it.song }.takeIf { it.isNotEmpty() }?.let { tag to it }
        }
    }
    val tickedFound: Map<Long, Set<Long>> = run.suggestions
        .associate { s -> s.song.id to s.suggested.filterTo(HashSet()) { (it to s.song.id) !in untickedFound } }
        .filterValues { it.isNotEmpty() }

    // Final tags per answered song, in the chosen mode; only songs whose tags would change.
    val changes = remember(run.suggestions, run.targets, tagsBySong, mode) {
        if (run.isTagRun) return@remember emptyList()
        run.suggestions.mapNotNull { s ->
            val current = tagsBySong[s.song.id].orEmpty()
            val final = AiTagging.applied(current, s.suggested, mode)
            if (final == current) null else Triple(s.song, current, final)
        }
    }
    val selectedIds = changes.map { it.first.id }.filter { it !in unticked }.toSet()
    val started = run.total > 0

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!started) {
                item {
                    Card(title = stringResource(R.string.ai_scope)) {
                        Column(Modifier.selectableGroup()) {
                            val options = buildList {
                                if (initialSong != null) add(AiSongScope.Single to stringResource(R.string.ai_scope_single, initialSong.title))
                                if (currentSong != null && currentSong.id != initialSong?.id) {
                                    add(AiSongScope.Playing to stringResource(R.string.ai_scope_playing, currentSong.title))
                                }
                            }
                            options.forEach { (option, label) ->
                                RadioRow(label = label, selected = scope == option, onClick = { onScope(option) })
                            }
                            if (options.isNotEmpty()) HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                            ScopeTree(
                                tags = tags,
                                graph = graph,
                                counts = counts,
                                allCount = songs.size,
                                untaggedCount = untagged.size,
                                scope = scope,
                                checked = checkedTags,
                                onScope = onScope,
                                onToggle = onToggleTag,
                            )
                        }
                        if (scope == AiSongScope.Tags) {
                            Text(
                                if (checkedTags.isEmpty()) {
                                    stringResource(R.string.ai_find_pick)
                                } else {
                                    pluralStringResource(R.plurals.ai_find_candidates, tagCandidates.size, tagCandidates.size)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                            )
                        }
                    }
                }
            }
            if (!sweeping) item {
                Card(title = stringResource(R.string.ai_apply_mode)) {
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
                                shape = SegmentedButtonDefaults.itemShape(index, 2),
                                label = { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                }
            }
            if (started) progressItems(run, onRetry = viewModel::retryFailed, onStop = viewModel::cancelSongs)

            if (started && !run.running && run.isTagRun) {
                val single = run.targets.singleOrNull()?.let(tagNames::get)
                val count = run.suggestions.size
                item {
                    Hint(
                        when {
                            count == 0 && single != null -> stringResource(R.string.ai_sweep_none, single)
                            count == 0 -> stringResource(R.string.ai_find_none)
                            single != null -> pluralStringResource(R.plurals.ai_sweep_found, count, count, single)
                            else -> pluralStringResource(R.plurals.ai_find_found, count, count)
                        },
                    )
                }
            }
            found.forEach { (tagId, groupSongs) ->
                val name = tagNames[tagId] ?: return@forEach
                val open = tagId in openGroups
                item(key = "found-$tagId") {
                    FoundGroupHeader(
                        name = name,
                        total = groupSongs.size,
                        ticked = groupSongs.count { (tagId to it.id) !in untickedFound },
                        open = open,
                        onOpen = { openGroups = if (open) openGroups - tagId else openGroups + tagId },
                        onTickAll = { on ->
                            val pairs = groupSongs.map { tagId to it.id }.toSet()
                            untickedFound = if (on) untickedFound - pairs else untickedFound + pairs
                        },
                        onApply = {
                            viewModel.applyFound(
                                groupSongs.filter { (tagId to it.id) !in untickedFound }.associate { it.id to setOf(tagId) },
                            )
                        },
                    )
                }
                if (open) {
                    items(groupSongs, key = { "found-$tagId-${it.id}" }) { song ->
                        val current = tagsBySong[song.id].orEmpty()
                        FoundSongRow(
                            song = song,
                            replaced = TagFinding.replaced(current, setOf(tagId), graph).mapNotNull(tagNames::get),
                            checked = (tagId to song.id) !in untickedFound,
                            onCheckedChange = { on ->
                                untickedFound = if (on) untickedFound - (tagId to song.id) else untickedFound + (tagId to song.id)
                            },
                        )
                    }
                }
            }
            if (started && !run.running && changes.isEmpty() && run.suggestions.isNotEmpty() && !run.isTagRun) {
                item { Hint(stringResource(R.string.ai_tags_none_changed_hint)) }
            }
            val unchanged = run.suggestions.size - changes.size
            if (unchanged > 0 && changes.isNotEmpty()) {
                item { Hint(pluralStringResource(R.plurals.ai_unchanged, unchanged, unchanged)) }
            }
            items(changes, key = { it.first.id }) { (song, current, final) ->
                SongChangeRow(
                    song = song,
                    current = current,
                    final = final,
                    tagNames = tagNames,
                    checked = song.id in selectedIds,
                    onCheckedChange = { on -> unticked = if (on) unticked - song.id else unticked + song.id },
                )
            }
        }

        BottomBar {
            if (!started) {
                Button(
                    onClick = ::startRun,
                    enabled = enabled && songsOf(scope).isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.ai_start))
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = {
                            unticked = emptySet()
                            untickedFound = emptySet()
                            viewModel.clearSongs()
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.ai_new_run)) }
                    if (run.isTagRun) {
                        Button(
                            onClick = { viewModel.applyFound(tickedFound) },
                            enabled = tickedFound.isNotEmpty(),
                            modifier = Modifier.weight(1.4f),
                        ) {
                            Text(
                                pluralStringResource(R.plurals.ai_apply_all, tickedFound.size, tickedFound.size),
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
}

private fun LazyListScope.progressItems(run: AiSongRun, onRetry: () -> Unit, onStop: () -> Unit) {
    item {
        Card {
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
                    song.artist ?: stringResource(R.string.player_empty_artist),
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
                        val name = tagNames.getValue(id)
                        when {
                            id in final && id !in current -> ChangePill(name, ChangeKind.Added)
                            id !in final -> ChangePill(name, ChangeKind.Removed)
                            else -> ChangePill(name, ChangeKind.Kept)
                        }
                    }
                }
            }
        }
    }
}

private enum class ChangeKind { Added, Removed, Kept }

@Composable
private fun ChangePill(name: String, kind: ChangeKind) {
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
    Surface(
        shape = RoundedCornerShape(50),
        color = container,
        contentColor = content,
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = description },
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

@Composable
private fun Card(title: String? = null, content: @Composable () -> Unit) {
    Column {
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
            )
        }
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) { Column(Modifier.padding(vertical = 4.dp)) { content() } }
    }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit, subtitle: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
