package io.github.linnnnnn42.tagtunesa.domain

/**
 * Tags the app maintains itself: their songs are worked out from the library rather than put on
 * by the user, and the user can't rename, delete, nest or attach them. Each has a row of its own
 * in the tags table (fixed [id], marked with [key]), so it keeps a filter state and can be part of
 * a preset's rule like any tag, but it never carries songs in `song_tag`.
 *
 * To add one: a new entry with the next free negative id, its songs in [AppTags.songIds], its
 * meaningful states in [states], its name and icon in the UI, and a migration that adds its row.
 */
enum class AppTag(val id: Long, val key: String, val states: List<TagFilterState>) {
    /** Songs carrying none of the user's tags. */
    Untagged(-1, "untagged", listOf(TagFilterState.Neutral, TagFilterState.Include, TagFilterState.Exclude)),

    /** Every song of the library. Excluding or requiring it would empty or not change the list. */
    AllSongs(-2, "all_songs", listOf(TagFilterState.Neutral, TagFilterState.Include));

    /** The state a tap moves it to: through [states], round to neutral. */
    fun next(state: TagFilterState): TagFilterState {
        val index = states.indexOf(state)
        return states[(index + 1) % states.size]
    }

    companion object {
        /** The order they are shown in. */
        val shown: List<AppTag> = listOf(AllSongs, Untagged)

        private val byId = entries.associateBy { it.id }

        fun of(tagId: Long): AppTag? = byId[tagId]

        /** The name stored in its row: never shown, and a user can't take it (a ZWJ is refused). */
        fun storedName(tag: AppTag): String = "\u200D" + tag.key
    }
}

object AppTags {
    /**
     * The songs of [tag] among [librarySongIds], given the songs carrying each user tag directly
     * ([songIdsByTag]; a map with descendants' songs folded in gives the same answer).
     */
    fun songIds(tag: AppTag, librarySongIds: Collection<Long>, songIdsByTag: Map<Long, Set<Long>>): Set<Long> =
        when (tag) {
            AppTag.AllSongs -> librarySongIds.toSet()
            AppTag.Untagged -> {
                val tagged = HashSet<Long>()
                songIdsByTag.forEach { (tagId, ids) -> if (AppTag.of(tagId) == null) tagged += ids }
                librarySongIds.filterTo(LinkedHashSet()) { it !in tagged }
            }
        }

    /**
     * Whether a song of the library carrying [tagIds] directly belongs to [tag]: the same rule as
     * [songIds], for callers that hold each song's tags rather than each tag's songs.
     */
    fun contains(tag: AppTag, tagIds: Collection<Long>): Boolean = when (tag) {
        AppTag.AllSongs -> true
        AppTag.Untagged -> tagIds.all { AppTag.of(it) != null }
    }

    /** The state a tap on a filter chip of [tagId] moves it to. */
    fun nextState(tagId: Long, state: TagFilterState): TagFilterState =
        AppTag.of(tagId)?.next(state) ?: state.next()

    /**
     * The state a long press moves it to: a neutral user tag becomes required right away, any
     * other state goes back to neutral. App tags can't be required, so a neutral one takes its
     * first state instead.
     */
    fun longPressState(tagId: Long, state: TagFilterState): TagFilterState = when {
        state != TagFilterState.Neutral -> TagFilterState.Neutral
        AppTag.of(tagId) != null -> nextState(tagId, state)
        else -> TagFilterState.Require
    }
}
