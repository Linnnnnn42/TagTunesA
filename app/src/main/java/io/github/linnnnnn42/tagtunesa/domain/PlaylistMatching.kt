package io.github.linnnnnn42.tagtunesa.domain

/** A song of a playlist, as the platform has it. */
data class PlaylistSong(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long?,
    val alias: String?,
) {
    val facts: SongFacts get() = SongFacts(title, artist, album, durationMs, alias)
}

/** Which song of the library one of a playlist is. */
sealed interface Finding {
    /** It is this one for sure, or by what the user said. */
    data class Found(val song: LibrarySong) : Finding

    /** It may be one of [candidates], the likeliest first; for the user to say. */
    data class Unsure(
        val candidates: List<LibrarySong>,
        /** The first agrees in everything, but the platform doesn't say how long the song is. */
        val onlyLacksLength: Boolean,
        /** The user has said that it is none of them. */
        val isRejected: Boolean = false,
    ) : Finding

    /** The library doesn't have it. [waitingId] is the song of a restored backup it is, whose file isn't here. */
    data class Missing(val waitingId: Long? = null) : Finding

    /** The user took the tag off it, the song it was on is gone since, and no other is certain to be it. */
    data object TakenOff : Finding
}

/**
 * Finds the songs of a playlist in the [library]: first by what is known of them, then by their ids on the
 * platform ([matched]: the plugin's id -> the library's songs), then by title, artist and length as
 * [SongCandidates] compares them. Only songs whose titles agree, or with the same artist, are compared at all.
 */
class PlaylistMatching(
    library: List<LibrarySong>,
    private val matched: Map<String, List<Long>>,
    private val artistNames: ArtistNames,
) {
    private class Titled(val song: LibrarySong) {
        val key: String = TitleText.key(song.title)
    }

    // In a fixed order, so that of two copies it is always the same one.
    private val songs = library.sortedBy { it.id }
    private val byId = songs.associateBy { it.id }
    private val byTitle: Map<String, List<LibrarySong>> = songs.groupBy { SongCandidates.titleKey(it.title) }

    /** By each of their artists; those without one under null. */
    private val byArtist: Map<String?, List<Titled>> by lazy(LazyThreadSafetyMode.NONE) {
        val all = HashMap<String?, MutableList<Titled>>()
        for (song in songs) {
            val titled = Titled(song)
            artistsOf(song.artist).ifEmpty { listOf(null) }.forEach { all.getOrPut(it, ::ArrayList) += titled }
        }
        all
    }

    /**
     * What each of the songs in [playlist] is, by their ids. [known] is what is known of them from the last time,
     * and [knownSongs] are the songs that says they are, which may be ones that the library's list leaves out.
     * A song that is one of the playlist's for sure isn't offered for another.
     */
    fun find(
        playlist: List<PlaylistSong>,
        known: Map<String, KnownItem> = emptyMap(),
        knownSongs: Map<Long, LibrarySong> = emptyMap(),
    ): Map<String, Finding> {
        val found = playlist.associateTo(LinkedHashMap()) { it.id to find(it, known[it.id], knownSongs) }
        val sure = found.values.mapNotNullTo(HashSet()) { (it as? Finding.Found)?.song?.id }
        for (entry in found) {
            val finding = entry.value as? Finding.Unsure ?: continue
            val left = finding.candidates.filter { it.id !in sure }
            if (left.size == finding.candidates.size) continue
            entry.setValue(
                if (left.isEmpty()) Finding.Missing()
                else finding.copy(candidates = left, onlyLacksLength = finding.onlyLacksLength && left.first() == finding.candidates.first()),
            )
        }
        return found
    }

    private fun find(song: PlaylistSong, known: KnownItem?, knownSongs: Map<Long, LibrarySong>): Finding {
        val songId = known?.songId
        if (songId != null && songId > 0) knownSongs[songId]?.let { return Finding.Found(it) }
        if (known?.state == ImportedState.TakenOff) {
            return if (songId == null) compare(song) as? Finding.Found ?: Finding.TakenOff else Finding.Missing(songId)
        }
        val finding = compare(song)
        return when {
            finding is Finding.Found -> finding
            // It has the tag already, and the file may still turn up.
            songId != null && songId < 0 -> Finding.Missing(songId)
            finding is Finding.Unsure && known?.state == ImportedState.Rejected -> finding.copy(isRejected = true)
            else -> finding
        }
    }

    private fun compare(song: PlaylistSong): Finding {
        val facts = song.facts
        matched[song.id]?.mapNotNull(byId::get)?.takeIf { it.isNotEmpty() }?.let { same ->
            return Finding.Found(if (same.size == 1) same.single() else SongCandidates.rank(facts, same, artistNames, LibrarySong::facts).first().first)
        }
        val ranked = SongCandidates.rank(facts, byTitle[SongCandidates.titleKey(song.title)].orEmpty(), artistNames, LibrarySong::facts)
        ranked.firstOrNull()?.takeIf { it.second == Likeness.Certain }?.let { return Finding.Found(it.first) }
        val likely = ranked.filter { it.second != Likeness.Other }.map { it.first }.ifEmpty { similar(song) }
        if (likely.isEmpty()) return Finding.Missing()

        val same = if ((song.durationMs ?: 0) > 0) null else likely.find { agreesButForLength(facts, it) }
        val candidates = if (same == null) likely else listOf(same) + (likely - same)
        return Finding.Unsure(candidates.take(MAX_CANDIDATES), onlyLacksLength = same != null)
    }

    private fun agreesButForLength(facts: SongFacts, song: LibrarySong): Boolean =
        song.durationMs > 0 && isLike(facts.copy(durationMs = song.durationMs), song, Likeness.Certain)

    /**
     * Songs called a little differently, such as by a file's name that has the artist in it: of the same artist or
     * none, as long, and with the one title in the other. Without a length there would be too many that aren't it.
     */
    private fun similar(song: PlaylistSong): List<LibrarySong> {
        val length = song.durationMs?.takeIf { it > 0 } ?: return emptyList()
        val key = TitleText.key(song.title)
        // An artist, or none, may have thousands of songs: what costs least goes first.
        return (artistsOf(song.artist) + null).asSequence().flatMap { byArtist[it].orEmpty() }
            .filter { it.song.durationMs > 0 && !SongCandidates.areLengthsApart(length, it.song.durationMs) && (key in it.key || it.key in key) }
            .distinctBy { it.song.id }
            .filter { isLike(song.facts, it.song, Likeness.Possible) }
            .map { it.song }.toList()
    }

    /** Asked the way it is when a platform is searched for a song of the library, which may lack its artist. */
    private fun isLike(facts: SongFacts, song: LibrarySong, atLeast: Likeness): Boolean =
        SongCandidates.rank(song.facts, listOf(facts), artistNames) { it }.first().second >= atLeast

    private fun artistsOf(artist: String?): List<String> =
        artistNames.split(artist).filterNot(Duplicates::isNoArtist).map(TitleText::key)

    companion object {
        /** For the user to choose from. */
        const val MAX_CANDIDATES = 5
    }
}
