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

    private fun read(name: String): Pair? {
        val (first, second) = bracketed.find(name.trim())?.destructured ?: return null
        val pair = Pair(TitleText.key(name), TitleText.key(first), TitleText.key(second))
        return pair.takeIf { it.name.isNotEmpty() && it.other.isNotEmpty() && it.name != it.other }
    }
}
