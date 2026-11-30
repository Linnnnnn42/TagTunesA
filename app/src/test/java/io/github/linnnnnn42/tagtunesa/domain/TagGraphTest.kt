package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TagGraphTest {
    // 1 Chinese ─┬─ 2 Cantonese
    //            ├─ 3 Hokkien
    //            └─ 4 Mandarin
    // 5 Hong Kong ── 2 Cantonese        (Cantonese has two parents)
    // 6 Rock
    private val graph = TagGraph(
        tagIds = listOf(1L, 2L, 3L, 4L, 5L, 6L),
        edges = listOf(TagEdge(1, 2), TagEdge(1, 3), TagEdge(1, 4), TagEdge(5, 2)),
    )

    @Test
    fun `roots, children, parents, ancestors and descendants`() {
        assertEquals(listOf(1L, 5L, 6L), graph.roots)
        assertEquals(listOf(2L, 3L, 4L), graph.children(1))
        assertEquals(listOf(1L, 5L), graph.parents(2))
        assertEquals(setOf(1L, 5L), graph.ancestors(2))
        assertEquals(setOf(2L, 3L, 4L), graph.descendants(1))
        assertEquals(emptySet<Long>(), graph.descendants(6))
    }

    @Test
    fun `sections group plain tags under their groups`() {
        // 10 By language (group) ─┬─ 1 Chinese ── 2 Cantonese
        //                         └─ 11 Asia (group) ── 3 Japanese
        // 20 By genre (group) ─┬─ 4 Pop
        //                      └─ 2 Cantonese          (also under a second group)
        // 5 Favourites                                  (under no group)
        // 30 Empty (group)
        val tree = TagGraph(
            tagIds = listOf(10L, 1L, 2L, 11L, 3L, 20L, 4L, 5L, 30L),
            edges = listOf(
                TagEdge(10, 1), TagEdge(1, 2), TagEdge(10, 11), TagEdge(11, 3),
                TagEdge(20, 4), TagEdge(20, 2),
            ),
        )
        val groups = setOf(10L, 11L, 20L, 30L)
        assertEquals(
            listOf(
                TagSection(emptyList(), listOf(5L)),
                TagSection(listOf(10L), listOf(1L, 2L)),
                TagSection(listOf(10L, 11L), listOf(3L)),
                TagSection(listOf(20L), listOf(2L, 4L)), // children follow the tag order
            ),
            tree.sections { it in groups },
        )
        // Without groups everything lands in the first section, in tree order.
        assertEquals(listOf(TagSection(emptyList(), listOf(1L, 2L, 3L, 4L, 5L, 6L))), graph.sections { false })
    }

    @Test
    fun `canLink rejects self links and cycles`() {
        assertFalse(graph.canLink(1, 1))
        assertFalse(graph.canLink(2, 1)) // Chinese is above Cantonese
        assertTrue(graph.canLink(6, 1))
        assertTrue(graph.canLink(3, 6))
        val deep = TagGraph(listOf(1L, 2L, 3L), listOf(TagEdge(1, 2), TagEdge(2, 3)))
        assertFalse(deep.canLink(3, 1))
        assertTrue(deep.canLink(1, 3))
        assertFalse(deep.canLink(1, 99)) // unknown tag
    }

    @Test
    fun `songs of a tag include those of its descendants`() {
        val direct = mapOf(1L to setOf(100L), 2L to setOf(200L, 201L), 4L to setOf(400L), 5L to setOf(500L))
        assertEquals(setOf(100L, 200L, 201L, 400L), graph.songIdsOf(1, direct))
        assertEquals(setOf(200L, 201L, 500L), graph.songIdsOf(5, direct))
        assertEquals(emptySet<Long>(), graph.songIdsOf(6, direct))
        assertEquals(4, graph.songIdsByTag(direct).getValue(1L).size)
    }

    @Test
    fun `inherited tags are the ancestors of attached tags`() {
        assertEquals(setOf(1L, 5L), graph.inheritedTagIds(setOf(2L)))
        assertEquals(setOf(5L), graph.inheritedTagIds(setOf(1L, 2L)))
        assertEquals(emptySet<Long>(), graph.inheritedTagIds(setOf(6L)))
    }

    @Test
    fun `rows show a tag under every parent and honour collapsed rows`() {
        assertEquals(
            listOf("1", "1/2", "1/3", "1/4", "5", "5/2", "6"),
            graph.rows().map { it.key },
        )
        assertEquals(listOf("1", "5", "5/2", "6"), graph.rows(collapsed = setOf("1")).map { it.key })
        val row = graph.rows().first { it.key == "5/2" }
        assertEquals(1, row.depth)
        assertEquals(2L, row.tagId)
        assertFalse(row.hasChildren)
        assertTrue(graph.rows().first().hasChildren)
        val none = emptyList<Boolean>()
        assertEquals(
            listOf(none, listOf(false), listOf(false), listOf(true), none, listOf(true), none),
            graph.rows().map { it.lastFlags },
        )
    }

    @Test
    fun `preorder lists every tag once`() {
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 6L), graph.preorder())
        val other = TagGraph(listOf(1L, 2L, 3L), listOf(TagEdge(3, 1)))
        assertEquals(listOf(2L, 3L, 1L), other.preorder())
    }

    @Test
    fun `bad data does not hang or hide tags`() {
        // A cycle 1 -> 2 -> 1 plus an edge to an unknown tag and a self link.
        val bad = TagGraph(listOf(1L, 2L, 3L), listOf(TagEdge(1, 2), TagEdge(2, 1), TagEdge(1, 9), TagEdge(3, 3)))
        assertEquals(setOf(2L), bad.descendants(1))
        assertEquals(listOf(3L, 1L), bad.roots)
        assertEquals(listOf("3", "1", "1/2"), bad.rows().map { it.key })
        assertEquals(setOf(1L, 2L, 3L), bad.preorder().toSet())
    }
}
