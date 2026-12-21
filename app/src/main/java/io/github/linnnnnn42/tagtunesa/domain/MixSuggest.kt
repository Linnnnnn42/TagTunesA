package io.github.linnnnnn42.tagtunesa.domain

import kotlin.math.floor
import kotlin.random.Random

/**
 * Which songs are shown to the AI when it suggests combinations: under each tag, some of the
 * songs that carry it directly (a parent doesn't repeat its children's songs).
 */
object MixSampling {
    /** At most this many songs in all, counted once under each tag they are listed under. */
    const val SONG_CAP = 800

    /** Every tag with songs shows at least this many (all of them when it has fewer). */
    const val PER_TAG_MIN = 3

    /**
     * Songs carrying each tag directly, keeping only those in [library] (the library scope), in
     * library order. Tags without such songs are left out. [sample] takes the order away.
     */
    fun <S> directSongs(library: List<S>, songId: (S) -> Long, directIds: Map<Long, Set<Long>>): Map<Long, List<S>> {
        val position = HashMap<Long, Int>(library.size * 2)
        library.forEachIndexed { i, song -> position[songId(song)] = i }
        return directIds
            .mapValues { (_, ids) -> ids.mapNotNull(position::get).sorted().map(library::get) }
            .filterValues { it.isNotEmpty() }
    }

    /**
     * How many songs each tag shows, given how many it has ([sizes]). When they all fit in [cap]
     * every tag shows all of its songs. Otherwise each tag gets a share of the cap in proportion
     * to its size, but never fewer than [minimum] (or all its songs, when it has fewer): tags
     * lifted to that minimum leave less to share among the larger ones. The minimum wins over the
     * cap when there are so many tags that their minimums alone go over it.
     */
    fun quotas(sizes: Map<Long, Int>, cap: Int = SONG_CAP, minimum: Int = PER_TAG_MIN): Map<Long, Int> {
        val withSongs = sizes.filterValues { it > 0 }
        if (withSongs.values.sum() <= cap) return withSongs
        val result = LinkedHashMap<Long, Int>()
        val open = withSongs.keys.toMutableList()
        var budget = cap
        // Lift the tags whose share falls below the minimum, until every remaining one is above it.
        while (true) {
            val openTotal = open.sumOf { withSongs.getValue(it) }
            val fraction = budget.toDouble() / openTotal
            val lifted = open.filter { withSongs.getValue(it) * fraction < minimum }
            if (lifted.isEmpty()) break
            lifted.forEach { tag ->
                val quota = minOf(withSongs.getValue(tag), minimum)
                result[tag] = quota
                budget -= quota
            }
            open -= lifted.toSet()
            if (open.isEmpty()) return withSongs.keys.associateWith { result.getValue(it) }
        }
        // Share the rest in proportion, rounding so that the shares add up to the budget.
        val openTotal = open.sumOf { withSongs.getValue(it) }
        val exact = open.associateWith { withSongs.getValue(it).toDouble() * budget / openTotal }
        open.forEach { result[it] = floor(exact.getValue(it)).toInt() }
        val leftover = budget - open.sumOf { result.getValue(it) }
        open.sortedByDescending { exact.getValue(it) - floor(exact.getValue(it)) }
            .take(leftover)
            .forEach { result[it] = result.getValue(it) + 1 }
        return withSongs.keys.associateWith { result.getValue(it) }
    }

    /**
     * The songs to show under each tag: all of them when the tag's [quotas] allow, otherwise as
     * many as they allow, picked at random (so asking again shows other songs). Either way they
     * come in a random order: the order given follows the user's sort, which may be by play
     * count or by date added, and that must not reach the AI.
     */
    fun <S> sample(
        songsByTag: Map<Long, List<S>>,
        random: Random,
        cap: Int = SONG_CAP,
        minimum: Int = PER_TAG_MIN,
    ): Map<Long, List<S>> {
        val quotas = quotas(songsByTag.mapValues { it.value.size }, cap, minimum)
        return songsByTag.filterValues { it.isNotEmpty() }.mapValues { (tag, songs) ->
            songs.shuffled(random).take(quotas.getValue(tag))
        }
    }
}

/** A combination as the AI answered it, by tag names. */
data class MixAnswer(
    val name: String,
    val reason: String,
    val include: List<String>,
    val require: List<String>,
    val exclude: List<String>,
)

/** A suggested combination checked against the library: [rule] is tag id -> state, never neutral. */
data class MixSuggestion(val name: String, val reason: String, val rule: Map<Long, TagFilterState>)

object MixSuggestions {
    /** How many combinations one request may ask for, a setting; the first is the default. */
    val COUNTS = listOf(3, 5, 8)

    /** How many combinations one request asks for unless the user chose otherwise. */
    const val DEFAULT_COUNT = 3

    /** [count] if it is one of [COUNTS], otherwise the default. */
    fun count(count: Int?): Int = count?.takeIf { it in COUNTS } ?: DEFAULT_COUNT

    /**
     * The combinations of an answer that can be used, at most [count]. Dropped are those naming a
     * tag that doesn't exist ([tagIds]: tag name -> id; names match ignoring case and spaces
     * around them), putting a tag in two places, without a tag to include or require, without a
     * name, giving no songs ([countSongs]), and those already suggested ([seen]) or repeated.
     */
    fun validate(
        answers: List<MixAnswer>,
        tagIds: Map<String, Long>,
        countSongs: (Map<Long, TagFilterState>) -> Int,
        seen: Collection<Map<Long, TagFilterState>> = emptyList(),
        count: Int = DEFAULT_COUNT,
    ): List<MixSuggestion> {
        val byName = tagIds.entries.associate { it.key.trim().lowercase() to it.value }
        val taken = seen.toMutableSet()
        val result = ArrayList<MixSuggestion>()
        for (answer in answers) {
            if (result.size == count) break
            val name = answer.name.trim()
            if (name.isEmpty()) continue
            val rule = ruleOf(answer, byName) ?: continue
            if (rule.values.none { it == TagFilterState.Include || it == TagFilterState.Require }) continue
            if (rule in taken || countSongs(rule) == 0) continue
            taken += rule
            result += MixSuggestion(name, answer.reason.trim(), rule)
        }
        return result
    }

    /** tag id -> state, or null when a tag is unknown or named in two lists. */
    private fun ruleOf(answer: MixAnswer, byName: Map<String, Long>): Map<Long, TagFilterState>? {
        val rule = LinkedHashMap<Long, TagFilterState>()
        val lists = listOf(
            TagFilterState.Include to answer.include,
            TagFilterState.Require to answer.require,
            TagFilterState.Exclude to answer.exclude,
        )
        for ((state, names) in lists) {
            for (name in names) {
                val id = byName[name.trim().lowercase()] ?: return null
                val before = rule.put(id, state)
                if (before != null && before != state) return null
            }
        }
        return rule
    }
}
