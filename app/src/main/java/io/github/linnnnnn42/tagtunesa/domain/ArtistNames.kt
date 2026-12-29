package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song

/**
 * Splits an artist tag into the artists it names: "周杰伦/费玉清", "A; B", "A feat. B" and
 * "A (ft. B)" all name two. A "/" between two tiny all-capital words is left alone (AC/DC). A "," tells
 * artists apart as well, unless it looks like part of a name (Earth, Wind & Fire; Tyler, The Creator); see
 * [splitCommas]. An "&" is part of many names, so only its spaces and what is next to it tell:
 * - without spaces it separates (Rihanna&Calvin Harris), but not two tiny all-capital words (G&G);
 * - with spaces it separates only next to a name with a Chinese character (AZmusic & 小米科技), and is
 *   part of the name otherwise (Simon & Garfunkel).
 *
 * These are general rules, without a list of names, so a rare name may be told wrong.
 */
object ArtistNames {
    private val separators = Regex(
        """\s*(?:[/／、;；\u0000]|(?:\s+[(（\[]?|[(（\[])\s*(?:feat\.?|ft\.?|featuring)\s+)\s*""",
        RegexOption.IGNORE_CASE,
    )

    /** "AC/DC" and the like: a slash between two words of at most two capital letters. */
    private val tightSlash = Regex("""(?<![A-Za-z])([A-Z]{1,2})/([A-Z]{1,2})(?![A-Za-z])""")
    private const val KEPT_SLASH = ''

    /** A comma, but not one inside a number (10,000 Maniacs). */
    private val comma = Regex("""(?<![0-9])[,，]|[,，](?![0-9])""")

    /** What joins the last name of a list to the others, besides an "&" with spaces: "A, B and C". */
    private val lastJoiner = Regex("""\band\b""", RegexOption.IGNORE_CASE)

    /** A side of "G&G" or "C&K", which is one name. */
    private val tinyCapitals = Regex("[A-Z]{1,2}")

    /** What follows a comma that is part of a name: "Tyler, The Creator", "Sammy Davis, Jr.". */
    private val nameEnding = Regex("""^\s*(?:the\s|jr\b)""", RegexOption.IGNORE_CASE)

    /** The artists [text] names, in order, without repeats (case ignored). */
    fun split(text: String?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        val guarded = tightSlash.replace(text) { "${it.groupValues[1]}$KEPT_SLASH${it.groupValues[2]}" }
        return guarded.split(separators)
            .flatMap(::splitAmpersands)
            .flatMap(::splitCommas)
            .map { part -> part.replace(KEPT_SLASH, '/').trim().trimUnmatchedBracket().trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
    }

    /** The song's artists: from its multi-value artist tag when it has one, else from its artist. */
    fun of(song: Song): List<String> = split(song.artists ?: song.artist)

    /**
     * The names around each "&" of [name], one that [split] gave: someone else may write "Simon & Garfunkel"
     * as two artists, or without the spaces.
     */
    fun aroundAmpersands(name: String): List<String> = name.split('&', '＆').map { it.trim() }.filter { it.isNotEmpty() }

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

    /** Splits [part] at each "&" that separates the names right next to it, up to the next "&" or comma. */
    private fun splitAmpersands(part: String): List<String> {
        if (part.none(::isAmpersand)) return listOf(part)
        val edges = part.indices.filter { isAmpersand(part[it]) } + comma.findAll(part).map { it.range.first }
        val names = mutableListOf<String>()
        var start = 0
        (listOf(-1) + edges.sorted() + part.length).zipWithNext().zipWithNext { (from, at), (_, to) ->
            if (isAmpersand(part[at]) && separates(part.substring(from + 1, at), part.substring(at + 1, to), isTight(part, at))) {
                names += part.substring(start, at)
                start = at + 1
            }
        }
        return names + part.substring(start)
    }

    /** Whether an "&" between [before] and [after] stands between two artists rather than within a name. */
    private fun separates(before: String, after: String, isTight: Boolean): Boolean = when {
        before.isBlank() || after.isBlank() -> false
        isTight -> !(isTinyCapitals(before) && isTinyCapitals(after))
        else -> before.hasHan() || after.hasHan()
    }

    private fun isTinyCapitals(name: String): Boolean = tinyCapitals.matches(name.trim().trimUnmatchedBracket())

    private fun isAmpersand(c: Char): Boolean = c == '&' || c == '＆'

    /** Whether what is at [at] has no space on either side. */
    private fun isTight(text: String, at: Int): Boolean =
        text.getOrNull(at - 1)?.isWhitespace() != true && text.getOrNull(at + 1)?.isWhitespace() != true

    /**
     * Splits [part] at its commas, but not at those that look like part of a name: with an "&" with spaces or
     * "and" to come, or right before "The …" or "Jr.". Names in Chinese, Japanese or Korean aren't
     * written that way, so a comma next to one always splits, and an "&" beyond one doesn't count.
     */
    private fun splitCommas(part: String): List<String> {
        val commas = comma.findAll(part).map { it.range.first }.toList()
        // The text between the commas: pieces[i] ends at commas[i].
        val pieces = (listOf(-1) + commas).zip(commas + part.length) { from, to -> part.substring(from + 1, to) }
        val names = mutableListOf<String>()
        var start = 0
        commas.forEachIndexed { i, at ->
            val following = pieces.drop(i + 1).takeWhile { !it.hasCjk() }
            val withinName = !pieces[i].hasCjk() && following.isNotEmpty() &&
                (nameEnding.containsMatchIn(following.first()) || following.any(::hasLastJoiner))
            if (!withinName) {
                names += part.substring(start, at)
                start = at + 1
            }
        }
        return names + part.substring(start)
    }

    /** An "&" without spaces is within a name by now (G&G), and doesn't join a list. */
    private fun hasLastJoiner(piece: String): Boolean =
        lastJoiner.containsMatchIn(piece) || piece.indices.any { isAmpersand(piece[it]) && !isTight(piece, it) }

    private fun String.hasCjk(): Boolean = any(LrcParser::isCjk)

    /** Whether there is a Chinese character, rare ones that take two [Char]s included; kana and hangul aren't. */
    private fun String.hasHan(): Boolean =
        codePoints().anyMatch { Character.UnicodeScript.of(it) == Character.UnicodeScript.HAN }

    /** Drops the ")" left over from "A (feat. B)". */
    private fun String.trimUnmatchedBracket(): String {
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
