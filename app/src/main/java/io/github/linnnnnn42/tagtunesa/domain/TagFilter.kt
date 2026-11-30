package io.github.linnnnnn42.tagtunesa.domain

/** Tri-state of a tag in the "Playing" tab filter. Persisted as [code]. */
enum class TagFilterState(val code: Int) {
    Neutral(0),
    Include(1),
    Exclude(2);

    /** neutral -> include -> exclude -> neutral */
    fun next(): TagFilterState = when (this) {
        Neutral -> Include
        Include -> Exclude
        Exclude -> Neutral
    }

    companion object {
        fun fromCode(code: Int): TagFilterState = entries.firstOrNull { it.code == code } ?: Neutral
    }
}

object TagFilter {
    /**
     * Builds the playing list from tag states:
     * - a song carrying any *excluded* tag is dropped;
     * - otherwise it is kept when it carries at least one *included* tag;
     * - when no tag is included the list is empty (the playlist is built by including tags).
     *
     * With a [graph], a song carries a tag when it carries the tag or any of its descendants, so
     * including "Chinese" while excluding "Cantonese" gives the Chinese songs that aren't Cantonese.
     *
     * The original order of [songs] is preserved.
     */
    fun <S> apply(
        songs: List<S>,
        songId: (S) -> Long,
        songIdsByTag: Map<Long, Set<Long>>,
        states: Map<Long, TagFilterState>,
        graph: TagGraph? = null,
    ): List<S> {
        val included = states.filterValues { it == TagFilterState.Include }.keys
        if (included.isEmpty()) return emptyList()
        val excluded = states.filterValues { it == TagFilterState.Exclude }.keys

        fun songsOf(tagId: Long): Set<Long> =
            graph?.songIdsOf(tagId, songIdsByTag) ?: songIdsByTag[tagId].orEmpty()
        val includedSongs = included.flatMapTo(HashSet(), ::songsOf)
        val excludedSongs = excluded.flatMapTo(HashSet(), ::songsOf)

        return songs.filter { song ->
            val id = songId(song)
            id !in excludedSongs && id in includedSongs
        }
    }
}
