package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.IndeterminateCheckBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.CheckState
import io.github.linnnnnn42.tagtunesa.domain.TagGraph

/**
 * Plain tags to pick from, under the name of the group(s) above them; no [title] for the rest.
 * [groupId] is the group itself, the last one of the title.
 */
data class TagChipSection(val title: String?, val tags: List<TagWithCount>, val groupId: Long? = null)

/** Makes the titles of [SectionedTagChips] checkboxes for their groups, by the groups' ids. */
class GroupChecks(val stateOf: (Long) -> CheckState, val onToggle: (Long) -> Unit)

/**
 * The plain tags of [tags] split by their groups (see [TagGraph.sections]). Nested groups are
 * titled with their path ("Region › Japan"). Tags the [graph] doesn't know yet (it may lag one
 * update behind) go to the untitled first section.
 */
fun tagChipSections(tags: List<TagWithCount>, graph: TagGraph): List<TagChipSection> {
    val byId = tags.associateBy { it.id }
    val sections = graph.sections { byId[it]?.isGroup == true }.mapNotNull { section ->
        val chips = section.tagIds.mapNotNull { id -> byId[id]?.takeIf { !it.isGroup } }
        if (chips.isEmpty()) return@mapNotNull null
        val title = section.groupPath.takeIf { it.isNotEmpty() }
            ?.joinToString(" › ") { byId[it]?.name.orEmpty() }
        TagChipSection(title, chips, section.groupPath.lastOrNull())
    }
    val unknown = tags.filter { !it.isGroup && it.id !in graph }
    if (unknown.isEmpty()) return sections
    val first = sections.firstOrNull()
    return if (first != null && first.title == null) {
        listOf(first.copy(tags = first.tags + unknown)) + sections.drop(1)
    } else {
        listOf(TagChipSection(null, unknown)) + sections
    }
}

/**
 * Tag chips laid out in [sections]: each group's tags start on a new line below a small title
 * (group icon and name), so the groups read as separators that can't be tapped, unless there are
 * [groupChecks]. [leading] goes before the first chip and [trailing] after the last one (e.g. a
 * "New tag" chip).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SectionedTagChips(
    sections: List<TagChipSection>,
    modifier: Modifier = Modifier,
    titleColor: Color = MaterialTheme.colorScheme.tertiary,
    centered: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    groupChecks: GroupChecks? = null,
    chip: @Composable (TagWithCount) -> Unit,
) {
    val arrangement = if (centered) Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally) else Arrangement.spacedBy(8.dp)
    // The extra chips need a row of their own when there is no untitled section to join.
    val leadingAlone = leading != null && (sections.isEmpty() || sections.first().title != null)
    val trailingAlone = trailing != null && sections.isEmpty()
    Column(modifier, horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
        if (leadingAlone) FlowRow(horizontalArrangement = arrangement) { leading?.invoke() }
        sections.forEachIndexed { index, section ->
            if (section.title != null) {
                if (groupChecks != null && section.groupId != null) {
                    GroupCheckTitle(section.title, titleColor, groupChecks.stateOf(section.groupId)) {
                        groupChecks.onToggle(section.groupId)
                    }
                } else {
                    SectionTitle(section.title, titleColor, centered, first = index == 0 && !leadingAlone)
                }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = arrangement) {
                if (index == 0 && !leadingAlone) leading?.invoke()
                section.tags.forEach { chip(it) }
                if (index == sections.lastIndex) trailing?.invoke()
            }
        }
        if (trailingAlone) FlowRow(horizontalArrangement = arrangement) { trailing?.invoke() }
    }
}

@Composable
private fun SectionTitle(title: String, color: Color, centered: Boolean, first: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(top = if (first) 0.dp else 8.dp, bottom = 2.dp)
            .semantics { heading() },
    ) {
        Icon(Icons.Rounded.Category, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            title,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (centered) Modifier else Modifier.weight(1f, fill = false),
        )
    }
}

/** A [SectionTitle] that is a checkbox for its whole group. */
@Composable
private fun GroupCheckTitle(title: String, color: Color, state: CheckState, onToggle: () -> Unit) {
    val (toggleState, mark) = when (state) {
        CheckState.On -> ToggleableState.On to Icons.Rounded.CheckBox
        CheckState.Partial -> ToggleableState.Indeterminate to Icons.Rounded.IndeterminateCheckBox
        CheckState.Off -> ToggleableState.Off to Icons.Rounded.CheckBoxOutlineBlank
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        // Touches count in 48 dp, as for anything smaller; the chips have room around them already.
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .semantics { heading() }
            .triStateToggleable(state = toggleState, role = Role.Checkbox, onClick = onToggle)
            .heightIn(min = 40.dp)
            .padding(horizontal = 12.dp),
    ) {
        Icon(Icons.Rounded.Category, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            title,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // Leaves room for the mark.
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(6.dp))
        Icon(mark, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
    }
}
