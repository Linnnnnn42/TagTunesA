package io.github.linnnnnn42.tagtunesa.ui.components

import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.TagEdge
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import org.junit.Assert.assertEquals
import org.junit.Test

class TagSectionsTest {
    @Test
    fun `a section knows the group its title ends with`() {
        // Region (group): Europe, and Japan (group) with City pop; Rock is in no group.
        val tags = listOf(tag(1, "Region", isGroup = true), tag(2, "Japan", isGroup = true), tag(3, "Europe"), tag(4, "City pop"), tag(5, "Rock"))
        val graph = TagGraph((1L..5L).toList(), listOf(TagEdge(1, 3), TagEdge(1, 2), TagEdge(2, 4)))
        assertEquals(
            listOf(Triple(null, null, listOf(5L)), Triple("Region", 1L, listOf(3L)), Triple("Region › Japan", 2L, listOf(4L))),
            tagChipSections(tags, graph).map { section -> Triple(section.title, section.groupId, section.tags.map { it.id }) },
        )
    }

    private fun tag(id: Long, name: String, isGroup: Boolean = false) = TagWithCount(id, name, filterState = 0, createdAt = 0, isGroup = isGroup, songCount = 0)
}
