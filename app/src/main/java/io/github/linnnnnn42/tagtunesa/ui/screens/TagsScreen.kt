package io.github.linnnnnn42.tagtunesa.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.TagFinding
import io.github.linnnnnn42.tagtunesa.domain.TagTreeRow
import io.github.linnnnnn42.tagtunesa.ui.ArtistsViewModel
import io.github.linnnnnn42.tagtunesa.ui.MoveViewModel
import io.github.linnnnnn42.tagtunesa.ui.TagEvent
import io.github.linnnnnn42.tagtunesa.ui.TagsViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.ConfirmDialog
import io.github.linnnnnn42.tagtunesa.ui.components.EmptyState
import io.github.linnnnnn42.tagtunesa.ui.components.NameDialog
import io.github.linnnnnn42.tagtunesa.ui.components.NewTagDialog
import io.github.linnnnnn42.tagtunesa.ui.components.errorMessage
import io.github.linnnnnn42.tagtunesa.ui.components.label
import io.github.linnnnnn42.tagtunesa.ui.components.message
import io.github.linnnnnn42.tagtunesa.ui.components.TabHeader
import io.github.linnnnnn42.tagtunesa.ui.components.scrollToTop
import kotlinx.coroutines.launch

private val StringSetSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })
private val LongSetSaver = listSaver<Set<Long>, Long>(save = { it.toList() }, restore = { it.toSet() })

@Composable
fun TagsScreen(
    viewModel: TagsViewModel,
    moveViewModel: MoveViewModel,
    artistsViewModel: ArtistsViewModel,
    snackbar: SnackbarHostState,
    bottomInset: Dp,
    onOpenAi: () -> Unit,
    onFindSongs: (tagId: Long) -> Unit,
    onViewSongs: (tagId: Long) -> Unit,
    onOpenArtists: () -> Unit,
) {
    val resources = LocalResources.current
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val waitingCounts by viewModel.waitingCounts.collectAsStateWithLifecycle()
    val graph by viewModel.graph.collectAsStateWithLifecycle()
    val totals by viewModel.totalSongCounts.collectAsStateWithLifecycle()
    val covers by viewModel.covers.collectAsStateWithLifecycle()
    val appTags by viewModel.appTags.collectAsStateWithLifecycle()
    val artistCount by artistsViewModel.count.collectAsStateWithLifecycle()
    val tagsById = remember(tags) { tags.associateBy { it.id } }
    // The app's tag that songs can be given, for the panel and what opens from it: like a tag of the
    // user's there, under its name in the app's language.
    val givenAppTags = appTags.filter { it.tag.onSongs }.associate { (tag, songCount) ->
        tag.id to TagWithCount(tag.id, tag.label(), filterState = 0, createdAt = 0, isGroup = false, songCount, tag.key)
    }

    var adding by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<TagWithCount?>(null) }
    var renameError by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<List<Long>?>(null) }
    var nestingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var nestError by remember { mutableStateOf<String?>(null) }
    var confirmGroup by remember { mutableStateOf<TagWithCount?>(null) }
    // The tag whose panel is open, the one whose folder picker is, and the one whose songs are to move.
    var panelId by rememberSaveable { mutableStateOf<Long?>(null) }
    var folderTagId by rememberSaveable { mutableStateOf<Long?>(null) }
    var movingTagId by rememberSaveable { mutableStateOf<Long?>(null) }
    // Sub-tags are shown unless their parent row is collapsed.
    var collapsed by rememberSaveable(stateSaver = StringSetSaver) { mutableStateOf(emptySet<String>()) }
    // Selection mode is for batch actions; single-tag actions live in the tag's panel and swipe menu.
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable(stateSaver = LongSetSaver) { mutableStateOf(emptySet<Long>()) }
    val selectedIds = remember(selected, tagsById) { selected.filterTo(mutableSetOf()) { it in tagsById } }
    var openKey by remember { mutableStateOf<String?>(null) }

    val rows = remember(graph, tags, collapsed) {
        // The graph may lag one emission behind the tag list; show new tags at the top level meanwhile.
        graph.rows(collapsed) + tags.filter { it.id !in graph }.map { TagTreeRow(listOf(it.id), false) }
    }

    fun exitSelection() {
        selecting = false
        selected = emptySet()
    }

    fun toggleSelected(id: Long) {
        selected = if (id in selected) selected - id else selected + id
    }

    val listState = rememberLazyListState()
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) openKey = null
    }
    LaunchedEffect(tags.isEmpty()) {
        if (tags.isEmpty()) exitSelection()
    }
    BackHandler(enabled = selecting || openKey != null) {
        exitSelection()
        openKey = null
    }
    val scope = rememberCoroutineScope()

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val message = when (event) {
                is TagEvent.InvalidName -> event.error.message(resources)
                TagEvent.RenameFailed -> resources.getString(R.string.tags_error_fail_rename)
                TagEvent.DeleteFailed -> resources.getString(R.string.tags_error_fail_delete)
                TagEvent.WouldCycle -> resources.getString(R.string.tags_error_cycle)
                TagEvent.HierarchyFailed -> resources.getString(R.string.tags_error_fail_hierarchy)
                TagEvent.GroupFailed -> resources.getString(R.string.tags_error_fail_group)
                TagEvent.BulkTagFailed -> resources.getString(R.string.folder_tag_failed)
                is TagEvent.Deleted -> {
                    val deleted = event.deleted
                    scope.launch {
                        val result = snackbar.showSnackbar(
                            message = if (deleted.size == 1) {
                                resources.getString(R.string.tags_deleted, deleted.single().tag.name)
                            } else {
                                resources.getQuantityString(R.plurals.tags_deleted_many, deleted.size, deleted.size)
                            },
                            actionLabel = resources.getString(R.string.alert_undo),
                            duration = SnackbarDuration.Long,
                            withDismissAction = true,
                        )
                        if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete(deleted)
                    }
                    null
                }
            }
            if (message != null) {
                when {
                    nestingId != null -> nestError = message
                    renaming != null -> renameError = message
                    else -> scope.launch { snackbar.showSnackbar(message) }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        TabHeader(
            title = stringResource(R.string.tab_tags),
            icon = Icons.Rounded.Sell,
            onDoubleTap = { scope.launch { listState.scrollToTop() } },
            subtitle = if (selecting) {
                pluralStringResource(R.plurals.tags_selected_count, selectedIds.size, selectedIds.size)
            } else {
                pluralStringResource(R.plurals.tags_count, tags.size, tags.size)
            },
            actions = {
                val primary = MaterialTheme.colorScheme.primary
                if (selecting) {
                    val allSelected = selectedIds.size == tags.size
                    IconButton(onClick = { selected = if (allSelected) emptySet() else tagsById.keys.toSet() }) {
                        Icon(
                            if (allSelected) Icons.Rounded.Deselect else Icons.Rounded.SelectAll,
                            contentDescription = stringResource(
                                if (allSelected) R.string.tags_deselect_all else R.string.tags_select_all,
                            ),
                            tint = primary,
                        )
                    }
                    IconButton(onClick = { deleting = selectedIds.toList() }, enabled = selectedIds.isNotEmpty()) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = stringResource(R.string.alert_delete),
                            tint = if (selectedIds.isNotEmpty()) MaterialTheme.colorScheme.error else LocalContentColor.current,
                        )
                    }
                    IconButton(onClick = ::exitSelection) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.tags_select_done), tint = primary)
                    }
                } else {
                    IconButton(onClick = onOpenAi) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = stringResource(R.string.ai_title), tint = primary)
                    }
                    if (tags.isNotEmpty()) {
                        IconButton(onClick = {
                            selecting = true
                            openKey = null
                        }) {
                            Icon(Icons.Rounded.Checklist, contentDescription = stringResource(R.string.tags_select), tint = primary)
                        }
                    }
                    IconButton(onClick = {
                        adding = true
                        openKey = null
                    }) {
                        Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.tags_new_title), tint = primary)
                    }
                }
            },
        )

        // The cover stacks hold still while the list scrolls, so scrolling stays smooth.
        val coversPaused = remember(listState) { { listState.isScrollInProgress } }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = bottomInset + 16.dp),
        ) {
            // The app's own tags first, read-only: a tap shows their songs, or the panel of the one
            // that songs can be given. The way to the artists ends their card.
            itemsIndexed(appTags, key = { _, summary -> "app/" + summary.tag.key }) { index, summary ->
                AppTagRow(
                    summary = summary,
                    firstInCard = index == 0,
                    coverPhaseMs = index % 4 * 700L,
                    coversPaused = coversPaused,
                    enabled = !selecting,
                    onOpen = {
                        openKey = null
                        if (summary.tag.onSongs) panelId = summary.tag.id else onViewSongs(summary.tag.id)
                    },
                )
            }
            item(key = "app/artists") {
                ArtistsRow(
                    count = artistCount,
                    firstInCard = appTags.isEmpty(),
                    enabled = !selecting,
                    onOpen = {
                        openKey = null
                        onOpenArtists()
                    },
                )
            }
            if (tags.isEmpty()) {
                item {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        EmptyState(stringResource(R.string.tags_list_empty), icon = Icons.Rounded.Sell)
                        FilledTonalButton(onClick = { adding = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.tags_new_title))
                        }
                    }
                }
            }
            itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
                val tag = tagsById[row.tagId] ?: return@itemsIndexed
                val next = rows.getOrNull(index + 1)
                TagRow(
                    tag = tag,
                    row = row,
                    firstInCard = row.depth == 0,
                    lastInCard = next == null || next.depth == 0,
                    totalSongs = totals[tag.id] ?: tag.songCount,
                    childCount = graph.children(tag.id).size,
                    covers = covers[tag.id].orEmpty(),
                    coverPhaseMs = index % 4 * 700L,
                    coversPaused = coversPaused,
                    collapsed = row.key in collapsed,
                    onToggleCollapsed = {
                        collapsed = if (row.key in collapsed) collapsed - row.key else collapsed + row.key
                    },
                    selecting = selecting,
                    selected = tag.id in selectedIds,
                    onToggleSelected = { toggleSelected(tag.id) },
                    onStartSelection = {
                        // Long-press starts selection with this tag picked.
                        selecting = true
                        openKey = null
                        selected = setOf(tag.id)
                    },
                    revealed = !selecting && openKey == row.key,
                    onRevealedChange = { open -> openKey = if (open) row.key else null },
                    onOpen = {
                        openKey = null
                        panelId = tag.id
                    },
                    onRename = {
                        openKey = null
                        renameError = null
                        renaming = tag
                    },
                    onDelete = { deleting = listOf(tag.id) },
                    modifier = Modifier.animateItem(),
                )
            }
            if (tags.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.tags_list_footer) + "\n" + stringResource(R.string.tags_swipe_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                    )
                }
            }
        }
    }

    if (adding) {
        NewTagDialog(
            allowGroup = true,
            onCreate = { name, isGroup, onResult -> viewModel.addTag(name, isGroup = isGroup, onResult = onResult) },
            onDismiss = { adding = false },
        )
    }

    deleting?.let { ids ->
        val targets = ids.mapNotNull(tagsById::get)
        if (targets.isEmpty()) {
            // Deleted elsewhere while the dialog was open.
            LaunchedEffect(ids) { deleting = null }
            return@let
        }
        val keepsChildren = targets.any { target -> graph.children(target.id).any { it !in ids } }
        val separator = stringResource(R.string.list_separator)
        ConfirmDialog(
            icon = Icons.Rounded.Delete,
            title = if (targets.size == 1) {
                stringResource(R.string.tags_delete_title)
            } else {
                pluralStringResource(R.plurals.tags_delete_many_title, targets.size, targets.size)
            },
            text = (if (targets.size == 1) {
                stringResource(R.string.tags_delete_message, targets.single().name)
            } else {
                stringResource(R.string.tags_delete_many_message, targets.joinToString(separator) { it.name })
            }) + if (keepsChildren) "\n" + stringResource(R.string.tags_delete_keeps_children) else "",
            confirmLabel = stringResource(R.string.alert_delete),
            onConfirm = {
                viewModel.deleteTags(targets.map { it.id })
                openKey = null
                if (selecting) exitSelection()
            },
            onDismiss = { deleting = null },
            destructive = true,
        )
    }

    renaming?.let { tag ->
        key(tag.id) {
            NameDialog(
                icon = Icons.Rounded.Edit,
                title = stringResource(R.string.tags_rename_title),
                confirmLabel = stringResource(R.string.alert_save),
                initial = tag.name,
                error = renameError,
                onClearError = { renameError = null },
                onConfirm = { name ->
                    viewModel.renameTag(tag.id, name) {
                        renaming = null
                        renameError = null
                    }
                },
                onDismiss = { renaming = null },
            )
        }
    }

    panelId?.let { id ->
        val tag = tagsById[id] ?: givenAppTags[id]
        val app = appTags.firstOrNull { it.tag.id == id }
        if (tag == null) {
            // Deleted while the panel was open.
            LaunchedEffect(id) { panelId = null }
            return@let
        }
        TagPanelSheet(
            tag = tag,
            totalSongs = totals[tag.id] ?: tag.songCount,
            childCount = graph.children(tag.id).size,
            covers = app?.covers ?: covers[tag.id].orEmpty(),
            // Groups carry no songs: there is nothing to put on folders.
            onByFolder = if (tag.isGroup) {
                null
            } else {
                {
                    panelId = null
                    folderTagId = tag.id
                }
            },
            // Asking the user whether an app may move their files came with Android 11.
            onMove = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                null
            } else {
                {
                    panelId = null
                    movingTagId = tag.id
                }
            },
            // For a group, Tagi sorts songs into the plain tags under it; without any, there is
            // nothing to find songs for. The app's own tag is the user's to give, never Tagi's.
            onFindSongs = if (app != null || TagFinding.subtreeTargets(tag.id, graph) { tagsById[it]?.isGroup == true }.isEmpty()) {
                null
            } else {
                {
                    panelId = null
                    onFindSongs(tag.id)
                }
            },
            onNest = if (app != null) {
                null
            } else {
                {
                    panelId = null
                    nestError = null
                    nestingId = tag.id
                }
            },
            onViewSongs = {
                panelId = null
                onViewSongs(tag.id)
            },
            onDismiss = { panelId = null },
        )
    }

    folderTagId?.let { id ->
        val tag = tagsById[id] ?: givenAppTags[id]
        if (tag == null || tag.isGroup) {
            LaunchedEffect(id) { folderTagId = null }
            return@let
        }
        val data by remember(id) { viewModel.folderTagData(id) }.collectAsStateWithLifecycle(initialValue = null)
        FolderTagSheet(
            tag = tag,
            data = data,
            onApply = { songIds, attached ->
                folderTagId = null
                viewModel.setTagOnSongs(tag.id, tag.name, songIds, attached)
            },
            onDismiss = { folderTagId = null },
        )
    }

    movingTagId?.let { id ->
        val tag = tagsById[id] ?: givenAppTags[id]
        if (tag == null) {
            // Deleted while the sheet was open.
            LaunchedEffect(id) { movingTagId = null }
            return@let
        }
        MoveSheet(tag, moveViewModel, onDismiss = { movingTagId = null })
    }

    nestingId?.let { id ->
        val tag = tagsById[id]
        if (tag == null) {
            // Deleted while the sheet was open.
            LaunchedEffect(id) { nestingId = null }
            return@let
        }
        TagHierarchySheet(
            tag = tag,
            ordered = remember(graph, tags) { graph.preorder().mapNotNull(tagsById::get) },
            graph = graph,
            error = nestError,
            onClearError = { nestError = null },
            onSetParent = { parentId, childId, linked ->
                nestError = null
                viewModel.setTagParent(parentId, childId, linked)
            },
            onAddChild = { name, onSuccess ->
                nestError = null
                viewModel.addTag(name, parentId = tag.id) { result ->
                    val message = result.errorMessage(resources)
                    if (message == null) onSuccess() else nestError = message
                }
            },
            onSetGroup = { group ->
                nestError = null
                // Making a tag a group removes it from its songs; ask first when it has any, also
                // when they are songs of a backup that aren't in the library yet.
                if (group && tag.songCount + (waitingCounts[tag.id] ?: 0) > 0) confirmGroup = tag else viewModel.setGroup(tag.id, group)
            },
            onDismiss = {
                nestingId = null
                nestError = null
            },
        )
    }

    confirmGroup?.let { tag ->
        // Destructive: the tag comes off its songs.
        val songCount = tag.songCount + (waitingCounts[tag.id] ?: 0)
        ConfirmDialog(
            icon = Icons.Rounded.Category,
            title = stringResource(R.string.tags_group_confirm_title),
            text = pluralStringResource(R.plurals.tags_group_confirm_message, songCount, tag.name, songCount),
            confirmLabel = stringResource(R.string.tags_group_confirm),
            onConfirm = { viewModel.setGroup(tag.id, true) },
            onDismiss = { confirmGroup = null },
            destructive = true,
        )
    }
}
