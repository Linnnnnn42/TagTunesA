package io.github.linnnnnn42.tagtunesa.domain

/** Tri-state of a tag in the "Playing" tab filter. Persisted as [code]. */
enum class TagFilterState(val code: Int) {
    Neutral(0),
    Include(1),
    Exclude(2),

    /** Narrows the list down to songs carrying the tag ("and"). */
    Require(3);

    /** neutral -> include -> require -> exclude -> neutral */
    fun next(): TagFilterState = when (this) {
        Neutral -> Include
        Include -> Require
        Require -> Exclude
        Exclude -> Neutral
    }

    companion object {
        fun fromCode(code: Int): TagFilterState = entries.firstOrNull { it.code == code } ?: Neutral
    }
}

object TagFilter {
    /**
     * Builds the playing list from tag states:
     * - the songs carrying at least one *included* tag ("or") form the list; with no included
     *   tag but some *required* ones the whole library does;
     * - a song must carry every *required* tag ("and");
     * - a song carrying any *excluded* tag is dropped ("not");
     * - with neither included nor required tags the list is empty.
     *
     * With a [graph], a song carries a tag when it carries the tag or any of its descendants, so
     * including "Chinese" while excluding "Cantonese" gives the Chinese songs that aren't Cantonese,
     * and including "Japanese" and "Cantonese" while requiring "Pop" gives their pop songs.
     *
     * The app's own tags ([AppTag]) work like tags whose songs are worked out from [songs] and
     * [songIdsByTag]: including "All songs" while excluding "Rock" gives everything but Rock.
     * Artists ([ArtistIds]) work like tags without sub-tags, their songs being in [songIdsByTag] too.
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
        fun tagsIn(state: TagFilterState) = states.filterValues { it == state }.keys
        val included = tagsIn(TagFilterState.Include)
        val required = tagsIn(TagFilterState.Require)
        if (included.isEmpty() && required.isEmpty()) return emptyList()
        val excluded = tagsIn(TagFilterState.Exclude)

        val librarySongIds by lazy { songs.map(songId) }
        fun songsOf(tagId: Long): Set<Long> {
            AppTag.of(tagId)?.let { return AppTags.songIds(it, librarySongIds, songIdsByTag) }
            return graph?.songIdsOf(tagId, songIdsByTag) ?: songIdsByTag[tagId].orEmpty()
        }
        // null: no included tag, every song is a candidate.
        val includedSongs = if (included.isEmpty()) null else included.flatMapTo(HashSet(), ::songsOf)
        val requiredSongs = required.map(::songsOf)
        val excludedSongs = excluded.flatMapTo(HashSet(), ::songsOf)

        return songs.filter { song ->
            val id = songId(song)
            (includedSongs == null || id in includedSongs) &&
                requiredSongs.all { id in it } &&
                id !in excludedSongs
        }
    }
}
