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

    /** An L: 300 right, then 400 down. */
    private val bend = SoakField(floatArrayOf(0f, 0f, 300f, 0f, 300f, 400f), spread = 40f)

    @Test
    fun besideAStraightSpineAPointLiesAsFarAlongAsAcrossFromIt() {
        assertEquals(700f, bend.length, 1e-3f)
        for (side in listOf(-60f, 0f, 60f)) {
            for (s in listOf(0f, 20f, 100f)) assertEquals("$s, $side", s, bend.at(s, side), 1f)
            for (s in listOf(500f, 600f, 700f)) assertEquals("$s, $side", s, bend.at(300f + side, s - 300f), 1f)
        }
        // Past its ends it's as far along as the end.
        assertEquals(0f, bend.at(-80f, 10f), 0f)
        assertEquals(700f, bend.at(310f, 480f), 0f)
    }

    @Test
    fun roundABendTheDistanceAlongGoesOnWithoutAJump() {
        // Across the bend's bisector on its inner side, where the nearest point of the spine jumps.
        for (inside in listOf(20f, 40f, 60f)) {
            val across = (-100..100).map { bend.at(300f - inside + it * 0.7f, inside + it * 0.7f) }
            assertTrue(across.zipWithNext().all { (a, b) -> b - a in 0f..6f })
        }
    }

    @Test
    fun inAHookTheDistanceAlongClimbsNoFasterThanTwice() {
        // 300 right, then sharply back.
        val hook = SoakField(floatArrayOf(0f, 0f, 300f, 0f, 180f, 110f), spread = 40f)
        // Ink along the horizontal and in the hook, but not in the gap between them.
        val ink = BooleanArray(45 * 25) { (it / 45 - 7) * 8 < it % 45 * 8 - 100 || it / 45 in 6..8 }
        val grid = hook.grid(0f, -60f, 45, cell = 8f, ink)
        for (i in grid.indices) {
            if (i % 45 > 0 && ink[i] && ink[i - 1]) assertEquals(grid[i - 1], grid[i], 16.1f)
            if (i >= 45 && ink[i] && ink[i - 45]) assertEquals(grid[i - 45], grid[i], 16.1f)
        }
        // Along a straight spine there is nothing to even out.
        val straight = SoakField(floatArrayOf(0f, 0f, 300f, 0f), spread = 40f)
        val plain = straight.grid(0f, -60f, 45, cell = 8f, ink)
        for (i in plain.indices) assertEquals(straight.at(i % 45 * 8f + 4, i / 45 * 8f - 56), plain[i], 0.01f)
    }
}
