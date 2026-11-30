package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayCountingTest {
    @Test
    fun `half the song or four minutes counts`() {
        assertFalse(PlayCounting.counts(listenedMs = 89_000, durationMs = 180_000))
        assertTrue(PlayCounting.counts(listenedMs = 90_000, durationMs = 180_000))
        // A 12-minute track counts after 4 minutes, not 6.
        assertTrue(PlayCounting.counts(listenedMs = 240_000, durationMs = 720_000))
        assertFalse(PlayCounting.counts(listenedMs = 239_000, durationMs = 720_000))
    }

    @Test
    fun `very short songs never count and unknown durations need 30 seconds`() {
        assertFalse(PlayCounting.counts(listenedMs = 30_000, durationMs = 30_000))
        assertTrue(PlayCounting.counts(listenedMs = 30_000, durationMs = 0))
        assertFalse(PlayCounting.counts(listenedMs = 29_999, durationMs = 0))
    }
}
