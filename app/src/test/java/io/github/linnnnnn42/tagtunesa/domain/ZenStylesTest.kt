package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZenProgressTest {
    private val min = 60_000L

    @Test
    fun progressIsTheShareOfThePhaseGone() {
        assertEquals(0f, ZenProgress.of(50 * min, 50 * min), 0f)
        assertEquals(0.5f, ZenProgress.of(50 * min, 25 * min), 1e-6f)
        assertEquals(1f, ZenProgress.of(50 * min, 0), 0f)
        // Out of range stays in range; a phase without a length has none.
        assertEquals(0f, ZenProgress.of(50 * min, 60 * min), 0f)
        assertEquals(1f, ZenProgress.of(50 * min, -5), 0f)
        assertEquals(0f, ZenProgress.of(0, 0), 0f)
    }

    @Test
    fun progressIsFineEvenOverTheLongestPhase() {
        val phase = ZenDurations.MAX * min
        // One second gone of three hours.
        assertEquals(1f / (ZenDurations.MAX * 60), ZenProgress.of(phase, phase - 1_000), 1e-7f)
    }

    @Test
    fun unitsFillOneAfterAnother() {
        // 0.8346 of 10 units: 8 full, the ninth a third full, the last empty.
        val fills = (0 until 10).map { ZenProgress.unitFill(0.8346f, 10, it) }
        for (i in 0 until 8) assertEquals(1f, fills[i], 0f)
        assertEquals(0.346f, fills[8], 1e-4f)
        assertEquals(0f, fills[9], 0f)
        assertEquals(8, ZenProgress.fullUnits(0.8346f, 10))
    }

    @Test
    fun theWallIsEmptyAtTheStartAndFullAtTheEnd() {
        assertTrue((0 until 112).all { ZenProgress.unitFill(0f, 112, it) == 0f })
        assertTrue((0 until 112).all { ZenProgress.unitFill(1f, 112, it) == 1f })
        assertEquals(112, ZenProgress.fullUnits(1f, 112))
        assertEquals(0, ZenProgress.fullUnits(0f, 112))
        // The last one fills only in the phase's last share.
        assertEquals(0f, ZenProgress.unitFill(111f / 112, 112, 111), 1e-4f)
        assertEquals(0.5f, ZenProgress.unitFill(111.5f / 112, 112, 111), 1e-3f)
    }

    @Test
    fun theSameProgressDrawsTheSamePicture() {
        val a = (0 until 140).map { ZenProgress.unitFill(0.42f, 140, it) }
        val b = (0 until 140).map { ZenProgress.unitFill(0.42f, 140, it) }
        assertEquals(a, b)
        // And more progress never empties a unit.
        val later = (0 until 140).map { ZenProgress.unitFill(0.43f, 140, it) }
        assertTrue(a.zip(later).all { (now, next) -> next >= now })
    }

    @Test
    fun ticksAreFrequentEnoughForTheUnitsButNeverBusier() {
        assertEquals(1_000L, ZenProgress.tickMs(180 * min, 1_000))
        assertEquals(500L, ZenProgress.tickMs(50 * min, 6_000))
        assertEquals(16L, ZenProgress.tickMs(min, 100_000))
        assertEquals(1_000L, ZenProgress.tickMs(min, 0))
    }

    @Test
    fun eachUnitGetsAboutThirtyTwoRedrawsAsItFills() {
        // A wall of 112 squares: a 25-minute phase gives each square 13.4 s, redrawn every 418 ms.
        assertEquals(418L, ZenProgress.tickMsForUnits(25 * min, 112))
        assertEquals(837L, ZenProgress.tickMsForUnits(50 * min, 112))
        // Long phases no less than once a second, short ones no more than about once a frame.
        assertEquals(1_000L, ZenProgress.tickMsForUnits(180 * min, 112))
        assertEquals(16L, ZenProgress.tickMsForUnits(min, 112))
        // Before the style has told how many units it draws.
        assertEquals(1_000L, ZenProgress.tickMsForUnits(25 * min, 0))
    }
}

class ZenWallTest {
    // As the page lays it out, in dp at 1x: squares of 10 to 16 with a gap of 4.
    private fun wall(width: Float, height: Float = 260f) = ZenWall.layout(width, height, 10f, 16f, 4f)

    @Test
    fun aPhoneUprightGetsAWallOfSmallSquares() {
        val layout = wall(312f)
        assertEquals(16, layout.columns)
        assertEquals(112, layout.cells)
        assertTrue(layout.cell in 10f..16f)
        assertTrue(layout.width <= 312f)
        // Whole pixels: at most one square's worth narrower than the space.
        assertTrue(312f - layout.width < layout.columns)
    }

    @Test
    fun widerSpacesGetMoreColumnsNotBiggerSquares() {
        val upright = wall(312f)
        val sideways = wall(760f)
        assertTrue(sideways.columns > upright.columns)
        assertTrue(sideways.cell <= 16f)
        assertTrue(sideways.width <= 760f)
    }

    @Test
    fun squaresShrinkToFitALowSpace() {
        val layout = wall(600f, height = 100f)
        assertTrue(layout.height <= 100f)
        assertTrue(layout.cell >= 10f)
    }

    @Test
    fun aNarrowSpaceStillGetsAColumn() {
        val layout = wall(5f)
        assertEquals(1, layout.columns)
        assertEquals(7, layout.cells)
    }

    @Test
    fun squaresFillDownEachColumnFirst() {
        assertEquals(0 to 0, ZenWall.place(0))
        assertEquals(0 to 6, ZenWall.place(6))
        assertEquals(1 to 0, ZenWall.place(7))
        assertEquals(15 to 6, ZenWall.place(111))
    }
}

class ZenDisplayTest {
    @Test
    fun storedNamesComeBackAndUnknownOnesAreTheDefault() {
        assertEquals(ZenStyle.Wall, ZenStyle.fromName("Wall"))
        assertEquals(ZenStyle.Digits, ZenStyle.fromName(null))
        assertEquals(ZenStyle.Digits, ZenStyle.fromName("Plum"))
        assertEquals(ZenStyle.Digits, ZenStyle.entries.first())
        assertEquals(ZenClockMode.Elapsed, ZenClockMode.fromName("Elapsed"))
        assertEquals(ZenClockMode.Remaining, ZenClockMode.fromName("nope"))
    }

    @Test
    fun theTimeGoneRoundsDownSoBothAddUpToThePhase() {
        val phase = 50 * 60_000L
        val remaining = 18 * 60_000L + 41_001L
        assertEquals("18:42", zenClock(remaining))
        assertEquals("31:18", zenClock(phase - remaining, roundUp = false))
        assertEquals("00:00", zenClock(0, roundUp = false))
        assertEquals("50:00", zenClock(phase, roundUp = false))
    }
}
