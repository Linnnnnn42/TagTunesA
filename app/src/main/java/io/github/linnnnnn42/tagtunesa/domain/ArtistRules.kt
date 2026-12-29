package io.github.linnnnnn42.tagtunesa.domain

/**
 * The general rules that split an artist tag into the artists it names: "周杰伦/费玉清", "A; B", "A feat. B"
 * and "A (ft. B)" all name two. A "/" between two tiny all-capital words is left alone (AC/DC). A "," tells
 * artists apart as well, unless it looks like part of a name (Earth, Wind & Fire; Tyler, The Creator); see
 * [commas]. An "&" is part of many names, so only its spaces and what is next to it tell:
 * - without spaces it separates (Rihanna&Calvin Harris), but not two tiny all-capital words (G&G);
 * - with spaces it separates only next to a name with a Chinese character (AZmusic & 小米科技), and is
 *   part of the name otherwise (Simon & Garfunkel).
 *
 * They have no list of names, so a rare name may be told wrong; the user's word on it is in [ArtistNames],
 * which is what everything else asks.
 */
internal object ArtistRules {
    private val separators = Regex(
        """\s*(?:[/／、;；\u0000]|(?:\s+[(（\[]?|[(（\[])\s*(?:feat\.?|ft\.?|featuring)\s+)\s*""",
        RegexOption.IGNORE_CASE,
    )

    /** "AC/DC" and the like: a slash between two words of at most two capital letters. */
    private val tightSlash = Regex("""(?<![A-Za-z])([A-Z]{1,2})/([A-Z]{1,2})(?![A-Za-z])""")
    private const val KEPT_SLASH = '\uE000'

    /** A comma, but not one inside a number (10,000 Maniacs). */
    private val comma = Regex("""(?<![0-9])[,，]|[,，](?![0-9])""")

    /** What joins the last name of a list to the others, besides an "&" with spaces: "A, B and C". */
    private val lastJoiner = Regex("""\band\b""", RegexOption.IGNORE_CASE)

    /** A side of "G&G" or "C&K", which is one name. */
    private val tinyCapitals = Regex("[A-Z]{1,2}")

    /** What follows a comma that is part of a name: "Tyler, The Creator", "Sammy Davis, Jr.". */
    private val nameEnding = Regex("""^\s*(?:the\s|jr\b)""", RegexOption.IGNORE_CASE)

    /** Something in an artist tag that could stand between two artists, spaces included; [isCut] if it does by the rules. */
    class Joint(val range: IntRange, val isCut: Boolean)

    /** An artist tag taken apart at everything that could separate artists: [joints] are between the [atoms]. */
    class Line(val text: String, val atoms: List<IntRange>, val joints: List<Joint>) {
        /** What stands from the atom [first] to the atom [last]. */
        fun name(first: Int, last: Int = first): String =
            text.substring(atoms[first].first, atoms[last].last + 1).trimUnmatchedBracket().trim()
    }

    fun read(text: String): Line {
        // Of the same length, so that places in it are those in the text.
        val guarded = tightSlash.replace(text) { "${it.groupValues[1]}$KEPT_SLASH${it.groupValues[2]}" }
        val found = mutableListOf<Joint>()
        var start = 0
        for (separator in separators.findAll(guarded)) {
            found += jointsWithin(guarded, start, separator.range.first)
            found += Joint(separator.range, isCut = true)
            start = separator.range.last + 1
        }
        found += jointsWithin(guarded, start, guarded.length)
        return line(text, found)
    }

    /** The joints of [text] with the spaces around them, and those next to each other as one. */
    private fun line(text: String, found: List<Joint>): Line {
        val joints = mutableListOf<Joint>()
        var start = text.indices.firstOrNull { !text[it].isWhitespace() } ?: return Line(text, emptyList(), emptyList())
        var end = text.indexOfLast { !it.isWhitespace() }
        for (joint in found) {
            var from = joint.range.first
            var to = joint.range.last
            while (from > 0 && text[from - 1].isWhitespace()) from--
            while (to < text.lastIndex && text[to + 1].isWhitespace()) to++
            val before = joints.lastOrNull()
            when {
                // At either end it separates nothing, or is part of the name there.
                from <= start -> if (joint.isCut) start = to + 1
                to >= end -> if (joint.isCut) end = minOf(end, from - 1)
                before != null && before.range.last + 1 >= from ->
                    joints[joints.lastIndex] = Joint(before.range.first..to, before.isCut || joint.isCut)
                else -> joints += Joint(from..to, joint.isCut)
            }
        }
        // What was next to a separator at the end.
        while (joints.isNotEmpty() && joints.last().range.last >= end) {
            val last = joints.removeAt(joints.lastIndex)
            if (last.isCut) end = minOf(end, last.range.first - 1)
        }
        if (start > end) return Line(text, emptyList(), emptyList())
        val starts = listOf(start) + joints.map { it.range.last + 1 }
        val ends = joints.map { it.range.first - 1 } + end
        return Line(text, starts.zip(ends) { from, to -> from..to }, joints)
    }

    /** The joints of the part of [guarded] up to [to] that has no separators but "&" and commas. */
    private fun jointsWithin(guarded: String, from: Int, to: Int): List<Joint> {
        val part = guarded.substring(from, to)
        val joints = part.indices.filter { part[it] == KEPT_SLASH }.mapTo(mutableListOf()) { Joint(it..it, isCut = false) }
        val ampersands = ampersands(part)
        joints += ampersands
        val cuts = ampersands.filter { it.isCut }.map { it.range.first }
        (listOf(-1) + cuts).zip(cuts + part.length) { before, after ->
            joints += commas(part.substring(before + 1, after)).map { Joint(it.range.moved(before + 1), it.isCut) }
        }
        return joints.map { Joint(it.range.moved(from), it.isCut) }.sortedBy { it.range.first }
    }

    private fun IntRange.moved(by: Int) = first + by..last + by

    /** Each "&" of [part] with a name on both sides, told by the names right next to it, up to the next "&" or comma. */
    private fun ampersands(part: String): List<Joint> {
        if (part.none(::isAmpersand)) return emptyList()
        val edges = (part.indices.filter { isAmpersand(part[it]) } + comma.findAll(part).map { it.range.first }).sorted()
        return (listOf(-1) + edges + part.length).zipWithNext().zipWithNext { (from, at), (_, to) ->
            val before = part.substring(from + 1, at)
            val after = part.substring(at + 1, to)
            if (!isAmpersand(part[at]) || before.isBlank() || after.isBlank()) return@zipWithNext null
            Joint(at..at, separates(before, after, isTight(part, at)))
        }.filterNotNull()
    }

    /** Whether an "&" between [before] and [after] stands between two artists rather than within a name. */
    private fun separates(before: String, after: String, isTight: Boolean): Boolean =
        if (isTight) !(isTinyCapitals(before) && isTinyCapitals(after)) else before.hasHan() || after.hasHan()

    private fun isTinyCapitals(name: String): Boolean = tinyCapitals.matches(name.trim().trimUnmatchedBracket())

    private fun isAmpersand(c: Char): Boolean = c == '&' || c == '＆'

    /** Whether what is at [at] has no space on either side. */
    private fun isTight(text: String, at: Int): Boolean =
        text.getOrNull(at - 1)?.isWhitespace() != true && text.getOrNull(at + 1)?.isWhitespace() != true

    /**
     * The commas of [part]. They separate, but not where they look like part of a name: with an "&" with spaces
     * or "and" to come, or right before "The …" or "Jr.". Names in Chinese, Japanese or Korean aren't written
     * that way, so a comma next to one always separates, and an "&" beyond one doesn't count.
     */
    private fun commas(part: String): List<Joint> {
        val commas = comma.findAll(part).map { it.range.first }.toList()
        // The text between the commas: pieces[i] ends at commas[i].
        val pieces = (listOf(-1) + commas).zip(commas + part.length) { from, to -> part.substring(from + 1, to) }
        return commas.mapIndexed { i, at ->
            val following = pieces.drop(i + 1).takeWhile { !it.hasCjk() }
            val isWithinName = !pieces[i].hasCjk() && following.isNotEmpty() &&
                (nameEnding.containsMatchIn(following.first()) || following.any(::hasLastJoiner))
            Joint(at..at, isCut = !isWithinName)
        }
    }

    /** An "&" without spaces is within a name by now (G&G), and doesn't join a list. */
    private fun hasLastJoiner(piece: String): Boolean =
        lastJoiner.containsMatchIn(piece) || piece.indices.any { isAmpersand(piece[it]) && !isTight(piece, it) }

    fun String.hasCjk(): Boolean = any(LrcParser::isCjk)

    /** Whether there is a Chinese character, rare ones that take two [Char]s included; kana and hangul aren't. */
    private fun String.hasHan(): Boolean =
        codePoints().anyMatch { Character.UnicodeScript.of(it) == Character.UnicodeScript.HAN }

    /** Drops the ")" left over from "A (feat. B)". */
    fun String.trimUnmatchedBracket(): String {
        val closer = lastOrNull() ?: return this
        val opener = when (closer) {
            ')' -> '('
            '）' -> '（'
            ']' -> '['
            else -> return this
        }
        return if (count { it == opener } < count { it == closer }) dropLast(1) else this
    }
}
