package io.github.linnnnnn42.tagtunesa.domain

/**
 * The user's word that the artists who go by these [names] needn't be suggested as one, see [ArtistHints.groups]. It
 * hides them as long as nobody else is with them: an artist whose name isn't here brings them back. The names are kept
 * as they are written, and only compared by their keys, so that comparing them otherwise takes no migration.
 */
data class NotSameArtists(val names: Set<String>) {
    private val keys: Set<String> = names.mapTo(HashSet(), TitleText::key)

    /** Whether it hides these [artists], each given by the keys of all names they have. A new name of one they have already doesn't count. */
    fun covers(artists: Collection<Set<String>>): Boolean = artists.all { artist -> artist.any { it in keys } }

    /** Whether all names of [other] are here, however they are written. */
    fun covers(other: NotSameArtists): Boolean = keys.containsAll(other.keys)

    companion object {
        /** [marks] with [mark]; what it has all names of is dropped, and it is left out itself where one there has all of its. */
        fun add(marks: Collection<NotSameArtists>, mark: NotSameArtists): Set<NotSameArtists> = addAll(marks, listOf(mark))

        /** [marks] with each of [more], as [add] does it. */
        fun addAll(marks: Collection<NotSameArtists>, more: Collection<NotSameArtists>): Set<NotSameArtists> {
            // The larger ones first: nothing that comes later has all names of one before. Of two with the same names the one here stays.
            val kept = ArrayList<NotSameArtists>(marks.size + more.size)
            (marks + more).sortedByDescending { it.keys.size }.forEach { mark -> if (kept.none { it.covers(mark) }) kept += mark }
            return kept.toCollection(LinkedHashSet())
        }

        /** [marks] without those that hide [artists]. */
        fun remove(marks: Collection<NotSameArtists>, artists: Collection<Set<String>>): Set<NotSameArtists> =
            marks.filterNotTo(LinkedHashSet()) { it.covers(artists) }
    }
}
