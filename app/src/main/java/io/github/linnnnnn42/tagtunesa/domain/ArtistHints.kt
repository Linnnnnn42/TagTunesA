package io.github.linnnnnn42.tagtunesa.domain

/**
 * Tells which names may be another name of an artist, by names written with a second one in brackets: "罗大佑 (Lo
 * Ta-You)" says that "罗大佑" and "Lo Ta-You" may be one. In brackets there can be a band or a label too, so it is
 * only ever for the user to look at.
 */
object ArtistHints {
    private val bracketed = Regex("""^(.+?)\s*[(（\[]\s*([^()（）\[\]]+?)\s*[)）\]]$""")

    /** The keys of "A (B)" and of both its names. */
    private class Pair(val whole: String, val name: String, val other: String)

    /**
     * Those of the [library]'s names that may be another name of the artist who has [names] now, as they are
     * compared (see [TitleText.key]).
     */
    fun of(names: Collection<String>, library: Collection<String>): Set<String> {
        val own = names.mapTo(HashSet(), TitleText::key)
        val pairs = (names + library).mapNotNull(::read).distinctBy { it.whole }
        val alike = HashSet<String>()
        for (pair in pairs) {
            if (pair.whole !in own && pair.name !in own && pair.other !in own) continue
            // What several have behind their names is a band or a label, and none of them is that.
            if (pairs.any { it.other == pair.other && it.name != pair.name }) {
                if (pair.name in own) alike += pair.whole
                if (pair.whole in own) alike += pair.name
                continue
            }
            alike += pair.whole
            alike += pair.name
            // And one name with several behind it doesn't tell which of them is meant.
            if (pairs.none { it.name == pair.name && it.other != pair.other }) alike += pair.other
        }
        return alike - own
    }

    /**
     * All of the [artists], each given by the names they have, that may be the same as others of them: groups of two or
     * more places in the list, and no artist is in two. The rules are those of [of], only stricter where names could
     * be strung together, as nobody has asked for any of these artists:
     *
     * "A (B)" always goes with "A". "B" joins them only if it stands behind no one else, nothing else stands behind "A",
     * and nothing but "A" behind "B" itself. So "A (B)" and "B (C)" don't make one artist of "A" and "C".
     */
    fun groups(artists: List<Collection<String>>): List<List<Int>> {
        val places = HashMap<String, Int>()
        artists.forEachIndexed { i, names -> names.forEach { places.putIfAbsent(TitleText.key(it), i) } }
        var last = artists.size
        // A name that no artist has can still be what two others have in common.
        fun placeOf(name: String) = places.getOrPut(TitleText.key(name)) { last++ }

        // Every "A (B)": the places of the whole, of "A", and of what stands behind it.
        val read = artists.flatMapIndexed { whole, names ->
            names.mapNotNull(::readAll).map { (first, others) -> Triple(whole, placeOf(first), others.map(::placeOf)) }
        }
        val parents = IntArray(last) { it }
        fun rootOf(place: Int): Int {
            var root = place
            while (parents[root] != root) root = parents[root]
            return root
        }
        fun join(a: Int, b: Int) {
            parents[rootOf(a)] = rootOf(b)
        }
        read.forEach { (whole, first, _) -> join(whole, first) }

        // Who stands in brackets behind whom, and before whom. The one who has "A (B)" is taken as one with "A" here:
        // they may have other names, and a chain would pass through those.
        val behind = HashMap<Int, MutableSet<Int>>()
        val before = HashMap<Int, MutableSet<Int>>()
        for ((_, first, others) in read) {
            val place = rootOf(first)
            for (other in others.map(::rootOf)) {
                if (other == place) continue
                behind.getOrPut(place, ::HashSet) += other
                before.getOrPut(other, ::HashSet) += place
            }
        }
        behind.forEach { (place, others) ->
            val other = others.singleOrNull() ?: return@forEach
            if (before.getValue(other).size == 1 && behind[other].orEmpty().all { it == place }) join(place, other)
        }
        return artists.indices.groupBy(::rootOf).values.filter { it.size > 1 }
    }

    /** "A" with all that stands behind it, for "A (B) (C)" too. Null without anything in brackets. */
    private fun readAll(name: String): kotlin.Pair<String, List<String>>? {
        var first = name.trim()
        val others = ArrayList<String>(1)
        while (true) {
            val (before, inside) = bracketed.find(first)?.destructured ?: break
            if (TitleText.key(before).isEmpty()) break
            first = before
            if (TitleText.key(inside).isNotEmpty()) others += inside
        }
        return if (others.isEmpty()) null else first to others
    }

    private fun read(name: String): Pair? {
        val (first, second) = bracketed.find(name.trim())?.destructured ?: return null
        val pair = Pair(TitleText.key(name), TitleText.key(first), TitleText.key(second))
        return pair.takeIf { it.name.isNotEmpty() && it.other.isNotEmpty() && it.name != it.other }
    }
}
