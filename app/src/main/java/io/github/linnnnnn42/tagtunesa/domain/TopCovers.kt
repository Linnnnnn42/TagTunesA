package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongPlayStats

/** Picks the covers that represent a group of songs, e.g. everything under a tag. */
object TopCovers {
    /**
     * Covers of the most played songs among [songIds], at most [limit] and one per album. Ties,
     * and songs never played, fall back to the most recently played, then the most recently
     * added, so a tag shows covers before anything has been played.
     */
    fun pick(
        songIds: Collection<Long>,
        songsById: Map<Long, Song>,
        stats: Map<Long, SongPlayStats>,
        limit: Int = 3,
    ): List<String> {
        val ranked = songIds.mapNotNull { id -> songsById[id]?.takeIf { it.coverPath != null } }
            .sortedWith(
                compareByDescending<Song> { stats[it.id]?.playCount ?: 0 }
                    .thenByDescending { stats[it.id]?.lastPlayedAt ?: 0L }
                    .thenByDescending { it.dateAdded }
                    .thenBy { it.id },
            )
        val albums = HashSet<Any>()
        val covers = ArrayList<String>(limit)
        for (song in ranked) {
            // Songs of one album usually share artwork; show different albums instead.
            if (!albums.add(song.albumId ?: song.coverPath!!)) continue
            covers += song.coverPath!!
            if (covers.size == limit) break
        }
        return covers
    }
}
