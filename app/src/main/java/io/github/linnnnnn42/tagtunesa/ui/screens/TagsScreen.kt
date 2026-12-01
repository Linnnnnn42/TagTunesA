package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import io.github.linnnnnn42.tagtunesa.domain.TagTreeRow
import io.github.linnnnnn42.tagtunesa.ui.TagEvent
import io.github.linnnnnn42.tagtunesa.ui.TagsViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.AttachTagChip
import io.github.linnnnnn42.tagtunesa.ui.components.CoverStack
import io.github.linnnnnn42.tagtunesa.ui.components.EmptyState
import io.github.linnnnnn42.tagtunesa.ui.components.NewTagDialog
import io.github.linnnnnn42.tagtunesa.ui.components.errorMessage
import io.github.linnnnnn42.tagtunesa.ui.components.message
import io.github.linnnnnn42.tagtunesa.ui.components.SwipeRevealItem
import io.github.linnnnnn42.tagtunesa.ui.components.TabHeader
import io.github.linnnnnn42.tagtunesa.ui.components.scrollToTop
import kotlinx.coroutines.launch

private val StringSetSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })
private val LongSetSaver = listSaver<Set<Long>, Long>(save = { it.toList() }, restore = { it.toSet() })


@Composable
fun TagsScreen(
    viewModel: TagsViewModel,
    snackbar: SnackbarHostState,
    bottomInset: Dp,
    onOpenAi: () -> Unit,
    onFindSongs: (tagId: Long) -> Unit,
) {
    val resources = LocalResources.current
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val graph by viewModel.graph.collectAsStateWithLifecycle()
    val totals by viewModel.totalSongCounts.collectAsStateWithLifecycle()
    val covers by viewModel.covers.collectAsStateWithLifecycle()
    val tagsById = remember(tags) { tags.associateBy { it.id } }

    var adding by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<TagWithCount?>(null) }
    var renameError by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<List<Long>?>(null) }
    var nestingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var nestError by remember { mutableStateOf<String?>(null) }
    var confirmGroup by remember { mutableStateOf<TagWithCount?>(null) }
    // Sub-tags are shown unless their parent row is collapsed.
    var collapsed by rememberSaveable(stateSaver = StringSetSaver) { mutableStateOf(emptySet<String>()) }
    // Selection mode is for batch actions; single-tag actions live in the swipe menu.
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
                null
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
                    onNest = {
                        openKey = null
                        nestError = null
                        nestingId = tag.id
                    },
                    onRename = {
                        openKey = null
                        renameError = null
                        renaming = tag
                    },
                    onDelete = { deleting = listOf(tag.id) },
                    // Groups carry no songs, so there is nothing to find for them.
                    onFindSongs = if (tag.isGroup) {
                        null
                    } else {
                        {
                            openKey = null
                            onFindSongs(tag.id)
                        }
                    },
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
        AlertDialog(
            onDismissRequest = { deleting = null },
            icon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
            title = {
                Text(
                    if (targets.size == 1) {
                        stringResource(R.string.tags_delete_title)
                    } else {
                        pluralStringResource(R.plurals.tags_delete_many_title, targets.size, targets.size)
                    },
                )
            },
            text = {
                Text(
                    (if (targets.size == 1) {
                        stringResource(R.string.tags_delete_message, targets.single().name)
                    } else {
                        stringResource(R.string.tags_delete_many_message, targets.joinToString(separator) { it.name })
                    }) + if (keepsChildren) "\n" + stringResource(R.string.tags_delete_keeps_children) else "",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteTags(targets.map { it.id })
                    deleting = null
                    openKey = null
                    if (selecting) exitSelection()
                }) {
                    Text(stringResource(R.string.alert_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.alert_cancel)) }
            },
        )
    }

    renaming?.let { tag ->
        var value by remember(tag.id) { mutableStateOf(tag.name) }
        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(tag.id) { focusRequester.requestFocus() }
        val submit = {
            viewModel.renameTag(tag.id, value) {
                renaming = null
                renameError = null
            }
        }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.tags_rename_title)) },
            text = {
                OutlinedTextField(
                    value = value,
                    onValueChange = {
                        value = it
                        renameError = null
                    },
                    singleLine = true,
                    isError = renameError != null,
                    supportingText = renameError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.focusRequester(focusRequester),
                )
            },
            confirmButton = { TextButton(onClick = submit) { Text(stringResource(R.string.alert_save)) } },
            dismissButton = {
                TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.alert_cancel)) }
            },
        )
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
                // Making a tag a group removes it from its songs; ask first when it has any.
                if (group && tag.songCount > 0) confirmGroup = tag else viewModel.setGroup(tag.id, group)
            },
            onDismiss = {
                nestingId = null
                nestError = null
            },
        )
    }

    confirmGroup?.let { tag ->
        AlertDialog(
            onDismissRequest = { confirmGroup = null },
            icon = { Icon(Icons.Rounded.Category, contentDescription = null) },
            title = { Text(stringResource(R.string.tags_group_confirm_title)) },
            text = {
                Text(pluralStringResource(R.plurals.tags_group_confirm_message, tag.songCount, tag.name, tag.songCount))
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setGroup(tag.id, true)
                    confirmGroup = null
                }) { Text(stringResource(R.string.tags_group_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmGroup = null }) { Text(stringResource(R.string.alert_cancel)) }
            },
        )
    }
}

/** Horizontal step between a tag and its sub-tags. */
private val IndentStep = 28.dp
private val RowStartPadding = 12.dp
private val IconSize = 32.dp
private val CardCorner = 20.dp

/**
 * One row of a tag tree card. Each root tag and its sub-tags form one rounded card, like a folder
 * tree in a file manager; rows are separate list items, so the card is drawn piecewise.
 */
@Composable
private fun TagRow(
    tag: TagWithCount,
    row: TagTreeRow,
    firstInCard: Boolean,
    lastInCard: Boolean,
    totalSongs: Int,
    childCount: Int,
    covers: List<String>,
    coverPhaseMs: Long,
    coversPaused: () -> Boolean,
    collapsed: Boolean,
    onToggleCollapsed: () -> Unit,
    selecting: Boolean,
    selected: Boolean,
    onToggleSelected: () -> Unit,
    onStartSelection: () -> Unit,
    revealed: Boolean,
    onRevealedChange: (Boolean) -> Unit,
    onNest: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onFindSongs: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val findLabel = stringResource(R.string.ai_sweep_action)
    val nestLabel = stringResource(R.string.tags_hierarchy)
    val renameLabel = stringResource(R.string.tags_rename)
    val deleteLabel = stringResource(R.string.alert_delete)
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow
    val shape = RoundedCornerShape(
        topStart = if (firstInCard) CardCorner else 0.dp,
        topEnd = if (firstInCard) CardCorner else 0.dp,
        bottomStart = if (lastInCard) CardCorner else 0.dp,
        bottomEnd = if (lastInCard) CardCorner else 0.dp,
    )
    SwipeRevealItem(
        revealed = revealed,
        onRevealedChange = onRevealedChange,
        swipeEnabled = !selecting,
        overlay = true,
        overlayBackground = cardColor,
        accessibilityActions = listOfNotNull(
            onFindSongs?.let { find -> CustomAccessibilityAction(findLabel) { find(); true } },
            CustomAccessibilityAction(nestLabel) { onNest(); true },
            CustomAccessibilityAction(renameLabel) { onRename(); true },
            CustomAccessibilityAction(deleteLabel) { onDelete(); true },
        ),
        actions = {
            if (onFindSongs != null) {
                IconButton(onClick = onFindSongs) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = findLabel,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            IconButton(onClick = onNest) {
                Icon(
                    Icons.Rounded.AccountTree,
                    contentDescription = nestLabel,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onRename) {
                Icon(
                    Icons.Rounded.Edit,
                    contentDescription = renameLabel,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.padding(end = 4.dp)) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = deleteLabel,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp),
                )
            }
        },
        modifier = modifier
            .padding(start = 12.dp, end = 12.dp, top = if (firstInCard) 10.dp else 0.dp)
            .clip(shape)
            .background(cardColor),
    ) {
        TagRowContent(
            tag = tag,
            row = row,
            totalSongs = totalSongs,
            childCount = childCount,
            covers = covers,
            coverPhaseMs = coverPhaseMs,
            coversPaused = coversPaused,
            collapsed = collapsed,
            onToggleCollapsed = onToggleCollapsed,
            selecting = selecting,
            selected = selected,
            onToggleSelected = onToggleSelected,
            onLongClick = onStartSelection,
            reserveActionSpace = revealed,
            // Room for the action buttons (48dp each, plus the end padding), so the name ends
            // with an ellipsis before them instead of running under them.
            actionSpace = ((if (onFindSongs != null) 4 else 3) * 48 + 8).dp,
            lastInCard = lastInCard,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TagRowContent(
    tag: TagWithCount,
    row: TagTreeRow,
    totalSongs: Int,
    childCount: Int,
    covers: List<String>,
    coverPhaseMs: Long,
    coversPaused: () -> Boolean,
    collapsed: Boolean,
    onToggleCollapsed: () -> Unit,
    selecting: Boolean,
    selected: Boolean,
    onToggleSelected: () -> Unit,
    onLongClick: () -> Unit,
    reserveActionSpace: Boolean,
    actionSpace: Dp,
    lastInCard: Boolean,
) {
    // Follows the buttons as they slide in and out (same spring as the swipe).
    val endPadding by animateDpAsState(
        if (reserveActionSpace) actionSpace else 12.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "endPadding",
    )
    val isRoot = row.depth == 0
    val expandedFolder = row.hasChildren && !collapsed
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    val toggleLabel = if (row.hasChildren) {
        stringResource(if (collapsed) R.string.tags_expand else R.string.tags_collapse, tag.name)
    } else {
        null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // The selection highlight covers the whole row, card padding included.
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            // Card padding stays outside the area the tree lines are drawn in, so that the icon
            // sits exactly in the middle of it and lines of neighbouring rows meet.
            .padding(top = if (isRoot) 4.dp else 0.dp, bottom = if (lastInCard) 4.dp else 0.dp)
            .drawTreeLines(row, expandedFolder, lineColor)
            .then(
                if (selecting) {
                    Modifier.toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggleSelected() })
                } else {
                    Modifier.combinedClickable(
                        onClickLabel = toggleLabel,
                        onClick = { if (row.hasChildren) onToggleCollapsed() },
                        onLongClick = onLongClick,
                    )
                },
            )
            .padding(start = RowStartPadding + IndentStep * row.depth, end = endPadding, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val colors = MaterialTheme.colorScheme
        val (iconBackground, iconTint) = when {
            tag.isGroup -> colors.tertiaryContainer to colors.onTertiaryContainer
            isRoot -> colors.primaryContainer to colors.onPrimaryContainer
            else -> colors.secondaryContainer to colors.onSecondaryContainer
        }
        Box(
            modifier = Modifier
                .size(IconSize)
                .background(iconBackground, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                when {
                    row.hasChildren && collapsed -> Icons.Rounded.Folder
                    row.hasChildren -> Icons.Rounded.FolderOpen
                    tag.isGroup -> Icons.Rounded.Category
                    else -> Icons.Rounded.Sell
                },
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tag.name,
                    style = if (isRoot) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (tag.isGroup) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.tags_group_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onTertiaryContainer,
                        maxLines = 1,
                        modifier = Modifier
                            .background(colors.tertiaryContainer, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            val details = listOfNotNull(
                pluralStringResource(R.plurals.tags_song_count, totalSongs, totalSongs),
                pluralStringResource(R.plurals.tags_child_count, childCount, childCount).takeIf { childCount > 0 },
            )
            Text(
                details.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // The action buttons slide in over this area when the row is revealed.
        if (selecting) {
            Spacer(Modifier.width(12.dp))
            Checkbox(checked = selected, onCheckedChange = null)
        } else if (covers.isNotEmpty()) {
            // Leaving, the covers fade while the buttons push them left; coming back, they wait
            // until the buttons are gone and fade in where they belong, instead of flying across.
            AnimatedVisibility(
                visible = !reserveActionSpace,
                enter = fadeIn(tween(durationMillis = 220, delayMillis = 320)),
                exit = fadeOut(tween(durationMillis = 180)),
            ) {
                Row {
                    Spacer(Modifier.width(12.dp))
                    CoverStack(covers, phaseMs = coverPhaseMs, paused = coversPaused)
                }
            }
        }
    }
}

/**
 * Draws file-manager style connector lines: a vertical line under every ancestor that has more
 * children below this row, an elbow into this row's icon, and a line down from the icon of an
 * expanded folder to its first child.
 */
private fun Modifier.drawTreeLines(row: TagTreeRow, expandedFolder: Boolean, color: Color): Modifier =
    drawBehind {
        val stroke = 1.5.dp.toPx()
        val start = RowStartPadding.toPx()
        val step = IndentStep.toPx()
        val half = IconSize.toPx() / 2
        val centerY = size.height / 2
        fun columnX(level: Int) = start + level * step + half

        for (level in 0 until row.depth) {
            val x = columnX(level)
            val childIsLast = row.lastFlags[level]
            if (level < row.depth - 1) {
                // Pass-through line for an ancestor with more children further down.
                if (!childIsLast) drawLine(color, Offset(x, 0f), Offset(x, size.height), stroke)
            } else {
                // Elbow into this row: a tee, or a corner for the last child.
                drawLine(color, Offset(x, 0f), Offset(x, if (childIsLast) centerY else size.height), stroke)
                drawLine(color, Offset(x, centerY), Offset(columnX(level + 1) - half, centerY), stroke)
            }
        }
        if (expandedFolder) {
            val x = columnX(row.depth)
            drawLine(color, Offset(x, centerY + half), Offset(x, size.height), stroke)
        }
    }

/**
 * Edits where [tag] sits in the hierarchy: its parents, its sub-tags, and new sub-tags. Tags that
 * would make a cycle are disabled.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TagHierarchySheet(
    tag: TagWithCount,
    ordered: List<TagWithCount>,
    graph: TagGraph,
    error: String?,
    onClearError: () -> Unit,
    onSetParent: (parentId: Long, childId: Long, linked: Boolean) -> Unit,
    onAddChild: (name: String, onSuccess: () -> Unit) -> Unit,
    onSetGroup: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val others = ordered.filter { it.id != tag.id }
    val parents = graph.parents(tag.id).toSet()
    val children = graph.children(tag.id).toSet()
    val anyBlocked = others.any {
        (it.id !in parents && !graph.canLink(it.id, tag.id)) || (it.id !in children && !graph.canLink(tag.id, it.id))
    }
    var newChild by rememberSaveable(tag.id) { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val submit = {
        onAddChild(newChild) {
            newChild = ""
            focus.clearFocus()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.AccountTree,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(
                        tag.name,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stringResource(R.string.tags_hierarchy),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .padding(top = 16.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .toggleable(value = tag.isGroup, role = Role.Switch, onValueChange = onSetGroup)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.tags_group_switch), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.tags_group_switch_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = tag.isGroup, onCheckedChange = null)
            }

            SectionTitle(stringResource(R.string.tags_parents), stringResource(R.string.tags_parents_hint))
            if (others.isEmpty()) {
                NoOtherTags()
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    others.forEach { other ->
                        val linked = other.id in parents
                        val allowed = linked || graph.canLink(other.id, tag.id)
                        AttachTagChip(
                            name = other.name,
                            attached = linked,
                            enabled = allowed,
                            onClick = { onSetParent(other.id, tag.id, !linked) },
                        )
                    }
                }
            }

            SectionTitle(stringResource(R.string.tags_children), stringResource(R.string.tags_children_hint))
            if (others.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    others.forEach { other ->
                        val linked = other.id in children
                        val allowed = linked || graph.canLink(tag.id, other.id)
                        AttachTagChip(
                            name = other.name,
                            attached = linked,
                            enabled = allowed,
                            onClick = { onSetParent(tag.id, other.id, !linked) },
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.padding(top = 8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                OutlinedTextField(
                    value = newChild,
                    onValueChange = {
                        newChild = it
                        onClearError()
                    },
                    placeholder = { Text(stringResource(R.string.tags_new_child_placeholder)) },
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = submit,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .height(52.dp),
                ) {
                    Text(stringResource(R.string.tags_add_button))
                }
            }

            if (anyBlocked) {
                Text(
                    stringResource(R.string.tags_hierarchy_cycle_hint),
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, hint: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 20.dp),
    )
    Text(
        hint,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
    )
}

@Composable
private fun NoOtherTags() {
    Text(
        stringResource(R.string.tags_hierarchy_no_others),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
