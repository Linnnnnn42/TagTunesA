package io.github.linnnnnn42.tagtunesa.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A song of the local library. The primary key is the MediaStore `_ID` of the audio file, so
 * tag links survive rescans as long as the file stays in place.
 *
 * MediaStore's ids are positive. A row with a negative id is a song of a restored backup that isn't
 * on this phone yet, with the path it had on the old one. It holds the song's tags, plays, matches
 * and preset covers until a scan finds the file and hands them over (see `WaitingSongs`), and whatever happens
 * to its tags in the meantime happens to it as to any song. The library itself must never show one:
 * queries about songs, or about their number, leave such rows out.
 */
@Entity(tableName = "songs")
data class Song(
    @PrimaryKey val id: Long,
    /** `content://` uri used for playback. */
    val uri: String,
    /** Absolute file path (may be empty when MediaStore doesn't expose it). */
    val path: String = "",
    val filename: String = "",
    /** Whether the file lives in the shared `Music/` folder (the default library scope). */
    val inMusicDir: Boolean = true,
    /** Display title: the tag title, or the file name without extension as a fallback. */
    val title: String,
    /** Artist from tags, null when unknown. */
    val artist: String? = null,
    /** All artists (multi-value artist tags joined by " / "), null when unknown. */
    val artists: String? = null,
    val album: String? = null,
    val albumId: Long? = null,
    val durationMs: Long = 0,
    /** MediaStore `DATE_MODIFIED` in seconds; used to detect modified files. */
    val dateModified: Long = 0,
    /** MediaStore `DATE_ADDED` in seconds. */
    val dateAdded: Long = 0,
    val size: Long = 0,
    /** Absolute path of the extracted cover art in app storage, null when the file has none. */
    val coverPath: String? = null,
    /**
     * Raw lyrics (LRC or plain text), null when the song has no lyrics. Always null in the lists of
     * the whole library, see `SongDao.observeAll`: never write a song from there back.
     */
    val lyrics: String? = null,
    /** Lyrics flattened for searching (see `LyricsText.searchText`). */
    val lyricsSearchText: String? = null,
    val bpm: String? = null,
    val grouping: String? = null,
)

@Entity(
    tableName = "tags",
    indices = [Index(value = ["name"], unique = true)],
)
data class Tag(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Unique, case-insensitive. */
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
    /** State in the Playing-tab filter, see `TagFilterState.code`. */
    val filterState: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    /**
     * A group only organizes sub-tags (like "By language" above "Chinese" and "English"); songs
     * can't carry it directly.
     */
    @ColumnInfo(defaultValue = "0") val isGroup: Boolean = false,
    /**
     * Set on the tags that come with the app (`AppTag.key`), null on the user's own. Most of those
     * rows only hold a filter state and preset rules, as their songs are worked out; songs are linked
     * only to one that is `AppTag.onSongs`. The row of an [Artist] has [ARTIST_KEY].
     */
    @ColumnInfo(defaultValue = "NULL") val appKey: String? = null,
)

/** [Tag.appKey] of the rows that hold the filter state and the preset rules of an [Artist], which is no tag to anyone. */
const val ARTIST_KEY = "artist"

/**
 * An artist that the filter or a preset's rule has, or whom the user has given several names, and only those: all
 * others are worked out from the songs when they are needed (see `ArtistIndex`), as are the songs of every one. Its state and its place in rules are
 * with the row of the same id in `tags`, so that they are read and changed together with the tags' own; the
 * artist goes when that row does.
 */
@Entity(
    tableName = "artist",
    foreignKeys = [
        ForeignKey(
            entity = Tag::class,
            parentColumns = ["id"],
            childColumns = ["id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class Artist(
    /** See `ArtistIds`. */
    @PrimaryKey val id: Long,
    /** What it is shown as: one of its names. */
    val name: String,
)

/** A name that songs have an [Artist] by. No two artists have names that compare as the same, see `ArtistRepository`. */
@Entity(
    tableName = "artist_name",
    foreignKeys = [
        ForeignKey(
            entity = Artist::class,
            parentColumns = ["id"],
            childColumns = ["artistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("artistId")],
)
data class ArtistName(@PrimaryKey val name: String, val artistId: Long)

/** An [Artist] with one of its names. */
data class ArtistWithName(val id: Long, val name: String, val alias: String)

/** Many-to-many link between songs and tags. Removed automatically with either side. */
@Entity(
    tableName = "song_tag",
    primaryKeys = ["songId", "tagId"],
    foreignKeys = [
        ForeignKey(
            entity = Song::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = Tag::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("tagId")],
)
data class SongTag(
    val songId: Long,
    val tagId: Long,
)

/**
 * Parent -> child link between two tags, e.g. "Chinese" -> "Cantonese". A tag may have several
 * parents; cycles are rejected by `TagRepository`. Removed automatically with either tag.
 */
@Entity(
    tableName = "tag_parent",
    primaryKeys = ["parentId", "childId"],
    foreignKeys = [
        ForeignKey(
            entity = Tag::class,
            parentColumns = ["id"],
            childColumns = ["parentId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = Tag::class,
            parentColumns = ["id"],
            childColumns = ["childId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("childId")],
)
data class TagParent(
    val parentId: Long,
    val childId: Long,
)

/**
 * One listen of a song: written while it plays and updated until playback moves on. Listens
 * shorter than a few seconds are not recorded. Removed with the song.
 */
@Entity(
    tableName = "play_history",
    foreignKeys = [
        ForeignKey(
            entity = Song::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("songId"), Index("startedAt")],
)
data class PlayRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: Long,
    /** Wall-clock time (epoch ms) the listen started. */
    val startedAt: Long,
    /** Time actually spent playing, in ms; pauses and seeking don't count. */
    val listenedMs: Long = 0,
    /** Duration of the song as reported by the player, 0 when unknown. */
    val durationMs: Long = 0,
    /** Whether the listen counts as a play, see `PlayCounting`. */
    val counted: Boolean = false,
)

/**
 * Which song of a platform one of the library is; one per platform. Goes with the song as its tags do,
 * and is removed with it. Nothing of it is ever written to the file.
 */
@Entity(
    tableName = "song_match",
    primaryKeys = ["songId", "platform"],
    foreignKeys = [
        ForeignKey(
            entity = Song::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class SongMatch(
    val songId: Long,
    /**
     * As the plugin or the file calls it, whether or not there is a plugin of that name now. Which one is
     * asked is worked out when it is needed, see `PluginsState.pluginFor`.
     */
    val platform: String,
    /** The song's id there. */
    val itemId: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long?,
    val createdAt: Long,
    /** The plugin's own object (see `PlatformItem.raw`), which it needs back to tell more about the song. */
    val raw: String,
)

/**
 * A playlist of a platform whose songs, as far as the library has them, carry a tag. Reading it again
 * and changing the tags only happens when the user asks for it.
 */
@Entity(tableName = "imported_playlist", indices = [Index(value = ["link"], unique = true), Index("tagId")])
data class ImportedPlaylist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** What the user pasted, which the plugin could read, as `PlaylistLinks` stores it. */
    val link: String,
    /** As the plugin calls it, see [SongMatch.platform]. */
    val platform: String,
    /**
     * Not a foreign key: a deleted tag may be put back by undo, and while it is gone the playlist only waits
     * for the user to choose another. Null for one of a backup whose tag isn't here.
     */
    val tagId: Long?,
    /** What the tag was called the last time, for when it is gone. */
    val tagName: String,
    /** How many songs it had the last time. */
    val songCount: Int,
    val createdAt: Long,
)

/** What is known of one song of an [ImportedPlaylist], only as far as the next update needs it. */
@Entity(
    tableName = "imported_song",
    primaryKeys = ["playlistId", "itemId"],
    foreignKeys = [
        ForeignKey(
            entity = ImportedPlaylist::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
        // The user's decisions about it stay when the library's song goes.
        ForeignKey(
            entity = Song::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("songId")],
)
data class ImportedSong(
    val playlistId: Long,
    /** The song's id on the platform. */
    val itemId: String,
    /** Which one of the library it is. */
    val songId: Long?,
    /** See `ImportedState.code`. */
    val state: Int,
)

/** An [ImportedPlaylist] with its tag as it is now, for the list of them. */
data class ImportedPlaylistLine(
    val id: Long,
    val platform: String,
    /** Null when there is none any more that songs can carry. */
    val tagId: Long?,
    val tagName: String,
    val songCount: Int,
    /** How many different songs of the library are in it. */
    val foundCount: Int,
    /** The tag is a group now, which is why songs can't carry it. */
    val isGroup: Boolean,
)

/** How many songs of the library have a match on a platform. */
data class PlatformCount(val platform: String, val songCount: Int)

/**
 * What searching a platform for a song has found, until the user has said whether it's right. Then it
 * becomes a [SongMatch], or goes. It belongs to this phone's library alone: a duplicate that takes over
 * the song's tags doesn't get it, and no backup has it.
 */
@Entity(
    tableName = "match_proposal",
    foreignKeys = [
        ForeignKey(
            entity = Song::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class MatchProposal(
    @PrimaryKey val songId: Long,
    val platform: String,
    /** See `MatchGroup.code`. */
    val state: Int,
    /** Whether it is stored as a match when the user confirms. */
    val isTicked: Boolean,
    /** What was searched for. */
    val words: String,
    /** The one of [candidates] that is shown, the likeliest or the user's choice; empty if none was found. */
    val itemId: String,
    val title: String,
    val artist: String,
    val album: String,
    /** What the platform adds to its title, such as "Live"; empty for nothing. */
    val alias: String,
    val durationMs: Long?,
    /**
     * The songs found, a JSON array of the plugin's own objects, the likeliest first. If the user wanted none
     * of them, they are still here, which tells that from there having been none.
     */
    val candidates: String,
    // The song of the library as it was then, which is what the result is about, see `MatchDao`.
    val forTitle: String,
    val forArtist: String?,
    val forAlbum: String?,
    val forDurationMs: Long,
)

/**
 * That a song was looked for on a platform and isn't there, or that the user wanted nothing of what was found.
 * It isn't looked for there again by itself, whatever other platforms have or don't have. Gone once the song has
 * a match. Like a [MatchProposal] it is about the song as it was then, and of this phone's library alone.
 */
@Entity(
    tableName = "match_miss",
    primaryKeys = ["songId", "platform"],
    foreignKeys = [
        ForeignKey(
            entity = Song::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class MatchMiss(
    val songId: Long,
    val platform: String,
    val forTitle: String,
    val forArtist: String?,
    val forAlbum: String?,
    val forDurationMs: Long,
)

/** A [MatchProposal] without its candidates, for the list of all. */
data class MatchProposalLine(
    val songId: Long,
    val platform: String,
    val state: Int,
    val isTicked: Boolean,
    val itemId: String,
    val title: String,
    val artist: String,
    val album: String,
    val alias: String,
    val durationMs: Long?,
)

/** Which of its candidates a [MatchProposal] shows. */
data class ProposedItem(val songId: Long, val itemId: String)

/** That a song's file was looked at for what MusicFree writes into it, so as not to read it each time. */
@Entity(
    tableName = "match_check",
    foreignKeys = [
        ForeignKey(
            entity = Song::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class MatchCheck(
    @PrimaryKey val songId: Long,
    /** The file's [Song.dateModified] then, or [NEVER]. */
    val dateModified: Long,
) {
    companion object {
        /** Not to be read again: the user took away what it says. */
        const val NEVER = -1L
    }
}

/** A song as far as finding it on a platform goes. */
data class SongSought(
    val id: Long,
    val path: String,
    val title: String,
    /** All of them, where there are several. */
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val dateModified: Long,
)

/** Number of counted plays of a song and when it was last played. */
data class SongPlayStats(
    val songId: Long,
    val playCount: Int,
    val lastPlayedAt: Long,
)

/** Tag plus the number of songs carrying it directly. */
data class TagWithCount(
    val id: Long,
    val name: String,
    val filterState: Int,
    val createdAt: Long,
    val isGroup: Boolean,
    val songCount: Int,
    /** Set only on the app's own tags, which `TagRepository.tags` leaves out. */
    val appKey: String? = null,
)

/**
 * A song of the library that is known to be a certain one of a restored backup, whether or not that
 * had anything for it. As long as songs of a backup wait for their files, none of them may take such
 * a song: a second copy of it would land there too.
 */
@Entity(
    tableName = "restored_song",
    foreignKeys = [
        ForeignKey(
            entity = Song::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class RestoredSong(@PrimaryKey val songId: Long)

/** Lightweight projection used to diff the database against MediaStore. */
data class SongStamp(
    val id: Long,
    val dateModified: Long,
    val size: Long,
    val path: String,
    val inMusicDir: Boolean,
    val coverPath: String?,
)

/**
 * The tags the AI last suggested for a song while it played, so playing it again shows them
 * without asking again. Only valid while the tag library has the same [libraryKey].
 */
@Entity(
    tableName = "ai_suggestion",
    foreignKeys = [
        ForeignKey(
            entity = Song::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class AiSuggestionCache(
    @PrimaryKey val songId: Long,
    /** Suggested tag ids, comma separated. */
    val tagIds: String,
    /** See `AiTagging.libraryKey`. */
    val libraryKey: String,
    val createdAt: Long,
)

/**
 * A saved tag combination, shown like a playlist: its songs are whatever the rule in
 * [PresetTag] picks out of the library at the moment, so tagging a song updates every preset.
 */
@Entity(
    tableName = "presets",
    indices = [Index(value = ["name"], unique = true)],
)
data class Preset(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Unique, case-insensitive. */
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    /**
     * The song whose cover lies on top of the preset's stack, picked by shuffling the covers.
     * Not a foreign key: when the song is gone or no longer in the preset, a drawn one shows.
     */
    val coverSongId: Long? = null,
    /** Pinned presets come first, under a star in the A to Z bar. */
    @ColumnInfo(defaultValue = "0") val pinned: Boolean = false,
)

/**
 * The state of one tag in a preset's rule (see `TagFilterState.code`, never neutral). Removed with
 * the preset or the tag; `TagRepository` keeps it through undo and moves it along when tags merge.
 */
@Entity(
    tableName = "preset_tag",
    primaryKeys = ["presetId", "tagId"],
    foreignKeys = [
        ForeignKey(
            entity = Preset::class,
            parentColumns = ["id"],
            childColumns = ["presetId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = Tag::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("tagId")],
)
data class PresetTag(
    val presetId: Long,
    val tagId: Long,
    val state: Int,
)
