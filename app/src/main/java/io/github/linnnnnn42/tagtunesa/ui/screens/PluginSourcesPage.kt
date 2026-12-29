package io.github.linnnnnn42.tagtunesa.ui.screens

import android.content.ClipData
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.plugins.PluginManager
import io.github.linnnnnn42.tagtunesa.plugins.PluginSource
import io.github.linnnnnn42.tagtunesa.ui.components.ConfirmDialog
import kotlinx.coroutines.launch

/** The lists of plugins the user added, to add, change and delete. */
@Composable
internal fun PluginSourcesPage(plugins: PluginManager) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val state = plugins.state.collectAsStateWithLifecycle().value ?: return
    var isNoteOpen by rememberSaveable { mutableStateOf(false) }
    var isAdding by rememberSaveable { mutableStateOf(false) }
    // The addresses of the ones a dialog is about
    var edited by rememberSaveable { mutableStateOf<String?>(null) }
    var deleted by rememberSaveable { mutableStateOf<String?>(null) }

    Text(
        stringResource(R.string.plugin_sources_intro),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
    SettingsSection(title = null) {
        SettingsRow(
            icon = Icons.Rounded.Add,
            title = stringResource(R.string.plugin_sources_add),
            modifier = Modifier.clickable { if (state.isNoteRead) isAdding = true else isNoteOpen = true },
        )
    }
    if (state.sources.isNotEmpty()) {
        SettingsSection("${stringResource(R.string.plugins_sources)} · ${state.sources.size}") {
            state.sources.forEach { source ->
                SourceRow(
                    source = source,
                    onEdit = { edited = source.url },
                    onCopy = {
                        scope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("link", source.url)))
                            // Later versions show themselves what was copied.
                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                                Toast.makeText(context, R.string.plugin_sources_copied, Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onDelete = { deleted = source.url },
                )
            }
        }
    }

    if (isNoteOpen) {
        PluginNoteDialog(
            onAccept = {
                plugins.acceptNote()
                isAdding = true
            },
            onDismiss = { isNoteOpen = false },
        )
    }
    val editedSource = state.sources.find { it.url == edited }
    if (isAdding || editedSource != null) {
        SourceDialog(
            source = editedSource,
            problemOf = { plugins.sourceProblem(it, edited) },
            onSave = { name, url ->
                plugins.saveSource(name, url, edited)
                isAdding = false
                edited = null
            },
            onDismiss = {
                isAdding = false
                edited = null
            },
        )
    }
    state.sources.find { it.url == deleted }?.let { source ->
        ConfirmDialog(
            icon = Icons.Rounded.Delete,
            title = stringResource(R.string.plugin_sources_delete_title, source.name),
            text = stringResource(R.string.plugin_sources_delete_text),
            confirmLabel = stringResource(R.string.alert_delete),
            onConfirm = { plugins.deleteSource(source.url) },
            onDismiss = { deleted = null },
            destructive = true,
        )
    }
}

@Composable
private fun SourceRow(source: PluginSource, onEdit: () -> Unit, onCopy: () -> Unit, onDelete: () -> Unit) {
    var isMenuOpen by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onEdit).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(source.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                source.url,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
        }
        Box {
            IconButton(onClick = { isMenuOpen = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.plugin_sources_more, source.name))
            }
            DropdownMenu(
                expanded = isMenuOpen,
                onDismissRequest = { isMenuOpen = false },
                // By default it has the color of the card under it.
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                listOf(
                    Triple(R.string.plugin_sources_edit, Icons.Rounded.Edit, onEdit),
                    Triple(R.string.plugin_sources_copy, Icons.Rounded.ContentCopy, onCopy),
                    Triple(R.string.alert_delete, Icons.Rounded.Delete, onDelete),
                ).forEach { (label, icon, action) ->
                    DropdownMenuItem(
                        text = { Text(stringResource(label)) },
                        leadingIcon = { Icon(icon, contentDescription = null) },
                        onClick = {
                            isMenuOpen = false
                            action()
                        },
                    )
                }
            }
        }
    }
}

/** Asks for the name and link of a new source, or those of [source] to change. */
@Composable
private fun SourceDialog(
    source: PluginSource?,
    problemOf: (url: String) -> PluginManager.SourceProblem?,
    onSave: (name: String, url: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(source?.name.orEmpty()) }
    var url by rememberSaveable { mutableStateOf(source?.url.orEmpty()) }
    var problem by rememberSaveable { mutableStateOf<PluginManager.SourceProblem?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.RssFeed, contentDescription = null) },
        title = { Text(stringResource(if (source == null) R.string.plugin_sources_add_title else R.string.plugin_sources_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        problem = null
                    },
                    label = { Text(stringResource(R.string.plugin_sources_link)) },
                    placeholder = { Text("https://") },
                    singleLine = true,
                    isError = problem != null,
                    supportingText = problem?.let {
                        {
                            Text(
                                stringResource(
                                    when (it) {
                                        PluginManager.SourceProblem.BadLink -> R.string.plugins_failure_link
                                        PluginManager.SourceProblem.Known -> R.string.plugins_failure_known_source
                                    },
                                ),
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.plugin_sources_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                problem = problemOf(url)
                if (problem == null) onSave(name, url)
            }) { Text(stringResource(R.string.alert_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.alert_cancel)) } },
    )
}
