package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongPlayStats
import java.text.Collator
import java.util.Locale

enum class SearchField { Title, Artist, Lyrics }

enum class SortOrder { Title, Artist, DateAdded, Duration, PlayCount }

object SongSearch {
    /**
     * Keeps songs where [query] is contained (case-insensitively) in any of the selected [fields].
     * A blank query returns every song.
     */
    fun filter(songs: List<Song>, query: String, fields: Set<SearchField>): List<Song> {
        val q = query.trim()
        if (q.isEmpty()) return songs
        val effectiveFields = fields.ifEmpty { setOf(SearchField.Title) }
        return songs.filter { song ->
            effectiveFields.any { field ->
                when (field) {
                    SearchField.Title -> song.title.contains(q, ignoreCase = true)
                    SearchField.Artist ->
                        song.artist?.contains(q, ignoreCase = true) == true ||
                            song.artists?.contains(q, ignoreCase = true) == true

                    SearchField.Lyrics -> song.lyricsSearchText?.contains(q, ignoreCase = true) == true
                }
            }
        }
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
