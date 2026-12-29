package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Upgrade
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.plugins.InstalledPlugin
import io.github.linnnnnn42.tagtunesa.plugins.PluginException
import io.github.linnnnnn42.tagtunesa.plugins.PluginManager
import io.github.linnnnnn42.tagtunesa.plugins.PluginTask
import io.github.linnnnnn42.tagtunesa.plugins.PluginWork
import io.github.linnnnnn42.tagtunesa.plugins.PluginsState
import io.github.linnnnnn42.tagtunesa.ui.components.EmptyState
import io.github.linnnnnn42.tagtunesa.ui.components.NameDialog

/** One line on the settings page. */
@Composable
internal fun pluginsSummary(state: PluginsState?): String {
    val plugins = state?.plugins.orEmpty()
    return if (plugins.isEmpty()) {
        stringResource(R.string.plugins_entry_none)
    } else {
        pluralStringResource(R.plurals.plugins_entry, plugins.size, plugins.size, plugins.count { it.isEnabled })
    }
}

private enum class AddFrom { Link, File }

/**
 * The plugins sub-page of the settings: adding, syncing and updating plugins, and the list of them.
 * What is asked and how things went is in [PluginDialogs].
 */
@Composable
internal fun PluginsPage(
    plugins: PluginManager,
    httpsOnly: Boolean,
    onHttpsOnly: (Boolean) -> Unit,
    listState: LazyListState,
    onOpen: (String) -> Unit,
    onOpenSources: () -> Unit,
    onOpenMatching: () -> Unit,
    onOpenPlaylists: () -> Unit,
) {
    val resolver = LocalContext.current.applicationContext.contentResolver
    val state = plugins.state.collectAsStateWithLifecycle().value ?: return
    val work by plugins.work.collectAsStateWithLifecycle()
    val errors by plugins.errors.collectAsStateWithLifecycle()
    val isIdle = work == PluginWork.Idle

    var noteFor by rememberSaveable { mutableStateOf<AddFrom?>(null) }
    var isAskingLink by rememberSaveable { mutableStateOf(false) }
    // Kept until it has led to something, so that a mistake in it can be mended.
    var link by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(work) {
        if (work is PluginWork.ConfirmPlugin || work is PluginWork.ConfirmSource) link = ""
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) plugins.addFromFile(uri.lastPathSegment.orEmpty()) { resolver.openInputStream(uri) }
    }
    val add: (AddFrom) -> Unit = { from ->
        when (from) {
            AddFrom.Link -> isAskingLink = true
            // Of any type: file managers don't agree on what a .js file is.
            AddFrom.File -> picker.launch(arrayOf("*/*"))
        }
    }
    val start: (AddFrom) -> Unit = { if (state.isNoteRead) add(it) else noteFor = it }
    noteFor?.let { from ->
        PluginNoteDialog(
            onAccept = {
                noteFor = null
                plugins.acceptNote()
                add(from)
            },
            onDismiss = { noteFor = null },
        )
    }
    if (isAskingLink) {
        NameDialog(
            icon = Icons.Rounded.AddLink,
            title = stringResource(R.string.plugins_add_link_title),
            confirmLabel = stringResource(R.string.plugins_add_link_confirm),
            error = null,
            onClearError = {},
            onConfirm = {
                if (it.isNotBlank()) {
                    link = it
                    isAskingLink = false
                    plugins.addFromLink(it)
                }
            },
            onDismiss = { isAskingLink = false },
            initial = link,
            placeholder = "https://",
        )
    }

    val arranger = rememberListArranger(listState, plugins::setOrder)
    val own = state.plugins.map { it.id }
    val order = arranger.shown(own)
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 8.dp,
            bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        ),
    ) {
        item(key = "note") {
            Text(
                stringResource(R.string.plugins_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        item(key = "add") {
            Column(Modifier.padding(top = 20.dp)) {
                AddSection(state, isIdle, plugins, onLink = { start(AddFrom.Link) }, onFile = { start(AddFrom.File) }, onOpenSources) {
                    (work as? PluginWork.Running)?.let { WorkProgress(it, onCancel = plugins::cancel) }
                }
            }
        }
        item(key = "match") {
            Column(Modifier.padding(top = 20.dp)) {
                SettingsSection(stringResource(R.string.plugins_use_section)) {
                    SettingsRow(
                        icon = Icons.Rounded.TravelExplore,
                        title = stringResource(R.string.match_songs),
                        subtitle = stringResource(R.string.match_songs_desc),
                        modifier = Modifier.clickable(onClick = onOpenMatching),
                        trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
                    )
                    SettingsRow(
                        icon = PlaylistsIcon,
                        title = stringResource(R.string.playlists),
                        subtitle = stringResource(R.string.playlists_desc),
                        modifier = Modifier.clickable(onClick = onOpenPlaylists),
                        trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
                    )
                }
            }
        }
        item(key = "https") {
            Column(Modifier.padding(top = 20.dp)) {
                SettingsSection(title = null) {
                    SettingsRow(
                        icon = Icons.Rounded.Lock,
                        title = stringResource(R.string.plugins_https_only),
                        subtitle = stringResource(R.string.plugins_https_only_desc),
                        modifier = Modifier.toggleable(value = httpsOnly, role = Role.Switch, onValueChange = onHttpsOnly),
                        trailing = { Switch(checked = httpsOnly, onCheckedChange = null) },
                    )
                }
            }
        }
        if (state.plugins.isEmpty()) {
            item(key = "none") { EmptyState(stringResource(R.string.plugins_empty), icon = Icons.Rounded.Extension) }
        } else {
            item(key = "heading") {
                Column {
                    Text(
                        "${stringResource(R.string.plugins)} · ${state.plugins.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
                    )
                    if (state.plugins.size > 1) Note(stringResource(R.string.plugins_order_note))
                }
            }
            val rows = order.mapNotNull(state::plugin)
            itemsIndexed(rows, key = { _, plugin -> plugin.id }, contentType = { _, _ -> "plugin" }) { index, plugin ->
                PluginRow(
                    plugin = plugin,
                    error = errors[plugin.id],
                    isFirst = index == 0,
                    isLast = index == rows.lastIndex,
                    isDragged = arranger.dragged == plugin.id,
                    handle = if (rows.size > 1) Modifier.arrangingHandle(arranger, plugin.id, own) else null,
                    onMove = { by -> plugins.setOrder(own.toMutableList().apply { add(index + by, removeAt(index)) }) },
                    onEnabled = { plugins.setEnabled(plugin.id, it) },
                    onClick = { onOpen(plugin.id) },
                    modifier = Modifier.arranged(this, arranger, plugin.id),
                )
            }
        }
    }
}

@Composable
private fun AddSection(
    state: PluginsState,
    isIdle: Boolean,
    plugins: PluginManager,
    onLink: () -> Unit,
    onFile: () -> Unit,
    onOpenSources: () -> Unit,
    progress: @Composable () -> Unit,
) {
    val sources = state.sources.size
    SettingsSection(stringResource(R.string.plugins_add_section)) {
        SettingsRow(
            icon = Icons.Rounded.AddLink,
            title = stringResource(R.string.plugins_add_link),
            subtitle = stringResource(R.string.plugins_add_link_desc),
            modifier = Modifier.clickable(enabled = isIdle, onClick = onLink).dimmedUnless(isIdle),
        )
        SettingsRow(
            icon = Icons.Rounded.FileOpen,
            title = stringResource(R.string.plugins_add_file),
            subtitle = stringResource(R.string.plugins_add_file_desc),
            modifier = Modifier.clickable(enabled = isIdle, onClick = onFile).dimmedUnless(isIdle),
        )
        SettingsRow(
            icon = Icons.Rounded.RssFeed,
            title = stringResource(R.string.plugins_sources),
            subtitle = if (sources == 0) {
                stringResource(R.string.plugins_sources_none)
            } else {
                pluralStringResource(R.plurals.plugins_sources_count, sources, sources)
            },
            modifier = Modifier.clickable(onClick = onOpenSources),
            trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
        )
        val canSync = isIdle && sources > 0
        SettingsRow(
            icon = Icons.Rounded.Sync,
            title = stringResource(R.string.plugins_sync),
            subtitle = stringResource(if (sources == 0) R.string.plugins_sync_no_sources else R.string.plugins_sync_desc),
            modifier = Modifier.clickable(enabled = canSync, onClick = plugins::sync).dimmedUnless(canSync),
        )
        val canUpdate = isIdle && state.plugins.isNotEmpty()
        SettingsRow(
            icon = Icons.Rounded.Upgrade,
            title = stringResource(R.string.plugins_update_all),
            subtitle = stringResource(if (state.plugins.isEmpty()) R.string.plugins_update_none else R.string.plugins_update_all_desc),
            modifier = Modifier.clickable(enabled = canUpdate) { plugins.update() }.dimmedUnless(canUpdate),
        )
        progress()
    }
}

/** What is being done, how far it is, and a way to stop it. */
@Composable
internal fun WorkProgress(work: PluginWork.Running, onCancel: () -> Unit) {
    val what = stringResource(
        when (work.task) {
            PluginTask.Adding -> R.string.plugins_working_adding
            PluginTask.Syncing -> R.string.plugins_working_syncing
            PluginTask.Installing -> R.string.plugins_working_installing
            PluginTask.Updating -> R.string.plugins_working_updating
        },
    )
    Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp)) {
        if (work.total > 1) {
            LinearProgressIndicator(progress = { work.done.toFloat() / work.total }, Modifier.fillMaxWidth().padding(end = 8.dp))
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(end = 8.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (work.total > 1) stringResource(R.string.plugins_working_count, what, work.done + 1, work.total) else what,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onCancel) { Text(stringResource(R.string.alert_cancel)) }
        }
    }
}

/** A plugin of the list, whose rows look like one card together. */
// The handle's modifier isn't the row's own, which it has too.
@Suppress("ModifierParameter")
@Composable
private fun PluginRow(
    plugin: InstalledPlugin,
    error: PluginException.Kind?,
    isFirst: Boolean,
    isLast: Boolean,
    isDragged: Boolean,
    /** Null when there is nothing to put in order. */
    handle: Modifier?,
    /** To another place, so many rows down. */
    onMove: (Int) -> Unit,
    onEnabled: (Boolean) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val top by animateDpAsState(if (isFirst || isDragged) 20.dp else 0.dp, label = "plugin top")
    val bottom by animateDpAsState(if (isLast || isDragged) 20.dp else 0.dp, label = "plugin bottom")
    val shadow by animateDpAsState(if (isDragged) 8.dp else 0.dp, label = "plugin shadow")
    val up = stringResource(R.string.zen_block_up)
    val down = stringResource(R.string.zen_block_down)
    // For screen readers, in place of the handle.
    val moves = if (handle == null) {
        emptyList()
    } else {
        listOfNotNull(
            if (isFirst) null else CustomAccessibilityAction(up) { onMove(-1); true },
            if (isLast) null else CustomAccessibilityAction(down) { onMove(1); true },
        )
    }
    Surface(
        shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = shadow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clickable(onClick = onClick)
                .semantics { customActions = moves }
                .padding(start = if (handle == null) 16.dp else 4.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        ) {
            if (handle != null) {
                Box(handle.size(48.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.DragHandle, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Column(Modifier.weight(1f).dimmedUnless(plugin.isEnabled)) {
                Text(plugin.platform, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    versionLine(plugin.info.version, plugin.info.author),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (error != null) {
                    Text(errorText(error), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            }
            val label = stringResource(R.string.plugins_enable, plugin.platform)
            Switch(
                checked = plugin.isEnabled,
                onCheckedChange = onEnabled,
                modifier = Modifier.padding(start = 12.dp).semantics { contentDescription = label },
            )
        }
    }
}

@Composable
internal fun versionLine(version: String, author: String?): String =
    if (author == null) stringResource(R.string.plugins_version, version) else stringResource(R.string.plugins_version_author, version, author)

/** Why a plugin couldn't be loaded. */
@Composable
internal fun errorText(error: PluginException.Kind): String = stringResource(
    when (error) {
        PluginException.Kind.TimedOut -> R.string.plugins_error_time
        PluginException.Kind.OutOfMemory -> R.string.plugins_error_memory
        PluginException.Kind.Crashed -> R.string.plugins_error_crashed
        PluginException.Kind.Missing -> R.string.plugins_error_missing
        else -> R.string.plugins_error_load
    },
)
