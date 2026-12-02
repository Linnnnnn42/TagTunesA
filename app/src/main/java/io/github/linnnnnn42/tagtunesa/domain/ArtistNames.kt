package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song

/**
 * Splits an artist tag into the artists it names: "周杰伦/费玉清", "A; B", "A feat. B" and
 * "A (ft. B)" all name two. "&" and "," are left alone, since they are part of many names
 * (Simon & Garfunkel; Earth, Wind & Fire), and so is a "/" between two tiny all-capital words (AC/DC).
 */
object ArtistNames {
    private val separators = Regex(
        """\s*(?:[/／、;；\u0000]|(?:\s+[(（\[]?|[(（\[])\s*(?:feat\.?|ft\.?|featuring)\s+)\s*""",
        RegexOption.IGNORE_CASE,
    )

    /** "AC/DC" and the like: a slash between two words of at most two capital letters. */
    private val tightSlash = Regex("""(?<![A-Za-z])([A-Z]{1,2})/([A-Z]{1,2})(?![A-Za-z])""")
    private const val KEPT_SLASH = 'E000'

    /** The artists [text] names, in order, without repeats (case ignored). */
    fun split(text: String?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        val guarded = tightSlash.replace(text) { "${it.groupValues[1]}$KEPT_SLASH${it.groupValues[2]}" }
        return guarded.split(separators)
            .map { part -> part.replace(KEPT_SLASH, '/').trim().trimUnmatchedBracket().trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
    }

    /** The song's artists: from its multi-value artist tag when it has one, else from its artist. */
    fun of(song: Song): List<String> = split(song.artists ?: song.artist)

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
