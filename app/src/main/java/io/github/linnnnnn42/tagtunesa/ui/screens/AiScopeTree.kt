package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Sell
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
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.CheckState
import io.github.linnnnnn42.tagtunesa.domain.TagFinding
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import io.github.linnnnnn42.tagtunesa.ui.components.icon
import io.github.linnnnnn42.tagtunesa.ui.components.label

/** Saves the tags checked in the tree. */
internal val CheckedTagsSaver = Saver<Set<Long>, LongArray>(save = { it.toLongArray() }, restore = { it.toSet() })

private val StringSetSaver = Saver<Set<String>, ArrayList<String>>(save = { ArrayList(it) }, restore = { it.toSet() })

/**
 * The songs to work on, as a tree: "All songs" at the root; under it, nodes of the app's own (not
 * user tags): [songRows] (this song, now playing) and "Untagged"; then the user's tag tree. "All
 * songs" and "Untagged" are the app's own tags (`AppTag`), with their names and icons. The system
 * nodes are picked alone; tags are checked together (see [TagFinding.toggle]). [counts]: songs
 * under each tag.
 */
@Composable
internal fun ScopeTree(
    tags: List<TagWithCount>,
    graph: TagGraph,
    counts: Map<Long, Int>,
    allCount: Int,
    untaggedCount: Int,
    songRows: List<Pair<AiSongScope, String>>,
    scope: AiSongScope,
    checked: Set<Long>,
    onScope: (AiSongScope) -> Unit,
    onToggle: (Long) -> Unit,
) {
    val byId = remember(tags) { tags.associateBy { it.id } }
    var collapsed by rememberSaveable(stateSaver = StringSetSaver) { mutableStateOf(emptySet<String>()) }
    val rows = remember(graph, collapsed) { graph.rows(collapsed) }
    // The plain tags under each tag, and each tag's checkbox, worked out once per change.
    val subtrees = remember(graph, byId) {
        graph.tagIds.associateWith { id -> TagFinding.subtreeTargets(id, graph) { byId[it]?.isGroup == true } }
    }
    val tagsChecked = scope == AiSongScope.Tags
    val states = remember(subtrees, byId, checked, tagsChecked) {
        subtrees.mapValues { (id, subtree) ->
            val on = if (tagsChecked) subtree.count { it in checked } else 0
            when {
                byId[id]?.isGroup != true -> if (tagsChecked && id in checked) CheckState.On else CheckState.Off
                on == 0 -> CheckState.Off
                on == subtree.size -> CheckState.On
                else -> CheckState.Partial
            }
        }
    }

    Column {
        // "All songs" and "Untagged" are the app's own tags, named and drawn as everywhere else.
        SystemRow(
            icon = AppTag.AllSongs.icon,
            label = AppTag.AllSongs.label(),
            count = allCount,
            depth = 0,
            muted = false,
            selected = scope == AiSongScope.All,
            onClick = { onScope(AiSongScope.All) },
        )
        songRows.forEach { (option, label) ->
            SystemRow(
                icon = Icons.Rounded.MusicNote,
                label = label,
                count = null,
                depth = 1,
                muted = true,
                selected = scope == option,
                onClick = { onScope(option) },
            )
        }
        SystemRow(
            icon = AppTag.Untagged.icon,
            label = AppTag.Untagged.label(),
            count = untaggedCount,
            depth = 1,
            muted = true,
            selected = scope == AiSongScope.Untagged,
            onClick = { onScope(AiSongScope.Untagged) },
        )
        rows.forEach { row ->
            val tag = byId[row.tagId] ?: return@forEach
            TagScopeRow(
                tag = tag,
                count = counts[tag.id] ?: 0,
                depth = row.depth + 1,
                state = states[tag.id] ?: CheckState.Off,
                // A group with no plain tags under it has nothing to check.
                enabled = !tag.isGroup || subtrees[tag.id].orEmpty().isNotEmpty(),
                expandable = row.hasChildren,
                open = row.key !in collapsed,
                onOpen = { collapsed = if (row.key in collapsed) collapsed - row.key else collapsed + row.key },
                onToggle = { onToggle(tag.id) },
            )
        }
    }
}

@Composable
private fun SystemRow(
    icon: ImageVector,
    label: String,
    count: Int?,
    depth: Int,
    muted: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(start = indent(depth), end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(48.dp))
        Icon(icon, contentDescription = null, tint = if (muted) colors.onSurfaceVariant else colors.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Label(label, count, muted, Modifier.weight(1f))
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(horizontal = 12.dp))
    }
}

@Composable
private fun TagScopeRow(
    tag: TagWithCount,
    count: Int,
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
        Label(tag.name, count, muted = false, Modifier.weight(1f))
        TriStateCheckbox(state = toggleState, onClick = null, enabled = enabled, modifier = Modifier.padding(horizontal = 12.dp))
    }
}

@Composable
private fun Label(name: String, count: Int?, muted: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            name,
            style = MaterialTheme.typography.bodyLarge,
            fontStyle = if (muted) FontStyle.Italic else null,
            color = if (muted) colors.onSurfaceVariant else colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (count != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                pluralStringResource(R.plurals.ai_tree_songs, count, count),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Deeper tags are indented no further than [MAX_INDENT] levels, so they keep room for their names. */
private fun indent(depth: Int) = 4.dp + 16.dp * depth.coerceAtMost(MAX_INDENT)

private const val MAX_INDENT = 4
