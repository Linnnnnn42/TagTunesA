package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongPlayStats
import java.text.Collator
import java.util.Locale

enum class SearchField { Title, Artist, Lyrics }

enum class SortOrder { Title, Artist, DateAdded, Duration, PlayCount, Shuffle }

object SongSearch {
    private const val OPENING_QUOTES = "\"“「『"
    private const val CLOSING_QUOTES = "\"”」』"

    /** One part of a query: a word, or a phrase in quotes ([exact]). */
    data class Term(val text: String, val exact: Boolean = false)

    /**
     * Keeps songs that match every term of [query] (see [terms]), each in any of the selected
     * [fields]. A blank query returns every song.
     *
     * A term is contained (case-insensitively) in the field; a term in quotes is an exact match
     * instead: the whole title, one of the artists (see [ArtistNames]), whatever widths the name is
     * written with (see [TitleText.key]), or the artist tag as a whole, or a whole word of the lyrics.
     * An artist with several names is found by each of them, whichever one the song has (see [ShownArtists]).
     */
    fun filter(songs: List<Song>, query: String, fields: Set<SearchField>, artists: ShownArtists): List<Song> {
        val terms = terms(query)
        if (terms.isEmpty()) return songs
        val effectiveFields = fields.ifEmpty { setOf(SearchField.Title) }
        val namesArtist = ArtistMatches(artists)
        return songs.filter { song ->
            terms.all { term ->
                effectiveFields.any { field ->
                    if (term.exact) matchesExactly(song, field, term, artists, namesArtist) else matches(song, field, term.text, artists)
                }
            }
        }
    }

    /**
     * The terms of [query], the way search engines read one: words separated by spaces, and
     * phrases in quotes ("…", “…”, 「…」, 『…』) that may hold spaces. A quote left open while
     * typing doesn't count yet: its words are plain words.
     */
    fun terms(query: String): List<Term> {
        val terms = mutableListOf<Term>()
        var i = 0
        while (i < query.length) {
            val c = query[i]
            when {
                c.isWhitespace() -> i++
                c in OPENING_QUOTES -> {
                    val close = query.indexOfAny(CLOSING_QUOTES.toCharArray(), i + 1)
                    if (close < 0) {
                        i++ // an open quote: what follows is read as plain words
                    } else {
                        query.substring(i + 1, close).trim().takeIf { it.isNotEmpty() }?.let { terms += Term(it, exact = true) }
                        i = close + 1
                    }
                }
                else -> {
                    var end = i
                    while (end < query.length && !query[end].isWhitespace() && query[end] !in OPENING_QUOTES) end++
                    terms += Term(query.substring(i, end))
                    i = end
                }
            }
        }
        return terms
    }

    /** [text] as an exact term, the way [terms] reads one. */
    fun quoted(text: String): String = "\"$text\""

    /**
     * [name] as an exact term for the artists. A quote mark in it would end the term, and as names are compared
     * without them (see [TitleText.key]) it is left out, unless the name is nothing without.
     */
    fun quotedArtist(name: String): String {
        val plain = name.filterNot { it in OPENING_QUOTES || it in CLOSING_QUOTES }
        return quoted(if (TitleText.key(plain) == TitleText.key(name)) plain else name)
    }

    /** A query that finds all of [terms]: phrases with spaces in them are quoted. */
    fun queryOf(terms: List<String>): String =
        terms.map { it.trim() }.filter { it.isNotEmpty() }
            .joinToString(" ") { if (it.any(Char::isWhitespace)) quoted(it) else it }

    private fun matches(song: Song, field: SearchField, q: String, artists: ShownArtists): Boolean = when (field) {
        SearchField.Title -> song.title.contains(q, ignoreCase = true)
        SearchField.Artist ->
            song.artist?.contains(q, ignoreCase = true) == true ||
                song.artists?.contains(q, ignoreCase = true) == true ||
                artists.mergedOf(song).let { merged ->
                    merged.isNotEmpty() && (
                        artists.line(song)?.contains(q, ignoreCase = true) == true ||
                            merged.any { artist -> artist.names.any { it.contains(q, ignoreCase = true) } }
                        )
                }

        SearchField.Lyrics -> song.lyricsSearchText?.contains(q, ignoreCase = true) == true
    }

    private fun matchesExactly(song: Song, field: SearchField, term: Term, artists: ShownArtists, namesArtist: ArtistMatches): Boolean = when (field) {
        SearchField.Title -> song.title.trim().equals(term.text, ignoreCase = true)
        SearchField.Artist ->
            song.artist?.trim().equals(term.text, ignoreCase = true) || namesArtist(song, term) ||
                artists.line(song)?.trim().equals(term.text, ignoreCase = true)

        SearchField.Lyrics -> song.lyricsSearchText?.let { containsWord(it, term.text) } == true
    }

    /**
     * Whether one of a song's artists is the one an exact term asks for. Many songs have the same artist tag, and
     * telling its artists apart takes time: for the length of one search, each tag is only looked at once.
     */
    private class ArtistMatches(private val artists: ShownArtists) {
        /** What a term asks for, and which artist tags name that. */
        private inner class Asked(term: Term) {
            val key = artists.keyOf(term.text)
            val byTag = HashMap<String?, Boolean>()
        }

        private val byTerm = HashMap<Term, Asked>()

        operator fun invoke(song: Song, term: Term): Boolean {
            val asked = byTerm.getOrPut(term) { Asked(term) }
            return asked.byTag.getOrPut(ArtistNames.textOf(song)) {
                artists.names.of(song).any { it.equals(term.text, ignoreCase = true) || artists.keyOf(it) == asked.key }
            }
        }
    }

    /** True when [word] appears in [text] with no letter or digit right before or after it. */
    private fun containsWord(text: String, word: String): Boolean {
        var at = text.indexOf(word, ignoreCase = true)
        while (at >= 0) {
            val end = at + word.length
            val before = text.getOrNull(at - 1)
            val after = text.getOrNull(end)
            if (before?.isLetterOrDigit() != true && after?.isLetterOrDigit() != true) return true
            at = text.indexOf(word, at + 1, ignoreCase = true)
        }
        return false
    }

    /**
     * Sorts [songs] by [order]; [stats] (songId -> play stats) is needed for [SortOrder.PlayCount],
     * and [shuffleSeed] picks the order of [SortOrder.Shuffle]. By artist it goes by what [artists] shows.
     *
     * The shuffled order ranks each song by a hash of the seed and its id alone, so with the same
     * seed it stays the same however the library changes: a new song lands somewhere in it and
     * the others keep their order.
     */
    fun sort(
        songs: List<Song>,
        order: SortOrder,
        stats: Map<Long, SongPlayStats> = emptyMap(),
        locale: Locale = Locale.getDefault(),
        shuffleSeed: Long = 0L,
        artists: ShownArtists = ShownArtists.Plain,
    ): List<Song> {
        val collator = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
        val byTitle = Comparator<Song> { a, b -> collator.compare(a.title, b.title) }
        val changed = if (order == SortOrder.Artist) artists.changedLines(songs) else emptyMap()
        fun artistOf(song: Song): String? = if (changed.isEmpty()) song.artist else changed[song.id] ?: song.artist
        val comparator = when (order) {
            SortOrder.Title -> byTitle
            SortOrder.Artist -> Comparator<Song> { a, b ->
                // Songs without an artist go last.
                val first = artistOf(a)
                val second = artistOf(b)
                when {
                    first == null && second == null -> 0
                    first == null -> 1
                    second == null -> -1
                    else -> collator.compare(first, second)
                }
            }.then(byTitle)

            SortOrder.DateAdded -> compareByDescending<Song> { it.dateAdded }.then(byTitle)
            SortOrder.Duration -> compareBy<Song> { it.durationMs }.then(byTitle)
            // Most played first; among equals, the one played last comes first.
            SortOrder.PlayCount -> compareByDescending<Song> { stats[it.id]?.playCount ?: 0 }
                .thenByDescending { stats[it.id]?.lastPlayedAt ?: 0L }
                .then(byTitle)

            SortOrder.Shuffle -> compareBy<Song> { shuffleRank(shuffleSeed, it.id) }
                .then(byTitle)
                .thenBy { it.id }
        }
        return songs.sortedWith(comparator)
    }

    /** A song's place in the shuffled order: [id] mixed with [seed] (SplitMix64's finalizer). */
    internal fun shuffleRank(seed: Long, id: Long): Long {
        var z = seed + id * -0x61c8864680b583ebL // the golden ratio, spreading neighbouring ids apart
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }
}
