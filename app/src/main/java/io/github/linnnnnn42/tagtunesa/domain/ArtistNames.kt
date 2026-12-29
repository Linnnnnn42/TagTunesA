package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ArtistRules.hasCjk

/** The user's word on what [name] is as an artist tag, or as a part of one: these [artists], just one for a whole name. */
data class ArtistSplit(val name: String, val artists: List<String>)

/** An artist tag as the user can change it: each of [separators] stands between two of [parts]. */
data class ArtistLine(
    val parts: List<String>,
    val separators: List<String>,
    /** Which of the [separators] separate artists; the others are within a name. */
    val cuts: List<Boolean>,
)

/**
 * Tells which artists a tag names: by [ArtistRules], except where the user has said how a name is split.
 * It never changes, so any thread can ask it; when the user changes something there is a new one, see
 * `AppContainer.artistNames`.
 *
 * What the user said of a name counts wherever that name stands between separators or at an end of the
 * tag, whatever its case: "VISUAL ARTS / Key" in "Lia&VISUAL ARTS / Key" too. What is around it are other
 * artists. Where two such names overlap, the longer one counts, then the first.
 */
class ArtistNames(splits: Collection<ArtistSplit>) {
    /** By name, each once: of two for a name the last one. */
    val splits: List<ArtistSplit> =
        splits.associateBy { it.key }.values.filter { places(it) != null && ArtistRules.read(it.name).joints.isNotEmpty() }

    private class Rule(val split: ArtistSplit, val artists: List<IntRange>)

    private val rules = this.splits.map { Rule(it, places(it).orEmpty()) }

    /** A name the user said something of, from one atom of a line to another. */
    private class Match(val rule: Rule, val start: Int, val atoms: IntRange) {
        val length: Int get() = rule.split.name.length

        /** Whether the joint after the atom [i] is within the name. */
        operator fun contains(i: Int): Boolean = i >= atoms.first && i < atoms.last
        fun cuts(joint: ArtistRules.Joint): Boolean = rule.artists.none { joint.range.first - start in it }
    }

    /** The artists [text] names, in order, without repeats (case ignored). */
    fun split(text: String?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        val line = ArtistRules.read(text)
        return artists(line, cuts(line)).distinctBy { it.lowercase() }
    }

    /** The song's artists. */
    fun of(song: Song): List<String> = split(textOf(song))

    /** What could separate artists in [text], and what does. */
    fun read(text: String): ArtistLine {
        val line = ArtistRules.read(text)
        return ArtistLine(
            parts = line.atoms.indices.map { line.name(it) },
            separators = line.joints.map { text.substring(it.range).trim(' ', '　', '(', '（', '[').replace('\u0000', '/') },
            cuts = cuts(line),
        )
    }

    /** The artists [text] would name if it were split where [cuts] says so, see [read]. */
    fun split(text: String, cuts: List<Boolean>): List<String> = artists(ArtistRules.read(text), cuts).distinctBy { it.lowercase() }

    /** What the user said that counts in [text]. */
    fun splitsIn(text: String): List<ArtistSplit> =
        if (splits.isEmpty()) emptyList() else counting(matches(ArtistRules.read(text))).map { it.rule.split }

    /**
     * Whether the rules may well be wrong about [text], and the user hasn't said anything of it yet: where they
     * keep something in a name that can separate as well, or separate at a " / " with foreign names on both
     * sides, unless the app itself has [joined] several values with it.
     */
    fun isDoubtful(text: String, joined: Boolean = false): Boolean {
        val line = ArtistRules.read(text)
        val doubtful = line.joints.indices.filter { isDoubtful(line, it, joined) }.ifEmpty { return false }
        val said = counting(matches(line))
        return doubtful.any { joint -> said.none { joint in it } }
    }

    private fun isDoubtful(line: ArtistRules.Line, at: Int, joined: Boolean): Boolean {
        val joint = line.joints[at]
        if (!joint.isCut) return true
        return !joined && line.text.substring(joint.range).let { it.first().isWhitespace() && it.last().isWhitespace() && it.trim() in slashes } &&
            !line.name(at).hasCjk() && !line.name(at + 1).hasCjk()
    }

    /**
     * With the user's word that [text] is split at those of its separators where [cuts] says so (see [read]).
     * It is kept by the names it is about, as short as they can be, so that it counts in other tags too:
     * what the rules tell right without doubt isn't kept.
     */
    fun with(text: String, cuts: List<Boolean>): ArtistNames {
        val line = ArtistRules.read(text)
        require(cuts.size == line.joints.size)
        if (cuts.isEmpty()) return this
        val said = counting(matches(line))
        // Where the names on both sides have nothing to do with each other.
        val ends = cuts.indices.filter { at -> cuts[at] && line.joints[at].isCut && said.none { at in it } }
        val groups = (listOf(-1) + ends).zip(ends + line.atoms.lastIndex) { before, last -> before + 1..last }
        var kept = splits
        fun put(atoms: IntRange, isNeeded: Boolean) {
            val split = splitOf(line, atoms, cuts)
            kept = kept.filter { it.key != split.key } + listOfNotNull(split.takeIf { isNeeded })
        }
        for (group in groups) {
            if (group.first == group.last) continue
            put(group, isNeeded = (group.first until group.last).any { cuts[it] != line.joints[it].isCut || isDoubtful(line, it, joined = false) })
        }
        // Separators that are right, but not without doubt.
        var first = 0
        ends.forEachIndexed { i, end ->
            val isRight = isDoubtful(line, end, joined = false)
            if (isRight && ends.getOrNull(i + 1)?.let { isDoubtful(line, it, joined = false) } == true) return@forEachIndexed
            if (isRight) put(groups[first].first..groups[i + 1].last, isNeeded = true)
            first = i + 1
        }
        val names = ArtistNames(kept)
        // Whatever else was said of parts of it, this is how the user wants it.
        return if (names.cuts(line) == cuts) names else ArtistNames(kept + splitOf(line, line.atoms.indices, cuts))
    }

    /** Without anything the user said of [text] or a name in it. */
    fun without(text: String): ArtistNames {
        val said = matches(ArtistRules.read(text)).mapTo(HashSet()) { it.rule.split }
        return if (said.isEmpty()) this else ArtistNames(splits - said)
    }

    /**
     * The names that others may have for [name], one that [split] gave, as several artists: those around each
     * "&", which can be written without spaces too, and those the rules would tell apart in what the user
     * said is one.
     */
    fun apart(name: String): List<String> {
        val byTheRules = if (rules.isEmpty()) listOf(name) else Automatic.split(name)
        return byTheRules.flatMap { it.split('&', '＆') }.map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun splitOf(line: ArtistRules.Line, atoms: IntRange, cuts: List<Boolean>) =
        ArtistSplit(line.name(atoms.first, atoms.last), artists(line, cuts, atoms))

    /** What stands between the joints of [line] that are [cuts], from one of its [atoms] to another. */
    private fun artists(line: ArtistRules.Line, cuts: List<Boolean>, atoms: IntRange = line.atoms.indices): List<String> {
        val names = mutableListOf<String>()
        var first = atoms.first
        for (last in atoms) {
            if (last < atoms.last && !cuts[last]) continue
            names += line.name(first, last)
            first = last + 1
        }
        return names.filter { it.isNotEmpty() }
    }

    /** Which joints of [line] separate artists. */
    private fun cuts(line: ArtistRules.Line): List<Boolean> {
        val said = if (rules.isEmpty()) emptyList() else counting(matches(line))
        if (said.isEmpty()) return line.joints.map { it.isCut }
        val cuts = BooleanArray(line.joints.size)
        // What is between those names is told by itself, as if they weren't there.
        var next = 0
        fun byTheRules(last: Int) {
            if (next < last) {
                val from = line.atoms[next].first
                val rest = ArtistRules.read(line.text.substring(from, line.atoms[last].last + 1)).joints.filter { it.isCut }
                for (i in next until last) {
                    val joint = line.joints[i].range
                    cuts[i] = rest.any { it.range.first + from <= joint.last && it.range.last + from >= joint.first }
                }
            }
        }
        for (match in said.sortedBy { it.start }) {
            byTheRules(match.atoms.first - 1)
            if (match.atoms.first > 0) cuts[match.atoms.first - 1] = true
            for (i in match.atoms.first until match.atoms.last) cuts[i] = match.cuts(line.joints[i])
            if (match.atoms.last < cuts.size) cuts[match.atoms.last] = true
            next = match.atoms.last + 1
        }
        byTheRules(line.atoms.lastIndex)
        return cuts.asList()
    }

    /** Everywhere in [line] that a name stands which the user said something of. */
    private fun matches(line: ArtistRules.Line): List<Match> {
        if (line.joints.isEmpty()) return emptyList()
        val found = mutableListOf<Match>()
        for (rule in rules) {
            val name = rule.split.name
            var at = line.text.indexOf(name, ignoreCase = true)
            while (at >= 0) {
                val first = line.atoms.indexOfFirst { it.first == at }
                val end = at + name.length
                val last = line.atoms.indexOfFirst { it.last + 1 >= end }
                if (first in 0..<last && line.name(first, last).length == name.length) found += Match(rule, at, first..last)
                at = line.text.indexOf(name, at + 1, ignoreCase = true)
            }
        }
        return found
    }

    /** Those of the [matches] that count, where some overlap. */
    private fun counting(matches: List<Match>): List<Match> {
        if (matches.size < 2) return matches
        val counting = mutableListOf<Match>()
        for (match in matches.sortedWith(compareByDescending<Match> { it.length }.thenBy { it.start })) {
            if (counting.none { it.atoms.first <= match.atoms.last && match.atoms.first <= it.atoms.last }) counting += match
        }
        return counting
    }

    override fun equals(other: Any?): Boolean = other is ArtistNames && other.splits == splits
    override fun hashCode(): Int = splits.hashCode()

    companion object {
        /** By the rules alone. */
        val Automatic = ArtistNames(emptyList())

        private val slashes = setOf("/", "／")

        private val ArtistSplit.key: String get() = name.trim().lowercase()

        /** The tag that names the song's artists: the one with several values when it has one, else its artist. */
        fun textOf(song: Song): String? = song.artists ?: song.artist

        /** Where each of [names] sits in [text] (the artist line as shown), in order; names not found are left out. */
        fun ranges(text: String, names: List<String>): List<Pair<String, IntRange>> {
            var from = 0
            return names.mapNotNull { name ->
                val at = text.indexOf(name, from, ignoreCase = true).takeIf { it >= 0 }
                    ?: text.indexOf(name, ignoreCase = true).takeIf { it >= 0 }
                    ?: return@mapNotNull null
                from = at + name.length
                name to (at until at + name.length)
            }
        }

        /** Where the artists of [split] are in its name; null when they aren't, one after the other. */
        private fun places(split: ArtistSplit): List<IntRange>? {
            var from = 0
            return split.artists.map { artist ->
                val at = split.name.indexOf(artist, from, ignoreCase = true)
                if (artist.isEmpty() || at < 0) return null
                from = at + artist.length
                at until from
            }.ifEmpty { null }
        }
    }
}
