package io.github.linnnnnn42.tagtunesa.playback

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import java.util.Random

/**
 * A shuffle order whose first song is the one playback starts from.
 *
 * Media3's [DefaultShuffleOrder] shuffles a new queue without regard to its start index, so the
 * song that was tapped can land in the middle of the order, and the songs before it never play
 * unless the queue repeats. This one puts the start song first and shuffles the rest behind it.
 * Inserts, removals and moves are left to [DefaultShuffleOrder], wrapped again so that the next
 * queue is still started this way.
 */
@UnstableApi
class StartFirstShuffleOrder private constructor(
    private val order: ShuffleOrder,
    private val random: Random,
) : ShuffleOrder by order {

    constructor(random: Random = Random()) : this(DefaultShuffleOrder(0, random.nextLong()), random)

    override fun cloneAndSet(insertionCount: Int, startIndex: Int): ShuffleOrder =
        startingAt(insertionCount, startIndex)

    override fun cloneAndInsert(insertionIndex: Int, insertionCount: Int): ShuffleOrder =
        StartFirstShuffleOrder(order.cloneAndInsert(insertionIndex, insertionCount), random)

    override fun cloneAndRemove(indexFrom: Int, indexToExclusive: Int): ShuffleOrder =
        StartFirstShuffleOrder(order.cloneAndRemove(indexFrom, indexToExclusive), random)

    override fun cloneAndMove(indexFrom: Int, indexToExclusive: Int, newIndexFrom: Int): ShuffleOrder =
        StartFirstShuffleOrder(order.cloneAndMove(indexFrom, indexToExclusive, newIndexFrom), random)

    override fun cloneAndClear(): ShuffleOrder = StartFirstShuffleOrder(order.cloneAndClear(), random)

    /** A new order of [length] songs that starts with [startIndex] (if it is one of them). */
    fun startingAt(length: Int, startIndex: Int): StartFirstShuffleOrder =
        StartFirstShuffleOrder(DefaultShuffleOrder(shuffled(length, startIndex, random), random.nextLong()), random)

    companion object {
        /** 0 until [length] shuffled, with [first] moved to the front when it is in range. */
        fun shuffled(length: Int, first: Int, random: Random): IntArray {
            val indices = IntArray(length) { it }
            for (i in length - 1 downTo 1) {
                val j = random.nextInt(i + 1)
                indices[i] = indices[j].also { indices[j] = indices[i] }
            }
            if (first in 0 until length) {
                val at = indices.indexOf(first)
                indices[at] = indices[0]
                indices[0] = first
            }
            return indices
        }
    }
}
