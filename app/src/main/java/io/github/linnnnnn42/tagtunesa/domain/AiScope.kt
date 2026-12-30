package io.github.linnnnnn42.tagtunesa.domain

/** A song Tagi can be asked about alone, instead of those of a filter. */
enum class LoneSong { This, Playing }

/**
 * The songs Tagi is asked about: those of a filter as on the Mix tab, or the [lone] song. It belongs to the page
 * of the assistant and is stored nowhere else, its artists neither: they are known here by their names.
 */
data class AiScope(
    /** Tag id -> its state, without the neutral ones; artists have ids of this scope's own, see [artistId]. */
    val states: Map<Long, TagFilterState> = emptyMap(),
    /** Those that are or were chosen here. The place of one gives its id, so none ever leaves. */
    val artists: List<String> = emptyList(),
    val lone: LoneSong? = null,
) {
    fun stateOf(id: Long): TagFilterState = states[id] ?: TagFilterState.Neutral

    fun stateOfArtist(name: String): TagFilterState = indexOf(name)?.let { stateOf(artistId(it)) } ?: TagFilterState.Neutral

    /** After a tap on the chip of [id], or a [long] press. */
    fun moved(id: Long, long: Boolean): AiScope {
        val state = if (long) AppTags.longPressState(id, stateOf(id)) else AppTags.nextState(id, stateOf(id))
        return copy(states = if (state == TagFilterState.Neutral) states - id else states + (id to state), lone = null)
    }

    /** The same for the artist called [name], who may be new here. */
    fun movedArtist(name: String, long: Boolean): AiScope {
        val known = indexOf(name)
        return if (known != null) moved(artistId(known), long) else copy(artists = artists + name).moved(artistId(artists.size), long)
    }

    /** After a tap on the chip of [song]: that one alone, or nothing if it was. */
    fun movedLone(song: LoneSong): AiScope = AiScope(lone = song.takeIf { it != lone })

    /** The artists with their ids here, each once: one keeps the first place of its names, see [shownAs]. */
    val artistsById: List<Pair<Long, String>>
        get() = artists.withIndex().distinctBy { TitleText.key(it.value) }.map { (index, name) -> artistId(index) to name }

    /**
     * This scope with its artists by the names they are [shown] with now. Those that have become one artist share the
     * first one's place: with the state of the one who was called that already, unless that is neutral. To be asked for
     * anew whenever that changes, and before anything is done to the scope.
     */
    fun shownAs(shown: ShownArtists): AiScope {
        if (shown.isPlain || artists.isEmpty()) return this
        val now = states.toMutableMap()
        for (same in artists.indices.groupBy { shown.keyOf(artists[it]) }.values) {
            if (same.size == 1) continue
            val chosen = same.filter { artistId(it) in states }
            val counts = chosen.firstOrNull { TitleText.key(artists[it]) == shown.keyOf(artists[it]) } ?: chosen.firstOrNull() ?: continue
            same.forEach { now -= artistId(it) }
            now[artistId(same.first())] = stateOf(artistId(counts))
        }
        return copy(states = now, artists = artists.map(shown::nameOf))
    }

    /** This scope, or the default if it is [LoneSong.This] while there is no such song ([hasThis]). */
    fun orDefault(hasThis: Boolean): AiScope = if (lone == LoneSong.This && !hasThis) Untagged else this

    private fun indexOf(name: String): Int? {
        val key = TitleText.key(name)
        return artists.indexOfFirst { TitleText.key(it) == key }.takeIf { it >= 0 }
    }

    companion object {
        val Untagged = AiScope(mapOf(AppTag.Untagged.id to TagFilterState.Include))
        val AllSongs = AiScope(mapOf(AppTag.AllSongs.id to TagFilterState.Include))

        /** What stands for the artist at [index] of [artists]: an artist's id to the filter, but not that of a stored one. */
        fun artistId(index: Int): Long = ArtistIds.FIRST - index
    }
}
