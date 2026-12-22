package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZenDurationsTest {
    @Test
    fun stepsGoByFiveAndSnapToFives() {
        assertEquals(55, ZenDurations.stepUp(50))
        assertEquals(45, ZenDurations.stepDown(50))
        assertEquals(55, ZenDurations.stepUp(52))
        assertEquals(50, ZenDurations.stepDown(52))
        assertEquals(5, ZenDurations.stepUp(1))
        assertEquals(5, ZenDurations.stepDown(6))
    }

    @Test
    fun stepsStayWithinOneToOneEighty() {
        assertEquals(1, ZenDurations.stepDown(5))
        assertEquals(1, ZenDurations.stepDown(1))
        assertEquals(180, ZenDurations.stepUp(180))
        assertEquals(180, ZenDurations.stepUp(178))
        assertEquals(175, ZenDurations.stepDown(180))
    }

    @Test
    fun typedMinutesAreWholeNumbersInRange() {
        assertEquals(1, ZenDurations.parse("1"))
        assertEquals(180, ZenDurations.parse("180"))
        assertEquals(37, ZenDurations.parse(" 37 "))
        assertNull(ZenDurations.parse("0"))
        assertNull(ZenDurations.parse("181"))
        assertNull(ZenDurations.parse(""))
        assertNull(ZenDurations.parse("-5"))
        assertNull(ZenDurations.parse("2.5"))
        assertNull(ZenDurations.parse("99999999999"))
    }

    @Test
    fun roundsStayWithinTheirRange() {
        assertEquals(5, ZenRounds.stepUp(4))
        assertEquals(ZenRounds.MAX, ZenRounds.stepUp(ZenRounds.MAX))
        assertEquals(1, ZenRounds.stepDown(1))
    }

    @Test
    fun clockShowsMinutesAndSecondsRoundedUp() {
        assertEquals("50:00", zenClock(50 * 60_000L))
        assertEquals("18:42", zenClock(18 * 60_000L + 41_001L))
        assertEquals("00:00", zenClock(0))
        assertEquals("2:05:00", zenClock(125 * 60_000L))
    }
}

class ZenSessionTest {
    private val min = 60_000L

    private val flow = ZenFlow.classic(focus = ZenStage(10), rest = ZenStage(2))
    private val startBell = flow.items[0] as ZenBellBlock
    private val endBell = flow.items[2] as ZenBellBlock

    /** The phases of that flow, by their place in the session. */
    private fun focus(round: Int) = ZenPhase(ZenPhaseKind.Focus, round, index = 2 * (round - 1), block = 2)
    private fun rest(round: Int) = ZenPhase(ZenPhaseKind.Rest, round, index = 2 * round - 1, block = 4)

    private fun session(rounds: Int? = 2) = ZenSession(flow.copy(repeats = rounds))

    @Test
    fun startsWithTheStartBellAndFocus() {
        val s = session()
        assertEquals(focus(1), s.next)
        assertEquals(ZenChange(null, focus(1), listOf(startBell)), s.start(now = 0))
        assertEquals(focus(1), s.phase)
        assertEquals(rest(1), s.next)
        assertEquals(10 * min, s.remainingMs(0))
        assertEquals(2, s.rounds)
    }

    @Test
    fun runsTheRoundsAndEndsAfterTheLastFocus() {
        val s = session(rounds = 2)
        var now = 0L
        s.start(now)
        assertNull(s.tick(now + 10 * min - 1))
        now += 10 * min
        assertEquals(ZenChange(focus(1), rest(1), listOf(endBell)), s.tick(now))
        now += 2 * min
        assertEquals(ZenChange(rest(1), focus(2), listOf(startBell)), s.tick(now))
        assertNull(s.next)
        now += 10 * min
        // No rest after the last focus: the end bell closes the session.
        assertEquals(ZenChange(focus(2), null, listOf(endBell)), s.tick(now))
        assertTrue(s.finished)
        assertNull(s.tick(now + min))
        assertNull(s.skip(now + min))
        assertNull(s.end(0))
    }

    @Test
    fun aSingleRoundIsOneFocus() {
        val s = session(rounds = 1)
        s.start(0)
        assertEquals(ZenChange(focus(1), null, listOf(endBell)), s.tick(10 * min))
    }

    @Test
    fun noLimitGoesOnRoundAfterRound() {
        val s = session(rounds = null)
        assertNull(s.rounds)
        var now = 0L
        s.start(now)
        repeat(50) {
            now += s.remainingMs(now)
            assertTrue(s.tick(now)?.to != null)
        }
        assertEquals(focus(26), s.phase)
        assertFalse(s.finished)
    }

    @Test
    fun eachBlockHasItsOwnLength() {
        val s = ZenSession(
            ZenFlow(
                listOf(
                    ZenPhaseBlock(1, ZenPhaseKind.Rest, ZenStage(1)),
                    ZenPhaseBlock(2, ZenPhaseKind.Rest, ZenStage(3)),
                    ZenPhaseBlock(3, ZenPhaseKind.Focus, ZenStage(20)),
                    ZenPhaseBlock(4, ZenPhaseKind.Focus, ZenStage(40)),
                ),
                repeats = 1,
            ),
        )
        var now = 0L
        s.start(now)
        val seen = ArrayList<Pair<ZenPhase, Long>>()
        while (!s.finished) {
            seen += s.phase!! to s.phaseMs
            now += s.phaseMs
            // Nothing rings between them, nor at the end.
            assertEquals(emptyList<ZenBellBlock>(), s.tick(now)?.bells)
        }
        assertEquals(listOf(1L, 3L, 20L, 40L), seen.map { it.second / min })
        assertEquals(listOf(1, 1, 1, 2), seen.map { it.first.round })
        assertEquals(4, seen.map { it.first }.toSet().size)
        assertEquals(60 * min, s.focusMs(now))
    }

    @Test
    fun aLateTickStartsTheNextPhaseFromThatMoment() {
        val s = session()
        s.start(0)
        s.tick(10 * min + 5_000)
        assertEquals(2 * min, s.remainingMs(10 * min + 5_000))
    }

    @Test
    fun pauseStopsTheClockAndResumeGoesOn() {
        val s = session()
        s.start(0)
        s.pause(3 * min)
        assertTrue(s.paused)
        assertEquals(7 * min, s.remainingMs(3 * min))
        // Time passes while paused: nothing moves.
        assertEquals(7 * min, s.remainingMs(60 * min))
        assertNull(s.tick(60 * min))
        s.resume(60 * min)
        assertFalse(s.paused)
        assertEquals(6 * min, s.remainingMs(61 * min))
        assertNull(s.tick(67 * min - 1))
        assertEquals(ZenPhaseKind.Rest, s.tick(67 * min)?.to?.kind)
    }

    @Test
    fun pausingTwiceOrResumingWhileRunningChangesNothing() {
        val s = session()
        s.start(0)
        s.resume(5 * min)
        assertEquals(5 * min, s.remainingMs(5 * min))
        s.pause(6 * min)
        s.pause(8 * min)
        assertEquals(4 * min, s.remainingMs(9 * min))
    }

    @Test
    fun skipMovesOnAtOnceAndRunsTheNextPhase() {
        val s = session()
        s.start(0)
        s.pause(1 * min)
        val step = s.skip(2 * min)
        assertEquals(ZenChange(focus(1), rest(1), listOf(endBell)), step)
        assertFalse(s.paused)
        assertEquals(2 * min, s.remainingMs(2 * min))
        assertEquals(1 * min, s.remainingMs(3 * min))
    }

    @Test
    fun focusTimeCountsTheFocusThatRan() {
        val s = session(rounds = 3)
        s.start(0)
        assertEquals(0L, s.focusMs(0))
        assertEquals(3 * min, s.focusMs(3 * min))
        // A whole focus phase, then its rest adds nothing.
        s.tick(10 * min)
        assertEquals(10 * min, s.focusMs(10 * min))
        assertEquals(10 * min, s.focusMs(11 * min))
        s.tick(12 * min)
        // The second focus is skipped after 4 minutes: only those count.
        assertEquals(12 * min, s.focusMs(14 * min))
        s.skip(16 * min)
        assertEquals(14 * min, s.focusMs(16 * min))
        // A rest skipped at once, then the third focus.
        s.skip(16 * min)
        assertEquals(14 * min + 30_000, s.focusMs(16 * min + 30_000))
    }

    @Test
    fun focusTimeStopsWhilePaused() {
        val s = session()
        s.start(0)
        s.pause(2 * min)
        assertEquals(2 * min, s.focusMs(9 * min))
        s.resume(9 * min)
        assertEquals(3 * min, s.focusMs(10 * min))
    }

    @Test
    fun theLastFocusCountsInFullAndNoMoreOnceOver() {
        val s = session(rounds = 1)
        s.start(0)
        // Looked at a little late: the phase ended at 10 minutes.
        assertEquals(ZenChange(focus(1), null, listOf(endBell)), s.tick(10 * min + 700))
        assertEquals(10 * min, s.focusMs(10 * min + 700))
        assertEquals(10 * min, s.focusMs(20 * min))
    }

    @Test
    fun endingInFocusKeepsWhatRan() {
        val s = session()
        s.start(0)
        s.end(7 * min)
        assertEquals(7 * min, s.focusMs(9 * min))
        // Ended in a rest: the focus before it, nothing more.
        val t = session()
        t.start(0)
        t.tick(10 * min)
        t.end(11 * min)
        assertEquals(10 * min, t.focusMs(12 * min))
    }

    @Test
    fun skippingTheLastFocusEndsTheSession() {
        val s = session(rounds = 1)
        s.start(0)
        assertEquals(ZenChange(focus(1), null, listOf(endBell)), s.skip(1 * min))
        assertTrue(s.finished)
    }

    @Test
    fun endRingsTheEndBellFromAnyPhase() {
        val s = session()
        assertTrue(s.endRings)
        s.start(0)
        s.skip(min)
        assertEquals(ZenChange(rest(1), null, listOf(endBell)), s.end(0))
        assertTrue(s.finished)
        assertFalse(s.paused)
        assertEquals(0L, s.remainingMs(2 * min))
    }

    @Test
    fun endWhilePausedEnds() {
        val s = session()
        s.start(0)
        s.pause(min)
        assertEquals(ZenChange(focus(1), null, listOf(endBell)), s.end(0))
        assertTrue(s.finished)
    }

    @Test
    fun endWithoutAnEndBellIsQuiet() {
        val s = ZenSession(ZenFlow.classic(endBell = ZenBell(enabled = false)))
        assertFalse(s.endRings)
        s.start(0)
        assertEquals(emptyList<ZenBellBlock>(), s.end(0)?.bells)
    }

    @Test
    fun endOnTheWayOutOfAPhaseRingsTheBellThatWasToCome() {
        val first = ZenBellBlock(2, ZenBellKind.End)
        val second = ZenBellBlock(5, ZenBellKind.End)
        val s = ZenSession(
            ZenFlow(
                listOf(
                    ZenPhaseBlock(1, ZenPhaseKind.Focus), first, ZenPhaseBlock(3, ZenPhaseKind.Rest),
                    ZenPhaseBlock(4, ZenPhaseKind.Focus), second,
                ),
            ),
        )
        s.start(0)
        val change = s.skip(0)!!
        assertEquals(listOf(first), s.end(0, leaving = change.from)?.bells)
    }

    @Test
    fun lengthsAreClampedMinutes() {
        val s = ZenSession(ZenFlow.classic(focus = ZenStage(500), rest = ZenStage(0), repeats = null))
        s.start(0)
        assertEquals(180 * min, s.phaseMs)
        s.skip(0)
        assertEquals(1 * min, s.phaseMs)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aFlowWithoutAFocusCannotRun() {
        ZenSession(ZenFlow(listOf(ZenPhaseBlock(1, ZenPhaseKind.Rest))))
    }
}
