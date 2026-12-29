package io.github.linnnnnn42.tagtunesa.ui.player

import io.github.linnnnnn42.tagtunesa.data.db.SongComment
import io.github.linnnnnn42.tagtunesa.plugins.PlatformComment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where the user's own comments are among a platform's. */
class CommentMixerTest {
    /** The newest first, as they come from the database. */
    private fun own(ids: Iterable<Int>) = ids.sortedDescending().map { SongComment(it.toLong(), songId = 1, text = "own $it", createdAt = it.toLong()) }

    private fun platform(count: Int, round: Int = 1) = PlatformComments(
        round = round,
        comments = List(count) { KeyedComment("$round/$it", PlatformComment("", "$it", null, null, null, null, emptyList())) },
    )

    private fun List<CommentItem>.ownPlaces() = withIndex().filter { it.value is CommentItem.Own }.map { it.index }
    private fun List<CommentItem>.ownIds() = filterIsInstance<CommentItem.Own>().map { it.comment.id.toInt() }
    private fun List<CommentItem>.others() = filterIsInstance<CommentItem.OfPlatform>().map { it.comment.text.toInt() }

    /** Checks what always holds, and gives the places of the own ones for many openings. */
    private fun openings(own: Int, others: Int): List<List<Int>> = (0L until 500).map { seed ->
        val mixed = CommentMixer(seed).mix(own(1..own), platform(others))
        assertEquals("all are there, once", own + others, mixed.map { it.key }.toSet().size)
        assertEquals("the newest first", (own downTo 1).toList(), mixed.ownIds())
        assertEquals("the platform's order", (0 until others).toList(), mixed.others())
        mixed.ownPlaces()
    }

    @Test
    fun `up to two are among the first five`() {
        assertEquals(setOf(emptyList<Int>()), openings(own = 0, others = 20).toSet())
        assertEquals("anywhere there", (0..4).toSet(), openings(own = 1, others = 20).map { it.single() }.toSet())
        val pairs = openings(own = 2, others = 20).toSet()
        assertEquals("each pair of places", 10, pairs.size)
        assertTrue(pairs.flatten().all { it < 5 })
    }

    @Test
    fun `of more, the newest two are, and the rest further down`() {
        val places = openings(own = 5, others = 20)
        assertTrue(places.all { all -> all.take(2).all { it < 5 } && all.drop(2).all { it >= 5 } })
        assertEquals("down to the end", (5..24).toSet(), places.flatMap { it.drop(2) }.toSet())
        assertTrue("many own ones", openings(own = 100, others = 6).all { it.count { place -> place < 5 } == 2 })
    }

    @Test
    fun `with few of the platform's they follow at the end`() {
        assertEquals(setOf(listOf(0), listOf(1)), openings(own = 1, others = 1).toSet())
        assertTrue(openings(own = 5, others = 2).all { it.takeLast(3) == listOf(4, 5, 6) })
        openings(own = 5, others = 3)
        assertEquals(setOf((0..4).toList()), openings(own = 5, others = 0).toSet())
    }

    @Test
    fun `the places stay while the page is open`() {
        for (seed in 0L until 100) {
            val mixer = CommentMixer(seed)
            assertEquals("the newest first while it loads", (5 downTo 1).toList(), mixer.mix(own(1..5), platform(0)).ownIds())
            val first = mixer.mix(own(1..5), platform(4))
            val more = mixer.mix(own(1..5), platform(60))
            assertEquals("more pages come after all", first, more.take(first.size))
            assertEquals("nor does a new one move them", more, mixer.mix(own(1..6), platform(60)).drop(1))
            assertEquals(listOf(7, 6), mixer.mix(own(1..7), platform(60)).take(2).ownIds())

            // Deleted, and brought back.
            assertEquals(more.filter { it.key != 5L }, mixer.mix(own(1..4), platform(60)))
            assertEquals(more, mixer.mix(own(1..5), platform(60)))
            val edited = own(1..5).map { if (it.id == 3L) it.copy(text = "edited") else it }
            assertEquals(more.map { it.key }, mixer.mix(edited, platform(60)).map { it.key })
        }
    }

    @Test
    fun `one written before the platform answers is at the top as well`() {
        for (seed in 0L until 100) {
            val mixer = CommentMixer(seed)
            mixer.mix(own(1..2), platform(0))
            assertEquals(3L, mixer.mix(own(1..3), platform(20)).first().key)
        }
    }

    @Test
    fun `another platform's have them at the same places at the top`() {
        for (seed in 0L until 100) {
            val mixer = CommentMixer(seed)
            val first = mixer.mix(own(1..2), platform(20))
            assertEquals((2 downTo 1).toList(), mixer.mix(own(1..3), platform(0, round = 2)).ownIds().drop(1))
            val second = mixer.mix(own(1..3), platform(30, round = 2))
            assertEquals("a new one stays on top", 3L, second.first().key)
            assertEquals(first.ownPlaces(), second.drop(1).ownPlaces())
        }
    }
}
