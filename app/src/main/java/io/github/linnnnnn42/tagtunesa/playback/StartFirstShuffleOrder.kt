package io.github.linnnnnn42.tagtunesa.playback

import android.os.SystemClock
import androidx.media3.common.C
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
 *
 * The next queue may instead be given an order of its own with [planNext], to go on with a queue
 * where it was left (Zen mode does, see [ZenEngine]).
 */
@UnstableApi
class StartFirstShuffleOrder private constructor(
    private val order: ShuffleOrder,
    private val random: Random,
    private val plan: Plan,
) : ShuffleOrder by order {

    /** [clock]: the time in ms, to let a plan go stale (see [planNext]). */
    constructor(
        random: Random = Random(),
        clock: () -> Long = SystemClock::elapsedRealtime,
    ) : this(DefaultShuffleOrder(0, random.nextLong()), random, Plan(clock))

    /** The order planned for the next queue, shared by this order and all made from it. */
    private class Plan(val clock: () -> Long) {
        var next: IntArray? = null
        var at = 0L

        /** See [insertingLast]. */
        var insertsLast = false

        /** The planned order, if it is still fresh; gone once taken, used or not. */
        fun take(): IntArray? {
            val planned = next?.takeIf { clock() - at <= PLAN_LIFETIME_MS }
            next = null
            return planned
        }
    }

    /**
     * Shuffles the next queue that is set ([cloneAndSet]) in [order], an order of its indices,
     * instead of anew, if it has as many songs and is set within [PLAN_LIFETIME_MS]. Only that
     * next queue: any queue set after this drops the plan, used or not. False, and nothing
     * planned, when [order] isn't such an order.
     */
    fun planNext(order: IntArray): Boolean {
        val valid = isOrderOf(order, order.size)
        plan.next = if (valid) order.copyOf() else null
        plan.at = plan.clock()
        return valid
    }

    override fun cloneAndSet(insertionCount: Int, startIndex: Int): ShuffleOrder {
        val planned = plan.take()
        return if (planned != null && planned.size == insertionCount) {
            of(planned)
        } else {
            startingAt(insertionCount, startIndex)
        }
    }

    override fun cloneAndInsert(insertionIndex: Int, insertionCount: Int): ShuffleOrder {
        if (!plan.insertsLast) return StartFirstShuffleOrder(order.cloneAndInsert(insertionIndex, insertionCount), random, plan)
        val there = inOrder().map { if (it >= insertionIndex) it + insertionCount else it }
        return of((there + (insertionIndex until insertionIndex + insertionCount)).toIntArray())
    }

    override fun cloneAndRemove(indexFrom: Int, indexToExclusive: Int): ShuffleOrder =
        StartFirstShuffleOrder(order.cloneAndRemove(indexFrom, indexToExclusive), random, plan)

    override fun cloneAndMove(indexFrom: Int, indexToExclusive: Int, newIndexFrom: Int): ShuffleOrder =
        StartFirstShuffleOrder(order.cloneAndMove(indexFrom, indexToExclusive, newIndexFrom), random, plan)

    override fun cloneAndClear(): ShuffleOrder = StartFirstShuffleOrder(order.cloneAndClear(), random, plan)

    /** Songs put into the queue by [change] play after all others, instead of anywhere among them. */
    fun insertingLast(change: () -> Unit) {
        plan.insertsLast = true
        try {
            change()
        } finally {
            plan.insertsLast = false
        }
    }

    /** The indices of the songs as they play. */
    private fun inOrder(): List<Int> =
        generateSequence(order.firstIndex.takeIf { it != C.INDEX_UNSET }) { i -> order.getNextIndex(i).takeIf { it != C.INDEX_UNSET } }.toList()

    /** The given order of a queue's indices. */
    fun of(order: IntArray): StartFirstShuffleOrder =
        StartFirstShuffleOrder(DefaultShuffleOrder(order, random.nextLong()), random, plan)

    /** A new order of [length] songs that starts with [startIndex] (if it is one of them). */
    fun startingAt(length: Int, startIndex: Int): StartFirstShuffleOrder =
        of(shuffled(length, startIndex, random))

    companion object {
        /**
         * How long a planned order waits for its queue: the queue is set right after it, so an
         * older plan was left behind (its queue never came) and isn't for the queue set now.
         */
        const val PLAN_LIFETIME_MS = 1_000L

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

        /** Whether [order] holds each of 0 until [length] once: an order of a queue that long. */
        fun isOrderOf(order: IntArray, length: Int): Boolean {
            if (order.size != length) return false
            val seen = BooleanArray(length)
            for (i in order) {
                if (i !in 0 until length || seen[i]) return false
                seen[i] = true
            }
            return true
        }
    }
}
