package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongPlayStats
import java.text.Collator
import java.util.Locale

enum class SearchField { Title, Artist, Lyrics }

enum class SortOrder { Title, Artist, DateAdded, Duration, PlayCount }

object SongSearch {
    private const val OPENING_QUOTES = "\"“「『"
    private const val CLOSING_QUOTES = "\"”」』"

    /**
     * Keeps songs where [query] is contained (case-insensitively) in any of the selected [fields].
     * A blank query returns every song.
     *
     * A query in quotes ("…", “…”, 「…」) asks for an exact match instead: the whole title, one of
     * the artists (see [ArtistNames]) or the artist tag as a whole, or a whole word of the lyrics.
     */
    fun filter(songs: List<Song>, query: String, fields: Set<SearchField>): List<Song> {
        val trimmed = query.trim()
        val exact = exactPhrase(trimmed)
        val q = exact ?: trimmed
        if (q.isEmpty()) return songs
        val effectiveFields = fields.ifEmpty { setOf(SearchField.Title) }
        return songs.filter { song ->
            effectiveFields.any { field ->
                if (exact != null) matchesExactly(song, field, q) else matches(song, field, q)
            }
        }
    }

    /** The text inside the quotes when [query] is quoted as a whole, else null. */
    fun exactPhrase(query: String): String? {
        val q = query.trim()
        if (q.length < 2 || q.first() !in OPENING_QUOTES || q.last() !in CLOSING_QUOTES) return null
        return q.substring(1, q.length - 1).trim()
    }

    /** [text] as an exact query, the way [filter] reads one. */
    fun quoted(text: String): String = "\"$text\""

    private fun matches(song: Song, field: SearchField, q: String): Boolean = when (field) {
        SearchField.Title -> song.title.contains(q, ignoreCase = true)
        SearchField.Artist ->
            song.artist?.contains(q, ignoreCase = true) == true ||
                song.artists?.contains(q, ignoreCase = true) == true

        SearchField.Lyrics -> song.lyricsSearchText?.contains(q, ignoreCase = true) == true
    }

    private fun matchesExactly(song: Song, field: SearchField, q: String): Boolean = when (field) {
        SearchField.Title -> song.title.trim().equals(q, ignoreCase = true)
        SearchField.Artist ->
            song.artist?.trim().equals(q, ignoreCase = true) ||
                ArtistNames.of(song).any { it.equals(q, ignoreCase = true) }

        SearchField.Lyrics -> song.lyricsSearchText?.let { containsWord(it, q) } == true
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

    /** Sorts [songs] by [order]; [stats] (songId -> play stats) is needed for [SortOrder.PlayCount]. */
    fun sort(
        songs: List<Song>,
        order: SortOrder,
        stats: Map<Long, SongPlayStats> = emptyMap(),
        locale: Locale = Locale.getDefault(),
    ): List<Song> {
        val collator = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
        val byTitle = Comparator<Song> { a, b -> collator.compare(a.title, b.title) }
        val comparator = when (order) {
            SortOrder.Title -> byTitle
            SortOrder.Artist -> Comparator<Song> { a, b ->
                // Songs without an artist go last.
                when {
                    a.artist == null && b.artist == null -> 0
                    a.artist == null -> 1
                    b.artist == null -> -1
                    else -> collator.compare(a.artist, b.artist)
                }
            }.then(byTitle)

            SortOrder.DateAdded -> compareByDescending<Song> { it.dateAdded }.then(byTitle)
            SortOrder.Duration -> compareBy<Song> { it.durationMs }.then(byTitle)
            // Most played first; among equals, the one played last comes first.
            SortOrder.PlayCount -> compareByDescending<Song> { stats[it.id]?.playCount ?: 0 }
                .thenByDescending { stats[it.id]?.lastPlayedAt ?: 0L }
                .then(byTitle)
        }
        return songs.sortedWith(comparator)
    }
}
