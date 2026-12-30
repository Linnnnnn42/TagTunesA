package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.CheckState
import io.github.linnnnnn42.tagtunesa.domain.TagFinding
import io.github.linnnnnn42.tagtunesa.domain.TagGraph

/**
 * The user's tag tree, to tick the tags that Tagi may put on songs (see [TagFinding.toggle]).
 * [collapsed] has the keys of the rows whose sub-tags are hidden.
 */
@Composable
internal fun AiTagTree(
    tags: List<TagWithCount>,
    graph: TagGraph,
    checked: Set<Long>,
    onChecked: (Set<Long>) -> Unit,
    collapsed: Set<String>,
    onCollapsed: (Set<String>) -> Unit,
) {
    val byId = remember(tags) { tags.associateBy { it.id } }
    val rows = remember(graph, collapsed) { graph.rows(collapsed) }
    // The plain tags under each tag, and each tag's checkbox, worked out once per change.
    val subtrees = remember(graph, byId) {
        graph.tagIds.associateWith { id -> TagFinding.subtreeTargets(id, graph) { byId[it]?.isGroup == true } }
    }
    val states = remember(subtrees, byId, checked) {
        subtrees.mapValues { (id, subtree) ->
            val on = subtree.count { it in checked }
            when {
                byId[id]?.isGroup != true -> if (id in checked) CheckState.On else CheckState.Off
                on == 0 -> CheckState.Off
                on == subtree.size -> CheckState.On
                else -> CheckState.Partial
            }
        }
    }

    Column {
        rows.forEach { row ->
            val tag = byId[row.tagId] ?: return@forEach
            AiTagRow(
                tag = tag,
                depth = row.depth,
                state = states[tag.id] ?: CheckState.Off,
                // A group with no plain tags under it has nothing to check.
                enabled = !tag.isGroup || subtrees[tag.id].orEmpty().isNotEmpty(),
                expandable = row.hasChildren,
                open = row.key !in collapsed,
                onOpen = { onCollapsed(if (row.key in collapsed) collapsed - row.key else collapsed + row.key) },
                onToggle = { onChecked(TagFinding.toggle(checked, tag.id, graph) { byId[it]?.isGroup == true }) },
            )
        }
    }
}

@Composable
private fun AiTagRow(
    tag: TagWithCount,
    depth: Int,
    state: CheckState,
    enabled: Boolean,
    expandable: Boolean,
    open: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val toggleState = when (state) {
        CheckState.On -> ToggleableState.On
        CheckState.Partial -> ToggleableState.Indeterminate
        CheckState.Off -> ToggleableState.Off
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .triStateToggleable(state = toggleState, enabled = enabled, role = Role.Checkbox, onClick = onToggle)
            .padding(start = indent(depth), end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (expandable) {
            IconButton(onClick = onOpen) {
                Icon(
                    if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = stringResource(if (open) R.string.tags_collapse else R.string.tags_expand, tag.name),
                    tint = colors.onSurfaceVariant,
                )
            }
        } else {
            Spacer(Modifier.width(48.dp))
        }
        Icon(
            if (tag.isGroup) Icons.Rounded.Category else Icons.Rounded.Sell,
            contentDescription = null,
            tint = if (tag.isGroup) colors.tertiary else colors.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            tag.name,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        TriStateCheckbox(state = toggleState, onClick = null, enabled = enabled, modifier = Modifier.padding(horizontal = 12.dp))
    }
}

/** Deeper tags are indented no further than [MAX_INDENT] levels, so they keep room for their names. */
private fun indent(depth: Int) = 4.dp + 16.dp * depth.coerceAtMost(MAX_INDENT)

private const val MAX_INDENT = 4
