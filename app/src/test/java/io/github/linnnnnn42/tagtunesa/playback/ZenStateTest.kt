package io.github.linnnnnn42.tagtunesa.playback

import io.github.linnnnnn42.tagtunesa.domain.ZenPhase
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZenStateTest {
    private val min = 60_000L

    private fun state(
        kind: ZenPhaseKind,
        paused: Boolean = false,
        changing: Boolean = false,
        ending: Boolean = false,
    ) = ZenState(
        phase = ZenPhase(kind, round = 2), rounds = 4, phaseMs = 10 * min, remainingMs = 4 * min,
        atElapsed = 1_000, paused = paused, changing = changing, ending = ending, silent = false,
        focusMs = 16 * min,
    )

    @Test
    fun focusGrowsWhileAFocusPhaseRunsUntilItEnds() {
        val s = state(ZenPhaseKind.Focus)
        assertTrue(s.focusCounting)
        assertEquals(16 * min, s.focusAt(1_000))
        assertEquals(17 * min, s.focusAt(1_000 + min))
        // No further than the phase's end.
        assertEquals(20 * min, s.focusAt(1_000 + 9 * min))
    }

    @Test
    fun theNotificationLeadsToWhatReallyComesNext() {
        // Whatever the round says: a break may follow a break, a focus a focus, and rounds go on in the last phase.
        val s = state(ZenPhaseKind.Rest).copy(phase = ZenPhase(ZenPhaseKind.Rest, round = 4))
        assertEquals(R.string.zen_until_break, ZenService.untilRes(s.copy(next = ZenPhaseKind.Rest)))
        assertEquals(R.string.zen_until_focus, ZenService.untilRes(s.copy(next = ZenPhaseKind.Focus)))
        assertEquals(R.string.zen_until_end, ZenService.untilRes(state(ZenPhaseKind.Focus).copy(next = null)))
        assertEquals(R.string.zen_until_focus, ZenService.untilRes(state(ZenPhaseKind.Focus).copy(next = ZenPhaseKind.Focus)))
    }

    @Test
    fun focusHoldsInARestAndWhilePausedChangingOrEnding() {
        for (s in listOf(
            state(ZenPhaseKind.Rest),
            state(ZenPhaseKind.Focus, paused = true),
            state(ZenPhaseKind.Focus, changing = true),
            state(ZenPhaseKind.Focus, ending = true),
        )) {
            assertFalse(s.focusCounting)
            assertEquals(16 * min, s.focusAt(1_000 + 3 * min))
        }
    }
}
