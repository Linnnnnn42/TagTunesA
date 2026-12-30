package io.github.linnnnnn42.tagtunesa.ui

import io.github.linnnnnn42.tagtunesa.data.MergedArtists
import io.github.linnnnnn42.tagtunesa.domain.ArtistHints
import io.github.linnnnnn42.tagtunesa.domain.NotSameArtists

/** Artists that may be the same, see [ArtistHints.groups]. The first is the one whose name is shown unless the user chooses another. */
data class LikelyGroup(val artists: List<ArtistRow>) {
    /** Tells it from the others, whatever order its artists are in. */
    val key: String = artists.map { it.key }.sorted().joinToString("\n")

    /** The user's word that they aren't the same. */
    val asNotSame: NotSameArtists get() = NotSameArtists(artists.flatMapTo(LinkedHashSet()) { it.allNames })
}

/** All [groups] of the library, those apart that the user [ignored]. */
data class LikelyArtists(val groups: List<LikelyGroup>, val ignored: List<LikelyGroup>) {
    val isEmpty: Boolean get() = groups.isEmpty() && ignored.isEmpty()

    companion object {
        /** Whose names are put together already first: that is the user's choice of a name. */
        private val order = compareByDescending<ArtistRow> { it.names.isNotEmpty() }.thenByDescending { it.songCount }.thenBy { it.key }

        /** The groups among [artists], those with the most songs first. */
        fun groupsOf(artists: List<ArtistRow>): List<LikelyGroup> = ArtistHints.groups(artists.map { it.allNames })
            .map { group -> LikelyGroup(group.map(artists::get).sortedWith(order)) }
            .sortedWith(compareByDescending<LikelyGroup> { group -> group.artists.sumOf { it.songCount } }.thenBy { it.key })

        fun of(groups: List<LikelyGroup>, marks: Set<NotSameArtists>): LikelyArtists {
            val (ignored, shown) = groups.partition { group -> marks.any { it.covers(group.artists.map(ArtistRow::keys)) } }
            return LikelyArtists(shown, ignored)
        }
    }
}

/** What the user has chosen in the groups so far, by the artists' [ArtistRow.key]s: nobody is in two groups. */
data class LikelyChoices(internal val unticked: Set<String> = emptySet(), internal val shown: Set<String> = emptySet()) {
    fun isTicked(artist: ArtistRow): Boolean = artist.key !in unticked

    /** Those to be put together. */
    fun tickedOf(group: LikelyGroup): List<ArtistRow> = group.artists.filter(::isTicked)

    /** The one of [tickedOf] whose name is to be shown. */
    fun shownOf(group: LikelyGroup): ArtistRow? = tickedOf(group).let { ticked -> ticked.firstOrNull { it.key in shown } ?: ticked.firstOrNull() }

    fun tick(artist: ArtistRow, isTicked: Boolean) = copy(unticked = if (isTicked) unticked - artist.key else unticked + artist.key)

    /** Has the name of [artist] shown, which takes a tick too. */
    fun show(group: LikelyGroup, artist: ArtistRow) =
        LikelyChoices(unticked - artist.key, shown - group.artists.mapTo(HashSet()) { it.key } + artist.key)
}

/** What was done with a group, called by the name shown first. The first two can be undone. */
sealed interface LikelyEvent {
    /** [rest] is there when not all of them were ticked: what is left is ignored with it. */
    data class Merged(val name: String, internal val merged: MergedArtists, internal val rest: LikelyMark?) : LikelyEvent {
        val ignoresRest: Boolean get() = rest != null
    }

    data class Ignored(val name: String, internal val mark: LikelyMark) : LikelyEvent
    data object UndoFailed : LikelyEvent
}

/** A [mark] that was made, and what was said of fewer of the same artists before and is [replaced] by it. */
data class LikelyMark(val mark: NotSameArtists, val replaced: Set<NotSameArtists>)
