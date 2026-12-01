package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song

/** Picks the covers that represent a group of songs, e.g. everything under a tag. */
object TagCovers {
    /**
     * Covers of up to [limit] songs among [songIds], drawn at random, one per album. The draw
     * depends only on [seed] and [salt] (the tag), so it stays put while the app runs (playing or
     * tagging a song doesn't reshuffle every row), and each tag draws on its own, so a tag and
     * its sub-tags rarely show the same covers.
     */
    fun pick(
        songIds: Collection<Long>,
        songsById: Map<Long, Song>,
        seed: Long,
        salt: Long,
        limit: Int = 3,
    ): List<String> {
        val drawn = songIds.mapNotNull { id -> songsById[id]?.takeIf { it.coverPath != null } }
            .sortedWith(compareBy<Song> { mix(seed, salt, it.id) }.thenBy { it.id })
        val albums = HashSet<Any>()
        val covers = ArrayList<String>(limit)
        for (song in drawn) {
            // Songs of one album usually share artwork; show different albums instead.
            if (!albums.add(song.albumId ?: song.coverPath!!)) continue
            covers += song.coverPath!!
            if (covers.size == limit) break
        }
        return covers
    }

    /** A well-spread pseudo-random number for one song of one tag (SplitMix64 finalizer). */
    private fun mix(seed: Long, salt: Long, id: Long): Long {
        var z = seed xor (salt * -0x61c8864680b583ebL) xor (id * -0x40a7b892e31b1a47L)
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }
}
