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
 *
 * That a name is split just as the rules split it can be said as well. It changes nothing, and so never
 * stands in the way of what is said of another name; the name is only not doubtful any more.
 */
class ArtistNames(splits: Collection<ArtistSplit>) {
    private class Rule(val split: ArtistSplit, val line: ArtistRules.Line, val cuts: List<Boolean>) {
        /** Whether it only says that the rules are right to separate at everything in the name. */
        val isConfirming: Boolean = cuts.indices.all { cuts[it] && line.joints[it].isCut }
        private val artists = line.atoms.runs(cuts).map { line.atoms[it.first].first..line.atoms[it.last].last }

        /** Whether what is at [place] in the name separates artists. */
        fun cutsAt(place: Int): Boolean = artists.none { place in it }
    }

    private val rules = splits.associateBy { it.key }.values.mapNotNull(::ruleOf)

    /** By name, each once: of two for a name the last one. */
    val splits: List<ArtistSplit> = rules.map { it.split }

    /** A name the user said something of, from one atom of a line to another. */
    private class Match(val rule: Rule, val start: Int, val atoms: IntRange) {
        val length: Int get() = rule.split.name.length

        /** Whether the joint after the atom [i] is within the name. */
        operator fun contains(i: Int): Boolean = i >= atoms.first && i < atoms.last
        fun cuts(joint: ArtistRules.Joint): Boolean = rule.cutsAt(joint.range.first - start)
    }

    /** The artists [text] names, in order, without repeats (case ignored). */
    fun split(text: String?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        val line = ArtistRules.read(text)
        return artists(line, cuts(line)).distinctBy { it.lowercase() }
    }

    /** Where each artist that [text] names stands in it, in order; one named twice is there twice. */
    fun places(text: String): List<Pair<String, IntRange>> {
        val line = ArtistRules.read(text)
        return line.atoms.runs(cuts(line)).mapNotNull { atoms ->
            val name = line.name(atoms.first, atoms.last)
            val start = line.atoms[atoms.first].first
            if (name.isEmpty()) null else name to (start until start + name.length)
        }
    }

    /** The song's artists. */
    fun of(song: Song): List<String> = split(textOf(song))

    /**
     * Where the song's artists are in its artist line as shown. When none of them is there, the line is split by
     * itself, and what is found leads to the song's artist that it is a part of: "VISUAL ARTS" when the file has
     * that and "Key" as two values that the user said are one.
     */
    fun links(song: Song): List<Pair<String, IntRange>> {
        val shown = song.artist ?: return emptyList()
        val artists = of(song)
        return ranges(shown, artists).ifEmpty {
            ranges(shown, split(shown)).map { (name, range) ->
                (artists.firstOrNull { artist -> apart(artist).any { it.equals(name, ignoreCase = true) } } ?: name) to range
            }
        }
    }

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
    fun splitsIn(text: String): List<ArtistSplit> = said(matches(ArtistRules.read(text))).map { it.rule.split }

    /**
     * Whether the rules may well be wrong about [text], and the user hasn't said anything of it yet: where they
     * keep something in a name that can separate as well, or separate at a " / " with foreign names on both
     * sides, unless the app itself has [joined] several values with it.
     */
    fun isDoubtful(text: String, joined: Boolean = false): Boolean = doubtful(ArtistRules.read(text), joined).isNotEmpty()

    /** The joints of [line] in doubt. One next to a name the user said something of isn't: that name ends there. */
    private fun doubtful(line: ArtistRules.Line, joined: Boolean): List<Int> {
        val doubtful = line.joints.indices.filter { isDoubtful(line, it, joined) }.ifEmpty { return emptyList() }
        val said = said(matches(line))
        return doubtful.filter { joint -> said.none { joint in it.atoms.first - 1..it.atoms.last } }
    }

    private fun isDoubtful(line: ArtistRules.Line, at: Int, joined: Boolean): Boolean {
        val joint = line.joints[at]
        if (!joint.isCut) return true
        return !joined && line.text.substring(joint.range).let { it.first().isWhitespace() && it.last().isWhitespace() && it.trim() in slashes } &&
            !line.name(at).hasCjk() && !line.name(at + 1).hasCjk()
    }

    /**
     * With the user's word that [text] is split at those of its separators where [cuts] says so (see [read]);
     * [joined] as for [isDoubtful]. It is kept by the names it is about, as short as they can be, so that it
     * counts in other tags too: what the rules tell right without doubt isn't kept.
     */
    fun with(text: String, cuts: List<Boolean>, joined: Boolean = false): ArtistNames {
        val line = ArtistRules.read(text)
        require(cuts.size == line.joints.size)
        if (cuts.isEmpty()) return this
        var names = this
        // A name that was overlapped by one that is said anew may count now.
        for (attempt in 0..cuts.size) {
            names = names.withNames(line, cuts, joined)
            if (names.cuts(line) == cuts) break
        }
        // Whatever else was said of parts of it, this is how the user wants it.
        if (names.cuts(line) != cuts) names = ArtistNames(names.splits + splitOf(line, line.atoms.indices, cuts))
        // Separators that are right, but not without doubt.
        val left = names.doubtful(line, joined)
        val confirmed = left.filter { it - 1 !in left }.map { first ->
            val last = generateSequence(first) { it + 1 }.first { it + 1 !in left }
            splitOf(line, first..last + 1, cuts)
        }
        return if (confirmed.isEmpty()) names else ArtistNames(names.splits + confirmed)
    }

    /** With each name in [line] that has a separator which doesn't separate, or that the rules get wrong. */
    private fun withNames(line: ArtistRules.Line, cuts: List<Boolean>, joined: Boolean): ArtistNames {
        val said = counting(matches(line))
        val now = cuts(line)
        // Where the names on both sides have nothing to do with each other.
        val ends = cuts.indices.map { at -> cuts[at] && (line.joints[at].isCut || now[at]) && said.none { at in it } }
        var kept = splits
        for (atoms in line.atoms.runs(ends)) {
            if (atoms.first == atoms.last) continue
            val split = splitOf(line, atoms, cuts)
            val isNeeded = (atoms.first until atoms.last).any { cuts[it] != line.joints[it].isCut || isDoubtful(line, it, joined) }
            kept = kept.filter { it.key != split.key }.map { it.following(split) } + listOfNotNull(split.takeIf { isNeeded })
        }
        return ArtistNames(kept)
    }

    /** Without anything the user said of [text] or a name in it. */
    fun without(text: String): ArtistNames {
        val said = matches(ArtistRules.read(text)).mapTo(HashSet()) { it.rule.split }
        if (said.isEmpty()) return this
        return ArtistNames(
            said.sortedBy { it.name.length }.fold(splits - said) { kept, split ->
                val line = ArtistRules.read(split.name)
                val automatic = splitOf(line, line.atoms.indices, line.joints.map { it.isCut })
                kept.map { it.following(automatic) }
            }.filter { it in splits || Automatic.read(it.name).cuts != ruleOf(it)?.cuts },
        )
    }

    /**
     * This, with the name of [other] split as that says wherever it stands by itself in this longer name, so that
     * a name is the same everywhere. Where it is only a part of an artist's name, it is left alone, and so is
     * what only confirms the rules, as that stands in the way of nothing.
     */
    private fun ArtistSplit.following(other: ArtistSplit): ArtistSplit {
        if (name.length <= other.name.length) return this
        val rule = ruleOf(this)?.takeIf { !it.isConfirming } ?: return this
        val changed = rule.cuts.toMutableList()
        for (match in ArtistNames(listOf(other)).matches(rule.line)) {
            val (first, last) = match.atoms.first to match.atoms.last
            if ((first > 0 && !rule.cuts[first - 1]) || (last < rule.cuts.size && !rule.cuts[last])) continue
            for (i in first until last) changed[i] = match.cuts(rule.line.joints[i])
        }
        return if (changed == rule.cuts) this else splitOf(rule.line, rule.line.atoms.indices, changed)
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

    /** What stands between the joints of [line] that are [cuts]. */
    private fun artists(line: ArtistRules.Line, cuts: List<Boolean>): List<String> =
        line.atoms.runs(cuts).map { line.name(it.first, it.last) }.filter { it.isNotEmpty() }

    /** Which joints of [line] separate artists. */
    private fun cuts(line: ArtistRules.Line): List<Boolean> {
        val said = counting(matches(line))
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
        if (rules.isEmpty() || line.joints.isEmpty()) return emptyList()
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

    /** Those of the [matches] that change how a line is split, where some overlap. */
    private fun counting(matches: List<Match>): List<Match> {
        val counting = mutableListOf<Match>()
        for (match in matches.sortedWith(compareByDescending<Match> { it.length }.thenBy { it.start })) {
            if (match.rule.isConfirming) continue
            if (counting.none { it.atoms.first <= match.atoms.last && match.atoms.first <= it.atoms.last }) counting += match
        }
        return counting
    }

    /** Those of the [matches] that count or confirm the rules. */
    private fun said(matches: List<Match>): List<Match> = counting(matches) + matches.filter { it.rule.isConfirming }

    override fun equals(other: Any?): Boolean = other is ArtistNames && other.splits == splits
    override fun hashCode(): Int = splits.hashCode()

    companion object {
        /** By the rules alone. */
        val Automatic = ArtistNames(emptyList())

        private val slashes = setOf("/", "／")

        /** The same for names that are found as the same, ignoring case. */
        private val ArtistSplit.key: String
            get() = String(CharArray(name.length) { name[it].uppercaseChar().lowercaseChar() }).trim()

        /** From one to another of these, up to and after each of the [cuts] between them. */
        private fun List<*>.runs(cuts: List<Boolean>): List<IntRange> {
            val ends = cuts.indices.filter { cuts[it] }
            return if (isEmpty()) emptyList() else (listOf(-1) + ends).zip(ends + lastIndex) { before, last -> before + 1..last }
        }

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

        /** What [split] says of the separators in its name; null when there are none, or its artists aren't between them. */
        private fun ruleOf(split: ArtistSplit): Rule? {
            val line = ArtistRules.read(split.name)
            val cuts = MutableList(line.joints.size) { true }
            var next = 0
            for (artist in split.artists) {
                while (next < line.atoms.size && line.name(next).isEmpty()) next++
                val last = (next..line.atoms.lastIndex).firstOrNull { line.name(next, it).equals(artist, ignoreCase = true) } ?: return null
                for (i in next until last) cuts[i] = false
                next = last + 1
            }
            val isWhole = (next..line.atoms.lastIndex).all { line.name(it).isEmpty() }
            return if (cuts.isEmpty() || next == 0 || !isWhole) null else Rule(split, line, cuts)
        }

        /** The [cuts] of the whole [line], for the name from one of its [atoms] to another. */
        private fun splitOf(line: ArtistRules.Line, atoms: IntRange, cuts: List<Boolean>): ArtistSplit {
            val name = line.name(atoms.first, atoms.last)
            val own = ArtistRules.read(name)
            val within = cuts.subList(atoms.first, atoms.last)
            return ArtistSplit(name, own.atoms.runs(within).map { own.name(it.first, it.last) }.filter { it.isNotEmpty() })
        }
    }
}
