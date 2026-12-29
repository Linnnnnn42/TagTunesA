package io.github.linnnnnn42.tagtunesa.ui.screens

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Upgrade
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.plugins.InstalledPlugin
import io.github.linnnnnn42.tagtunesa.plugins.PageFormat
import io.github.linnnnnn42.tagtunesa.plugins.PlatformType
import io.github.linnnnnn42.tagtunesa.plugins.PluginInfo
import io.github.linnnnnn42.tagtunesa.plugins.PluginManager
import io.github.linnnnnn42.tagtunesa.plugins.PluginMethod
import io.github.linnnnnn42.tagtunesa.plugins.PluginVariable
import io.github.linnnnnn42.tagtunesa.plugins.PluginWork
import io.github.linnnnnn42.tagtunesa.ui.components.ConfirmDialog
import io.github.linnnnnn42.tagtunesa.ui.components.InfoLabel
import io.github.linnnnnn42.tagtunesa.ui.components.NameDialog

/** The plugin [id]: what it is and can do, what it is given and whom it asks. [onGone] once it's deleted. */
@Composable
internal fun PluginPage(plugins: PluginManager, id: String, onGone: () -> Unit) {
    val state = plugins.state.collectAsStateWithLifecycle().value ?: return
    val plugin = state.plugin(id)
    LaunchedEffect(plugin == null) { if (plugin == null) onGone() }
    if (plugin == null) return
    val work by plugins.work.collectAsStateWithLifecycle()
    val error = plugins.errors.collectAsStateWithLifecycle().value[id]
    var isDeleting by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(plugin.platform, style = MaterialTheme.typography.headlineSmall)
        Text(
            versionLine(plugin.info.version, plugin.info.author),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Origin(plugin.links.firstOrNull())
        if (error != null) {
            Text(errorText(error), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        plugin.info.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp)) }
    }
    SettingsSection(title = null) {
        SettingsRow(
            icon = Icons.Rounded.PowerSettingsNew,
            title = stringResource(R.string.plugin_enabled),
            modifier = Modifier.toggleable(value = plugin.isEnabled, role = Role.Switch) { plugins.setEnabled(id, it) },
            trailing = { Switch(checked = plugin.isEnabled, onCheckedChange = null) },
        )
    }
    SettingsSection(stringResource(R.string.plugin_abilities)) { Abilities(abilities(plugin.info)) }
    if (plugin.info.variables.isNotEmpty()) Variables(plugin, onSet = { key, value -> plugins.setVariable(id, key, value) })
    Aliases(state.aliasesOf(plugin.platform), onRemove = plugins::removeAlias)
    state.pageOf(plugin.platform)?.let { SongPages(it, onSet = { page -> plugins.setPage(plugin.platform, page) }) }
    Hosts(plugins, id, work)
    SettingsSection(stringResource(R.string.plugin_manage)) {
        val isIdle = work == PluginWork.Idle
        SettingsRow(
            icon = Icons.Rounded.Upgrade,
            title = stringResource(R.string.plugin_update),
            subtitle = stringResource(R.string.plugin_update_desc),
            modifier = Modifier.clickable(enabled = isIdle) { plugins.update(id) }.dimmedUnless(isIdle),
        )
        (work as? PluginWork.Running)?.let { WorkProgress(it, onCancel = plugins::cancel) }
        SettingsRow(
            icon = Icons.Rounded.Delete,
            title = stringResource(R.string.plugin_delete),
            modifier = Modifier.clickable { isDeleting = true },
        )
    }

    if (isDeleting) {
        ConfirmDialog(
            icon = Icons.Rounded.Delete,
            title = stringResource(R.string.plugin_delete_title, plugin.platform),
            text = stringResource(R.string.plugin_delete_text),
            confirmLabel = stringResource(R.string.alert_delete),
            onConfirm = { plugins.delete(id) },
            onDismiss = { isDeleting = false },
            destructive = true,
        )
    }
}

/** The platforms of other names whose songs this plugin is asked about, as the user said. */
@Composable
private fun Aliases(names: List<String>, onRemove: (String) -> Unit) {
    var removed by rememberSaveable { mutableStateOf<String?>(null) }
    if (names.isNotEmpty()) {
        SettingsSection(stringResource(R.string.plugin_aliases)) {
            names.forEach { name ->
                SettingsRow(
                    icon = Icons.Rounded.TravelExplore,
                    title = name,
                    trailing = {
                        IconButton(onClick = { removed = name }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.plugin_alias_remove, name))
                        }
                    },
                )
            }
            Note(stringResource(R.string.plugin_aliases_note))
        }
    }
    removed?.let { name ->
        ConfirmDialog(
            icon = Icons.Rounded.TravelExplore,
            title = stringResource(R.string.plugin_alias_remove_title, name),
            text = stringResource(R.string.plugin_alias_remove_text),
            confirmLabel = stringResource(R.string.plugin_alias_remove_confirm),
            onConfirm = { onRemove(name) },
            onDismiss = { removed = null },
        )
    }
}

/** What the web pages of the platform's songs are called, once the user has shown the app one: see [PageLinkDialog]. */
@Composable
private fun SongPages(page: PageFormat, onSet: (PageFormat?) -> Unit) {
    var isEditing by rememberSaveable { mutableStateOf(false) }
    var isWrong by rememberSaveable { mutableStateOf(false) }
    var isClearing by rememberSaveable { mutableStateOf(false) }
    SettingsSection(stringResource(R.string.plugin_pages)) {
        SettingsRow(
            icon = Icons.Rounded.Link,
            title = page.link,
            modifier = Modifier.clickable(onClickLabel = stringResource(R.string.plugin_pages_edit)) { isEditing = true },
            trailing = {
                IconButton(onClick = { isClearing = true }) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.plugin_pages_clear))
                }
            },
        )
        Note(stringResource(R.string.plugin_pages_note, PageFormat.PLACE))
    }
    if (isEditing) {
        val close = {
            isEditing = false
            isWrong = false
        }
        NameDialog(
            icon = Icons.Rounded.Link,
            title = stringResource(R.string.plugin_pages_edit),
            confirmLabel = stringResource(R.string.alert_save),
            error = if (isWrong) stringResource(R.string.plugin_pages_wrong, PageFormat.PLACE) else null,
            onClearError = { isWrong = false },
            onConfirm = { typed ->
                val changed = PageFormat.of(typed.trim(), page.field)
                if (changed == null) {
                    isWrong = true
                } else {
                    onSet(changed)
                    close()
                }
            },
            onDismiss = close,
            initial = page.link,
        )
    }
    if (isClearing) {
        ConfirmDialog(
            icon = Icons.Rounded.Link,
            title = stringResource(R.string.plugin_pages_clear_title),
            text = stringResource(R.string.plugin_pages_clear_text),
            confirmLabel = stringResource(R.string.plugin_pages_clear_confirm),
            onConfirm = { onSet(null) },
            onDismiss = { isClearing = false },
        )
    }
}

/** Where the plugin comes from: its [link], or else a file. */
@Composable
private fun Origin(link: String?) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.semantics(mergeDescendants = true) {},
    ) {
        Icon(
            if (link != null) Icons.Rounded.Link else Icons.Rounded.Description,
            contentDescription = stringResource(R.string.plugin_from),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Text(
            link ?: stringResource(R.string.plugins_confirm_from_file),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** What the plugin can do, a label for each; or that there is nothing. */
@Composable
private fun Abilities(abilities: List<String>) {
    if (abilities.isEmpty()) {
        Remark(stringResource(R.string.plugin_abilities_none))
        return
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        abilities.forEach { InfoLabel(it) }
    }
}

/** Says that a section has nothing to show. */
@Composable
private fun Remark(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

@Composable
private fun abilities(info: PluginInfo): List<String> {
    val separator = stringResource(R.string.list_separator)
    return PluginMethod.entries.filter { it in info.methods }.map { method ->
        when (method) {
            PluginMethod.Search -> {
                val types = info.searchTypes.orEmpty().sorted().map { stringResource(nameOf(it)) }
                if (types.isEmpty()) {
                    stringResource(R.string.plugin_can_search)
                } else {
                    stringResource(R.string.plugin_can_search_for, types.joinToString(separator))
                }
            }
            PluginMethod.MusicInfo -> stringResource(R.string.plugin_can_info)
            PluginMethod.Lyrics -> stringResource(R.string.plugin_can_lyrics)
            PluginMethod.AlbumInfo -> stringResource(R.string.plugin_can_album)
            PluginMethod.ArtistWorks -> stringResource(R.string.plugin_can_artist)
            PluginMethod.ImportSong -> stringResource(R.string.plugin_can_import_song)
            PluginMethod.ImportPlaylist -> stringResource(R.string.plugin_can_import_playlist)
            PluginMethod.PlaylistInfo -> stringResource(R.string.plugin_can_playlist)
            PluginMethod.Comments -> stringResource(R.string.plugin_can_comments)
        }
    }
}

private fun nameOf(type: PlatformType): Int = when (type) {
    PlatformType.Song -> R.string.plugin_type_songs
    PlatformType.Album -> R.string.plugin_type_albums
    PlatformType.Artist -> R.string.plugin_type_artists
    PlatformType.Playlist -> R.string.plugin_type_playlists
    PlatformType.Lyrics -> R.string.plugin_type_lyrics
}

/** What the plugin asks for. The values, passwords maybe, only show while they are edited. */
@Composable
private fun Variables(plugin: InstalledPlugin, onSet: (key: String, value: String) -> Unit) {
    var editedKey by rememberSaveable { mutableStateOf<String?>(null) }
    SettingsSection(stringResource(R.string.plugin_variables)) {
        plugin.info.variables.forEach { variable ->
            val isSet = !plugin.variables[variable.key].isNullOrEmpty()
            SettingsRow(
                icon = Icons.Rounded.Tune,
                title = variable.name,
                subtitle = stringResource(if (isSet) R.string.plugin_variable_set else R.string.plugin_variable_unset),
                modifier = Modifier.clickable { editedKey = variable.key },
            )
        }
        Note(stringResource(R.string.plugin_variables_note))
    }
    plugin.info.variables.find { it.key == editedKey }?.let { variable ->
        VariableDialog(
            variable = variable,
            value = plugin.variables[variable.key].orEmpty(),
            onSave = {
                onSet(variable.key, it)
                editedKey = null
            },
            onDismiss = { editedKey = null },
        )
    }
}

@Composable
private fun VariableDialog(variable: PluginVariable, value: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    NameDialog(
        icon = Icons.Rounded.Tune,
        title = variable.name,
        confirmLabel = stringResource(R.string.alert_save),
        error = null,
        onClearError = {},
        onConfirm = { onSave(it.replace(LINE_BREAKS, "").trim()) },
        onDismiss = onDismiss,
        initial = value,
    ) {
        variable.hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
    }
}

/** The hosts the plugin contacted, a few until all are asked for. Read again after each [work]. */
@Composable
private fun Hosts(plugins: PluginManager, id: String, work: PluginWork) {
    val context = LocalContext.current
    var isAll by rememberSaveable { mutableStateOf(false) }
    val hosts by produceState<List<Pair<String, Long>>?>(null, id, work == PluginWork.Idle) { value = plugins.hosts(id) }
    val found = hosts ?: return
    SettingsSection(stringResource(R.string.plugin_hosts)) {
        if (found.isEmpty()) Remark(stringResource(R.string.plugin_hosts_none))
        Column(Modifier.padding(vertical = if (found.isEmpty()) 0.dp else 6.dp)) {
            (if (isAll) found else found.take(FEW_HOSTS)).forEach { (host, time) ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Text(host, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(
                        DateUtils.formatDateTime(context, time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (!isAll && found.size > FEW_HOSTS) {
            TextButton(onClick = { isAll = true }, modifier = Modifier.padding(horizontal = 4.dp)) {
                Text(stringResource(R.string.plugin_hosts_all, found.size))
            }
        }
    }
}

private const val FEW_HOSTS = 8
private val LINE_BREAKS = Regex("[\\r\\n]+")
