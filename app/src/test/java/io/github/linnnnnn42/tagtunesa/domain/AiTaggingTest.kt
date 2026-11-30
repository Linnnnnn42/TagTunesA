package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AiTaggingTest {
    // 1 By language (group) ── 2 Chinese ── 3 Cantonese
    // 4 Rock
    private val tags = listOf(
        AiTagInfo(1, "By language", isGroup = true),
        AiTagInfo(2, "Chinese", isGroup = false),
        AiTagInfo(3, "Cantonese", isGroup = false),
        AiTagInfo(4, "Rock", isGroup = false),
    )
    private val graph = TagGraph(listOf(1L, 2L, 3L, 4L), listOf(TagEdge(1, 2), TagEdge(2, 3)))

    @Test
    fun `libraryKey changes with names and nesting but not with order`() {
        val key = AiTagging.libraryKey(tags, graph)
        assertEquals(key, AiTagging.libraryKey(tags.reversed(), graph))
        assertNotEquals(key, AiTagging.libraryKey(tags.map { if (it.id == 4L) it.copy(name = "Metal") else it }, graph))
        assertNotEquals(key, AiTagging.libraryKey(tags, TagGraph(listOf(1L, 2L, 3L, 4L), listOf(TagEdge(1, 2)))))
    }

    @Test
    fun `resolveSongTags matches names loosely and drops unknown, group and ancestor tags`() {
        val ids = AiTagging.resolveSongTags(
            listOf(" rock ", "Jazz", "By language", "Chinese", "CANTONESE"),
            tags,
            graph,
        )
        assertEquals(setOf(4L, 3L), ids)
    }

    @Test
    fun `applied merges or replaces`() {
        assertEquals(setOf(1L, 2L, 3L), AiTagging.applied(setOf(1, 2), setOf(2, 3), AiApplyMode.Merge))
        assertEquals(setOf(2L, 3L), AiTagging.applied(setOf(1, 2), setOf(2, 3), AiApplyMode.Overwrite))
    }

    @Test
    fun `plan skips taken or invalid names and resolves references`() {
        val planned = AiTagging.plan(
            listOf(
                AiTagProposal("Calm", false, parents = listOf("By mood"), children = emptyList(), reason = "r"),
                AiTagProposal("chinese", false, emptyList(), emptyList(), ""), // exists
                AiTagProposal("", false, emptyList(), emptyList(), ""), // empty
                AiTagProposal("By mood", true, parents = listOf("Nope"), children = listOf("Rock", "Calm"), reason = ""),
                AiTagProposal("by MOOD", false, emptyList(), emptyList(), ""), // duplicate
            ),
            tags,
        )
        // Parents come first.
        assertEquals(listOf("By mood", "Calm"), planned.map { it.name })
        val byMood = planned[0]
        assertEquals(true, byMood.isGroup)
        assertEquals(emptyList<AiTagRef>(), byMood.parents)
        // New tags are linked through their parents, so only existing children are kept.
        assertEquals(listOf(AiTagRef.Existing(4, "Rock")), byMood.children)
        assertEquals(listOf<AiTagRef>(AiTagRef.New("By mood")), planned[1].parents)
    }

    @Test
    fun `plan breaks cycles among new tags`() {
        val planned = AiTagging.plan(
            listOf(
                AiTagProposal("A", false, parents = listOf("B"), children = emptyList(), reason = ""),
                AiTagProposal("B", false, parents = listOf("A"), children = emptyList(), reason = ""),
            ),
            emptyList(),
        )
        assertEquals(listOf("B", "A"), planned.map { it.name })
        assertEquals(emptyList<AiTagRef>(), planned[0].parents)
        assertEquals(listOf<AiTagRef>(AiTagRef.New("B")), planned[1].parents)
    }

    @Test
    fun `select drops links to new tags that were left out`() {
        val planned = AiTagging.plan(
            listOf(
                AiTagProposal("By mood", true, emptyList(), emptyList(), ""),
                AiTagProposal("Calm", false, parents = listOf("By mood", "Chinese"), children = emptyList(), reason = ""),
            ),
            tags,
        )
        val chosen = AiTagging.select(planned, setOf("calm"))
        assertEquals(listOf("Calm"), chosen.map { it.name })
        assertEquals(listOf<AiTagRef>(AiTagRef.Existing(2, "Chinese")), chosen[0].parents)
    }
}
