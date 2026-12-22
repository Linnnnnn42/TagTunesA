package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XiaohanTest {
    @Test
    fun progressColoursEightyOneUnitsInTurn() {
        assertEquals(XiaohanState(0, 0f), Xiaohan.at(0f))
        assertEquals(XiaohanState(81, 0f), Xiaohan.at(1f))
        val half = Xiaohan.at(0.5f)
        assertEquals(40, half.filled)
        assertEquals(0.5f, half.depth, 1e-4f)
        // Unit 40 is the fifth petal of the fifth blossom (both counted from 0: 4, 4).
        assertEquals(4, half.group)
        assertEquals(4, half.member)
    }

    @Test
    fun progressOutsideItsRangeIsClamped() {
        assertEquals(Xiaohan.at(0f), Xiaohan.at(-0.3f))
        assertEquals(Xiaohan.at(1f), Xiaohan.at(1.7f))
    }

    @Test
    fun theCurrentUnitFillsContinuously() {
        // Just before a unit boundary the current unit is almost full; just after, the next one
        // has barely started, and the one before is full.
        val before = Xiaohan.at(10f / 81 - 1e-5f)
        val after = Xiaohan.at(10f / 81 + 1e-5f)
        assertEquals(9, before.filled)
        assertTrue(before.depth > 0.99f)
        assertEquals(10, after.filled)
        assertTrue(after.depth < 0.01f)
        assertEquals(1f, after.depthOf(9))
    }

    @Test
    fun colouredAmountNeverDecreases() {
        var last = -1f
        for (i in 0..8100) {
            val state = Xiaohan.at(i / 8100f)
            val amount = state.filled + state.depth
            assertTrue("at $i: $amount after $last", amount >= last)
            last = amount
        }
        assertEquals(81f, last)
    }

    @Test
    fun depthOfTellsFilledCurrentAndUntouchedApart() {
        val state = XiaohanState(filled = 12, depth = 0.25f)
        assertEquals(1f, state.depthOf(0))
        assertEquals(1f, state.depthOf(11))
        assertEquals(0.25f, state.depthOf(12))
        assertEquals(0f, state.depthOf(13))
        assertTrue(state.isFilled(11))
        assertFalse(state.isFilled(12))
    }

    @Test
    fun steppedStateChangesInStepsTooSmallToSeeAndUnitsEndFull() {
        val unit = 1f / Xiaohan.UNITS
        assertEquals(Xiaohan.at(0f), Xiaohan.stepped(0f))
        assertEquals(Xiaohan.at(1f), Xiaohan.stepped(1f))
        // Within a step nothing changes; over a whole phase there are as many states as steps.
        assertEquals(Xiaohan.stepped(12.501f * unit), Xiaohan.stepped(12.506f * unit))
        val states = (0..200_000).map { Xiaohan.stepped(it / 200_000f) }
        assertEquals(Xiaohan.UNITS * ZenProgress.STEPS_PER_UNIT + 1, states.distinct().size)
        // It only goes on, never more than a step behind, and each unit is full once the next begins.
        for ((i, state) in states.withIndex()) {
            val exact = Xiaohan.at(i / 200_000f)
            assertEquals(exact.filled, state.filled)
            assertTrue(exact.depth - state.depth in 0f..1f / ZenProgress.STEPS_PER_UNIT)
        }
    }

    @Test
    fun soakStartsHiddenAndEndsFull() {
        val start = Xiaohan.soak(0f, length = 100f, feather = 20f)
        assertEquals(-20f, start.start, 1e-4f)
        assertEquals(0f, start.endInclusive, 1e-4f)
        val end = Xiaohan.soak(1f, length = 100f, feather = 20f)
        assertEquals(100f, end.start, 1e-4f)
        assertEquals(120f, end.endInclusive, 1e-4f)
        val mid = Xiaohan.soak(0.5f, length = 100f, feather = 20f)
        assertEquals(40f, mid.start, 1e-4f)
        assertEquals(60f, mid.endInclusive, 1e-4f)
    }

    @Test
    fun polylineLengthAndPointsAlongIt() {
        // An L: 30 right, then 40 down.
        val l = floatArrayOf(0f, 0f, 30f, 0f, 30f, 40f)
        assertEquals(70f, Xiaohan.length(l), 1e-4f)
        assertEquals(PolylinePoint(0, 15f, 0f), Xiaohan.along(l, 15f))
        assertEquals(PolylinePoint(1, 30f, 10f), Xiaohan.along(l, 40f))
        assertEquals(PolylinePoint(0, 0f, 0f), Xiaohan.along(l, -5f))
        assertEquals(PolylinePoint(1, 30f, 40f), Xiaohan.along(l, 500f))
    }
}
