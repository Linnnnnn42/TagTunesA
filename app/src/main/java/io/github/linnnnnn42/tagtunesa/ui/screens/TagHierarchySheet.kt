package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import io.github.linnnnnn42.tagtunesa.ui.components.AttachTagChip

/**
 * Edits where [tag] sits in the hierarchy: its parents, its sub-tags, and new sub-tags. Tags that
 * would make a cycle are disabled.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun TagHierarchySheet(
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
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                // Starts above what is in the containers.
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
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

            Section(stringResource(R.string.tags_parents), stringResource(R.string.tags_parents_hint)) {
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
                                isGroup = other.isGroup,
                                onClick = { onSetParent(other.id, tag.id, !linked) },
                            )
                        }
                    }
                }
            }

            Section(stringResource(R.string.tags_children), stringResource(R.string.tags_children_hint)) {
                if (others.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        others.forEach { other ->
                            val linked = other.id in children
                            val allowed = linked || graph.canLink(tag.id, other.id)
                            AttachTagChip(
                                name = other.name,
                                attached = linked,
                                enabled = allowed,
                                isGroup = other.isGroup,
                                onClick = { onSetParent(tag.id, other.id, !linked) },
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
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
            }

            if (anyBlocked) {
                Text(
                    stringResource(R.string.tags_hierarchy_cycle_hint),
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp),
                )
            }
        }
    }
}

/** A container for the tags on one side of the tag. Its [content] has 8 dp of space at the bottom, as chips do. */
@Composable
private fun Section(title: String, hint: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            hint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
        )
        content()
    }
}

@Composable
private fun NoOtherTags() {
    Text(
        stringResource(R.string.tags_hierarchy_no_others),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 8.dp),
    )
}
