package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The flows and sessions of these tests in short: "F" and "B" are phases with their round, "s" and "e"
 * bells, in lower case with the block's id where it matters.
 */
class ZenWalkTest {
    @Test
    fun aPhaseKeepsWhatPlaysUntilSomethingElseIsChosen() {
        val presets = listOf(3L, 7L)
        val new = ZenFlow().addPhase(ZenPhaseKind.Focus).blocks.filterIsInstance<ZenPhaseBlock>()
        assertEquals(List(3) { ZenMusicChoice.Keep }, new.map { it.stage.choice(presets) })
        val stage = new.first().stage
        for (choice in listOf(ZenMusicChoice.Preset(7), ZenMusicChoice.None, ZenMusicChoice.Preset(3), ZenMusicChoice.Keep)) {
            for (before in listOf(stage, stage.with(ZenMusicChoice.None), stage.with(ZenMusicChoice.Preset(7)))) {
                assertEquals(choice, before.with(choice).choice(presets))
                assertEquals(before.minutes, before.with(choice).minutes)
            }
        }
        // Deleted since.
        assertEquals(ZenMusicChoice.Keep, stage.with(ZenMusicChoice.Preset(8)).choice(presets))
        assertEquals(ZenMusicChoice.None, stage.with(ZenMusicChoice.None).choice(emptyList()))
    }

    private var id = 100L
    private fun f() = ZenPhaseBlock(id++, ZenPhaseKind.Focus)
    private fun b() = ZenPhaseBlock(id++, ZenPhaseKind.Rest)
    private fun s(on: Boolean = true) = ZenBellBlock(id++, ZenBellKind.Start, ZenBell(enabled = on))
    private fun e(on: Boolean = true) = ZenBellBlock(id++, ZenBellKind.End, ZenBell(enabled = on))
    private fun loop(times: Int, vararg blocks: ZenBlock) = ZenLoop(id++, blocks.toList(), times)
    private fun flow(repeats: Int?, vararg items: ZenItem) = ZenFlow(items.toList(), repeats)

    /** A session as "s F1 e B1 s F2 e": its phases with their rounds and its bells, in order. */
    private fun ZenFlow.played(changes: Int = Int.MAX_VALUE): String =
        ZenWalk.changes(this).take(changes).flatMap { change ->
            change.bells.map { if (it.kind == ZenBellKind.Start) "s" else "e" } +
                listOfNotNull(change.to?.let { (if (it.kind == ZenPhaseKind.Focus) "F" else "B") + it.round })
        }.joinToString(" ")

    @Test
    fun theDefaultFlowIsTheClassicFourRounds() {
        val flow = ZenFlow()
        assertEquals(4, flow.repeats)
        assertEquals(listOf(50, 10), flow.blocks.filterIsInstance<ZenPhaseBlock>().map { it.stage.minutes })
        assertEquals("s F1 e B1 s F2 e B2 s F3 e B3 s F4 e", flow.played())
        assertEquals(4, ZenWalk.rounds(flow))
    }

    @Test
    fun onceThroughTheDefaultFlowIsOneFocusBetweenItsBells() {
        assertEquals("s F1 e", ZenFlow(repeats = 1).played())
    }

    @Test
    fun bellsTurnedOffAreLeftOut() {
        val off = ZenBell(enabled = false)
        assertEquals("F1 B1 F2", ZenFlow.classic(startBell = off, endBell = off, repeats = 2).played())
        assertEquals("s F1 B1 s F2", ZenFlow.classic(endBell = off, repeats = 2).played())
    }

    @Test
    fun aLongBreakAfterALoopTakesThePlaceOfItsLastShortOne() {
        val long = b()
        val flow = flow(2, loop(3, s(), f(), e(), b()), long)
        assertEquals("s F1 e B1 s F2 e B2 s F3 e B3 s F4 e B4 s F5 e B5 s F6 e", flow.played())
        assertEquals(6, ZenWalk.rounds(flow))
        // The third break is the long one.
        assertEquals(long.id, ZenWalk.changes(flow).mapNotNull { it.to }.first { it.kind == ZenPhaseKind.Rest && it.round == 3 }.block)
    }

    @Test
    fun aLoopKeepsItsLastBreakWhenAFocusFollows() {
        assertEquals("F1 B1 F2 B2 F3", flow(1, loop(2, f(), b()), f()).played())
        // The next pass begins with a focus too.
        assertEquals("F1 B1 F2 B2 F3 B3 F4", flow(2, loop(2, f(), b())).played())
        // And with a break it doesn't stay: the flow's first break follows.
        assertEquals("B1 F1 B1 F2 B2 F3 B3 F4", flow(2, b(), loop(2, f(), b())).played())
    }

    @Test
    fun theSessionNeverEndsWithBreaks() {
        assertEquals("F1", flow(1, f(), b(), b()).played())
        assertEquals("F1 B1 B1 F2", flow(2, f(), b(), b()).played())
        // Nor with a loop of them.
        assertEquals("F1", flow(1, f(), loop(3, b())).played())
        assertEquals("F1 B1 F2", flow(1, loop(2, f(), b()), loop(2, b(), b())).played())
    }

    @Test
    fun aLoopThatEndsInSeveralBreaksGivesUpAllOfThem() {
        val long = b()
        val flow = flow(1, loop(2, f(), b(), b()), long, f())
        assertEquals("F1 B1 B1 F2 B2 F3", flow.played())
        assertEquals(long.id, ZenWalk.changes(flow).mapNotNull { it.to }.last { it.kind == ZenPhaseKind.Rest }.block)
    }

    @Test
    fun breaksInTheMiddleOfALoopStay() {
        assertEquals("F1 B1 F2 F3 B3 F4 B4 F5", flow(1, loop(2, f(), b(), f()), b(), f()).played())
    }

    @Test
    fun aLoopFollowedByOneThatBeginsWithABreakGivesUpItsLast() {
        assertEquals("F1 B1 F2 B2 F3 B3 F4", flow(1, loop(2, f(), b()), loop(2, b(), f())).played())
    }

    @Test
    fun bellsBeforeABreakLeftOutRingAndThoseAfterItOnlyWithoutAny() {
        // Before it.
        assertEquals("F1 e", flow(1, f(), e(), b(), s()).played())
        // None before it: those after.
        assertEquals("F1 s e", flow(1, f(), b(), s(), e()).played())
        // One turned off is none.
        assertEquals("F1 s", flow(1, f(), e(on = false), b(), s()).played())
        // With several breaks left out, the first bells among them.
        assertEquals("F1 e", flow(1, f(), b(), e(), b(), s()).played())
        // Before a long break too: the loop's last lap ends in its end bell, and no other rings.
        assertEquals("F1 e B1 s F2 e B2 F3", flow(1, loop(2, f(), e(), b(), s()), b(), f()).played())
    }

    @Test
    fun bellsRingWhereverTheyAre() {
        assertEquals("s s F1 e s F2 e", flow(1, s(), s(), f(), e(), s(), f(), e()).played())
        // From one time through to the next, in order.
        assertEquals("s F1 e s F2 e", flow(2, s(), f(), e()).played())
    }

    @Test
    fun neighboursOfTheSameKindAreApart() {
        val phases = ZenWalk.changes(flow(1, f(), f(), b(), b(), f())).mapNotNull { it.to }.toList()
        assertEquals(listOf(1, 2, 2, 2, 3), phases.map { it.round })
        assertEquals(listOf(0, 1, 2, 3, 4), phases.map { it.index })
        assertEquals(phases.size, phases.toSet().size)
    }

    @Test
    fun aFlowThatBeginsWithABreakIsInRoundOne() {
        assertEquals("B1 F1 B1 F2", flow(2, b(), f()).played())
    }

    @Test
    fun withoutALimitItGoesOnAndKeepsItsBreaks() {
        assertEquals("s F1 e B1 s F2 e B2 s F3", ZenFlow(repeats = null).played(changes = 5))
        assertNull(ZenWalk.rounds(ZenFlow(repeats = null)))
        val far = ZenWalk.changes(flow(null, loop(12, f(), b()), b())).mapNotNull { it.to }.elementAt(24 * 1_000)
        assertEquals(ZenPhaseKind.Focus, far.kind)
        assertEquals(12_001, far.round)
        // A loop still gives way to the long break.
        assertEquals("F1 B1 F2 B2 F3", flow(null, loop(2, f(), b()), b()).played(changes = 5))
    }

    @Test
    fun aFlowWithoutAFocusMakesNoSession() {
        for (repeats in listOf(1, null)) {
            assertFalse(flow(repeats, b(), s()).hasFocus)
            assertEquals("", flow(repeats, b(), s()).played())
            assertEquals("", flow(repeats).played())
        }
        assertTrue(flow(1, loop(2, b(), f())).hasFocus)
    }

    @Test
    fun roundsCountTheFocusPhasesOfLoopsAndPasses() {
        val flow = flow(3, f(), loop(4, f(), b(), f(), b()), b())
        assertEquals(27, ZenWalk.rounds(flow))
        assertEquals(27, ZenWalk.changes(flow).mapNotNull { it.to }.last().round)
    }

    @Test
    fun breaksThatNeverComeAreKnown() {
        val inLoop = b()
        val last = b()
        val items = arrayOf(loop(2, f(), inLoop), last)
        assertEquals(setOf(last.id), ZenWalk.neverPlayed(flow(1, *items)))
        assertEquals(emptySet<Long>(), ZenWalk.neverPlayed(flow(2, *items)))
        assertEquals(emptySet<Long>(), ZenWalk.neverPlayed(flow(12, *items)))
        assertEquals(emptySet<Long>(), ZenWalk.neverPlayed(flow(null, *items)))
        assertEquals(emptySet<Long>(), ZenWalk.neverPlayed(flow(1, last)))
        assertEquals(setOf(4L), ZenWalk.neverPlayed(ZenFlow(repeats = 1)))
    }

    @Test
    fun endingRingsTheNextEndBellRoundTheFlow() {
        val first = f()
        val bell1 = e()
        val second = b()
        val third = f()
        val bell2 = e()
        val last = b()
        val flow = flow(2, s(), loop(2, first, bell1, second), third, e(on = false), bell2, last)
        assertEquals(bell1, ZenWalk.endBellAfter(flow, first.id))
        assertEquals(bell2, ZenWalk.endBellAfter(flow, second.id))
        assertEquals(bell2, ZenWalk.endBellAfter(flow, third.id))
        assertEquals(bell1, ZenWalk.endBellAfter(flow, last.id))
        assertNull(ZenWalk.endBellAfter(flow(1, s(), first, e(on = false)), first.id))
    }
}

class ZenArrangingTest {
    private fun f(id: Long) = ZenPhaseBlock(id, ZenPhaseKind.Focus)
    private fun b(id: Long) = ZenPhaseBlock(id, ZenPhaseKind.Rest)

    /** 1, a loop 2 of 3 and 4, 5. */
    private val flow = ZenFlow(listOf(f(1), ZenLoop(2, listOf(f(3), b(4)), times = 3), b(5)), repeats = 1)

    /** The flow as "1 (3 4) 5". */
    private fun List<ZenItem>.text(): String = joinToString(" ") { item ->
        if (item is ZenLoop) item.blocks.joinToString(" ", "(", ")") { it.id.toString() } else item.id.toString()
    }

    private val rows = ZenRows.of(flow.items)
    private fun moved(key: String, slot: Int) = ZenRows.items(ZenRows.move(rows, key, slot)).text()

    @Test
    fun rowsAndItemsAreTheSameFlow() {
        assertEquals(listOf("block 1", "loop 2", "block 3", "block 4", "end of loop 2", "block 5"), rows.map { it.key })
        assertEquals(flow.items, ZenRows.items(rows))
        assertEquals(setOf("block 3", "block 4"), ZenRows.inLoops(rows))
    }

    @Test
    fun aBlockGoesAnywhereLoopsIncluded() {
        assertEquals((0..5).toList(), ZenRows.slots(rows, "block 1"))
        assertEquals("(3 4) 5 1", moved("block 1", 5))
        assertEquals("(1 3 4) 5", moved("block 1", 1))
        assertEquals("(3 4 1) 5", moved("block 1", 3))
        assertEquals("(3 4) 1 5", moved("block 1", 4))
        assertEquals("1 4 (3) 5", moved("block 4", 1))
    }

    @Test
    fun aLoopMovesWholeAndNotIntoAnother() {
        assertEquals(listOf(0, 1, 2), ZenRows.slots(rows, "loop 2"))
        assertEquals("(3 4) 1 5", moved("loop 2", 0))
        assertEquals("1 5 (3 4)", moved("loop 2", 2))
        val two = ZenRows.of(listOf(f(1), ZenLoop(2, listOf(f(3))), ZenLoop(4, listOf(f(5), b(6)))))
        assertEquals(listOf(0, 1, 5), ZenRows.slots(two, "loop 2"))
        assertEquals(listOf(0, 1, 4), ZenRows.slots(two, "loop 4"))
    }

    @Test
    fun aLoopLeftEmptyIsGone() {
        val one = ZenRows.of(listOf(ZenLoop(1, listOf(f(2))), b(3)))
        assertEquals("(2) 3", ZenRows.items(one).text())
        assertEquals("2 3", ZenRows.items(ZenRows.move(one, "block 2", 2)).text())
    }

    @Test
    fun stepsGoPastARowOrOverALoopsEdge() {
        var now = rows
        val seen = generateSequence {
            ZenRows.step(now, "block 1", up = false)?.also { now = it }?.let { ZenRows.items(it).text() }
        }.toList()
        assertEquals(listOf("(1 3 4) 5", "(3 1 4) 5", "(3 4 1) 5", "(3 4) 1 5", "(3 4) 5 1"), seen)
        assertEquals("(3 4) 1 5", ZenRows.items(ZenRows.step(now, "block 1", up = true)!!).text())
        assertNull(ZenRows.step(rows, "block 1", up = true))
        // A loop steps over a whole row, or a whole loop.
        assertEquals("(3 4) 1 5", ZenRows.items(ZenRows.step(rows, "loop 2", up = true)!!).text())
        val two = ZenRows.of(listOf(ZenLoop(2, listOf(f(3))), ZenLoop(4, listOf(f(5), b(6)))))
        assertEquals("(5 6) (3)", ZenRows.items(ZenRows.step(two, "loop 2", up = false)!!).text())
    }

    @Test
    fun removingAndUnwrapping() {
        assertEquals("(3 4) 5", flow.remove(1).items.text())
        assertEquals("1 (4) 5", flow.remove(3).items.text())
        assertEquals("1 5", flow.remove(3).remove(4).items.text())
        assertEquals("1 5", flow.remove(2).items.text())
        assertEquals("1 3 4 5", flow.unwrap(2).items.text())
    }

    @Test
    fun addedBlocksGoLastWithIdsOfTheirOwn() {
        assertEquals("1 (3 4) 5 6", flow.addPhase(ZenPhaseKind.Rest).items.text())
        assertEquals(50, (flow.addPhase(ZenPhaseKind.Focus).items.last() as ZenPhaseBlock).stage.minutes)
        assertEquals(10, (flow.addPhase(ZenPhaseKind.Rest).items.last() as ZenPhaseBlock).stage.minutes)
        assertEquals("1 (3 4) 5 (7 8)", flow.addLoop().items.text())
        // An end bell closes a focus phase; elsewhere a new bell is a start bell.
        assertEquals(ZenBellKind.Start, (flow.addBell().items.last() as ZenBellBlock).kind)
        assertEquals(ZenBellKind.End, (flow.remove(5).remove(4).addBell().items.last() as ZenBellBlock).kind)
    }

    @Test
    fun aFlowTakesThirtyBlocks() {
        var full = ZenFlow(emptyList())
        repeat(14) { full = full.addLoop() }
        full = full.addBell()
        assertEquals(1, full.room)
        // A loop's two don't fit any more.
        assertEquals(full, full.addLoop())
        full = full.addPhase(ZenPhaseKind.Focus)
        assertEquals(30, full.blocks.size)
        assertEquals(full, full.addPhase(ZenPhaseKind.Focus))
        assertEquals(full, full.addBell())
        assertEquals(30, full.blocks.map { it.id }.toSet().size)
    }

    @Test
    fun changesReachBlocksInLoops() {
        val next = flow.updateBlock(4) { (it as ZenPhaseBlock).copy(stage = ZenStage(7)) }.setTimes(2, 99)
        assertEquals(7, next.phaseBlock(4)?.stage?.minutes)
        assertEquals(ZenLoops.MAX, (next.items[1] as ZenLoop).times)
        assertEquals(flow.items.first(), next.items.first())
    }
}
