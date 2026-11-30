package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.ui.semantics.CustomAccessibilityAction
import io.github.linnnnnn42.tagtunesa.ui.components.SwipeRevealItem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.TagNameError
import io.github.linnnnnn42.tagtunesa.ui.TagEvent
import io.github.linnnnnn42.tagtunesa.ui.TagsViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.EmptyState
import io.github.linnnnnn42.tagtunesa.ui.components.TabHeader
import kotlinx.coroutines.launch

@Composable
fun TagsScreen(viewModel: TagsViewModel, snackbar: SnackbarHostState, bottomInset: Dp) {
    val resources = LocalResources.current
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    var newName by rememberSaveable { mutableStateOf("") }
    var addError by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<TagWithCount?>(null) }
    var renameError by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<TagWithCount?>(null) }
    // Rename / delete buttons stay hidden: swipe a row left, or turn on edit mode to show them all.
    var editMode by rememberSaveable { mutableStateOf(false) }
    var openId by remember { mutableStateOf<Long?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) openId = null
    }
    LaunchedEffect(tags.isEmpty()) {
        if (tags.isEmpty()) editMode = false
    }
    BackHandler(enabled = editMode || openId != null) {
        editMode = false
        openId = null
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
                if (renaming != null) renameError = message else addError = message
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
                        openId = null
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
            items(tags, key = { it.id }) { tag ->
                Column(Modifier.animateItem()) {
                    TagRow(
                        tag = tag,
                        revealed = editMode || openId == tag.id,
                        swipeEnabled = !editMode,
                        onRevealedChange = { open -> openId = if (open) tag.id else null },
                        onRename = {
                            renameError = null
                            renaming = tag
                        },
                        onDelete = { deleting = tag },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 72.dp, end = 16.dp),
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
                            .padding(vertical = 16.dp),
                    )
                }
            }
        }
    }

    deleting?.let { tag ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            icon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
            title = { Text(stringResource(R.string.tags_delete_title)) },
            text = { Text(stringResource(R.string.tags_delete_message, tag.name)) },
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
}

@Composable
private fun TagRow(
    tag: TagWithCount,
    revealed: Boolean,
    swipeEnabled: Boolean,
    onRevealedChange: (Boolean) -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val renameLabel = stringResource(R.string.tags_rename)
    val deleteLabel = stringResource(R.string.alert_delete)
    SwipeRevealItem(
        revealed = revealed,
        onRevealedChange = onRevealedChange,
        swipeEnabled = swipeEnabled,
        overlay = true,
        accessibilityActions = listOf(
            CustomAccessibilityAction(renameLabel) { onRename(); true },
            CustomAccessibilityAction(deleteLabel) { onDelete(); true },
        ),
        actions = {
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
        TagRowContent(tag, reserveActionSpace = revealed)
    }
}

@Composable
private fun TagRowContent(tag: TagWithCount, reserveActionSpace: Boolean) {
    val endPadding by animateDpAsState(if (reserveActionSpace) 112.dp else 16.dp, label = "endPadding")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = 16.dp, end = endPadding, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Sell,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                tag.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                pluralStringResource(R.plurals.tags_song_count, tag.songCount, tag.songCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

fun TagNameError.message(resources: android.content.res.Resources): String = when (this) {
    TagNameError.Empty -> resources.getString(R.string.tags_error_empty)
    TagNameError.ContainsEmoji -> resources.getString(R.string.tags_error_emoji)
    TagNameError.AlreadyExists -> resources.getString(R.string.tags_error_exists)
    is TagNameError.TooLong -> resources.getString(R.string.tags_error_too_long, limit)
}
