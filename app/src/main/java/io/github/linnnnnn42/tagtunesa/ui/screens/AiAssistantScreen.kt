package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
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
import io.github.linnnnnn42.tagtunesa.data.ai.AiErrorKind
import io.github.linnnnnn42.tagtunesa.data.ai.AiTagPlanMode
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.AiApplyMode
import io.github.linnnnnn42.tagtunesa.domain.AiPlannedTag
import io.github.linnnnnn42.tagtunesa.domain.AiTagging
import io.github.linnnnnn42.tagtunesa.ui.AiEvent
import io.github.linnnnnn42.tagtunesa.ui.AiPlanState
import io.github.linnnnnn42.tagtunesa.ui.AiSongRun
import io.github.linnnnnn42.tagtunesa.ui.AiViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.CoverArt
import io.github.linnnnnn42.tagtunesa.ui.components.Tagi
import io.github.linnnnnn42.tagtunesa.ui.components.TagiMood
import io.github.linnnnnn42.tagtunesa.ui.components.TagiStatus
import io.github.linnnnnn42.tagtunesa.ui.components.rememberSpinnerVerb
import java.util.Locale

private enum class AiSongScope { Single, Playing, Untagged, All }

/**
 * AI tag helper: suggests tags for songs (reviewed, then merged into or replacing their tags) and
 * new tags for the library. When [initialSong] is given it starts right away with that song.
 */
@Composable
fun AiAssistantScreen(
    viewModel: AiViewModel,
    initialSong: Song?,
    currentSong: Song?,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val resources = LocalResources.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableStateOf(0) }
    var scope by rememberSaveable { mutableStateOf(if (initialSong != null) AiSongScope.Single else AiSongScope.Untagged) }
    var offerTagAll by rememberSaveable { mutableStateOf(false) }
    val hasKey = settings.apiKey.isNotBlank()

    LaunchedEffect(initialSong?.id) {
        if (initialSong != null && hasKey) {
            tab = 0
            scope = AiSongScope.Single
            viewModel.suggestForSongs(listOf(initialSong))
        }
    }
    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is AiEvent.SongsTagged -> {
                    val result = snackbar.showSnackbar(
                        resources.getQuantityString(R.plurals.ai_songs_tagged, event.count, event.count),
                        actionLabel = resources.getString(R.string.alert_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.undoSongs(event.previous)
                }

                is AiEvent.TagsCreated -> {
                    if (event.setup) offerTagAll = true
                    val result = snackbar.showSnackbar(
                        resources.getQuantityString(R.plurals.ai_tags_created, event.count, event.count),
                        actionLabel = resources.getString(R.string.alert_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        offerTagAll = false
                        viewModel.undoCreatedTags(event.ids)
                    }
                }

                AiEvent.ApplyFailed -> snackbar.showSnackbar(resources.getString(R.string.ai_apply_failed))
            }
        }
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.settings_back))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.ai_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    val run by viewModel.songRun.collectAsStateWithLifecycle()
                    val plan by viewModel.plan.collectAsStateWithLifecycle()
                    Tagi(
                        mood = headerMood(hasKey, if (tab == 0) run else null, if (tab == 1) plan else null),
                        size = 26.dp,
                        modifier = Modifier.padding(end = 12.dp),
                    )
                }

                SingleChoiceSegmentedButtonRow(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    listOf(R.string.ai_tab_songs, R.string.ai_tab_new_tags).forEachIndexed { index, label ->
                        SegmentedButton(
                            selected = tab == index,
                            onClick = { tab = index },
                            shape = SegmentedButtonDefaults.itemShape(index, 2),
                            label = { Text(stringResource(label)) },
                        )
                    }
                }

                if (!hasKey) {
                    NoKeyCard(onOpenSettings)
                }

                Box(Modifier.weight(1f)) {
                    if (tab == 0) {
                        SongsPane(
                            viewModel = viewModel,
                            enabled = hasKey,
                            scope = scope,
                            onScope = { scope = it },
                            initialSong = initialSong,
                            currentSong = currentSong,
                        )
                    } else {
                        NewTagsPane(
                            viewModel = viewModel,
                            enabled = hasKey,
                            offerTagAll = offerTagAll,
                            onTagAll = {
                                offerTagAll = false
                                tab = 0
                                scope = AiSongScope.All
                                viewModel.suggestForSongs(viewModel.songs.value)
                            },
                        )
                    }
                }
            }
            SnackbarHost(
                snackbar,
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 72.dp),
            )
        }
    }
}

/** How Tagi in the header feels about the open tab's run. */
private fun headerMood(hasKey: Boolean, run: AiSongRun?, plan: AiPlanState?): TagiMood = when {
    run?.running == true || plan == AiPlanState.Running -> TagiMood.Thinking
    run?.error != null || plan is AiPlanState.Failed -> TagiMood.Oops
    !hasKey -> TagiMood.Sleepy
    plan is AiPlanState.Done -> if (plan.planned.isEmpty()) TagiMood.Puzzled else TagiMood.Happy
    run != null && run.total > 0 -> if (run.suggestions.isEmpty()) TagiMood.Puzzled else TagiMood.Happy
    else -> TagiMood.Idle
}

@Composable
private fun NoKeyCard(onOpenSettings: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Key, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.ai_no_key), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.ai_open_settings)) }
        }
    }
}

// ---- Tags for songs -----------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SongsPane(
    viewModel: AiViewModel,
    enabled: Boolean,
    scope: AiSongScope,
    onScope: (AiSongScope) -> Unit,
    initialSong: Song?,
    currentSong: Song?,
) {
    val run by viewModel.songRun.collectAsStateWithLifecycle()
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val tagsBySong by viewModel.tagsBySong.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val tagNames = remember(tags) { tags.associate { it.id to it.name } }
    var mode by rememberSaveable { mutableStateOf(AiApplyMode.Merge) }
    // Songs the user unticked; every other changed song is applied.
    var unticked by remember { mutableStateOf(emptySet<Long>()) }

    val untagged = remember(songs, tagsBySong) { songs.filter { tagsBySong[it.id].isNullOrEmpty() } }
    fun songsOf(scope: AiSongScope): List<Song> = when (scope) {
        AiSongScope.Single -> listOfNotNull(initialSong)
        AiSongScope.Playing -> listOfNotNull(currentSong)
        AiSongScope.Untagged -> untagged
        AiSongScope.All -> songs
    }

    // Final tags per answered song, in the chosen mode; only songs whose tags would change.
    val changes = remember(run.suggestions, tagsBySong, mode) {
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
                                add(AiSongScope.Untagged to pluralStringResource(R.plurals.ai_scope_untagged, untagged.size, untagged.size))
                                add(AiSongScope.All to pluralStringResource(R.plurals.ai_scope_all, songs.size, songs.size))
                            }
                            options.forEach { (option, label) ->
                                RadioRow(label = label, selected = scope == option, onClick = { onScope(option) })
                            }
                        }
                    }
                }
            }
            item {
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
                                onClick = { mode = option },
                                shape = SegmentedButtonDefaults.itemShape(index, 2),
                                label = { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                }
            }
            if (started) progressItems(run, onRetry = viewModel::retryFailed, onStop = viewModel::cancelSongs)

            if (started && !run.running && changes.isEmpty() && run.suggestions.isNotEmpty()) {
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
                    onClick = {
                        unticked = emptySet()
                        viewModel.suggestForSongs(songsOf(scope))
                    },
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
                            viewModel.clearSongs()
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.ai_new_run)) }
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
                LinearProgressIndicator(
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

// ---- New tags -----------------------------------------------------------------------------

@Composable
private fun NewTagsPane(
    viewModel: AiViewModel,
    enabled: Boolean,
    offerTagAll: Boolean,
    onTagAll: () -> Unit,
) {
    val plan by viewModel.plan.collectAsStateWithLifecycle()
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    var mode by rememberSaveable { mutableStateOf(viewModel.defaultPlanMode()) }
    var request by rememberSaveable { mutableStateOf("") }
    val language = LocalConfiguration.current.locales[0].getDisplayLanguage(Locale.ENGLISH)

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (offerTagAll) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(stringResource(R.string.ai_next_tag_songs), style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(8.dp))
                            FilledTonalButton(onClick = onTagAll, enabled = enabled) {
                                Text(stringResource(R.string.ai_next_tag_songs_button))
                            }
                        }
                    }
                }
            }
            when (val state = plan) {
                is AiPlanState.Done -> {
                    if (state.planned.isEmpty()) {
                        item {
                            TagiStatus(
                                TagiMood.Puzzled,
                                stringResource(R.string.ai_plan_empty),
                                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }
                    items(state.planned, key = { it.name }) { tag ->
                        PlannedTagRow(
                            tag = tag,
                            checked = tag.name in state.selected,
                            onToggle = { viewModel.togglePlanned(tag.name) },
                        )
                    }
                }

                AiPlanState.Running -> item {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Tagi(TagiMood.Thinking, size = 56.dp, modifier = Modifier.padding(bottom = 8.dp))
                        Text(
                            rememberSpinnerVerb(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            stringResource(R.string.ai_plan_running),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                else -> {
                    item {
                        Card {
                            Column(Modifier.selectableGroup()) {
                                listOf(
                                    Triple(AiTagPlanMode.Setup, R.string.ai_plan_mode_setup, R.string.ai_plan_mode_setup_desc),
                                    Triple(AiTagPlanMode.Extend, R.string.ai_plan_mode_extend, R.string.ai_plan_mode_extend_desc),
                                ).forEach { (option, title, desc) ->
                                    RadioRow(
                                        label = stringResource(title),
                                        subtitle = stringResource(desc),
                                        selected = mode == option,
                                        onClick = { mode = option },
                                    )
                                }
                            }
                        }
                    }
                    item {
                        OutlinedTextField(
                            value = request,
                            onValueChange = { request = it },
                            label = { Text(stringResource(R.string.ai_plan_request)) },
                            placeholder = { Text(stringResource(R.string.ai_plan_request_placeholder)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item { Hint(pluralStringResource(R.plurals.ai_plan_sends, songs.size, songs.size)) }
                    (state as? AiPlanState.Failed)?.let { item { ErrorLine(it.error) } }
                }
            }
        }

        BottomBar {
            when (val state = plan) {
                is AiPlanState.Done -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = viewModel::cancelPlan, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.ai_new_run))
                    }
                    val count = state.selected.size
                    Button(
                        onClick = viewModel::applyPlan,
                        enabled = count > 0,
                        modifier = Modifier.weight(1.4f),
                    ) { Text(pluralStringResource(R.plurals.ai_create_tags, count, count)) }
                }

                AiPlanState.Running -> OutlinedButton(onClick = viewModel::cancelPlan, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.ai_stop))
                }

                else -> Button(
                    onClick = { viewModel.suggestNewTags(mode, language, request) },
                    enabled = enabled && songs.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.ai_start))
                }
            }
        }
    }
}

@Composable
private fun PlannedTagRow(tag: AiPlannedTag, checked: Boolean, onToggle: () -> Unit) {
    val separator = stringResource(R.string.list_separator)
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() }),
    ) {
        Row(Modifier.padding(12.dp)) {
            Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(end = 8.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tag.name, style = MaterialTheme.typography.titleMedium)
                    if (tag.isGroup) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ) {
                            Text(
                                stringResource(R.string.tags_group_label),
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                if (tag.parents.isNotEmpty()) {
                    Detail(stringResource(R.string.ai_plan_parents, tag.parents.joinToString(separator) { it.name }))
                }
                if (tag.children.isNotEmpty()) {
                    Detail(stringResource(R.string.ai_plan_children, tag.children.joinToString(separator) { it.name }))
                }
                if (tag.reason.isNotEmpty()) {
                    Text(
                        tag.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun Detail(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
}

// ---- Shared pieces ------------------------------------------------------------------------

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

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

/** What went wrong, in words for the user. */
@Composable
internal fun aiErrorMessage(error: AiErrorKind): String =
    stringResource(
        when (error) {
            AiErrorKind.NoApiKey -> R.string.ai_error_no_key
            AiErrorKind.InvalidApiKey -> R.string.ai_error_invalid_key
            AiErrorKind.InsufficientBalance -> R.string.ai_error_balance
            AiErrorKind.RateLimited -> R.string.ai_error_rate
            AiErrorKind.Server -> R.string.ai_error_server
            AiErrorKind.Network -> R.string.ai_error_network
            AiErrorKind.BadResponse -> R.string.ai_error_bad
        },
    )

@Composable
private fun ErrorLine(error: AiErrorKind) {
    val text = aiErrorMessage(error)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun BottomBar(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) { content() }
    }
}
