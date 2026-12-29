package io.github.linnnnnn42.tagtunesa.domain

/** What has become of one song of an imported playlist: whose the tag on the library's song is, or why it has none. */
enum class ImportedState(val code: Int) {
    /** It is known which song it is, but the tag isn't on it: it is to get it. */
    Open(ImportedCode.OPEN),

    /** The playlist put the tag on the song, and takes it off again if the song leaves the playlist. */
    Placed(ImportedCode.PLACED),

    /** The song had the tag already. That is the user's own, and never taken off. */
    Own(ImportedCode.OWN),

    /** The user took the tag off. It isn't put on again. */
    TakenOff(ImportedCode.TAKEN_OFF),

    /** The user said that it is none of the songs it could be. They aren't asked about them again. */
    Rejected(ImportedCode.REJECTED);

    companion object {
        fun of(code: Int): ImportedState = entries.firstOrNull { it.code == code } ?: Open
    }
}

/** As they are stored, for the queries. */
object ImportedCode {
    const val OPEN = 0
    const val PLACED = 1
    const val OWN = 2
    const val TAKEN_OFF = 3
    const val REJECTED = 4
}

/** What is known of the song [itemId] of a playlist; [songId] is that of the library, null for none. */
data class KnownItem(val itemId: String, val songId: Long?, val state: ImportedState)

/** A song of the library, without all that isn't needed to compare or show it. */
data class LibrarySong(
    val id: Long,
    val path: String,
    val title: String,
    /** All of them, where there are several. */
    val artist: String?,
    val album: String?,
    val durationMs: Long,
) {
    val facts: SongFacts get() = SongFacts(title, artist, album, durationMs)
}
