package io.github.linnnnnn42.tagtunesa.playback

import androidx.media3.common.C
import androidx.media3.exoplayer.source.ShuffleOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class StartFirstShuffleOrderTest {
    /** The time the orders see, in ms. */
    private var now = 10_000L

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

    @Test
    fun nextQueueTakesThePlannedOrderOnce() {
        val root = StartFirstShuffleOrder(Random(3)) { now }
        val planned = intArrayOf(4, 1, 0, 3, 2)
        assertTrue(root.planNext(planned))
        // Planned on one order, used by another made from it, as the player keeps cloning.
        val cleared = root.cloneAndClear()
        assertEquals(planned.toList(), cleared.cloneAndSet(5, 0).indices())
        // The plan is gone: the next queue starts with its start song again.
        assertEquals(2, root.cloneAndSet(5, 2).firstIndex)
    }

    @Test
    fun planForAnotherLengthIsDroppedByTheNextQueue() {
        val root = StartFirstShuffleOrder(Random(3)) { now }
        root.planNext(intArrayOf(1, 0, 2))
        assertEquals(3, root.cloneAndSet(5, 3).firstIndex)
        val order = root.cloneAndSet(3, 2)
        assertEquals(2, order.firstIndex)
    }

    @Test
    fun notAnOrderIsNotPlanned() {
        val root = StartFirstShuffleOrder(Random(3)) { now }
        assertFalse(root.planNext(intArrayOf(0, 0, 2)))
        assertEquals(2, root.cloneAndSet(3, 2).firstIndex)
        assertFalse(StartFirstShuffleOrder.isOrderOf(intArrayOf(0, 3, 1), 3))
        assertFalse(StartFirstShuffleOrder.isOrderOf(intArrayOf(0, 1), 3))
        assertTrue(StartFirstShuffleOrder.isOrderOf(intArrayOf(2, 0, 1), 3))
        assertTrue(StartFirstShuffleOrder.isOrderOf(intArrayOf(), 0))
    }

    @Test
    fun aStalePlanIsDropped() {
        val root = StartFirstShuffleOrder(Random(3)) { now }
        root.planNext(intArrayOf(1, 0, 2))
        now += StartFirstShuffleOrder.PLAN_LIFETIME_MS + 1
        assertEquals(2, root.cloneAndSet(3, 2).firstIndex)
        root.planNext(intArrayOf(1, 0, 2))
        now += StartFirstShuffleOrder.PLAN_LIFETIME_MS
        assertEquals(listOf(1, 0, 2), root.cloneAndSet(3, 2).indices())
    }

    private fun ShuffleOrder.indices(): List<Int> =
        generateSequence(firstIndex.takeIf { it != C.INDEX_UNSET }) { i ->
            getNextIndex(i).takeIf { it != C.INDEX_UNSET }
        }.toList()
}
