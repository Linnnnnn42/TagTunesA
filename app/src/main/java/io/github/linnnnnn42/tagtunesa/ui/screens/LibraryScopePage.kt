package io.github.linnnnnn42.tagtunesa.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.AppSettings
import io.github.linnnnnn42.tagtunesa.data.LibraryScope
import io.github.linnnnnn42.tagtunesa.domain.FolderNode
import io.github.linnnnnn42.tagtunesa.domain.LibraryFolders
import io.github.linnnnnn42.tagtunesa.domain.LibraryFolders.Check

/**
 * The folders the library is limited to: the user's choice among the folders that hold songs, or
 * by default the Music folders. Chosen folders that no longer hold any song are left out, and if
 * that leaves none, the defaults apply.
 */
internal fun chosenFolders(settings: AppSettings, tree: List<FolderNode>): Set<String> {
    val present = tree.mapTo(HashSet()) { it.path }
    return settings.libraryFolders?.filterTo(HashSet()) { it in present }?.takeIf { it.isNotEmpty() }
        ?: LibraryFolders.defaults(tree)
}

/** A folder's name as the user knows it: storage volumes get a readable name. */
@Composable
private fun folderLabel(node: FolderNode): String = when {
    !node.isVolume -> node.name
    LibraryFolders.isInternal(node.path) -> stringResource(R.string.library_storage_internal)
    else -> stringResource(R.string.library_storage_card, node.name)
}

/** One line on the settings page: all music, or the chosen folders' names. */
@Composable
internal fun libraryScopeSummary(settings: AppSettings, tree: List<FolderNode>): String {
    if (settings.libraryScope == LibraryScope.All) return stringResource(R.string.library_scope_all)
    val byPath = tree.associateBy { it.path }
    val names = chosenFolders(settings, tree).sorted().mapNotNull { byPath[it] }.map { folderLabel(it) }
    return names.joinToString(stringResource(R.string.library_folder_separator))
        .ifEmpty { stringResource(R.string.library_scope_folders) }
}

/** The library scope sub-page of the settings: all music, or chosen folders from a tree. */
@Composable
internal fun LibraryScopePage(
    settings: AppSettings,
    tree: List<FolderNode>,
    onScope: (LibraryScope) -> Unit,
    onFolders: (Set<String>) -> Unit,
) {
    SettingsSection(stringResource(R.string.library_scope)) {
        Column(Modifier.selectableGroup()) {
            listOf(
                Triple(LibraryScope.Folders, R.string.library_scope_folders, R.string.library_scope_folders_desc),
                Triple(LibraryScope.All, R.string.library_scope_all, R.string.library_scope_all_desc),
            ).forEach { (scope, label, desc) ->
                SettingsRow(
                    icon = if (scope == LibraryScope.Folders) Icons.Rounded.FolderSpecial else Icons.Rounded.LibraryMusic,
                    title = stringResource(label),
                    subtitle = stringResource(desc),
                    modifier = Modifier.selectable(
                        selected = settings.libraryScope == scope,
                        role = Role.RadioButton,
                        onClick = { onScope(scope) },
                    ),
                    trailing = { RadioButton(selected = settings.libraryScope == scope, onClick = null) },
                )
            }
        }
    }

    if (settings.libraryScope == LibraryScope.Folders) {
        SettingsSection(stringResource(R.string.library_folders)) {
            if (tree.isEmpty()) {
                Text(
                    stringResource(R.string.library_folders_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            } else {
                FolderTree(tree, chosenFolders(settings, tree), onFolders)
            }
        }
    }
    Text(
        stringResource(R.string.library_scope_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

/**
 * The folders of [tree] to tick, [chosen] ticked; a folder includes its subfolders. With
 * [keepOne], the last folder can't be unticked. [details] is the line under each folder's name:
 * by default how many songs it holds.
 */
@Composable
internal fun FolderTree(
    tree: List<FolderNode>,
    chosen: Set<String>,
    onFolders: (Set<String>) -> Unit,
    keepOne: Boolean = true,
    details: @Composable (FolderNode) -> String = {
        pluralStringResource(R.plurals.library_folder_songs, it.songCount, it.songCount)
    },
) {
    // Volumes start open, so their top folders (Music, Download…) show right away; the chosen
    // folders' parents too, so every choice is in sight.
    val initiallyOpen = remember(tree) {
        tree.filter { it.isVolume }.mapTo(HashSet()) { it.path } +
            tree.filter { node -> chosen.any { it != node.path && LibraryFolders.isUnder(it, node.path) } }.map { it.path }
    }
    var open by rememberSaveable { mutableStateOf<List<String>?>(null) }
    val openSet = open?.toSet() ?: initiallyOpen
    val byPath = remember(tree) { tree.associateBy { it.path } }
    val context = LocalContext.current

    Column {
        tree.forEach { node ->
            // Shown when every folder above it is open.
            var parent = node.parent
            while (parent != null) {
                if (parent !in openSet) return@forEach
                parent = byPath[parent]?.parent
            }
            val check = LibraryFolders.check(chosen, node.path)
            val isOpen = node.path in openSet
            FolderRow(
                node = node,
                details = details(node),
                check = check,
                isOpen = isOpen,
                onToggle = {
                    val next = LibraryFolders.toggle(chosen, node.path, tree, keepOne)
                    if (next != chosen) {
                        onFolders(next)
                    } else {
                        // Say why nothing changed, rather than leave the tap unanswered.
                        val reason = if (check == Check.On) R.string.library_folders_keep_one else R.string.library_folders_parent_songs
                        Toast.makeText(context, reason, Toast.LENGTH_SHORT).show()
                    }
                },
                onOpen = { open = (if (isOpen) openSet - node.path else openSet + node.path).toList() },
            )
        }
    }
}

@Composable
private fun FolderRow(
    node: FolderNode,
    details: String,
    check: Check,
    isOpen: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
) {
    val label = folderLabel(node)
    val state = when (check) {
        Check.On, Check.Inherited -> ToggleableState.On
        Check.Partial -> ToggleableState.Indeterminate
        Check.Off -> ToggleableState.Off
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .triStateToggleable(state = state, role = Role.Checkbox, onClick = onToggle)
            // Indents stop deepening after a few levels, so deep folders keep room for their names.
            // The checkbox has some space of its own.
            .padding(start = 8.dp + 16.dp * node.depth.coerceAtMost(MAX_INDENT), end = 14.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (node.hasChildren) {
            IconButton(onClick = onOpen) {
                Icon(
                    if (isOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = stringResource(if (isOpen) R.string.tags_collapse else R.string.tags_expand, label),
                )
            }
        } else {
            Spacer(Modifier.width(48.dp))
        }
        Icon(
            when {
                !node.isVolume -> Icons.Rounded.Folder
                LibraryFolders.isInternal(node.path) -> Icons.Rounded.PhoneAndroid
                else -> Icons.Rounded.SdCard
            },
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            // A joined path keeps both ends: the last folder is the one most easily recognized.
            Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(
                details,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        // The row carries the toggle.
        TriStateCheckbox(state = state, onClick = null)
    }
}

/** Deeper folders are indented no further than this many levels. */
private const val MAX_INDENT = 4
