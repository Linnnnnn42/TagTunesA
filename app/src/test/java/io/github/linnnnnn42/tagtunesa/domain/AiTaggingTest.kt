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
}
