package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.PlatformCount
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.data.match.MatchEnd
import io.github.linnnnnn42.tagtunesa.data.match.MatchPhase
import io.github.linnnnnn42.tagtunesa.data.match.MatchRun
import io.github.linnnnnn42.tagtunesa.data.match.MatchRunner
import io.github.linnnnnn42.tagtunesa.data.match.MatchScope
import io.github.linnnnnn42.tagtunesa.data.match.TrialResult
import io.github.linnnnnn42.tagtunesa.plugins.PluginException
import io.github.linnnnnn42.tagtunesa.ui.AliasQuestion
import io.github.linnnnnn42.tagtunesa.ui.MatchPageState
import io.github.linnnnnn42.tagtunesa.ui.MatchRow
import io.github.linnnnnn42.tagtunesa.ui.MatchViewModel

/**
 * Matching many songs with those of platforms: which ones, how far it is, and what was found, in three
 * groups by how sure it is, to be confirmed. A tap on a song opens what else it could be; its button plays it.
 */
@Composable
internal fun MatchPage(viewModel: MatchViewModel, listening: MatchListening, onOpenSong: (Long) -> Unit, onOpenPlugins: () -> Unit) {
    val state = viewModel.state.collectAsStateWithLifecycle().value
    val run by viewModel.run.collectAsStateWithLifecycle()
    val scope by viewModel.scope.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle(emptyList())
    val question by viewModel.question.collectAsStateWithLifecycle()
    val isConfirming by viewModel.isConfirming.collectAsStateWithLifecycle()
    var isChoosingScope by rememberSaveable { mutableStateOf(false) }
    var isChoosingPlatform by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.confirmed.collect { count ->
            snackbar.showSnackbar(
                if (count == null) {
                    resources.getString(R.string.match_confirm_failed)
                } else {
                    resources.getQuantityString(R.plurals.match_confirmed, count, count)
                },
            )
        }
    }
    question?.let {
        AliasDialog(
            question = it,
            onTry = viewModel::tryPlugin,
            onAccept = viewModel::acceptAlias,
            onSearch = viewModel::searchStrangers.takeIf { state?.finder != null && run !is MatchRun.Running },
            onDismiss = viewModel::closeQuestion,
        )
    }
    if (isChoosingScope) {
        ScopeDialog(
            tags = tags,
            chosen = scope,
            onChoose = {
                viewModel.setScope(it)
                isChoosingScope = false
            },
            onDismiss = { isChoosingScope = false },
        )
    }
    if (isChoosingPlatform && state != null) {
        RetryDialog(
            platforms = state.finders,
            count = state.notFound.size,
            onRetry = {
                viewModel.retryNotFound(it)
                isChoosingPlatform = false
            },
            onDismiss = { isChoosingPlatform = false },
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
    ) {
        Box(Modifier.weight(1f)) {
            if (state != null) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                ) {
                    item(key = "intro") { Note(stringResource(R.string.match_intro)) }
                    if (state.finder == null) {
                        item(key = "no plugin") {
                            val text = if (state.hasPlugins) R.string.match_no_finder else R.string.match_no_plugins
                            PluginNeeded(stringResource(text), onOpenPlugins, Modifier.animateItem())
                        }
                    }
                    item(key = "run") {
                        Column(Modifier.animateItem().padding(top = 12.dp)) {
                            RunSection(
                                state = state,
                                run = run,
                                scopeName = scopeName(scope, tags),
                                onChooseScope = { isChoosingScope = true },
                                onStart = viewModel::start,
                                onStop = viewModel::stop,
                                onDismissEnd = viewModel::dismissEnd,
                            )
                        }
                    }
                    if (state.strangers.isNotEmpty()) {
                        item(key = "strangers") {
                            Column(Modifier.animateItem().padding(top = 20.dp)) { Strangers(state.strangers, viewModel::ask) }
                        }
                    }
                    found(
                        state = state,
                        viewModel = viewModel,
                        listening = listening,
                        canRetry = run !is MatchRun.Running,
                        onRetry = {
                            val only = state.finders.singleOrNull()
                            if (only != null) viewModel.retryNotFound(only) else isChoosingPlatform = true
                        },
                        onOpenSong = onOpenSong,
                    )
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
        val count = state?.ticked?.size ?: 0
        AnimatedVisibility(visible = count > 0, enter = expandVertically(), exit = shrinkVertically()) {
            // The number stays while the bar folds away.
            var shown by remember { mutableIntStateOf(count) }
            LaunchedEffect(count) { if (count > 0) shown = count }
            ConfirmBar(shown, enabled = !isConfirming && count > 0, onConfirm = viewModel::confirm)
        }
    }
}

@Composable
private fun scopeName(scope: MatchScope, tags: List<TagWithCount>): String =
    (scope as? MatchScope.Tagged)?.let { chosen -> tags.find { it.id == chosen.id } }
        ?.let { stringResource(R.string.match_scope_tag, it.name) } ?: stringResource(R.string.match_scope_all)

private fun LazyListScope.found(
    state: MatchPageState,
    viewModel: MatchViewModel,
    listening: MatchListening,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onOpenSong: (Long) -> Unit,
) {
    if (state.certain.isNotEmpty()) {
        item(key = "certain") {
            val isAll = state.certain.all { it.line.isTicked }
            GroupHeading(stringResource(R.string.match_certain), state.certain.size, stringResource(R.string.match_certain_desc), Modifier.animateItem()) {
                TextButton(onClick = { viewModel.setTicked(state.certain, !isAll) }) {
                    Text(stringResource(if (isAll) R.string.plugins_offers_nothing else R.string.plugins_offers_all))
                }
            }
        }
        rows(state.certain, viewModel, listening, onOpenSong)
    }
    if (state.unsure.isNotEmpty()) {
        item(key = "unsure") {
            GroupHeading(stringResource(R.string.match_unsure), state.unsure.size, stringResource(R.string.match_unsure_desc), Modifier.animateItem())
        }
        rows(state.unsure, viewModel, listening, onOpenSong)
    }
    if (state.notFound.isNotEmpty()) {
        item(key = "not found") {
            val text = if (state.finders.size > 1) R.string.match_not_found_desc_switch else R.string.match_not_found_desc
            GroupHeading(stringResource(R.string.match_not_found), state.notFound.size, stringResource(text), Modifier.animateItem()) {
                TextButton(onClick = onRetry, enabled = canRetry && state.finder != null) {
                    Text(stringResource(R.string.match_retry_all))
                }
            }
        }
        rows(state.notFound, viewModel, listening, onOpenSong)
    }
}

private fun LazyListScope.rows(
    rows: List<MatchRow>,
    viewModel: MatchViewModel,
    listening: MatchListening,
    onOpenSong: (Long) -> Unit,
) {
    items(rows, key = { it.line.songId }, contentType = { "song" }) { row ->
        FoundRow(
            row = row,
            listening = listening,
            onClick = { onOpenSong(row.line.songId) },
            onTick = { viewModel.setTicked(listOf(row), it) },
            modifier = Modifier.animateItem(),
        )
    }
}

/** What is missing, and the way to it. */
@Composable
internal fun PluginNeeded(text: String, onOpenPlugins: () -> Unit, modifier: Modifier) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth().padding(top = 12.dp),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 4.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
            TextButton(onClick = onOpenPlugins, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.match_open_plugins))
            }
        }
    }
}

@Composable
private fun RunSection(
    state: MatchPageState,
    run: MatchRun,
    scopeName: String,
    onChooseScope: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onDismissEnd: () -> Unit,
) {
    val isRunning = run is MatchRun.Running
    SettingsSection(title = null) {
        SettingsRow(
            icon = Icons.Rounded.LibraryMusic,
            title = scopeName,
            subtitle = pluralStringResource(R.plurals.match_left, state.left, state.left, state.matched),
            modifier = Modifier.clickable(enabled = !isRunning, onClick = onChooseScope).dimmedUnless(!isRunning),
            trailing = { Text(stringResource(R.string.match_scope_change), color = MaterialTheme.colorScheme.primary) },
        )
        AnimatedVisibility(visible = run is MatchRun.Ended, enter = expandVertically(), exit = shrinkVertically()) {
            var ended by remember { mutableStateOf(run as? MatchRun.Ended) }
            LaunchedEffect(run) { if (run is MatchRun.Ended) ended = run }
            ended?.let { EndedNote(it, onDismissEnd) }
        }
        if (run is MatchRun.Running) {
            Progress(run, run.platform ?: state.finder, onStop)
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.End) {
                Button(onClick = onStart, enabled = state.left > 0) { Text(stringResource(R.string.match_start)) }
            }
        }
    }
}

@Composable
private fun Progress(run: MatchRun.Running, platform: String?, onStop: () -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp)) {
        if (run.total > 0) {
            LinearProgressIndicator(progress = { run.done.toFloat() / run.total }, Modifier.fillMaxWidth().padding(end = 8.dp))
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(end = 8.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val what = when (run.phase) {
                MatchPhase.Files -> stringResource(R.string.match_reading)
                MatchPhase.Searching ->
                    if (platform == null) stringResource(R.string.match_searching) else stringResource(R.string.match_searching_on, platform)
            }
            Text(
                if (run.total > 0) stringResource(R.string.match_progress, what, run.done, run.total) else what,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onStop) { Text(stringResource(R.string.match_stop)) }
        }
    }
}

/** How the last run went; what stopped it comes first. */
@Composable
private fun EndedNote(ended: MatchRun.Ended, onDismiss: () -> Unit) {
    val lines = listOfNotNull(
        when (ended.end) {
            MatchEnd.Done -> stringResource(R.string.match_end_done)
            MatchEnd.Stopped -> stringResource(if (ended.isRetry) R.string.match_end_stopped_retry else R.string.match_end_stopped)
            MatchEnd.NoPlugin -> stringResource(R.string.match_end_no_plugin)
            MatchEnd.PluginFailed -> stringResource(R.string.match_end_failed, searchErrorText(ended.error))
            MatchEnd.OnlyEmpty ->
                stringResource(if (ended.isRetry) R.string.match_end_empty_retry else R.string.match_end_empty, MatchRunner.MAX_EMPTY)
            MatchEnd.Unforeseen -> stringResource(R.string.match_end_unforeseen)
        },
        ended.fromFiles.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.match_end_files, it, it) },
        ended.searched.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.match_end_searched, it, it) },
        ended.failed.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.match_end_errors, it, it) },
    )
    val isBad = ended.end == MatchEnd.PluginFailed || ended.end == MatchEnd.OnlyEmpty || ended.end == MatchEnd.Unforeseen
    Row(Modifier.padding(start = 16.dp, end = 4.dp)) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            lines.forEachIndexed { index, line ->
                Text(
                    line,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (index == 0 && isBad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.alert_close)) }
    }
}

/** Why a plugin has no answer, as the end of a sentence. */
@Composable
internal fun searchErrorText(error: PluginException.Kind?): String = stringResource(
    when (error) {
        PluginException.Kind.TimedOut -> R.string.match_error_time
        PluginException.Kind.Off -> R.string.match_error_off
        PluginException.Kind.NotLoaded, PluginException.Kind.Missing, PluginException.Kind.Unsupported -> R.string.match_error_load
        else -> R.string.match_error_failed
    },
)

/** The platforms that songs are matched on without there being a plugin. */
@Composable
private fun Strangers(platforms: List<PlatformCount>, onAsk: (PlatformCount) -> Unit) {
    SettingsSection(stringResource(R.string.match_strangers)) {
        platforms.forEach { platform ->
            SettingsRow(
                icon = Icons.Rounded.Extension,
                title = pluralStringResource(R.plurals.match_stranger, platform.songCount, platform.songCount, platform.platform),
                subtitle = stringResource(R.string.match_stranger_desc),
                modifier = Modifier.clickable { onAsk(platform) },
            )
        }
    }
}

/** Which plugin knows a platform's songs, tried with some of them before it can be said. */
@Composable
private fun AliasDialog(
    question: AliasQuestion,
    onTry: (String) -> Unit,
    onAccept: () -> Unit,
    /** Null when it can't be done now. */
    onSearch: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val chosen = question.chosen
    val trial = question.trial
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Extension, contentDescription = null) },
        title = { Text(stringResource(R.string.match_alias_title, question.platform)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (question.plugins.isEmpty()) {
                        stringResource(R.string.match_alias_no_plugins, question.platform)
                    } else {
                        stringResource(R.string.match_alias_text, question.platform)
                    },
                )
                Column {
                    question.plugins.forEach { name -> Choice(name, null, isChosen = name == chosen) { onTry(name) } }
                }
                if (chosen != null) {
                    if (trial == null) {
                        Text(stringResource(R.string.match_alias_trying, chosen))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        Trial(trial, chosen)
                    }
                }
                if (onSearch != null) {
                    Column {
                        Text(stringResource(R.string.match_alias_or_search), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = onSearch, contentPadding = PaddingValues(vertical = 8.dp)) {
                            Text(stringResource(R.string.match_alias_search))
                        }
                    }
                }
            }
        },
        confirmButton = {
            val isSame = trial?.verdict == TrialResult.Verdict.Same
            if (question.plugins.isNotEmpty()) {
                TextButton(onClick = onAccept, enabled = trial != null) {
                    Text(
                        stringResource(if (trial == null || isSame) R.string.match_alias_accept else R.string.match_alias_accept_anyway),
                        color = if (trial == null || isSame) Color.Unspecified else MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.alert_cancel)) } },
    )
}

/** What the plugin calls the songs it was tried with, and what that says. */
@Composable
private fun Trial(trial: TrialResult, plugin: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val isSame = trial.verdict == TrialResult.Verdict.Same
        Text(
            when (trial.verdict) {
                TrialResult.Verdict.Same -> stringResource(R.string.match_alias_same, plugin)
                TrialResult.Verdict.Different -> stringResource(R.string.match_alias_different, plugin)
                TrialResult.Verdict.Unknown -> stringResource(R.string.match_alias_unknown, plugin)
            },
            color = if (isSame) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
        trial.songs.forEach { song ->
            Text(
                stringResource(R.string.match_alias_pair, song.title, song.answer ?: stringResource(R.string.match_alias_no_answer)),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** All songs, or those of one of the [tags]. */
@Composable
private fun ScopeDialog(tags: List<TagWithCount>, chosen: MatchScope, onChoose: (MatchScope) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null) },
        title = { Text(stringResource(R.string.match_scope_title)) },
        text = {
            LazyColumn {
                item(key = "all") { Choice(stringResource(R.string.match_scope_all), null, chosen == MatchScope.All) { onChoose(MatchScope.All) } }
                items(tags, key = { it.id }) { tag ->
                    Choice(
                        tag.name,
                        if (tag.isGroup) null else pluralStringResource(R.plurals.songs_count, tag.songCount, tag.songCount),
                        chosen == MatchScope.Tagged(tag.id),
                    ) { onChoose(MatchScope.Tagged(tag.id)) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.alert_cancel)) } },
    )
}

/** On which platform to look once more for the [count] songs that weren't found. */
@Composable
private fun RetryDialog(platforms: List<String>, count: Int, onRetry: (String) -> Unit, onDismiss: () -> Unit) {
    var tapped by rememberSaveable { mutableStateOf<String?>(null) }
    val chosen = tapped?.takeIf { it in platforms } ?: platforms.firstOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.TravelExplore, contentDescription = null) },
        title = { Text(stringResource(R.string.match_retry_title)) },
        text = {
            LazyColumn(Modifier.selectableGroup()) {
                item(key = "text") { Text(pluralStringResource(R.plurals.match_retry_text, count, count), Modifier.padding(bottom = 8.dp)) }
                items(platforms, key = { "on $it" }) { platform -> Choice(platform, null, platform == chosen) { tapped = platform } }
            }
        },
        confirmButton = {
            TextButton(onClick = { chosen?.let(onRetry) }, enabled = chosen != null && count > 0) { Text(stringResource(R.string.match_retry_start)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.alert_cancel)) } },
    )
}

@Composable
internal fun Choice(title: String, details: String?, isChosen: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = isChosen, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 10.dp),
    ) {
        RadioButton(selected = isChosen, onClick = null)
        Column {
            Text(title, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (details != null) Text(details, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun GroupHeading(title: String, count: Int, text: String, modifier: Modifier, action: @Composable () -> Unit = {}) {
    Column(modifier.padding(top = 20.dp, bottom = 4.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "$title · $count",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            action()
        }
        Note(text)
    }
}

/** A song of the library, and under it what was found for it, to be compared at a glance. */
@Composable
private fun FoundRow(row: MatchRow, listening: MatchListening, onClick: () -> Unit, onTick: (Boolean) -> Unit, modifier: Modifier) {
    val line = row.line
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth().padding(vertical = 3.dp),
    ) {
        Row(Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            // Beside the library's song, which it plays, not the found one.
            ListenButton(line.songId, row.title, listening, Modifier.align(Alignment.Top))
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
                ComparedSong(row.title, row.artist ?: stringResource(R.string.player_empty_artist), row.album, row.durationMs)
                if (line.itemId.isNotEmpty()) {
                    Row(Modifier.padding(top = 6.dp)) {
                        Icon(
                            Icons.Rounded.TravelExplore,
                            contentDescription = stringResource(R.string.match_found_on, line.platform),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 2.dp).size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        ComparedSong(
                            title = line.title,
                            artist = line.artist,
                            album = line.album,
                            durationMs = line.durationMs,
                            alias = line.alias,
                            comparedMs = row.durationMs,
                            titleStyle = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            if (line.itemId.isNotEmpty()) {
                val label = stringResource(R.string.match_tick, row.title)
                Checkbox(checked = line.isTicked, onCheckedChange = onTick, modifier = Modifier.semantics { contentDescription = label })
            }
        }
    }
}

@Composable
private fun ConfirmBar(count: Int, enabled: Boolean, onConfirm: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                pluralStringResource(R.plurals.match_ticked, count, count),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = onConfirm, enabled = enabled) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.match_confirm))
            }
        }
    }
}
