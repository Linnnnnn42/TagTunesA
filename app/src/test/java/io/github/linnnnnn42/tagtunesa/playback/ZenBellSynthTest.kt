package io.github.linnnnnn42.tagtunesa.playback

import io.github.linnnnnn42.tagtunesa.domain.ZenBellKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

class ZenBellSynthTest {
    @Test
    fun bellsAreLoudWithoutClippingAndEndInSilence() {
        for (kind in ZenBellKind.entries) {
            val pcm = ZenBellSynth.render(kind)
            assertEquals((ZenBellSynth.durationSeconds(kind) * ZenBellSynth.SAMPLE_RATE).roundToInt(), pcm.size)
            val peak = pcm.maxOf { abs(it.toInt()) }
            assertTrue("$kind peak $peak", peak in 20_000..Short.MAX_VALUE - 1)
            assertEquals(0, pcm.last().toInt())
        }
    }

    @Test
    fun bellsStartWithoutAClick() {
        for (kind in ZenBellKind.entries) {
            val pcm = ZenBellSynth.render(kind)
            assertTrue(abs(pcm[0].toInt()) < 100)
        }
    }

    @Test
    fun theEndBellIsSofterThanTheStartBell() {
        // Brightness: how much the signal changes from one sample to the next.
        fun brightness(pcm: ShortArray): Double {
            var change = 0.0
            var level = 0.0
            for (i in 1 until pcm.size) {
                change += abs(pcm[i] - pcm[i - 1]).toDouble()
                level += abs(pcm[i].toInt()).toDouble()
            }
            return change / level
        }
        assertTrue(brightness(ZenBellSynth.render(ZenBellKind.End)) < brightness(ZenBellSynth.render(ZenBellKind.Start)))
    }
}
