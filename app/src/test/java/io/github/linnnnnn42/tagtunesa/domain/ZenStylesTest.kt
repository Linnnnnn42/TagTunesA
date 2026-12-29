package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    fun eachUnitGetsAHundredAndTwentyEightRedrawsAsItFills() {
        // A wall of 112 squares: a 25-minute phase gives each square 13.4 s, redrawn every 104 ms.
        assertEquals(104L, ZenProgress.tickMsForUnits(25 * min, 112))
        assertEquals(209L, ZenProgress.tickMsForUnits(50 * min, 112))
        assertEquals(753L, ZenProgress.tickMsForUnits(180 * min, 112))
        // A small ring, once in half a pixel or so.
        assertEquals(5_859L, ZenProgress.tickMsForUnits(25 * min, 2, most = Long.MAX_VALUE))
        assertEquals(234L, ZenProgress.tickMsForUnits(min, 2, most = Long.MAX_VALUE))
        assertFalse(ZenProgress.everyFrame(min, 2))
        // Before the style has told how many units it draws.
        assertEquals(1_000L, ZenProgress.tickMsForUnits(25 * min, 0))
    }

    @Test
    fun shortSquaresAreRedrawnOnEveryFrame() {
        // 126 squares: about a second each in 2 minutes, 4.8 s in 10 minutes.
        assertTrue(ZenProgress.everyFrame(2 * min, 126))
        assertTrue(ZenProgress.everyFrame(10 * min, 126))
        assertFalse(ZenProgress.everyFrame(25 * min, 126))
        assertFalse(ZenProgress.everyFrame(2 * min, 0))
    }

    @Test
    fun aSkippedPhaseSweepsToFullEasingOut() {
        assertEquals(0.3f, ZenProgress.sweep(0.3f, 1f, 0f), 0f)
        assertEquals(1f, ZenProgress.sweep(0.3f, 1f, 1f), 1e-6f)
        // Out of range stays at the ends.
        assertEquals(0.3f, ZenProgress.sweep(0.3f, 1f, -1f), 0f)
        assertEquals(1f, ZenProgress.sweep(0.3f, 1f, 2f), 1e-6f)
        // Fast at first: past half the way at a fifth of the time, and never back.
        assertTrue(ZenProgress.sweep(0f, 1f, 0.2f) > 0.45f)
        val curve = (0..100).map { ZenProgress.sweep(0.3f, 1f, it / 100f) }
        assertTrue(curve.zipWithNext().all { (a, b) -> b >= a })
    }

    @Test
    fun aFullWallClearsDownInReverseQuickerThanItSweeps() {
        assertEquals(1f, ZenProgress.clear(0f), 0f)
        assertEquals(0.5f, ZenProgress.clear(0.5f), 1e-6f)
        assertEquals(0f, ZenProgress.clear(1f), 1e-6f)
        // Easing in and out: slow at both ends, and only ever down.
        assertTrue(ZenProgress.clear(0.1f) > 0.99f)
        assertTrue(ZenProgress.clear(0.9f) < 0.01f)
        val curve = (0..100).map { ZenProgress.clear(it / 100f) }
        assertTrue(curve.zipWithNext().all { (a, b) -> b <= a })
        assertTrue(ZenProgress.CLEAR_MS * 2 <= ZenProgress.SWEEP_MS)
    }

    @Test
    fun aChangeSweepsThenClears() {
        // Skipped at 0.3: sweeps up for 0.8 s, then clears for 0.4 s.
        assertEquals(1_200L, ZenProgress.changeMs(0.3f, clears = true, scale = 1f))
        assertEquals(0.3f, ZenProgress.change(0.3f, 0, clears = true, scale = 1f), 1e-6f)
        assertTrue(ZenProgress.change(0.3f, 400, clears = true, scale = 1f) in 0.3f..1f)
        assertEquals(1f, ZenProgress.change(0.3f, 800, clears = true, scale = 1f), 1e-6f)
        assertEquals(0.5f, ZenProgress.change(0.3f, 1_000, clears = true, scale = 1f), 1e-6f)
        assertEquals(0f, ZenProgress.change(0.3f, 1_200, clears = true, scale = 1f), 1e-6f)
        assertEquals(0f, ZenProgress.change(0.3f, 5_000, clears = true, scale = 1f), 0f)
        // A phase that ran out only clears.
        assertEquals(400L, ZenProgress.changeMs(1f, clears = true, scale = 1f))
        assertEquals(0.5f, ZenProgress.change(1f, 200, clears = true, scale = 1f), 1e-6f)
        // The last phase stays full; a slower system stretches it all; none at all jumps.
        assertEquals(1f, ZenProgress.change(0.3f, 5_000, clears = false, scale = 1f), 1e-6f)
        assertEquals(2_400L, ZenProgress.changeMs(0.3f, clears = true, scale = 2f))
        assertEquals(0f, ZenProgress.change(0.3f, 0, clears = true, scale = 0f), 0f)
        assertEquals(1f, ZenProgress.change(0.3f, 0, clears = false, scale = 0f), 0f)
    }

    @Test
    fun anEndedPhaseSweepsLikeASkippedOneAndStaysFull() {
        assertEquals(800L, ZenProgress.changeMs(0.3f, clears = false, scale = 1f))
        for (ms in 0L until 800L step 50) {
            assertEquals(
                ZenProgress.change(0.3f, ms, clears = true, scale = 1f),
                ZenProgress.change(0.3f, ms, clears = false, scale = 1f),
                0f,
            )
        }
        for (ms in listOf(800L, 1_000L, 1_200L)) {
            assertEquals(1f, ZenProgress.change(0.3f, ms, clears = false, scale = 1f), 0f)
        }
        // One that ran out has nothing left to show.
        assertEquals(0L, ZenProgress.changeMs(1f, clears = false, scale = 1f))
        assertEquals(1f, ZenProgress.change(1f, 0, clears = false, scale = 1f), 0f)
    }

    @Test
    fun aStyleCatchesUpFromEmptyWithAPhaseAlreadyRunning() {
        // 2% through when the style begins to show it, and moving on meanwhile.
        assertEquals(0f, ZenProgress.catchUp(0.02f, 0.02f, 0f), 1e-6f)
        val curve = (0..100).map { ZenProgress.catchUp(0.02f + it * 1e-4f, 0.02f, it / 100f) }
        assertTrue(curve.zipWithNext().all { (a, b) -> b >= a && b - a < 0.001f })
        assertEquals(0.03f, curve.last(), 1e-6f)
        // The clock told a little earlier than before: never below empty.
        assertEquals(0f, ZenProgress.catchUp(0.019f, 0.02f, 0f), 0f)
    }

    @Test
    fun theHoldLetsTheChangeClearThePhase() {
        val focus = ZenPhase(ZenPhaseKind.Focus, 1)
        val hold = ZenProgressHold()
        hold.show(focus, 1f)
        assertEquals(0.2f, hold.place(focus, 0.2f), 0f)
        assertEquals(0.2f, hold.shownIn(focus))
    }

    @Test
    fun theHoldTellsWhatItShowedOfAPhase() {
        val focus = ZenPhase(ZenPhaseKind.Focus, 1)
        val hold = ZenProgressHold()
        assertNull(hold.shownIn(focus))
        hold.show(focus, 0.6f)
        assertEquals(0.6f, hold.shownIn(focus))
        assertNull(hold.shownIn(ZenPhase(ZenPhaseKind.Rest, 1)))
    }

    @Test
    fun theProgressShownNeverGoesBackWithinAPhase() {
        val focus = ZenPhase(ZenPhaseKind.Focus, 1)
        val hold = ZenProgressHold()
        assertEquals(0.40f, hold.show(focus, 0.40f), 0f)
        // A new state from the session lands a little earlier: the wall stays where it was.
        assertEquals(0.40f, hold.show(focus, 0.396f), 0f)
        assertEquals(0.41f, hold.show(focus, 0.41f), 0f)
        // The next phase starts from its own beginning.
        assertEquals(0f, hold.show(ZenPhase(ZenPhaseKind.Rest, 1), 0f), 0f)
        assertEquals(0.02f, hold.show(ZenPhase(ZenPhaseKind.Rest, 1), 0.02f), 0f)
        // So does the next focus, though it is a focus again.
        assertEquals(0f, hold.show(ZenPhase(ZenPhaseKind.Focus, 2), 0f), 0f)
    }
}

class ZenWallTest {
    // As the page lays it out, in dp at 1x: squares of 26 to 32 with a gap of 4.
    private fun wall(width: Float, height: Float) = ZenWall.layout(width, height, 26f, 32f, 4f)

    @Test
    fun aPhoneUprightGetsATallWallFillingItsSpace() {
        val layout = wall(312f, 470f)
        assertEquals(9, layout.columns)
        assertEquals(13, layout.rows)
        assertEquals(117, layout.cells)
        assertTrue(layout.cell in 26f..32f)
        assertTrue(layout.height > layout.width)
        assertTrue(layout.width <= 312f && layout.height <= 470f)
        // Whole pixels: at most a square's worth smaller than the space.
        assertTrue(312f - layout.width < layout.columns)
        assertTrue(470f - layout.height < layout.cell + layout.gap)
    }

    @Test
    fun aWiderPhoneGetsAFewMoreSquaresARow() {
        val layout = wall(380f, 470f)
        assertEquals(11, layout.columns)
        assertTrue(layout.cell in 26f..32f)
    }

    @Test
    fun sidewaysTheWallSpansTheWidthInFewerRows() {
        val layout = wall(752f, 150f)
        assertEquals(4, layout.rows)
        assertTrue(layout.cell in 26f..32f)
        assertTrue(layout.width <= 752f && layout.height <= 150f)
    }

    @Test
    fun aLowSpaceGetsSmallerSquaresInAFewRows() {
        val layout = wall(752f, 60f)
        assertEquals(ZenWall.MIN_ROWS, layout.rows)
        assertTrue(layout.height <= 60f)
        assertTrue(layout.width <= 752f)
        assertTrue(layout.columns > 20)
    }

    @Test
    fun aNarrowSpaceStillGetsAColumn() {
        val layout = wall(5f, 470f)
        assertEquals(1, layout.columns)
        assertTrue(layout.rows >= ZenWall.MIN_ROWS)
    }

    @Test
    fun aTinySpaceKeepsTheWallInsideIt() {
        val layout = wall(5f, 10f)
        assertTrue(layout.cells >= 1)
        assertTrue(layout.width <= 5f)
        assertTrue(layout.height <= 10f)
        // Narrow and low: squares no wider than the space.
        val narrow = wall(8f, 40f)
        assertTrue(narrow.width <= 8f && narrow.height <= 40f)
    }

    @Test
    fun squaresFillAlongEachRowFirst() {
        val layout = wall(312f, 470f)
        assertEquals(0 to 0, layout.place(0))
        assertEquals(8 to 0, layout.place(8))
        assertEquals(0 to 1, layout.place(9))
        assertEquals(8 to 12, layout.place(116))
    }
}

class ZenDisplayTest {
    @Test
    fun storedNamesComeBackAndUnknownOnesAreTheDefault() {
        assertEquals(ZenStyle.Wall, ZenStyle.fromName("Wall"))
        assertEquals(ZenStyle.Digits, ZenStyle.fromName(null))
        assertEquals(ZenStyle.Digits, ZenStyle.fromName("nope"))
        assertEquals(listOf(ZenStyle.Digits, ZenStyle.Wall, ZenStyle.WinterChart), ZenStyle.entries)
        // Each chart was a style of its own once.
        assertEquals(ZenStyle.WinterChart, ZenStyle.fromName("Plum"))
        assertEquals(ZenStyle.WinterChart, ZenStyle.fromName("Characters"))
        fun chart(style: String?, chart: String?) = ZenDisplay.of(style, clock = null, chart, keepScreenOn = null).chart
        assertEquals(XiaohanChart.Characters, chart("Characters", null))
        assertEquals(XiaohanChart.Plum, chart("Plum", null))
        assertEquals(XiaohanChart.Plum, chart("Wall", null))
        assertEquals(XiaohanChart.Characters, chart("WinterChart", "Characters"))
        assertEquals(ZenDisplay(), ZenDisplay.of(null, null, null, null))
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

class ZenContributionsTest {
    @Test
    fun eachWholeMinuteOfFocusIsAContribution() {
        assertEquals(0L, ZenContributions.of(59_999))
        assertEquals(1L, ZenContributions.of(60_000))
        assertEquals(25L, ZenContributions.of(25 * 60_000L + 59_000))
        assertEquals(0L, ZenContributions.of(-5))
    }

    @Test
    fun countsAreWrittenTheEnglishWay() {
        assertEquals("7", ZenContributions.format(7))
        assertEquals("1,006", ZenContributions.format(1_006))
    }
}
