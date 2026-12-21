package io.github.linnnnnn42.tagtunesa.ui.screens

import io.github.linnnnnn42.tagtunesa.domain.ZenPhase
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.playback.ZenState
import io.github.linnnnnn42.tagtunesa.ui.components.TagiMood
import org.junit.Assert.assertEquals
import org.junit.Test

class ZenTagiMoodTest {
    private fun state(
        kind: ZenPhaseKind,
        paused: Boolean = false,
        ending: Boolean = false,
        changing: Boolean = false,
        silent: Boolean = false,
    ) = ZenState(
        phase = ZenPhase(kind, round = 1), rounds = 4, phaseMs = 60_000, remainingMs = 30_000, atElapsed = 0,
        paused = paused, changing = changing, ending = ending, silent = silent,
    )

    @Test
    fun `focus meditates, with or without music of its own`() {
        assertEquals(TagiMood.Meditating, zenTagiMood(state(ZenPhaseKind.Focus)))
        assertEquals(TagiMood.Meditating, zenTagiMood(state(ZenPhaseKind.Focus, silent = true)))
    }

    @Test
    fun `a rest grooves, even a quiet one`() {
        assertEquals(TagiMood.Grooving, zenTagiMood(state(ZenPhaseKind.Rest)))
        assertEquals(TagiMood.Grooving, zenTagiMood(state(ZenPhaseKind.Rest, silent = true)))
    }

    @Test
    fun `between phases the mood of the phase just ended stays`() {
        assertEquals(TagiMood.Meditating, zenTagiMood(state(ZenPhaseKind.Focus, changing = true)))
        assertEquals(TagiMood.Grooving, zenTagiMood(state(ZenPhaseKind.Rest, changing = true)))
    }

    @Test
    fun `during a change the mood shown before it stays, whatever phase is published`() {
        assertEquals(TagiMood.Meditating, zenTagiMood(state(ZenPhaseKind.Rest, changing = true), TagiMood.Meditating))
        assertEquals(TagiMood.Grooving, zenTagiMood(state(ZenPhaseKind.Focus, changing = true), TagiMood.Grooving))
        assertEquals(TagiMood.Idle, zenTagiMood(state(ZenPhaseKind.Focus, changing = true), TagiMood.Idle))
        // Once the change is over, the phase decides again.
        assertEquals(TagiMood.Grooving, zenTagiMood(state(ZenPhaseKind.Rest), TagiMood.Meditating))
    }

    @Test
    fun `ending during a change is calm`() {
        assertEquals(TagiMood.Idle, zenTagiMood(state(ZenPhaseKind.Rest, changing = true, ending = true), TagiMood.Meditating))
    }

    @Test
    fun `paused or ending is calm`() {
        for (kind in ZenPhaseKind.entries) {
            assertEquals(TagiMood.Idle, zenTagiMood(state(kind, paused = true)))
            assertEquals(TagiMood.Idle, zenTagiMood(state(kind, ending = true)))
        }
    }
}
