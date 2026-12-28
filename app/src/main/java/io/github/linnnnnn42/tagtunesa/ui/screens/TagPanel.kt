package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.FolderTagPlan
import io.github.linnnnnn42.tagtunesa.domain.FolderTagging
import io.github.linnnnnn42.tagtunesa.ui.FolderTagData
import io.github.linnnnnn42.tagtunesa.ui.components.ConfirmDialog
import io.github.linnnnnn42.tagtunesa.ui.components.CoverStack
import io.github.linnnnnn42.tagtunesa.ui.components.icon

/**
 * The panel a tap on a tag opens: the tag with its song count and covers, then what can be done
 * with it. [onByFolder] is null when songs can't carry the tag (a group). [onFindSongs] opens Tagi
 * with the tag and its subtree checked; null for a group with no plain tag under it. [onMove] is
 * null where the system doesn't let apps move files, which the panel says. A tag of the app's own
 * has neither [onFindSongs] nor [onNest].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TagPanelSheet(
    tag: TagWithCount,
    totalSongs: Int,
    childCount: Int,
    covers: List<String>,
    onByFolder: (() -> Unit)?,
    onMove: (() -> Unit)?,
    onFindSongs: (() -> Unit)?,
    onNest: (() -> Unit)?,
    onViewSongs: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tag.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val details = listOfNotNull(
                        stringResource(R.string.tags_group_label).takeIf { tag.isGroup },
                        pluralStringResource(R.plurals.tags_song_count, totalSongs, totalSongs),
                        pluralStringResource(R.plurals.tags_child_count, childCount, childCount).takeIf { childCount > 0 },
                    )
                    Text(
                        details.joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (covers.isNotEmpty()) {
                    Spacer(Modifier.width(16.dp))
                    CoverStack(covers, coverSize = 56.dp)
                } else {
                    Spacer(Modifier.width(16.dp))
                    Box(
                        Modifier
                            .size(48.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        val icon = AppTag.of(tag.id)?.icon ?: Icons.Rounded.Sell
                        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
            if (onByFolder != null) {
                PanelAction(
                    Icons.Rounded.FolderCopy,
                    stringResource(R.string.tag_panel_by_folder),
                    stringResource(R.string.tag_panel_by_folder_desc),
                    onByFolder,
                )
            }
            PanelAction(
                Icons.AutoMirrored.Rounded.DriveFileMove,
                stringResource(R.string.tag_panel_move),
                stringResource(if (onMove != null) R.string.tag_panel_move_desc else R.string.tag_panel_move_needs_android_11),
                onMove,
            )
            if (onFindSongs != null) {
                PanelAction(
                    Icons.Rounded.AutoAwesome,
                    stringResource(R.string.ai_sweep_action),
                    stringResource(R.string.tag_panel_find_desc),
                    onFindSongs,
                )
            }
            if (onNest != null) {
                PanelAction(
                    Icons.Rounded.AccountTree,
                    stringResource(R.string.tags_hierarchy),
                    stringResource(R.string.tag_panel_nest_desc),
                    onNest,
                )
            }
            PanelAction(
                Icons.AutoMirrored.Rounded.QueueMusic,
                stringResource(R.string.tag_panel_view_songs),
                stringResource(R.string.tag_panel_view_songs_desc),
                onViewSongs,
            )
        }
    }
}

/** Without [onClick] it only tells of the action, which can't be used here. */
@Composable
private fun PanelAction(icon: ImageVector, title: String, description: String, onClick: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = onClick != null, role = Role.Button, onClick = onClick ?: {})
            .alpha(if (onClick != null) 1f else 0.6f)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private val StringSetSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })

/**
 * Picks folders to add [tag] to every song of, or to take it off them. A folder includes its
 * subfolders, as in the library scope; each one shows how many of its songs carry the tag.
 * [onApply] gets the songs to change once the user has confirmed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FolderTagSheet(
    tag: TagWithCount,
    data: FolderTagData?,
    onApply: (songIds: Set<Long>, attached: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var chosen by rememberSaveable(tag.id, stateSaver = StringSetSaver) { mutableStateOf(emptySet<String>()) }
    // Which button is waiting for confirmation: add (true) or remove (false).
    var confirming by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val plan: FolderTagPlan? = remember(data, chosen) {
        data?.let { FolderTagging.plan(chosen, it.songs, it.direct, it.viaSubTags) }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding()) {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp)) {
                Text(
                    stringResource(R.string.folder_tag_title, tag.name),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(R.string.folder_tag_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box(
                Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth(),
            ) {
                when {
                    data == null -> CircularProgressIndicator(
                        Modifier
                            .padding(32.dp)
                            .align(Alignment.Center),
                    )

                    data.tree.isEmpty() -> Text(
                        stringResource(R.string.library_folders_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )

                    else -> Column(
                        Modifier
                            .padding(horizontal = 12.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        FolderTree(
                            tree = data.tree,
                            chosen = chosen,
                            onFolders = { chosen = it },
                            keepOne = false,
                            details = { node ->
                                val tagged = data.counts[node.path]?.tagged ?: 0
                                val total = data.counts[node.path]?.total ?: node.songCount
                                pluralStringResource(R.plurals.folder_tag_count, tagged, tagged, total)
                            },
                        )
                    }
                }
            }
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 16.dp)) {
                Text(
                    if (plan == null || chosen.isEmpty()) {
                        stringResource(R.string.folder_tag_none)
                    } else {
                        pluralStringResource(R.plurals.folder_tag_songs, plan.songCount, plan.songCount)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(
                        onClick = { confirming = false },
                        enabled = plan != null && plan.toRemove.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.folder_tag_remove), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = { confirming = true },
                        enabled = plan != null && plan.toAdd.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.folder_tag_add), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    val adding = confirming
    if (adding != null && plan != null) {
        val songs = if (adding) plan.toAdd else plan.toRemove
        val text = if (adding) {
            val already = plan.songCount - plan.toAdd.size
            pluralStringResource(R.plurals.folder_tag_add_message, songs.size, songs.size, tag.name) +
                if (already > 0) "\n" + pluralStringResource(R.plurals.folder_tag_already, already, already) else ""
        } else {
            val kept = plan.keptThroughSubTag.size
            val inherited = plan.inheritedOnly.size
            pluralStringResource(R.plurals.folder_tag_remove_message, songs.size, songs.size, tag.name) +
                (if (kept > 0) "\n" + pluralStringResource(R.plurals.folder_tag_kept, kept, kept) else "") +
                if (inherited > 0) "\n" + pluralStringResource(R.plurals.folder_tag_inherited, inherited, inherited) else ""
        }
        ConfirmDialog(
            icon = Icons.Rounded.FolderCopy,
            title = stringResource(if (adding) R.string.folder_tag_add_title else R.string.folder_tag_remove_title),
            text = text,
            confirmLabel = stringResource(if (adding) R.string.folder_tag_add else R.string.folder_tag_remove),
            onConfirm = { onApply(songs, adding) },
            onDismiss = { confirming = null },
            destructive = !adding,
        )
    }
}
