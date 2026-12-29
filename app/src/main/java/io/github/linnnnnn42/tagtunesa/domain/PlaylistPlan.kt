package io.github.linnnnnn42.tagtunesa.domain

/** What an import or an update would change, by the ids of the library's songs. */
class PlaylistPlan private constructor(
    /** They get the tag, with those of [takenOff] that are to have it again. */
    val add: Set<Long>,
    /** They have left the playlist, which had put the tag on them. */
    val remove: Set<Long>,
    /** They are in the playlist and have the tag. */
    val kept: Set<Long>,
    /** They are in the playlist, but the user took the tag off them. */
    val takenOff: Set<Long>,
    private val items: List<KnownItem>,
    private val gone: List<KnownItem>,
    private val undecided: Set<Long>,
) {
    /**
     * What is to be known of the playlist once the tag was put on [added] and taken off [removed], which may be
     * fewer than planned. The songs left out come up again with the next update.
     */
    fun known(added: Set<Long>, removed: Set<Long>): List<KnownItem> =
        items.map { if (it.songId in add && it.songId in added) it.copy(state = ImportedState.Placed) else it }
            .filter { it.state != ImportedState.Open } +
            // What the user decided is kept: the song may come back into the playlist, or be there under another id.
            gone.filter {
                it.state == ImportedState.TakenOff || it.state == ImportedState.Rejected || it.songId in undecided ||
                    (it.songId in remove && it.songId !in removed)
            }

    companion object {
        /**
         * [present] are the plugin's ids of the playlist's songs as it is now, [songs] which of the library's they are,
         * as far as there is one, and [rejected] those the user wanted none for. [known] is from the last time, [tagged]
         * are the songs with the tag now, [placedElsewhere] those that other playlists have put it on, and
         * [takenOffElsewhere] those of other playlists that the user took it off. With [isOtherTag] it isn't the tag of
         * the last time: only what the user took off counts then. The songs that are [undecided] may be in the playlist,
         * which the user hasn't said yet; so they haven't left it. What the user took off is put on again where they
         * want it [restored], and is the playlist's then.
         */
        fun of(
            present: Collection<String>,
            songs: Map<String, Long>,
            rejected: Set<String>,
            known: List<KnownItem>,
            tagged: Set<Long>,
            placedElsewhere: Set<Long>,
            takenOffElsewhere: Set<Long> = emptySet(),
            undecided: Set<Long> = emptySet(),
            restored: Set<Long> = emptySet(),
            isOtherTag: Boolean = false,
        ): PlaylistPlan {
            val before = known.filter { it.songId != null }.groupBy({ it.songId!! }, { it.state })
            // The file is back, as another song.
            val takenOffBefore = known.filter { it.songId == null && it.state == ImportedState.TakenOff }.mapNotNullTo(HashSet()) { songs[it.itemId] }
            fun stateOf(songId: Long): ImportedState {
                val states = before[songId].orEmpty()
                val hasTag = songId in tagged
                val isPlacedElsewhere = songId in placedElsewhere
                return when {
                    !hasTag && (ImportedState.TakenOff in states || songId in takenOffElsewhere || songId in takenOffBefore) -> ImportedState.TakenOff
                    !hasTag && !isOtherTag && states.any { it == ImportedState.Placed || it == ImportedState.Own } -> ImportedState.TakenOff
                    !hasTag -> ImportedState.Open
                    !isOtherTag && ImportedState.Own in states -> ImportedState.Own
                    !isOtherTag && ImportedState.Placed in states -> ImportedState.Placed
                    // Taken off and put on again, or never seen to by this playlist
                    isPlacedElsewhere -> ImportedState.Placed
                    else -> ImportedState.Own
                }
            }

            val all = present.toHashSet()
            val add = LinkedHashSet<Long>()
            val kept = LinkedHashSet<Long>()
            val takenOff = LinkedHashSet<Long>()
            val byItem = known.associateBy { it.itemId }
            val items = present.distinct().mapNotNull { itemId ->
                val songId = songs[itemId]
                if (songId == null) {
                    return@mapNotNull when {
                        byItem[itemId]?.state == ImportedState.TakenOff -> KnownItem(itemId, null, ImportedState.TakenOff)
                        itemId in rejected -> KnownItem(itemId, null, ImportedState.Rejected)
                        else -> null
                    }
                }
                val state = stateOf(songId)
                when (state) {
                    ImportedState.Open -> add += songId
                    ImportedState.TakenOff -> {
                        takenOff += songId
                        if (songId in restored) add += songId
                    }
                    else -> kept += songId
                }
                KnownItem(itemId, songId, state)
            }

            val covered = songs.filterKeys { it in all }.values.toHashSet()
            val gone = known.filter { it.itemId !in all && (it.songId == null || it.songId !in covered) }
                .map { if (it.songId == null) it else it.copy(state = stateOf(it.songId)) }
            // With another tag, nothing of the old one is touched.
            val remove = if (isOtherTag) {
                emptySet()
            } else {
                gone.filter { it.state == ImportedState.Placed && it.songId !in placedElsewhere && it.songId !in undecided }
                    .mapNotNullTo(LinkedHashSet()) { it.songId }
            }
            return PlaylistPlan(add, remove, kept, takenOff, items, gone, undecided)
        }

        /**
         * Whether it looks as if only a part of a playlist was read: it has far fewer songs [now] than [before], or many
         * would lose the tag at once, [removed] of the [had] that have it. In a long playlist a small part is many too.
         */
        fun looksCutShort(before: Int, now: Int, removed: Int, had: Int): Boolean =
            (before - now >= FEW && now * 5 < before * 4) || (removed >= FEW && removed * 5 > had) || removed > MANY

        private const val FEW = 3
        private const val MANY = 20
    }
}
