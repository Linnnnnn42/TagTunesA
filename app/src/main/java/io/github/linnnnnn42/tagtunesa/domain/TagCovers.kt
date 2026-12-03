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
    ): List<String> = pickSongs(songIds, songsById, seed, salt, limit).map { it.coverPath!! }

    /**
     * Like [pick], but the songs whose covers were drawn. Albums of [skipping] are left out, so
     * the draw doesn't repeat their artwork.
     */
    fun pickSongs(
        songIds: Collection<Long>,
        songsById: Map<Long, Song>,
        seed: Long,
        salt: Long,
        limit: Int = 3,
        skipping: Collection<Song> = emptyList(),
    ): List<Song> {
        if (limit <= 0) return emptyList()
        val drawn = songIds.mapNotNull { id -> songsById[id]?.takeIf { it.coverPath != null } }
            .sortedWith(compareBy<Song> { mix(seed, salt, it.id) }.thenBy { it.id })
        val albums = skipping.mapTo(HashSet()) { albumOf(it) }
        val picked = ArrayList<Song>(limit)
        for (song in drawn) {
            // Songs of one album usually share artwork; show different albums instead.
            if (!albums.add(albumOf(song))) continue
            picked += song
            if (picked.size == limit) break
        }
        return picked
    }

    /**
     * The covers of a preset's stack: the one chosen for it on top ([topSongId], kept while that
     * song is among [songs] and has a cover), then others drawn like [pick] from other albums.
     */
    fun stack(songs: List<Song>, topSongId: Long?, seed: Long, salt: Long, limit: Int): List<Song> {
        val byId = songs.associateBy { it.id }
        val top = topSongId?.let(byId::get)?.takeIf { it.coverPath != null }
            ?: return pickSongs(byId.keys, byId, seed, salt, limit)
        return listOf(top) + pickSongs(byId.keys, byId, seed, salt, limit - 1, skipping = listOf(top))
    }

    /**
     * Another song to put on top of a stack in place of [current]: from another album when there
     * is one, else any other song with a cover, else none.
     */
    fun nextTop(songs: List<Song>, current: Song?, seed: Long, salt: Long): Song? {
        val byId = songs.associateBy { it.id }
        return pickSongs(byId.keys, byId, seed, salt, 1, skipping = listOfNotNull(current)).firstOrNull()
            ?: pickSongs(byId.keys - setOfNotNull(current?.id), byId, seed, salt, 1).firstOrNull()
    }

    private fun albumOf(song: Song): Any = song.albumId ?: song.coverPath ?: song.id

    /** A well-spread pseudo-random number for one song of one tag (SplitMix64 finalizer). */
    private fun mix(seed: Long, salt: Long, id: Long): Long {
        var z = seed xor (salt * -0x61c8864680b583ebL) xor (id * -0x40a7b892e31b1a47L)
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }
}
