package io.github.linnnnnn42.tagtunesa.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FailureStreakTest {
    private val failures = FailureStreak()

    private fun fail(times: Int, queueSize: Int) = List(times) { failures.goOnAfterFailure(queueSize) }

    @Test
    fun `every song of the queue is tried once, and once more when asked again`() {
        assertEquals(listOf(true, true, false), fail(3, queueSize = 3))
        assertEquals(listOf(true, true, false), fail(3, queueSize = 3))
        assertFalse(failures.goOnAfterFailure(queueSize = 1))
    }

    @Test
    fun `a song that plays starts the count over`() {
        repeat(5) {
            assertTrue(fail(2, queueSize = 3).all { it })
            failures.end()
        }
    }

    @Test
    fun `a queue that shrank meanwhile ends it too`() {
        fail(3, queueSize = 10)
        assertFalse(failures.goOnAfterFailure(queueSize = 2))
    }
}
