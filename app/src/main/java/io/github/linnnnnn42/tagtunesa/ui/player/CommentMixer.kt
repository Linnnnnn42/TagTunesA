package io.github.linnnnnn42.tagtunesa.ui.player

import io.github.linnnnnn42.tagtunesa.data.db.SongComment
import io.github.linnnnnn42.tagtunesa.plugins.PlatformComment
import kotlin.random.Random

/** A comment on the page; no two have the same [key]. */
sealed interface CommentItem {
    val key: Any

    data class Own(val comment: SongComment) : CommentItem {
        override val key: Any get() = comment.id
    }

    data class OfPlatform(override val key: String, val comment: PlatformComment) : CommentItem
}

/**
 * Puts the user's own comments among a platform's, for one opening of the page: the newest [NEWEST] at
 * random places among the first [FIRST], the others at random places further down. The places are drawn
 * once, when the platform's first comments are there, and only among those, so that all own ones are on
 * the page whether or not more is loaded. One that is written later goes to the very top.
 */
internal class CommentMixer(private val seed: Long = Random.nextLong()) {
    /** The own ones that were there when the page was opened. */
    private var old: Set<Long>? = null

    /** The [PlatformComments.round] the [places] are for. */
    private var round: Int? = null

    /** How many of the platform's comments come before an own one, by its id. */
    private var places = emptyMap<Long, Int>()

    /** [own] with the newest first, which they stay among themselves; [of] may have more each time. */
    fun mix(own: List<SongComment>, of: PlatformComments): List<CommentItem> {
        val old = old ?: own.mapTo(HashSet()) { it.id }.also { old = it }
        val others = of.comments
        if (others.isEmpty()) return own.map(CommentItem::Own)
        if (round != of.round) {
            round = of.round
            val placed = own.filter { it.id in old }
            // From the same seed, so that another platform's have them at the same places at the top.
            places = placed.map { it.id }.zip(draw(placed.size, others.size, Random(seed))).toMap()
        }
        val (settled, new) = own.partition { it.id in places }
        val before = settled.groupBy { places.getValue(it.id) }
        return buildList(own.size + others.size) {
            new.mapTo(this, CommentItem::Own)
            for (index in 0..others.size) {
                before[index]?.mapTo(this, CommentItem::Own)
                others.getOrNull(index)?.let { add(CommentItem.OfPlatform(it.key, it.comment)) }
            }
        }
    }

    companion object {
        const val FIRST = 5
        const val NEWEST = 2

        /** For each of [own] comments in their order, how many of the [others] come before it. */
        fun draw(own: Int, others: Int, random: Random): List<Int> {
            val newest = minOf(own, NEWEST)
            val rest = own - newest
            val top = gaps(newest, spots = FIRST, random)
            // What of the others is among the first ones.
            val passed = minOf(FIRST - newest, others)
            val further = gaps(rest, spots = others - passed + rest, random).map { passed + it }
            return (top + further).map { minOf(it, others) }
        }

        /** Puts [count] things on some of the [spots] in a row: how many spots are left free before each. */
        private fun gaps(count: Int, spots: Int, random: Random): List<Int> =
            (0 until spots).shuffled(random).take(count).sorted().mapIndexed { index, spot -> spot - index }
    }
}
