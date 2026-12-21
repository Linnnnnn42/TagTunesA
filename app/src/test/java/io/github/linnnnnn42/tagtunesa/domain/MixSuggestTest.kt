package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MixSuggestTest {
    // ---- Sampling --------------------------------------------------------------------------

    @Test
    fun `everything is sent when it fits in the cap`() {
        assertEquals(mapOf(1L to 300, 2L to 500), MixSampling.quotas(mapOf(1L to 300, 2L to 500, 3L to 0)))
    }

    @Test
    fun `over the cap, larger tags share it in proportion and the total is the cap`() {
        val quotas = MixSampling.quotas(mapOf(1L to 1_000, 2L to 600, 3L to 400))
        assertEquals(800, quotas.values.sum())
        assertEquals(mapOf(1L to 400, 2L to 240, 3L to 160), quotas)
    }

    @Test
    fun `every tag shows at least three songs, or all it has, and the rest is shared`() {
        val quotas = MixSampling.quotas(mapOf(1L to 2, 2L to 10, 3L to 5_000, 4L to 3_000))
        assertEquals(2, quotas[1L])
        // 10 songs' share of 800 / 8 012 would be under one song: lifted to the minimum.
        assertEquals(3, quotas[2L])
        assertEquals(800, quotas.values.sum())
        // The two large tags split what is left (795) as 5 : 3.
        assertEquals(497, quotas[3L])
        assertEquals(298, quotas[4L])
    }

    @Test
    fun `rounding never goes over a tag's size nor the cap`() {
        val sizes = (1L..7L).associateWith { 100 + it.toInt() * 37 }
        val quotas = MixSampling.quotas(sizes, cap = 101)
        assertEquals(101, quotas.values.sum())
        quotas.forEach { (tag, quota) -> assertTrue(quota in MixSampling.PER_TAG_MIN..sizes.getValue(tag)) }
    }

    @Test
    fun `the minimum wins when there are too many tags for the cap`() {
        val sizes = (1L..10L).associateWith { 50 }
        val quotas = MixSampling.quotas(sizes, cap = 20)
        assertEquals(sizes.keys.associateWith { 3 }, quotas)
    }

    @Test
    fun `songs are listed under the tags they carry directly, in library order, scope only`() {
        val library = listOf(5L, 3L, 1L, 2L)
        val direct = mapOf(
            // A parent with one song of its own; song 1 carries only the child.
            10L to setOf(2L),
            11L to setOf(1L, 3L),
            // Song 9 is outside the library scope.
            12L to setOf(9L),
            // Song 3 carries two tags itself, so it is listed under both.
            13L to setOf(3L),
        )
        val songs = MixSampling.directSongs(library, { it }, direct)
        assertEquals(mapOf(10L to listOf(2L), 11L to listOf(3L, 1L), 13L to listOf(3L)), songs)
    }

    @Test
    fun `a tag over its share gets a random pick, another each time`() {
        val big = (1L..2_000L).toList()
        val small = listOf(5_001L, 5_002L)
        val byTag = mapOf(1L to big, 2L to small)

        val first = MixSampling.sample(byTag, Random(1))
        val second = MixSampling.sample(byTag, Random(2))
        assertEquals(small.toSet(), first.getValue(2L).toSet())
        assertEquals(798, first.getValue(1L).size)
        assertEquals(first.getValue(1L).size, first.getValue(1L).toSet().size)
        assertTrue(big.containsAll(first.getValue(1L)))
        assertNotEquals(first.getValue(1L).toSet(), second.getValue(1L).toSet())
        // The same seed picks the same songs.
        assertEquals(first, MixSampling.sample(byTag, Random(1)))
    }

    @Test
    fun `the library's order, which may follow play counts, is not kept`() {
        // Songs as the library lists them when sorted by play count, most played first: a tag
        // whose songs all fit, and one over its share.
        val byPlays = (1L..40L).toList()
        val manyByPlays = (100L..1_099L).toList()

        val all = MixSampling.sample(mapOf(1L to byPlays), Random(7)).getValue(1L)
        assertEquals(byPlays.toSet(), all.toSet())
        assertNotEquals(byPlays, all)
        val picked = MixSampling.sample(mapOf(2L to manyByPlays), Random(7), cap = 200).getValue(2L)
        assertEquals(200, picked.size)
        assertNotEquals(picked.sortedBy { manyByPlays.indexOf(it) }, picked)
        // Not merely reversed either: the most played song isn't simply first or last.
        assertNotEquals(byPlays.reversed(), all)
    }

    // ---- Checking answers ------------------------------------------------------------------

    private val tagIds = mapOf("Chinese" to 1L, "Rain" to 2L, "Rock" to 3L, "Empty" to 4L)

    /** Songs per tag; tag 4 has none. */
    private val songsByTag = mapOf(1L to setOf(1L, 2L, 3L), 2L to setOf(2L, 3L), 3L to setOf(3L, 4L))

    private fun count(rule: Map<Long, TagFilterState>): Int =
        TagFilter.apply((1L..5L).toList(), { it }, songsByTag, rule).size

    private fun answer(name: String, include: List<String> = emptyList(), require: List<String> = emptyList(), exclude: List<String> = emptyList()) =
        MixAnswer(name, "because", include, require, exclude)

    @Test
    fun `answers become rules by tag id, names matched loosely`() {
        val result = MixSuggestions.validate(
            listOf(answer(" Rainy Chinese ", include = listOf("chinese "), require = listOf("RAIN"), exclude = listOf("Rock"))),
            tagIds,
            ::count,
        )
        assertEquals(
            listOf(
                MixSuggestion(
                    "Rainy Chinese",
                    "because",
                    mapOf(1L to TagFilterState.Include, 2L to TagFilterState.Require, 3L to TagFilterState.Exclude),
                ),
            ),
            result,
        )
    }

    @Test
    fun `combinations naming unknown tags or giving no songs are dropped`() {
        val result = MixSuggestions.validate(
            listOf(
                answer("Made up", include = listOf("Chinese", "Jazz")),
                answer("Nothing", include = listOf("Empty")),
                answer("All excluded", include = listOf("Rain"), exclude = listOf("Chinese")),
                answer("Only excluding", exclude = listOf("Rock")),
                answer("Good", include = listOf("Rock")),
            ),
            tagIds,
            ::count,
        )
        assertEquals(listOf("Good"), result.map { it.name })
    }

    @Test
    fun `a tag in two places, a missing name and repeats are dropped`() {
        val result = MixSuggestions.validate(
            listOf(
                answer("Both ways", include = listOf("Rain"), exclude = listOf("Rain")),
                answer(" ", include = listOf("Rain")),
                answer("Seen before", include = listOf("Chinese")),
                answer("Rock", include = listOf("Rock")),
                answer("Rock again", include = listOf("rock")),
            ),
            tagIds,
            ::count,
            seen = listOf(mapOf(1L to TagFilterState.Include)),
        )
        assertEquals(listOf("Rock"), result.map { it.name })
    }

    @Test
    fun `at most as many as asked for are kept, three by default`() {
        val answers = listOf(
            answer("1", include = listOf("Chinese")),
            answer("2", include = listOf("Rain")),
            answer("3", include = listOf("Rock")),
            answer("4", require = listOf("Rock")),
            answer("5", require = listOf("Rain")),
        )
        assertEquals(listOf("1", "2", "3"), MixSuggestions.validate(answers, tagIds, ::count).map { it.name })
        assertEquals(listOf("1", "2", "3", "4"), MixSuggestions.validate(answers.take(4), tagIds, ::count, count = 5).map { it.name })
        assertEquals(listOf("1", "2", "3", "4", "5"), MixSuggestions.validate(answers, tagIds, ::count, count = 5).map { it.name })
    }

    @Test
    fun `the count is one of the allowed ones`() {
        assertEquals(listOf(3, 5, 8), MixSuggestions.COUNTS)
        assertEquals(3, MixSuggestions.count(null))
        assertEquals(5, MixSuggestions.count(5))
        assertEquals(8, MixSuggestions.count(8))
        assertEquals(3, MixSuggestions.count(4))
    }
}
