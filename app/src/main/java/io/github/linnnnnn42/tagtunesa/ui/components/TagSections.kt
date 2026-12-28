package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.TagGraph

/** Plain tags to pick from, under the name of the group(s) above them; no [title] for the rest. */
data class TagChipSection(val title: String?, val tags: List<TagWithCount>)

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
        TagChipSection(title, chips)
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
 * (group icon and name), so the groups read as separators that can't be tapped. [leading] goes
 * before the first chip and [trailing] after the last one (e.g. a "New tag" chip).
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
                SectionTitle(section.title, titleColor, centered, first = index == 0 && !leadingAlone)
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
