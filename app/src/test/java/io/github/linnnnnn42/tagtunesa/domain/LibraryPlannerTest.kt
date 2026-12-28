package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryPlannerTest {
    // 1 By language (group) ─┬─ 2 Chinese ── 3 Cantonese
    //                        └─ 4 Japanese
    // 5 Rock, 6 Rock music, 7 Unused
    private val tags = listOf(
        AiTagInfo(1, "By language", isGroup = true),
        AiTagInfo(2, "Chinese", isGroup = false),
        AiTagInfo(3, "Cantonese", isGroup = false),
        AiTagInfo(4, "Japanese", isGroup = false),
        AiTagInfo(5, "Rock", isGroup = false),
        AiTagInfo(6, "Rock music", isGroup = false),
        AiTagInfo(7, "Unused", isGroup = false),
    )
    private val graph = TagGraph(
        listOf(1L, 2L, 3L, 4L, 5L, 6L, 7L),
        listOf(TagEdge(1, 2), TagEdge(2, 3), TagEdge(1, 4)),
    )
    private val songs = mapOf(2L to setOf(10L), 3L to setOf(11L), 5L to setOf(20L, 21L), 6L to setOf(21L, 22L))

    private fun plan(vararg ops: LibraryOp) = LibraryPlanner.plan(ops.toList(), tags, graph, songs)
    private fun ref(id: Long) = AiTagRef.Existing(id, tags.first { it.id == id }.name)

    @Test
    fun `create resolves parents and children, also new ones`() {
        val edits = plan(
            LibraryOp.Create("By genre", true, emptyList(), listOf("rock"), ""),
            LibraryOp.Create("Pop", false, listOf("BY GENRE", "Nope"), emptyList(), ""),
            LibraryOp.Create("chinese", false, emptyList(), emptyList(), ""), // taken
        )
        assertEquals(2, edits.size)
        val genre = edits[0].step as LibraryStep.Create
        assertEquals(listOf<AiTagRef>(ref(5)), genre.children)
        val pop = edits[1].step as LibraryStep.Create
        assertEquals(listOf<AiTagRef>(AiTagRef.New("By genre")), pop.parents)
        assertEquals(1, edits[1].opIndex)
    }

    @Test
    fun `rename checks names and later operations use the new name`() {
        val edits = plan(
            LibraryOp.Rename("Rock music", "Rock", ""), // taken
            LibraryOp.Rename("Chinese", "Mandarin", ""),
            LibraryOp.Move("Japanese", listOf("mandarin"), emptyList(), ""),
            LibraryOp.Rename("Japanese", "Japanese", ""), // no change
        )
        assertEquals(listOf(1, 2), edits.map { it.opIndex })
        assertEquals(LibraryStep.Rename(ref(2), "Chinese", "Mandarin"), edits[0].step)
        val move = edits[1].step as LibraryStep.Move
        assertEquals(listOf<AiTagRef>(ref(2)), move.add)
        assertEquals(listOf("Mandarin"), move.addNames)
    }

    @Test
    fun `merge moves songs and children, and drops the merged tags`() {
        val edits = plan(
            LibraryOp.Merge(listOf("Rock", "Rock music"), "Rock", ""),
            LibraryOp.Delete("Rock music", ""), // gone already
        )
        assertEquals(1, edits.size)
        val merge = edits[0].step as LibraryStep.Merge
        assertEquals(listOf<AiTagRef>(ref(6)), merge.sources)
        assertEquals(ref(5), merge.into)
        assertEquals(1, merge.songCount) // song 22; 21 has Rock already

        val intoNew = plan(LibraryOp.Merge(listOf("Chinese", "Japanese"), "Asian", ""))
        val step = intoNew.single().step as LibraryStep.Merge
        assertTrue(step.createsInto)
        assertEquals(listOf<AiTagRef>(ref(1)), step.newParents) // takes the place of Chinese
        assertEquals(1, step.songCount)
    }

    @Test
    fun `merge skips tags of the other kind`() {
        assertEquals(emptyList<PlannedEdit>(), plan(LibraryOp.Merge(listOf("By language"), "Rock", "")))
    }

    @Test
    fun `move rejects cycles and unknown parents`() {
        assertEquals(emptyList<PlannedEdit>(), plan(LibraryOp.Move("By language", listOf("Cantonese"), emptyList(), "")))
        val edits = plan(LibraryOp.Move("Cantonese", listOf("Rock", "Nope"), listOf("Chinese", "Japanese"), ""))
        val move = edits.single().step as LibraryStep.Move
        assertEquals(listOf<AiTagRef>(ref(5)), move.add)
        assertEquals(listOf<AiTagRef>(ref(2)), move.remove) // not under Japanese
    }

    @Test
    fun `operations depend on the ones that created or renamed the tags they name`() {
        val edits = plan(
            LibraryOp.Create("By genre", true, emptyList(), emptyList(), ""),
            LibraryOp.Create("Pop", false, listOf("By genre"), emptyList(), ""),
            LibraryOp.Rename("Japanese", "J-pop", ""),
            LibraryOp.Move("J-pop", listOf("Pop"), emptyList(), ""),
            LibraryOp.Move("Rock", listOf("By language"), emptyList(), ""),
        )
        assertEquals(listOf(emptySet(), setOf(0), emptySet(), setOf(1, 2), emptySet<Int>()), edits.map { it.dependsOn })
    }

    @Test
    fun `moving a tag again depends on the operation that placed it first`() {
        // Into a new group (as its child), then out of the old one: one move in two steps.
        val edits = plan(
            LibraryOp.Create("Classical", false, listOf("By language"), listOf("Japanese"), ""),
            LibraryOp.Move("Japanese", emptyList(), listOf("By language"), ""),
            LibraryOp.Move("Rock", listOf("By language"), emptyList(), ""),
        )
        assertEquals(listOf(emptySet(), setOf(0), emptySet<Int>()), edits.map { it.dependsOn })
    }

    @Test
    fun `simulate explains dropped operations and spots odd results`() {
        val result = LibraryPlanner.simulate(
            listOf(
                LibraryOp.Rename("Nope", "X", ""),
                LibraryOp.Create("Rock", false, emptyList(), emptyList(), ""),
                LibraryOp.Move("Cantonese", emptyList(), listOf("Chinese"), ""), // stranded
                LibraryOp.Create("By mood", true, emptyList(), emptyList(), ""), // empty group
                LibraryOp.Move("Japanese", listOf("Chinese"), emptyList(), ""), // also under By language
                LibraryOp.Merge(listOf("Rock music"), "Rock", ""),
                LibraryOp.Delete("Unused", ""),
            ),
            tags, graph, songs,
        )
        assertEquals(
            listOf(DroppedOp(0, DropReason.UnknownTag, "Nope"), DroppedOp(1, DropReason.BadName, "Rock")),
            result.dropped,
        )
        assertEquals(
            listOf(
                PlanIssue.Stranded("Cantonese", listOf("Chinese")),
                PlanIssue.Redundant("Japanese", "Chinese", "By language"),
                PlanIssue.EmptyGroup("By mood"),
            ),
            result.issues,
        )
        val after = result.after
        assertEquals(listOf("Unused"), after.deleted)
        assertEquals(listOf("Rock music"), after.merged)
        val rock = after.tags.getValue(5)
        assertEquals(3, rock.songCount)
        assertEquals(1, rock.gainedSongs)
        assertTrue(after.tags.getValue(3).moved)
        val mood = after.tags.values.single { it.name == "By mood" }
        assertTrue(mood.isNew && mood.id < 0)
        assertEquals(listOf(1L, 3L, 5L, mood.id), after.graph.roots)
    }

    @Test
    fun `delete counts songs and children, and a subset can be planned again`() {
        val ops = listOf(
            LibraryOp.Create("By genre", true, emptyList(), emptyList(), ""),
            LibraryOp.Move("Rock", listOf("By genre"), emptyList(), ""),
            LibraryOp.Delete("Chinese", ""),
        )
        val all = LibraryPlanner.plan(ops, tags, graph, songs)
        assertEquals(LibraryStep.Delete(ref(2), "Chinese", 1, 1), all[2].step)
        // Without the new group, moving under it has nothing left to do.
        val some = LibraryPlanner.plan(listOf(ops[1], ops[2]), tags, graph, songs)
        assertEquals(1, some.size)
    }

    @Test
    fun `split shares the songs out and keeps the tag as a group`() {
        val ops = listOf(
            LibraryOp.Split(
                "rock",
                listOf(SplitPart("Hard rock", listOf(20L, 99L)), SplitPart("Rock music", listOf(21L))),
                keepAsGroup = true,
                reason = "",
            ),
            LibraryOp.Create("Metal", false, listOf("Hard rock"), emptyList(), ""),
        )
        val result = LibraryPlanner.simulate(ops, tags, graph, songs)
        val split = result.edits[0].step as LibraryStep.Split
        assertEquals(listOf(20L, 21L), split.songs)
        // Songs the tag didn't carry are left out.
        assertEquals(LibraryStep.Split.Part(AiTagRef.New("Hard rock"), "Hard rock", true, setOf(20L)), split.parts[0])
        assertEquals(LibraryStep.Split.Part(ref(6), "Rock music", false, setOf(21L)), split.parts[1])
        assertTrue(split.unsorted.isEmpty())
        assertEquals(setOf(0), result.edits[1].dependsOn)
        assertTrue(result.issues.isEmpty())

        val rock = result.after.tags.getValue(5)
        assertTrue(rock.isGroup && rock.becameGroup)
        assertEquals(0, rock.songCount)
        val hard = result.after.tags.values.single { it.name == "Hard rock" }
        assertEquals(listOf(hard.id), result.after.graph.children(5))
        assertEquals(1, hard.songCount)
    }

    @Test
    fun `songs of a backup that aren't there yet lose a tag that is split, and it says so`() {
        val waiting = mapOf(5L to setOf(-1L, -2L), 6L to setOf(-2L, -3L))
        val ops = listOf(
            LibraryOp.Merge(listOf("Rock music"), "Rock", ""),
            LibraryOp.Split("Rock", listOf(SplitPart("Hard rock", listOf(20L, 21L, 22L))), keepAsGroup = true, reason = ""),
        )
        val result = LibraryPlanner.simulate(ops, tags, graph, songs, waiting)
        val split = result.edits[1].step as LibraryStep.Split
        assertEquals(3, split.waiting)
        assertEquals("they aren't among those to sort", listOf(20L, 21L, 22L), split.songs.sorted())
        assertEquals(listOf(PlanIssue.Unsorted("Rock", count = 0, waiting = 3)), result.issues)
        assertEquals("nothing the AI could do about", 0, result.problemCount)

        val some = LibraryPlanner.simulate(listOf(LibraryOp.Split("Rock", listOf(SplitPart("Soft", listOf(20L))), false, "")), tags, graph, songs, waiting)
        assertEquals(listOf(PlanIssue.Unsorted("Rock", count = 1, waiting = 2)), some.issues)
        assertEquals(1, some.problemCount)
    }

    @Test
    fun `songs hidden from the AI are the user's to sort, not a problem of its plan`() {
        fun split(vararg sorted: Long) = LibraryPlanner.simulate(
            listOf(LibraryOp.Split("Rock", listOf(SplitPart("Soft", sorted.toList())), true, "")), tags, graph, songs,
        ) { it == 21L }
        val all = songs.getValue(5)
        val hiddenLeft = split(*(all - 21L).toLongArray())
        assertEquals(listOf(PlanIssue.Unsorted("Rock", count = 0, hidden = 1)), hiddenLeft.issues)
        assertEquals(emptyList<PlanIssue>(), hiddenLeft.issuesForAi)
        assertEquals(0, hiddenLeft.problemCount)
        assertEquals("they lose the tag as before", listOf(21L), (hiddenLeft.edits.single().step as LibraryStep.Split).unsorted)
        assertEquals(emptyList<PlanIssue>(), split(*all.toLongArray()).issues)
        assertEquals(1, split(21L).problemCount)
    }

    @Test
    fun `songs the AI wasn't shown keep their places in its answer`() {
        fun split(tag: String, vararg parts: SplitPart) = LibraryOp.Split(tag, parts.toList(), true, "")
        val previous = listOf(
            LibraryOp.Delete("Old", ""),
            split("Rock", SplitPart("Hard", listOf(1, 2)), SplitPart("Soft", listOf(2, 3))),
        )
        val sent = listOf(previous[0], split("Rock", SplitPart("Hard", listOf(1)), SplitPart("Soft", listOf(3))))
        val answer = listOf(
            split("rock", SplitPart("hard ", listOf(3)), SplitPart("New", listOf(1))),
            split("Pop", SplitPart("Hard", listOf(4))),
        )
        assertEquals(
            listOf(split("rock", SplitPart("hard ", listOf(3, 2)), SplitPart("New", listOf(1))), answer[1]),
            keepUnsentSongs(answer, previous, sent),
        )
        assertEquals(answer, keepUnsentSongs(answer, emptyList(), emptyList()))
    }

    @Test
    fun `split without keeping deletes the tag and reports songs left over`() {
        val result = LibraryPlanner.simulate(
            listOf(
                LibraryOp.Split("Chinese", listOf(SplitPart("Mandarin", emptyList())), keepAsGroup = false, reason = ""),
                LibraryOp.Split("By language", listOf(SplitPart("A", emptyList())), keepAsGroup = true, reason = ""),
                LibraryOp.Split("Rock", listOf(SplitPart("Soft", emptyList()), SplitPart("soft ", listOf(20L))), true, ""),
            ),
            tags, graph, songs,
        )
        assertEquals(1, result.edits.size)
        assertEquals(listOf(DropReason.SplitGroup, DropReason.BadName), result.dropped.map { it.reason })
        assertTrue(PlanIssue.Unsorted("Chinese", 1) in result.issues)
        assertTrue(PlanIssue.Stranded("Cantonese", listOf("Chinese")) in result.issues)
        assertEquals(listOf("Chinese"), result.after.deleted)
        val mandarin = result.after.tags.values.single { it.name == "Mandarin" }
        assertEquals(listOf(1L), result.after.graph.parents(mandarin.id))
    }
}
