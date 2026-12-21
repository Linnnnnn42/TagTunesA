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
    fun `libraryKey changes with the prompt, and the factory prompt keeps the old key`() {
        val key = AiTagging.libraryKey(tags, graph)
        assertEquals(key, AiTagging.libraryKey(tags, graph, prompt = ""))
        val edited = AiTagging.libraryKey(tags, graph, prompt = "abc")
        assertNotEquals(key, edited)
        assertNotEquals(edited, AiTagging.libraryKey(tags, graph, prompt = "abd"))
        assertEquals(edited, AiTagging.libraryKey(tags.reversed(), graph, prompt = "abc"))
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
    fun `a dropped change leaves that tag as it is`() {
        val current = setOf(1L, 2L)
        val suggested = setOf(2L, 3L, 4L)
        // Merge: 3 is not added, 4 still is.
        assertEquals(setOf(1L, 2L, 4L), AiTagging.applied(current, suggested, AiApplyMode.Merge, setOf(3L)))
        // Overwrite: 1 is kept instead of removed, 3 not added.
        assertEquals(setOf(1L, 2L, 4L), AiTagging.applied(current, suggested, AiApplyMode.Overwrite, setOf(1L, 3L)))
        // Undoing the drop brings the change back.
        assertEquals(setOf(2L, 3L, 4L), AiTagging.applied(current, suggested, AiApplyMode.Overwrite, emptySet()))
    }

    @Test
    fun `only additions, and removals in Overwrite, can be dropped`() {
        val current = setOf(1L, 2L)
        val final = setOf(2L, 3L)
        assertEquals(true, AiTagging.droppable(3, current, final, AiApplyMode.Overwrite))
        assertEquals(true, AiTagging.droppable(1, current, final, AiApplyMode.Overwrite))
        assertEquals(false, AiTagging.droppable(1, current, final, AiApplyMode.Merge))
        assertEquals(false, AiTagging.droppable(2, current, final, AiApplyMode.Overwrite))
    }

    @Test
    fun `applied merges or replaces`() {
        assertEquals(setOf(1L, 2L, 3L), AiTagging.applied(setOf(1, 2), setOf(2, 3), AiApplyMode.Merge))
        assertEquals(setOf(2L, 3L), AiTagging.applied(setOf(1, 2), setOf(2, 3), AiApplyMode.Overwrite))
    }
}
