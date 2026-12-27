package io.github.linnnnnn42.tagtunesa.playback

import kotlin.random.Random

/**
 * Where a phase's preset music starts: the song ([index] in the preset's songs), the position in
 * it, and, while shuffle is on, the shuffled [order] of the songs to go on in (null: shuffle them
 * anew, after this song).
 */
internal data class ZenStart(val index: Int, val positionMs: Long, val order: List<Int>? = null)

/**
 * Where one Zen session left each preset, and so where a phase that plays it starts. Whether
 * shuffle is on is the player's, at the time the preset starts or is left. A new session starts
 * with a new one: nothing is carried over.
 *
 * - The first time in the session, and after the preset played through: its first song, or with
 *   shuffle on a random one, as playing a preset does, the rest shuffled anew.
 * - Again later in the session: the song and the position where it was left. With shuffle on, in
 *   the order it was shuffled in, so the songs heard earlier don't come back before the preset
 *   has played through.
 */
internal class ZenPlaces(private val random: Random = Random.Default) {
    private val places = HashMap<Long, ZenStart>()

    /** Where the preset [presetId], of [size] songs, starts now. */
    fun startOf(presetId: Long, size: Int, shuffle: Boolean): ZenStart {
        val place = places[presetId]?.takeIf { it.index in 0 until size } ?: return afresh(size, shuffle)
        val order = place.order?.takeIf { shuffle && it.isOrderOf(size) }
        return place.copy(order = order)
    }

    /**
     * The preset [presetId] was left at [index], [positionMs] in, while the player went through
     * its songs in [order] (null when shuffle was off).
     */
    fun leftAt(presetId: Long, index: Int, positionMs: Long, order: List<Int>?) {
        places[presetId] = ZenStart(index, positionMs, order?.takeIf { index in it })
    }

    /** The preset [presetId] played through: it starts afresh next time. */
    fun playedThrough(presetId: Long) {
        places.remove(presetId)
    }

    /**
     * The songs at [removed] were taken out of the preset [presetId]. Left at one of them, it goes on
     * with the next that stays, from its start; without one, it counts as played through.
     */
    fun songsRemoved(presetId: Long, removed: Set<Int>) {
        val place = places[presetId] ?: return
        val index = if (place.index !in removed) {
            place.index
        } else {
            val after = place.order?.let { it.drop(it.indexOf(place.index) + 1).asSequence() }
                ?: generateSequence(place.index + 1) { it + 1 }
            after.firstOrNull { it !in removed }
        }
        if (index == null) {
            places.remove(presetId)
            return
        }
        fun moved(i: Int) = i - removed.count { it < i }
        places[presetId] = ZenStart(
            index = moved(index),
            positionMs = if (index == place.index) place.positionMs else 0L,
            order = place.order?.filter { it !in removed }?.map(::moved),
        )
    }

    /**
     * A preset of [size] songs started afresh: from its first song, or a random one with
     * [shuffle], other than [after] (the song that just ended) when there is another.
     */
    fun afresh(size: Int, shuffle: Boolean, after: Int? = null): ZenStart {
        if (!shuffle || size <= 0) return ZenStart(0, 0L)
        if (after == null || after !in 0 until size || size == 1) return ZenStart(random.nextInt(size), 0L)
        // One of the others: the songs after [after], wrapping round.
        return ZenStart((after + 1 + random.nextInt(size - 1)) % size, 0L)
    }

    /** Whether this holds each of 0 until [size] once. */
    private fun List<Int>.isOrderOf(size: Int): Boolean =
        this.size == size && sorted() == (0 until size).toList()
}
