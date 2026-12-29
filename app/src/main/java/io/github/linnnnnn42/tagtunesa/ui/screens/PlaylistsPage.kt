package io.github.linnnnnn42.tagtunesa.ui.screens

import android.content.res.Resources
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.ImportedPlaylistLine
import io.github.linnnnnn42.tagtunesa.data.playlist.ImportEnd
import io.github.linnnnnn42.tagtunesa.data.playlist.ImportState
import io.github.linnnnnn42.tagtunesa.data.playlist.PlaylistApplied
import io.github.linnnnnn42.tagtunesa.data.playlist.PlaylistImports
import io.github.linnnnnn42.tagtunesa.data.playlist.PlaylistLimits
import io.github.linnnnnn42.tagtunesa.data.playlist.PlaylistRepository
import io.github.linnnnnn42.tagtunesa.data.playlist.ReadFailure
import io.github.linnnnnn42.tagtunesa.plugins.InstalledPlugin
import io.github.linnnnnn42.tagtunesa.plugins.PluginException
import io.github.linnnnnn42.tagtunesa.plugins.PluginsState
import io.github.linnnnnn42.tagtunesa.plugins.playlistReaders
import io.github.linnnnnn42.tagtunesa.ui.components.ConfirmDialog
import io.github.linnnnnn42.tagtunesa.ui.components.NameDialog
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * The playlists that were imported, to update and take off the list, and a link to import another. What was read
 * is shown on a page of its own ([PlaylistPreviewPage]), which opens once it is there.
 */
@Composable
internal fun PlaylistsPage(
    playlists: PlaylistRepository,
    imports: PlaylistImports,
    plugins: StateFlow<PluginsState?>,
    onOpenPreview: () -> Unit,
    onOpenPlugins: () -> Unit,
) {
    val lines = remember(playlists) { playlists.playlists }.collectAsStateWithLifecycle(null).value
    val state by imports.state.collectAsStateWithLifecycle()
    val pluginsNow = plugins.collectAsStateWithLifecycle().value ?: return
    val readers = pluginsNow.playlistReaders
    var isAskingLink by rememberSaveable { mutableStateOf(false) }
    // Kept until it could be read, so that a mistake in it can be mended.
    var link by rememberSaveable { mutableStateOf("") }
    // Whose it is, if the user said so
    var platform by rememberSaveable { mutableStateOf<String?>(null) }
    var removedId by rememberSaveable { mutableStateOf<Long?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    // Only what was read while this page was watching opens by itself; later it is offered.
    var wasReading by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state) {
        when (val now = state) {
            is ImportState.Reading -> wasReading = true
            is ImportState.Ready -> {
                link = ""
                platform = null
                if (wasReading) onOpenPreview()
                wasReading = false
            }
            is ImportState.Idle -> {
                wasReading = false
                (now.end as? ImportEnd.Applied)?.let {
                    // In the page's scope: this effect ends with the state.
                    scope.launch { snackbar.showSnackbar(appliedText(it.result, resources)) }
                    imports.dismiss()
                }
            }
        }
    }

    if (isAskingLink) {
        LinkDialog(
            readers = readers,
            initial = link,
            initialPlatform = platform,
            onRead = { pasted, chosen ->
                link = pasted
                platform = chosen
                isAskingLink = false
                imports.dismiss()
                imports.read(pasted, chosen)
            },
            onDismiss = { isAskingLink = false },
        )
    }
    lines?.find { it.id == removedId }?.let { line ->
        ConfirmDialog(
            icon = Icons.Rounded.PlaylistRemove,
            title = stringResource(R.string.playlists_remove_title),
            text = stringResource(R.string.playlists_remove_text, line.tagName),
            confirmLabel = stringResource(R.string.playlists_remove_confirm),
            onConfirm = { scope.launch { playlists.remove(line.id) } },
            onDismiss = { removedId = null },
        )
    }

    val isIdle = state is ImportState.Idle
    Box(Modifier.fillMaxSize().navigationBarsPadding()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        ) {
            item(key = "note") { Note(stringResource(R.string.playlists_note)) }
            if (readers.isEmpty()) {
                item(key = "no plugin") { PluginNeeded(stringResource(R.string.playlists_no_plugin), onOpenPlugins, Modifier.animateItem()) }
            }
            item(key = "add") {
                Column(Modifier.animateItem().padding(top = 12.dp)) {
                    SettingsSection(title = null) {
                        val canAdd = isIdle && readers.isNotEmpty()
                        SettingsRow(
                            icon = Icons.Rounded.AddLink,
                            title = stringResource(R.string.playlists_add),
                            modifier = Modifier.clickable(enabled = canAdd) { isAskingLink = true }.dimmedUnless(canAdd),
                        )
                        (state as? ImportState.Reading)?.let { Reading(it, onCancel = imports::cancel) }
                        val end = (state as? ImportState.Idle)?.end
                        AnimatedVisibility(visible = end != null && end !is ImportEnd.Applied, enter = expandVertically(), exit = shrinkVertically()) {
                            // It stays while it folds away.
                            var shown by remember { mutableStateOf(end) }
                            LaunchedEffect(end) { if (end != null) shown = end }
                            Problem(endLines(shown), onDismiss = imports::dismiss)
                        }
                        if (state is ImportState.Ready) Unconfirmed(onContinue = onOpenPreview, onDiscard = imports::cancel)
                    }
                }
            }
            if (!lines.isNullOrEmpty()) {
                item(key = "imported") {
                    Column(Modifier.animateItem().padding(top = 20.dp)) {
                        SettingsSection("${stringResource(R.string.playlists_imported)} · ${lines.size}") {
                            lines.forEach { line ->
                                ImportedRow(line, canUpdate = isIdle, onUpdate = { imports.update(line.id) }, onRemove = { removedId = line.id })
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

/** What an import or update did, for a moment. */
private fun appliedText(done: PlaylistApplied.Done, resources: Resources): String {
    val added = resources.getQuantityString(R.plurals.playlists_added, done.added, done.added, done.tagName)
    val removed = resources.getQuantityString(R.plurals.playlists_removed, done.removed, done.removed, done.tagName)
    return when {
        done.added > 0 && done.removed > 0 -> resources.getString(R.string.playlists_added_and_removed, added, removed)
        done.added > 0 -> added
        done.removed > 0 -> removed
        else -> resources.getString(R.string.playlists_unchanged, done.tagName)
    }
}

/**
 * Asks for the link of a playlist and, where several plugins can read one, whose it is. Under it stands what the
 * chosen one says about where to find the link.
 */
@Composable
private fun LinkDialog(
    readers: List<InstalledPlugin>,
    initial: String,
    initialPlatform: String?,
    onRead: (pasted: String, platform: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val tooLong = stringResource(R.string.playlists_link_too_long)
    val numberAlone = stringResource(R.string.playlists_number_alone)
    var error by remember { mutableStateOf<String?>(null) }
    var platform by rememberSaveable { mutableStateOf(initialPlatform) }
    // Told by the link when the plugin is gone or off by now, or when there is nothing to choose
    val chosen = readers.takeIf { it.size > 1 }?.find { it.platform == platform }
    NameDialog(
        icon = Icons.Rounded.AddLink,
        title = stringResource(R.string.playlists_link_title),
        confirmLabel = stringResource(R.string.playlists_link_confirm),
        error = error,
        onClearError = { error = null },
        onConfirm = {
            when {
                it.trim().length > PlaylistLimits.MAX_LINK -> error = tooLong
                chosen == null && readers.size > 1 && PlaylistImports.isNumber(it) -> error = numberAlone
                it.isNotBlank() -> onRead(it, chosen?.platform)
            }
        },
        onDismiss = onDismiss,
        initial = initial,
        placeholder = "https://",
    ) {
        if (readers.size > 1) {
            Platforms(
                platforms = readers.map { it.platform },
                selected = chosen?.platform,
                onSelect = {
                    platform = it
                    error = null
                },
            )
        }
        Hint(chosen ?: readers.singleOrNull())
    }
}

/** The platforms to choose from; null is to tell it by the link. */
@Composable
private fun Platforms(platforms: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    val choices = listOf(null) + platforms
    // From the one that is chosen, should it be out of sight
    val state = rememberLazyListState(choices.indexOf(selected).coerceAtLeast(0))
    LazyRow(
        state = state,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 8.dp).fillMaxWidth().selectableGroup(),
    ) {
        items(choices, key = { it ?: 0 }) { platform ->
            val isSelected = platform == selected
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(platform) },
                label = { Text(platform ?: stringResource(R.string.playlists_platform_auto), maxLines = 1) },
                leadingIcon = if (isSelected) {
                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                } else {
                    null
                },
                // One of several, not a box to tick.
                modifier = Modifier.semantics { role = Role.RadioButton },
            )
        }
    }
}

/** What [plugin] says about the links it reads. */
@Composable
private fun Hint(plugin: InstalledPlugin?) {
    val text = plugin?.info?.playlistHints.orEmpty().joinToString("\n").ifEmpty { stringResource(R.string.playlists_link_hint) }
    Box(Modifier.padding(top = 8.dp).fillMaxWidth().animateContentSize()) {
        // Each from its top
        key(text) {
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState()),
            )
        }
    }
}

@Composable
private fun Reading(state: ImportState.Reading, onCancel: () -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp)) {
        LinearProgressIndicator(Modifier.fillMaxWidth().padding(end = 8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                state.platform?.let { stringResource(R.string.playlists_reading, it) } ?: stringResource(R.string.playlists_comparing),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onCancel) { Text(stringResource(R.string.alert_cancel)) }
        }
    }
}

/** A playlist was read, but the user left before saying what is to become of it. */
@Composable
private fun Unconfirmed(onContinue: () -> Unit, onDiscard: () -> Unit) {
    Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.playlists_unconfirmed), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = onDiscard) { Text(stringResource(R.string.playlists_discard)) }
        TextButton(onClick = onContinue) { Text(stringResource(R.string.playlists_continue)) }
    }
}

@Composable
private fun Problem(lines: List<String>, onDismiss: () -> Unit) {
    Row(Modifier.padding(start = 16.dp, end = 4.dp)) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            lines.forEachIndexed { index, line ->
                Text(
                    line,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (index == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.alert_close)) }
    }
}

/** What went wrong, and for each plugin that was asked, why. */
@Composable
private fun endLines(end: ImportEnd?): List<String> = when (end) {
    is ImportEnd.Applied, null -> emptyList()
    ImportEnd.NoPlugin -> listOf(stringResource(R.string.playlists_no_plugin))
    is ImportEnd.PlatformGone -> listOf(
        stringResource(
            when (end.kind) {
                PluginException.Kind.Off -> R.string.playlists_platform_off
                PluginException.Kind.Unsupported -> R.string.playlists_platform_unable
                else -> R.string.playlists_platform_gone
            },
            end.platform,
        ),
    )
    is ImportEnd.Unread -> listOf(stringResource(R.string.playlists_unread)) + end.failures.map {
        stringResource(R.string.playlists_unread_reason, it.platform, reasonOf(it))
    }
    ImportEnd.PlatformNeeded -> listOf(stringResource(R.string.playlists_number_alone))
    ImportEnd.Unforeseen -> listOf(stringResource(R.string.playlists_unforeseen))
}

@Composable
private fun reasonOf(failure: ReadFailure): String = failure.said ?: when (failure.kind) {
    null -> stringResource(R.string.playlists_reason_empty)
    PluginException.Kind.BadAnswer, PluginException.Kind.OutOfMemory -> stringResource(R.string.playlists_reason_answer)
    else -> searchErrorText(failure.kind)
}

@Composable
private fun ImportedRow(line: ImportedPlaylistLine, canUpdate: Boolean, onUpdate: () -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(line.tagName, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                pluralStringResource(R.plurals.playlists_line, line.songCount, line.platform, line.songCount, line.foundCount),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (line.tagId == null) {
                Text(
                    stringResource(if (line.isGroup) R.string.playlists_tag_grouped else R.string.playlists_tag_gone),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        TextButton(onClick = onUpdate, enabled = canUpdate) { Text(stringResource(R.string.playlists_update)) }
        IconButton(onClick = onRemove, enabled = canUpdate) {
            Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.playlists_remove, line.tagName))
        }
    }
}

/** The icon of the page's entry. */
internal val PlaylistsIcon = Icons.AutoMirrored.Rounded.PlaylistAddCheck
