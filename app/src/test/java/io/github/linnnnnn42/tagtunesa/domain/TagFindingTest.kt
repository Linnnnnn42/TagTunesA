package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TagFindingTest {
    // 1 Language (group) ── 2 Chinese ── 3 Cantonese
    //                    │            └─ 4 Mandarin
    //                    └─ 5 English
    // 6 Mood (group) ── 7 Moods (group) ── 8 Calm
    // 9 Rock
    // 10 Empty (group)
    private val groups = setOf(1L, 6L, 7L, 10L)
    private val isGroup: (Long) -> Boolean = { it in groups }
    private val graph = TagGraph(
        (1L..10L).toList(),
        listOf(TagEdge(1, 2), TagEdge(2, 3), TagEdge(2, 4), TagEdge(1, 5), TagEdge(6, 7), TagEdge(7, 8)),
    )
    private val names = mapOf(
        2L to "Chinese", 3L to "Cantonese", 4L to "Mandarin", 5L to "English", 8L to "Calm", 9L to "Rock",
    )

    @Test
    fun `checking a tag checks its plain subtree, groups never`() {
        assertEquals(setOf(2L, 3L, 4L, 5L), TagFinding.toggle(emptySet(), 1, graph, isGroup))
        assertEquals(setOf(2L, 3L, 4L), TagFinding.toggle(emptySet(), 2, graph, isGroup))
        assertEquals(setOf(8L), TagFinding.toggle(emptySet(), 6, graph, isGroup))
        assertEquals(setOf(9L), TagFinding.toggle(emptySet(), 9, graph, isGroup))
        assertEquals(emptySet<Long>(), TagFinding.toggle(emptySet(), 10, graph, isGroup))
    }

    @Test
    fun `a checked plain tag is unchecked alone, a fully checked group clears its subtree`() {
        val all = setOf(2L, 3L, 4L, 5L, 9L)
        assertEquals(setOf(3L, 4L, 5L, 9L), TagFinding.toggle(all, 2, graph, isGroup))
        assertEquals(setOf(9L), TagFinding.toggle(all, 1, graph, isGroup))
        // Partly checked: the group checks the rest.
        assertEquals(setOf(2L, 3L, 4L, 5L, 9L), TagFinding.toggle(setOf(3L, 9L), 1, graph, isGroup))
        // An unchecked parent with checked children checks itself and them again.
        assertEquals(setOf(2L, 3L, 4L), TagFinding.toggle(setOf(3L), 2, graph, isGroup))
    }

    @Test
    fun `a group shows how much of its subtree is checked`() {
        assertEquals(CheckState.Off, TagFinding.state(setOf(9L), 1, graph, isGroup))
        assertEquals(CheckState.Partial, TagFinding.state(setOf(3L), 1, graph, isGroup))
        assertEquals(CheckState.On, TagFinding.state(setOf(2L, 3L, 4L, 5L), 1, graph, isGroup))
        assertEquals(CheckState.Off, TagFinding.state(setOf(3L, 4L), 2, graph, isGroup))
        assertEquals(CheckState.On, TagFinding.state(setOf(2L), 2, graph, isGroup))
        assertEquals(CheckState.Off, TagFinding.state(emptySet(), 10, graph, isGroup))
    }

    @Test
    fun `a target is open to songs not already under it, a directly tagged parent included`() {
        val tagsBySong = mapOf(
            100L to setOf(2L), // Chinese directly
            101L to setOf(3L), // Cantonese
            102L to setOf(9L),
            103L to emptySet(),
            104L to setOf(3L, 4L, 5L), // under every target
        )
        val open = TagFinding.candidates(listOf(100L, 101L, 102L, 103L, 104L), tagsBySong, setOf(2L, 3L, 4L, 5L), graph)
        assertEquals(listOf(100L, 101L, 102L, 103L), open.keys.toList())
        assertEquals(setOf(3L, 4L, 5L), open[100L])
        assertEquals(setOf(4L, 5L), open[101L])
        assertEquals(setOf(2L, 3L, 4L, 5L), open[102L])
        assertEquals(setOf(2L, 3L, 4L, 5L), open[103L])

        // From each tag's songs instead, the same songs.
        val songsByTag = mapOf(2L to setOf(100L), 3L to setOf(101L, 104L), 4L to setOf(104L), 5L to setOf(104L), 9L to setOf(102L))
        val songs = listOf(100L, 101L, 102L, 103L, 104L)
        assertEquals(open.keys.toList(), TagFinding.withOpenTarget(songs, { it }, songsByTag, listOf(2, 3, 4, 5), graph))
        assertEquals(emptyList<Long>(), TagFinding.withOpenTarget(songs, { it }, songsByTag, emptyList(), graph))
    }

    @Test
    fun `picks are matched loosely, kept to the open targets and to the most specific`() {
        val picks = TagFinding.resolvePicks(
            listOf(" chinese ", "CANTONESE", "English", "Rock", "Jazz"),
            open = setOf(2L, 3L, 4L, 5L),
            tagNames = names,
            graph = graph,
        )
        assertEquals(setOf(3L, 5L), picks)
    }

    @Test
    fun `an added child replaces a parent carried directly`() {
        assertEquals(setOf(9L, 3L), TagFinding.withAdded(setOf(2L, 9L), setOf(3L), graph))
        assertEquals(setOf(2L), TagFinding.replaced(setOf(2L, 9L), setOf(3L), graph))
        // A bilingual song keeps both children.
        assertEquals(setOf(3L, 5L), TagFinding.withAdded(setOf(3L), setOf(5L), graph))
        assertEquals(setOf(9L), TagFinding.withAdded(setOf(9L), emptySet(), graph))
    }

    @Test
    fun `two applies on one song undo in either order without losing tags`() {
        // The song carries Chinese directly and is found for Cantonese, then for Mandarin.
        val start = setOf(2L, 9L)
        val first = TagFinding.delta(start, setOf(3L), graph)
        assertEquals(TagDelta(added = setOf(3L), removed = setOf(2L)), first)
        val afterFirst = (start - first.removed) + first.added
        assertEquals(setOf(3L, 9L), afterFirst)
        val second = TagFinding.delta(afterFirst, setOf(4L), graph)
        assertEquals(TagDelta(added = setOf(4L), removed = emptySet()), second)
        val afterBoth = afterFirst + second.added
        assertEquals(setOf(3L, 4L, 9L), afterBoth)

        // First undone first: Chinese comes back, Mandarin stays; then Mandarin goes.
        val undoFirst = TagFinding.undo(afterBoth, first)
        assertEquals(setOf(2L, 4L, 9L), undoFirst)
        assertEquals(start, TagFinding.undo(undoFirst, second))

        // Second undone first: back to Cantonese alone; then Chinese again.
        val undoSecond = TagFinding.undo(afterBoth, second)
        assertEquals(afterFirst, undoSecond)
        assertEquals(start, TagFinding.undo(undoSecond, first))
    }

    @Test
    fun `dropping an added child keeps the parent it replaced, and undoing the drop replaces it again`() {
        // Carries Chinese directly and Rock; found for Cantonese and English.
        val current = setOf(2L, 9L)
        val found = setOf(3L, 5L)
        assertEquals(setOf(3L, 5L, 9L), TagFinding.withFound(current, found, emptySet(), graph))
        // Cantonese dropped: Chinese stays, English still comes.
        assertEquals(setOf(2L, 5L, 9L), TagFinding.withFound(current, found, setOf(3L), graph))
        // English dropped: Cantonese still replaces Chinese.
        assertEquals(setOf(3L, 9L), TagFinding.withFound(current, found, setOf(5L), graph))
        // Two children of Chinese: dropping one, the other still replaces it.
        assertEquals(setOf(4L, 9L), TagFinding.withFound(current, setOf(3L, 4L), setOf(3L), graph))
    }

    @Test
    fun `a change that changes nothing has an empty delta`() {
        assertTrue(TagFinding.delta(setOf(3L), setOf(3L), graph).isEmpty)
    }
}
