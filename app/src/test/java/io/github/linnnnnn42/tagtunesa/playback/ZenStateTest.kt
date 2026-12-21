package io.github.linnnnnn42.tagtunesa.playback

import io.github.linnnnnn42.tagtunesa.domain.ZenPhase
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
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
