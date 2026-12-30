package io.github.linnnnnn42.tagtunesa.domain

/** [AppTag.HiddenFromTagi]'s key, for the queries that let it on songs. */
const val HIDDEN_FROM_TAGI_KEY = "hidden_from_tagi"

/**
 * Tags that come with the app: the user can't rename, delete or nest them. Each has a row of its own
 * in the tags table (fixed [id], marked with [key]), so it keeps a filter state and can be part of
 * a preset's rule like any tag. The songs of most are worked out from the library, and never linked
 * in `song_tag`; only one that is [onSongs] is put on songs and taken off them by the user.
 *
 * To add one: a new entry with the next free negative id, its songs in [AppTags.songIds], its
 * meaningful states in [states], its name and icon in the UI, and a migration that adds its row.
 */
enum class AppTag(val id: Long, val key: String, val states: List<TagFilterState>, val onSongs: Boolean = false) {
    /** Songs carrying none of the user's own tags, whether or not one of the app's is on them. */
    Untagged(-1, "untagged", listOf(TagFilterState.Neutral, TagFilterState.Include, TagFilterState.Exclude)),

    /** Every song of the library. Excluding or requiring it would empty or not change the list. */
    AllSongs(-2, "all_songs", listOf(TagFilterState.Neutral, TagFilterState.Include)),

    /**
     * Songs the AI is told less about than others, or nothing at all: see `SongDisclosure`. The user
     * puts it on songs like a tag of their own; the AI neither sees nor changes it.
     */
    HiddenFromTagi(
        -3,
        HIDDEN_FROM_TAGI_KEY,
        listOf(TagFilterState.Neutral, TagFilterState.Include, TagFilterState.Require, TagFilterState.Exclude),
        onSongs = true,
    );

    /** The state a tap moves it to: through [states], round to neutral. */
    fun next(state: TagFilterState): TagFilterState {
        val index = states.indexOf(state)
        return states[(index + 1) % states.size]
    }

    companion object {
        /** The order they are shown in. */
        val shown: List<AppTag> = listOf(AllSongs, Untagged, HiddenFromTagi)

        private val byId = entries.associateBy { it.id }

        fun of(tagId: Long): AppTag? = byId[tagId]

        /** The name stored in its row: never shown, and a user can't take it (a ZWJ is refused). */
        fun storedName(tag: AppTag): String = "\u200D" + tag.key
    }
}

object AppTags {
    /**
     * The songs of [tag] among [librarySongIds], given the songs carrying each tag directly
     * ([songIdsByTag]; a map with descendants' songs folded in gives the same answer). It must have
     * those of the tags that are [AppTag.onSongs] too when [tag] is one. It may have artists' songs as
     * well: an artist doesn't make a song a tagged one.
     */
    fun songIds(tag: AppTag, librarySongIds: Collection<Long>, songIdsByTag: Map<Long, Set<Long>>): Set<Long> =
        when (tag) {
            AppTag.AllSongs -> librarySongIds.toSet()
            AppTag.Untagged -> {
                val tagged = HashSet<Long>()
                songIdsByTag.forEach { (tagId, ids) -> if (isUsers(tagId)) tagged += ids }
                librarySongIds.filterTo(LinkedHashSet()) { it !in tagged }
            }
            AppTag.HiddenFromTagi -> {
                val hidden = songIdsByTag[tag.id].orEmpty()
                librarySongIds.filterTo(LinkedHashSet()) { it in hidden }
            }
        }

    /**
     * Whether a song of the library carrying [tagIds] directly belongs to [tag]: the same rule as
     * [songIds], for callers that hold each song's tags rather than each tag's songs.
     */
    fun contains(tag: AppTag, tagIds: Collection<Long>): Boolean = when (tag) {
        AppTag.AllSongs -> true
        AppTag.Untagged -> tagIds.none(::isUsers)
        AppTag.HiddenFromTagi -> tag.id in tagIds
    }

    /** Whether it is a tag of the user's own: neither one of the app's nor an artist (see [ArtistIds]). */
    private fun isUsers(tagId: Long): Boolean = AppTag.of(tagId) == null && !ArtistIds.isArtist(tagId)

    /** The state a tap on a filter chip of [tagId] moves it to. */
    fun nextState(tagId: Long, state: TagFilterState): TagFilterState =
        AppTag.of(tagId)?.next(state) ?: state.next()

    /**
     * The state a long press moves it to: a neutral tag becomes required right away, any other
     * state goes back to neutral. An app tag that can't be required takes its first state instead.
     */
    fun longPressState(tagId: Long, state: TagFilterState): TagFilterState = when {
        state != TagFilterState.Neutral -> TagFilterState.Neutral
        canRequire(AppTag.of(tagId)) -> TagFilterState.Require
        else -> nextState(tagId, state)
    }

    /** Whether a tag can be required; [tag] is null for one of the user's. */
    fun canRequire(tag: AppTag?): Boolean = tag == null || TagFilterState.Require in tag.states
}
