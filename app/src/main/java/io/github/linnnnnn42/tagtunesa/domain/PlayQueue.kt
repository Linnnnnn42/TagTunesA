package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song

/** A song in the play queue, with its [index] in the player's queue (to jump to it). */
data class QueueEntry(val index: Int, val song: Song)

/** The play queue as the player's queue page shows it: in play order, the current song marked. */
data class PlayQueue(val entries: List<QueueEntry> = emptyList(), val current: Int = -1) {
    companion object {
        /**
         * Builds the queue from the player's song [ids], their [playOrder] (indices into [ids],
         * shuffled while shuffle is on) and the [currentIndex] into [ids]. Songs missing from
         * [songsById] are left out. A play order that doesn't cover the queue falls back to the
         * queue's own order.
         */
        fun of(ids: List<Long>, playOrder: List<Int>, currentIndex: Int, songsById: Map<Long, Song>): PlayQueue {
            val order = playOrder.takeIf { it.size == ids.size && it.all { i -> i in ids.indices } } ?: ids.indices.toList()
            val entries = order.mapNotNull { i -> songsById[ids[i]]?.let { QueueEntry(i, it) } }
            return PlayQueue(entries, entries.indexOfFirst { it.index == currentIndex })
        }
    }
}
