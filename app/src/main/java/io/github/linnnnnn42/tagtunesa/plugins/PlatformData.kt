package io.github.linnnnnn42.tagtunesa.plugins

/** What a plugin says about itself. */
data class PluginInfo(
    /** The platform's name, which is also what tells plugins apart. */
    val platform: String,
    val version: String,
    val author: String?,
    val description: String?,

    /** Where a newer version of the plugin can be found. */
    val sourceUrl: String?,
    val methods: Set<PluginMethod>,

    /** What it can search for; null if it doesn't say, which means it may be anything. */
    val searchTypes: Set<PlatformType>?,
    val variables: List<PluginVariable>,

    /** What can be pasted to import a song or a playlist, in the plugin's words. */
    val songHints: List<String>,
    val playlistHints: List<String>,
)

/** Something the user can fill in for a plugin. */
data class PluginVariable(val key: String, val name: String, val hint: String?)

enum class PlatformType(val jsName: String) {
    Song("music"),
    Album("album"),
    Artist("artist"),
    Playlist("playlist"),
    Lyrics("lyric"),
}

/**
 * Something on a platform. [raw] is the plugin's own object as JSON, given back to it when more is
 * asked about the item; what's in there is not for the app to use.
 */
sealed interface PlatformItem {
    val id: String
    val raw: String
}

data class PlatformSong(
    override val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long?,
    val coverUrl: String?,
    val alias: String?,
    override val raw: String,
) : PlatformItem

/** A song with the name of the platform it is on. */
data class SongOnPlatform(val platform: String, val song: PlatformSong)

data class PlatformAlbum(
    override val id: String,
    val title: String,
    val artist: String,
    val coverUrl: String?,
    val date: String?,
    val description: String?,
    val songCount: Int?,
    override val raw: String,
) : PlatformItem

data class PlatformArtist(
    override val id: String,
    val name: String,
    val pictureUrl: String?,
    val description: String?,
    val songCount: Int?,
    override val raw: String,
) : PlatformItem

data class PlatformPlaylist(
    override val id: String,
    val title: String,
    val creator: String,
    val coverUrl: String?,
    val description: String?,
    val songCount: Int?,
    override val raw: String,
) : PlatformItem

/** One page of a list; [isLast] unless the plugin says that more follows. */
data class PlatformPage<out T>(val items: List<T>, val isLast: Boolean)

/** An album or playlist with a page of its songs; [about] is only there if the plugin adds to it. */
data class PlatformSongs<out T : PlatformItem>(val about: T?, val songs: PlatformPage<PlatformSong>)

/**
 * Lyrics as LRC or plain text. [lines] has them line by line, where the plugin knows more than an
 * LRC line says, such as when each word is sung; it then goes before [text].
 */
data class PlatformLyrics(
    val text: String?,
    val translation: String?,
    val romanization: String?,
    val lines: List<PlatformLyricLine>,
)

data class PlatformLyricLine(
    val startMs: Long,
    val endMs: Long?,
    val text: PlatformLyricText,
    val translation: PlatformLyricText?,
    val romanization: PlatformLyricText?,
    val isBackground: Boolean,
)

/** Text and, if they are known, the times of its parts, which together make up the text. */
data class PlatformLyricText(val text: String, val parts: List<Part> = emptyList()) {
    data class Part(val startMs: Long, val endMs: Long?, val text: String)
}

data class PlatformComment(
    val user: String,
    val text: String,
    val pictureUrl: String?,
    val likes: Long?,

    /** When it was written, in milliseconds since 1970. */
    val time: Long?,
    val place: String?,
    val replies: List<PlatformComment>,
)
