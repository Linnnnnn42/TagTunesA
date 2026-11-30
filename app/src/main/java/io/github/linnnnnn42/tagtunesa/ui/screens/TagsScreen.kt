package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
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
import io.github.linnnnnn42.tagtunesa.domain.TagNameError
import io.github.linnnnnn42.tagtunesa.domain.TagTreeRow
import io.github.linnnnnn42.tagtunesa.ui.TagEvent
import io.github.linnnnnn42.tagtunesa.ui.TagsViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.AttachTagChip
import io.github.linnnnnn42.tagtunesa.ui.components.EmptyState
import io.github.linnnnnn42.tagtunesa.ui.components.SwipeRevealItem
import io.github.linnnnnn42.tagtunesa.ui.components.TabHeader
import kotlinx.coroutines.launch

private val StringSetSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })

/** Indentation of one level of the tag tree. */
private val IndentStep = 24.dp

@Composable
fun TagsScreen(viewModel: TagsViewModel, snackbar: SnackbarHostState, bottomInset: Dp) {
    val resources = LocalResources.current
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val graph by viewModel.graph.collectAsStateWithLifecycle()
    val totals by viewModel.totalSongCounts.collectAsStateWithLifecycle()
    val tagsById = remember(tags) { tags.associateBy { it.id } }

    var newName by rememberSaveable { mutableStateOf("") }
    var addError by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<TagWithCount?>(null) }
    var renameError by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<TagWithCount?>(null) }
    var nestingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var nestError by remember { mutableStateOf<String?>(null) }
    // Sub-tags are shown unless their parent row is collapsed.
    var collapsed by rememberSaveable(stateSaver = StringSetSaver) { mutableStateOf(emptySet<String>()) }
    // Row buttons stay hidden: swipe a row left, or turn on edit mode to show them all.
    var editMode by rememberSaveable { mutableStateOf(false) }
    var openKey by remember { mutableStateOf<String?>(null) }

    val rows = remember(graph, tags, collapsed) {
        // The graph may lag one emission behind the tag list; show new tags at the top level meanwhile.
        graph.rows(collapsed) + tags.filter { it.id !in graph }.map { TagTreeRow(listOf(it.id), false) }
    }
    val hasHierarchy = graph.edges.isNotEmpty()

    val listState = rememberLazyListState()
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) openKey = null
    }
    LaunchedEffect(tags.isEmpty()) {
        if (tags.isEmpty()) editMode = false
    }
    BackHandler(enabled = editMode || openKey != null) {
        editMode = false
        openKey = null
    }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val message = when (event) {
                is TagEvent.InvalidName -> event.error.message(resources)
                TagEvent.AddFailed -> resources.getString(R.string.tags_error_fail_add)
                TagEvent.RenameFailed -> resources.getString(R.string.tags_error_fail_rename)
                TagEvent.DeleteFailed -> resources.getString(R.string.tags_error_fail_delete)
                TagEvent.WouldCycle -> resources.getString(R.string.tags_error_cycle)
                TagEvent.HierarchyFailed -> resources.getString(R.string.tags_error_fail_hierarchy)
                is TagEvent.Deleted -> {
                    scope.launch {
                        val result = snackbar.showSnackbar(
                            message = resources.getString(R.string.tags_deleted, event.deleted.tag.name),
                            actionLabel = resources.getString(R.string.alert_undo),
                            duration = SnackbarDuration.Long,
                            withDismissAction = true,
                        )
                        if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete(event.deleted)
                    }
                    null
                }
            }
            if (message != null) {
                when {
                    nestingId != null -> nestError = message
                    renaming != null -> renameError = message
                    else -> addError = message
                }
            }
        }
    }

    fun submitNewTag() {
        viewModel.addTag(newName) {
            newName = ""
            addError = null
            focus.clearFocus()
        }
    }

    Column(Modifier.fillMaxSize()) {
        TabHeader(
            title = stringResource(R.string.tab_tags),
            icon = Icons.Rounded.Sell,
            actions = {
                if (tags.isNotEmpty()) {
                    TextButton(onClick = {
                        editMode = !editMode
                        openKey = null
                    }) {
                        Icon(
                            if (editMode) Icons.Rounded.Check else Icons.Outlined.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(if (editMode) R.string.tags_edit_done else R.string.tags_edit_mode))
                    }
                }
            },
        )

        Row(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            OutlinedTextField(
                value = newName,
                onValueChange = {
                    newName = it
                    addError = null
                },
                placeholder = { Text(stringResource(R.string.tags_input_placeholder)) },
                singleLine = true,
                isError = addError != null,
                supportingText = addError?.let { { Text(it) } },
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submitNewTag() }),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = ::submitNewTag,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 18.dp),
                modifier = Modifier
                    .padding(top = 4.dp)
                    .height(52.dp),
            ) {
                Text(stringResource(R.string.tags_add_button))
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = bottomInset + 16.dp),
        ) {
            if (tags.isEmpty()) {
                item { EmptyState(stringResource(R.string.tags_list_empty), icon = Icons.Rounded.Sell) }
            }
            items(rows, key = { it.key }) { row ->
                val tag = tagsById[row.tagId] ?: return@items
                val indent = IndentStep * row.depth
                Column(Modifier.animateItem()) {
                    TagRow(
                        tag = tag,
                        row = row,
                        showChevron = hasHierarchy,
                        totalSongs = totals[tag.id] ?: tag.songCount,
                        childCount = graph.children(tag.id).size,
                        collapsed = row.key in collapsed,
                        onToggleCollapsed = {
                            collapsed = if (row.key in collapsed) collapsed - row.key else collapsed + row.key
                        },
                        revealed = editMode || openKey == row.key,
                        swipeEnabled = !editMode,
                        onRevealedChange = { open -> openKey = if (open) row.key else null },
                        onNest = {
                            nestError = null
                            nestingId = tag.id
                        },
                        onRename = {
                            renameError = null
                            renaming = tag
                        },
                        onDelete = { deleting = tag },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 72.dp + indent + chevronWidth(hasHierarchy), end = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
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

    deleting?.let { tag ->
        val hasChildren = graph.children(tag.id).isNotEmpty()
        AlertDialog(
            onDismissRequest = { deleting = null },
            icon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
            title = { Text(stringResource(R.string.tags_delete_title)) },
            text = {
                Text(
                    stringResource(R.string.tags_delete_message, tag.name) +
                        if (hasChildren) "\n" + stringResource(R.string.tags_delete_keeps_children) else "",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteTag(tag.id)
                    deleting = null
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
                viewModel.addTag(name, parentId = tag.id, onSuccess = onSuccess)
            },
            onDismiss = {
                nestingId = null
                nestError = null
            },
        )
    }
}

private fun chevronWidth(shown: Boolean): Dp = if (shown) 32.dp else 0.dp

@Composable
private fun TagRow(
    tag: TagWithCount,
    row: TagTreeRow,
    showChevron: Boolean,
    totalSongs: Int,
    childCount: Int,
    collapsed: Boolean,
    onToggleCollapsed: () -> Unit,
    revealed: Boolean,
    swipeEnabled: Boolean,
    onRevealedChange: (Boolean) -> Unit,
    onNest: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val nestLabel = stringResource(R.string.tags_hierarchy)
    val renameLabel = stringResource(R.string.tags_rename)
    val deleteLabel = stringResource(R.string.alert_delete)
    SwipeRevealItem(
        revealed = revealed,
        onRevealedChange = onRevealedChange,
        swipeEnabled = swipeEnabled,
        overlay = true,
        accessibilityActions = listOf(
            CustomAccessibilityAction(nestLabel) { onNest(); true },
            CustomAccessibilityAction(renameLabel) { onRename(); true },
            CustomAccessibilityAction(deleteLabel) { onDelete(); true },
        ),
        actions = {
            IconButton(onClick = onNest) {
                Icon(
                    Icons.Rounded.AccountTree,
                    contentDescription = nestLabel,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onRename) {
                Icon(
                    Icons.Outlined.Edit,
                    contentDescription = renameLabel,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.padding(end = 8.dp)) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = deleteLabel,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp),
                )
            }
        },
    ) {
        TagRowContent(
            tag = tag,
            row = row,
            showChevron = showChevron,
            totalSongs = totalSongs,
            childCount = childCount,
            collapsed = collapsed,
            onToggleCollapsed = onToggleCollapsed,
            onLongClick = onNest,
            reserveActionSpace = revealed,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TagRowContent(
    tag: TagWithCount,
    row: TagTreeRow,
    showChevron: Boolean,
    totalSongs: Int,
    childCount: Int,
    collapsed: Boolean,
    onToggleCollapsed: () -> Unit,
    onLongClick: () -> Unit,
    reserveActionSpace: Boolean,
) {
    val endPadding by animateDpAsState(if (reserveActionSpace) 160.dp else 16.dp, label = "endPadding")
    val chevronRotation by animateFloatAsState(if (collapsed) 0f else 90f, label = "chevron")
    val nested = row.depth > 0
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .combinedClickable(
                onClick = { if (row.hasChildren) onToggleCollapsed() },
                onLongClick = onLongClick,
            )
            .padding(
                start = 16.dp + IndentStep * row.depth,
                end = endPadding,
                top = if (nested) 8.dp else 12.dp,
                bottom = if (nested) 8.dp else 12.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showChevron) {
            Box(Modifier.width(chevronWidth(true)), contentAlignment = Alignment.CenterStart) {
                if (row.hasChildren) {
                    IconButton(onClick = onToggleCollapsed, modifier = Modifier.size(28.dp)) {
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = stringResource(
                                if (collapsed) R.string.tags_expand else R.string.tags_collapse,
                                tag.name,
                            ),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.rotate(chevronRotation),
                        )
                    }
                }
            }
        }
        val badge = if (nested) 32.dp else 40.dp
        Box(
            modifier = Modifier
                .size(badge)
                .background(
                    if (nested) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer,
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Sell,
                contentDescription = null,
                tint = if (nested) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(badge / 2),
            )
        }
        Spacer(Modifier.width(16.dp + (40.dp - badge)))
        Column(Modifier.weight(1f)) {
            Text(
                tag.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val songs = pluralStringResource(R.plurals.tags_song_count, totalSongs, totalSongs)
            Text(
                if (childCount > 0) {
                    songs + " · " + pluralStringResource(R.plurals.tags_child_count, childCount, childCount)
                } else {
                    songs
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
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

fun TagNameError.message(resources: android.content.res.Resources): String = when (this) {
    TagNameError.Empty -> resources.getString(R.string.tags_error_empty)
    TagNameError.ContainsEmoji -> resources.getString(R.string.tags_error_emoji)
    TagNameError.AlreadyExists -> resources.getString(R.string.tags_error_exists)
    is TagNameError.TooLong -> resources.getString(R.string.tags_error_too_long, limit)
}
