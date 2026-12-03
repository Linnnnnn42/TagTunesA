package io.github.linnnnnn42.tagtunesa.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class StartFirstShuffleOrderTest {
    @Test
    fun startSongComesFirstAndEverySongOnce() {
        val random = Random(42)
        repeat(200) {
            val length = 1 + random.nextInt(30)
            val start = random.nextInt(length)
            val order = StartFirstShuffleOrder.shuffled(length, start, random)
            assertEquals(start, order[0])
            assertEquals((0 until length).toList(), order.sorted())
        }
    }

    @Test
    fun startOutOfRangeJustShuffles() {
        val order = StartFirstShuffleOrder.shuffled(10, -1, Random(1))
        assertEquals((0 until 10).toList(), order.sorted())
        assertTrue(StartFirstShuffleOrder.shuffled(0, 0, Random(1)).isEmpty())
    }

    @Test
    fun restIsShuffled() {
        val random = Random(7)
        val firstAfterStart = (1..200).map { StartFirstShuffleOrder.shuffled(20, 5, random)[1] }.toSet()
        assertTrue(firstAfterStart.size > 10)
    }
}
