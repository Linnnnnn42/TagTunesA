package io.github.linnnnnn42.tagtunesa.ui.screens

import io.github.linnnnnn42.tagtunesa.domain.ZenPhase
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.playback.ZenState
import io.github.linnnnnn42.tagtunesa.ui.components.TagiMood
import org.junit.Assert.assertEquals
import org.junit.Test

class ZenTagiMoodTest {
    private fun state(kind: ZenPhaseKind, paused: Boolean = false, ending: Boolean = false, changing: Boolean = false) = ZenState(
        phase = ZenPhase(kind, round = 1), rounds = 4, phaseMs = 60_000, remainingMs = 30_000, atElapsed = 0,
        paused = paused, changing = changing, ending = ending, silent = false,
    )

    @Test
    fun `focus meditates with or without music`() {
        assertEquals(TagiMood.Meditating, zenTagiMood(state(ZenPhaseKind.Focus), isPlaying = true))
        assertEquals(TagiMood.Meditating, zenTagiMood(state(ZenPhaseKind.Focus), isPlaying = false))
        assertEquals(TagiMood.Meditating, zenTagiMood(state(ZenPhaseKind.Focus, changing = true), isPlaying = false))
    }

    @Test
    fun `a rest enjoys the music only while it plays`() {
        assertEquals(TagiMood.Grooving, zenTagiMood(state(ZenPhaseKind.Rest), isPlaying = true))
        assertEquals(TagiMood.Idle, zenTagiMood(state(ZenPhaseKind.Rest), isPlaying = false))
    }

    @Test
    fun `paused or ending is calm`() {
        for (kind in ZenPhaseKind.entries) {
            assertEquals(TagiMood.Idle, zenTagiMood(state(kind, paused = true), isPlaying = true))
            assertEquals(TagiMood.Idle, zenTagiMood(state(kind, ending = true), isPlaying = true))
        }
    }
}
