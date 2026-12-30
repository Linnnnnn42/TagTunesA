package io.github.linnnnnn42.tagtunesa.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import io.github.linnnnnn42.tagtunesa.domain.HIDDEN_FROM_TAGI_KEY
import io.github.linnnnnn42.tagtunesa.domain.ImportedCode
import io.github.linnnnnn42.tagtunesa.domain.LibrarySong
import io.github.linnnnnn42.tagtunesa.domain.SongLocation
import io.github.linnnnnn42.tagtunesa.domain.SongTraits
import kotlinx.coroutines.flow.Flow

/** The library's songs. Those waiting for their files (negative ids, see [Song]) are left out of every list. */
@Dao
interface SongDao {
    /**
     * The whole library, but for the raw lyrics ([Song.lyrics] is null here): they take the most room
     * by far, and are needed for one song at a time, see [observeLyrics]. Each collector reads and
     * keeps a list of its own, so the app is to use the one of `LibraryRepository.songs`.
     */
    @Query(
        """
        SELECT id, uri, path, filename, inMusicDir, title, artist, artists, album, albumId, durationMs, dateModified,
            dateAdded, size, coverPath, NULL AS lyrics, lyricsSearchText, bpm, grouping
        FROM songs WHERE id > 0
        """,
    )
    fun observeAll(): Flow<List<Song>>

    /** Where the files of the library's songs lie. */
    @Query("SELECT id, path FROM songs WHERE id > 0")
    fun observeLocations(): Flow<List<SongLocation>>

    @Query("SELECT id, dateModified, size, path, inMusicDir, coverPath FROM songs WHERE id > 0")
    suspend fun getStamps(): List<SongStamp>

    @Query("SELECT COUNT(*) FROM songs WHERE id > 0")
    suspend fun count(): Int

    @Query("SELECT * FROM songs WHERE id IN (:ids)")
    suspend fun getAll(ids: List<Long>): List<Song>

    @Query("SELECT * FROM songs WHERE id = :id")
    suspend fun get(id: Long): Song?

    @Query("SELECT EXISTS (SELECT 1 FROM songs WHERE id = :id)")
    suspend fun exists(id: Long): Boolean

    /**
     * Inserts or updates in place. Never use REPLACE here: it deletes the row first, which would
     * cascade and drop the song's tag links.
     */
    @Upsert
    suspend fun upsert(songs: List<Song>)

    @Query("DELETE FROM songs WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("SELECT id FROM songs WHERE lyrics IS NOT NULL")
    suspend fun getIdsWithLyrics(): List<Long>

    @Query("SELECT id, lyrics, lyricsSearchText FROM songs WHERE id IN (:ids)")
    suspend fun getLyrics(ids: List<Long>): List<SongLyrics>

    @Query("SELECT lyrics FROM songs WHERE id = :id")
    fun observeLyrics(id: Long): Flow<String?>

    @Query("UPDATE songs SET lyricsSearchText = :text WHERE id = :id")
    suspend fun setLyricsSearchText(id: Long, text: String?)

    @Query("SELECT id, album, path FROM songs WHERE album IS NOT NULL AND id > 0")
    suspend fun getAlbums(): List<SongAlbum>

    @Query("UPDATE songs SET album = :album WHERE id = :id")
    suspend fun setAlbum(id: Long, album: String?)

    /** Sets the albums by song id, in one transaction so the song list updates once. */
    @Transaction
    suspend fun setAlbums(albums: Map<Long, String?>) {
        albums.forEach { (id, album) -> setAlbum(id, album) }
    }

    /** Makes the next scan that finds the files of [ids] read them again. */
    @Query("UPDATE songs SET dateModified = 0 WHERE id IN (:ids)")
    suspend fun markOutdated(ids: List<Long>)

    @Query("UPDATE songs SET path = :path, filename = :filename, inMusicDir = :inMusicDir WHERE id = :id")
    suspend fun setPlace(id: Long, path: String, filename: String, inMusicDir: Boolean)

    /** Sets where the files of moved songs lie now, in one transaction so the song list updates once. */
    @Transaction
    suspend fun setPlaces(places: List<SongPlace>) {
        places.forEach { setPlace(it.id, it.path, it.filename, it.inMusicDir) }
    }
}

/** Where a song's file lies. */
data class SongPlace(val id: Long, val path: String, val filename: String, val inMusicDir: Boolean)

data class SongLyrics(val id: Long, val lyrics: String?, val lyricsSearchText: String?)

data class SongAlbum(val id: Long, val album: String, val path: String)

@Dao
interface PlayDao {
    @Insert
    suspend fun insert(record: PlayRecord): Long

    @Query("UPDATE play_history SET listenedMs = :listenedMs, durationMs = :durationMs, counted = :counted WHERE id = :id")
    suspend fun update(id: Long, listenedMs: Long, durationMs: Long, counted: Boolean)

    /** Hands the listens of one song to another, which adds them to its own. */
    @Query("UPDATE play_history SET songId = :toSongId WHERE songId = :fromSongId")
    suspend fun moveRecords(fromSongId: Long, toSongId: Long)

    @Query(
        """
        SELECT songId, COUNT(*) AS playCount, MAX(startedAt) AS lastPlayedAt
        FROM play_history WHERE counted = 1 AND songId > 0
        GROUP BY songId
        """,
    )
    fun observeStats(): Flow<List<SongPlayStats>>
}

/**
 * That the song of a proposal or miss `p` is still called and as long as when it was compared. Its tags may have been
 * corrected since, and then what was found says nothing about it any more.
 */
private const val IS_CURRENT = """EXISTS (
    SELECT 1 FROM songs s WHERE s.id = p.songId AND s.title = p.forTitle AND ifnull(s.artists, s.artist) IS p.forArtist
    AND s.album IS p.forAlbum AND s.durationMs = p.forDurationMs
)"""

/**
 * Which songs of platforms the library's songs are, and what there is until the user has confirmed it.
 * Lists of many songs come without what the plugins gave ([SongMatch.raw], [MatchProposal.candidates]),
 * which is large and only needed for one at a time.
 *
 * A proposal or miss whose song has changed since is never read: it is as if there were none, so that the
 * song is looked for again, which replaces it.
 */
@Dao
interface MatchDao {
    @Query("SELECT * FROM song_match WHERE songId = :songId ORDER BY createdAt, platform")
    fun observe(songId: Long): Flow<List<SongMatch>>

    @Query("SELECT platform FROM song_match WHERE songId = :songId ORDER BY createdAt, platform")
    fun observePlatformsOf(songId: Long): Flow<List<String>>

    @Query("SELECT * FROM song_match WHERE songId = :songId ORDER BY createdAt, platform")
    suspend fun get(songId: Long): List<SongMatch>

    @Query("SELECT EXISTS (SELECT 1 FROM song_match WHERE songId = :songId)")
    suspend fun isMatched(songId: Long): Boolean

    @Query("SELECT EXISTS (SELECT 1 FROM song_match WHERE songId = :songId AND platform = :platform)")
    suspend fun isMatchedOn(songId: Long, platform: String): Boolean

    @Query("SELECT DISTINCT songId FROM song_match WHERE songId > 0")
    fun observeMatchedIds(): Flow<List<Long>>

    @Query("SELECT DISTINCT songId FROM song_match WHERE songId > 0")
    suspend fun getMatchedIds(): List<Long>

    /** The platform with the most songs first. */
    @Query("SELECT platform, COUNT(*) AS songCount FROM song_match WHERE songId > 0 GROUP BY platform ORDER BY songCount DESC, platform")
    fun observePlatforms(): Flow<List<PlatformCount>>

    @Query("SELECT songId FROM song_match WHERE platform = :platform AND songId > 0")
    suspend fun getIdsOnPlatform(platform: String): List<Long>

    /** A few songs of a platform, always the same ones. */
    @Query("SELECT * FROM song_match WHERE platform = :platform AND songId > 0 ORDER BY songId LIMIT :count")
    suspend fun getSome(platform: String, count: Int): List<SongMatch>

    @Upsert
    suspend fun upsert(match: SongMatch)

    @Query("DELETE FROM song_match WHERE songId = :songId AND platform = :platform")
    suspend fun delete(songId: Long, platform: String)

    /** Hands the matches of one song to another; on a platform where that has one, its own stays. */
    @Query("UPDATE OR IGNORE song_match SET songId = :toSongId WHERE songId = :fromSongId")
    suspend fun move(fromSongId: Long, toSongId: Long)

    /** What is left to confirm. A song may have got a match some other way since, such as by hand. */
    @Query(
        """
        SELECT songId, platform, state, isTicked, itemId, title, artist, album, alias, durationMs FROM match_proposal p
        WHERE NOT EXISTS (SELECT 1 FROM song_match WHERE songId = p.songId AND platform = p.platform) AND $IS_CURRENT
        """,
    )
    fun observeProposals(): Flow<List<MatchProposalLine>>

    @Query(
        """
        SELECT songId, platform, state, isTicked, itemId, title, artist, album, alias, durationMs FROM match_proposal p
        WHERE NOT EXISTS (SELECT 1 FROM song_match WHERE songId = p.songId AND platform = p.platform) AND $IS_CURRENT
        """,
    )
    suspend fun getProposals(): List<MatchProposalLine>

    @Query("SELECT * FROM match_proposal p WHERE songId = :songId AND $IS_CURRENT")
    suspend fun getProposal(songId: Long): MatchProposal?

    /** What something was found with on a platform, whatever has become of the song. */
    @Query("SELECT words FROM match_proposal WHERE platform = :platform AND state != :notFound LIMIT 1")
    suspend fun getWordsWithResults(platform: String, notFound: Int): String?

    /** Some of what something was found with, wherever. */
    @Query("SELECT words FROM match_proposal WHERE state != :notFound ORDER BY RANDOM() LIMIT :count")
    suspend fun getAnyWordsWithResults(notFound: Int, count: Int): List<String>

    /** A few songs of any platform. */
    @Query("SELECT * FROM song_match WHERE rowid IN (SELECT rowid FROM song_match WHERE songId > 0 ORDER BY RANDOM() LIMIT :count)")
    suspend fun getAny(count: Int): List<SongMatch>

    @Upsert
    suspend fun upsertProposal(proposal: MatchProposal)

    /** The songs with a proposal of a [state] that isn't ticked, whatever has become of them. */
    @Query("SELECT songId FROM match_proposal WHERE state = :state AND NOT isTicked")
    suspend fun getUntickedIds(state: Int): List<Long>

    /** What is shown for each of the songs. */
    @Query("SELECT songId, itemId FROM match_proposal WHERE songId IN (:songIds)")
    suspend fun getProposedItems(songIds: List<Long>): List<ProposedItem>

    @Query("UPDATE match_proposal SET isTicked = :isTicked WHERE songId IN (:songIds) AND itemId != ''")
    suspend fun setTicked(songIds: List<Long>, isTicked: Boolean)

    @Query("DELETE FROM match_proposal WHERE songId = :songId")
    suspend fun deleteProposal(songId: Long)

    @Query("UPDATE OR IGNORE match_proposal SET songId = :toSongId WHERE songId = :fromSongId")
    suspend fun moveProposal(fromSongId: Long, toSongId: Long)

    /** The songs that aren't on [platform]. */
    @Query("SELECT songId FROM match_miss p WHERE platform = :platform AND $IS_CURRENT")
    fun observeMissedIds(platform: String): Flow<List<Long>>

    @Query("SELECT songId FROM match_miss p WHERE platform = :platform AND $IS_CURRENT")
    suspend fun getMissedIds(platform: String): List<Long>

    @Upsert
    suspend fun upsertMiss(miss: MatchMiss)

    @Query("DELETE FROM match_miss WHERE songId = :songId")
    suspend fun deleteMisses(songId: Long)

    @Query("UPDATE OR IGNORE match_miss SET songId = :toSongId WHERE songId = :fromSongId")
    suspend fun moveMisses(fromSongId: Long, toSongId: Long)

    @Query("SELECT * FROM match_check")
    suspend fun getChecks(): List<MatchCheck>

    @Query("SELECT dateModified FROM match_check WHERE songId = :songId")
    suspend fun getCheck(songId: Long): Long?

    @Upsert
    suspend fun upsertCheck(check: MatchCheck)

    @Query("UPDATE OR IGNORE match_check SET songId = :toSongId WHERE songId = :fromSongId")
    suspend fun moveCheck(fromSongId: Long, toSongId: Long)

    @Query(
        "SELECT id, path, title, ifnull(artists, artist) AS artist, album, durationMs, dateModified FROM songs " +
            "WHERE id = :songId AND id > 0",
    )
    suspend fun getSought(songId: Long): SongSought?
}

/** The tag of the playlist of the row of `imported_song` at hand is on its song. */
private const val HAS_ITS_TAG = """EXISTS (
    SELECT 1 FROM song_tag st JOIN imported_playlist p ON p.tagId = st.tagId
    WHERE p.id = imported_song.playlistId AND st.songId = imported_song.songId
)"""

/** Songs can carry the tag of that playlist: it is there, and no group. */
private const val ITS_TAG_IS_THERE =
    "EXISTS (SELECT 1 FROM imported_playlist p JOIN tags t ON t.id = p.tagId WHERE p.id = imported_song.playlistId AND t.isGroup = 0)"

/** It says that the song has the tag. */
private const val SAYS_TAGGED = "imported_song.state IN (${ImportedCode.PLACED}, ${ImportedCode.OWN})"

/**
 * The playlists that were imported, and whose doing the tags on their songs are.
 *
 * Nothing is told here when the user takes a tag off a song: that the song is without it says so. So whatever
 * else takes tags off many songs at once has to see to it that this isn't mistaken for the user's wish: first
 * [noticeTakenOff], for what they really took off until then, and [reopen] or [reopenUntagged] afterwards.
 * And whoever puts a tag on songs or deletes songs has to call it for them before, as it can't be told after.
 */
@Dao
interface PlaylistDao {
    /** The latest first. */
    @Query(
        """
        SELECT p.id, p.platform, CASE WHEN t.isGroup = 0 THEN t.id END AS tagId, ifnull(t.name, p.tagName) AS tagName, p.songCount,
            ifnull(t.isGroup, 0) AS isGroup,
            (SELECT COUNT(DISTINCT s.songId) FROM imported_song s WHERE s.playlistId = p.id AND s.songId > 0) AS foundCount
        FROM imported_playlist p LEFT JOIN tags t ON t.id = p.tagId
        ORDER BY p.createdAt DESC, p.id DESC
        """,
    )
    fun observe(): Flow<List<ImportedPlaylistLine>>

    @Query("SELECT * FROM imported_playlist WHERE id = :id")
    suspend fun get(id: Long): ImportedPlaylist?

    @Query("SELECT * FROM imported_playlist WHERE link = :link")
    suspend fun getByLink(link: String): ImportedPlaylist?

    @Query("SELECT * FROM imported_playlist ORDER BY createdAt, id")
    suspend fun getAll(): List<ImportedPlaylist>

    @Insert
    suspend fun insert(playlist: ImportedPlaylist): Long

    @Update
    suspend fun update(playlist: ImportedPlaylist)

    /** The tags stay on the songs. */
    @Query("DELETE FROM imported_playlist WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM imported_song WHERE playlistId = :playlistId")
    suspend fun getSongs(playlistId: Long): List<ImportedSong>

    @Insert
    suspend fun insertSongs(songs: List<ImportedSong>)

    @Query("DELETE FROM imported_song WHERE playlistId = :playlistId")
    suspend fun deleteSongs(playlistId: Long)

    /** The songs that other playlists than [playlistId] have put the tag on. */
    @Query(
        "SELECT DISTINCT s.songId FROM imported_song s JOIN imported_playlist p ON p.id = s.playlistId " +
            "WHERE p.tagId = :tagId AND p.id != :playlistId AND s.state = ${ImportedCode.PLACED} AND s.songId IS NOT NULL",
    )
    suspend fun getPlacedElsewhere(tagId: Long, playlistId: Long): List<Long>

    /** The songs of other playlists than [playlistId] that the user took their tag off. */
    @Query(
        """
        SELECT DISTINCT s.songId FROM imported_song s JOIN imported_playlist p ON p.id = s.playlistId
        WHERE p.tagId = :tagId AND p.id != :playlistId AND s.songId IS NOT NULL
        AND s.state IN (${ImportedCode.PLACED}, ${ImportedCode.OWN}, ${ImportedCode.TAKEN_OFF})
        AND NOT EXISTS (SELECT 1 FROM song_tag st WHERE st.songId = s.songId AND st.tagId = :tagId)
        """,
    )
    suspend fun getTakenOffElsewhere(tagId: Long, playlistId: Long): List<Long>

    /** The library's songs that are matched on [platforms] (see [SongMatch]), with their ids there. */
    @Query("SELECT songId, itemId FROM song_match WHERE platform IN (:platforms) AND songId > 0 ORDER BY songId")
    suspend fun getMatched(platforms: List<String>): List<MatchedItem>

    @Query("SELECT DISTINCT platform FROM song_match")
    suspend fun getMatchedPlatforms(): List<String>

    /** Songs as they are compared, wherever their files are. */
    @Query("SELECT id, path, title, ifnull(artists, artist) AS artist, album, durationMs FROM songs WHERE id IN (:ids)")
    suspend fun getLibrarySongs(ids: List<Long>): List<LibrarySong>

    /** What the user has taken the tag off is remembered as that. */
    @Query(
        "UPDATE imported_song SET state = ${ImportedCode.TAKEN_OFF} " +
            "WHERE $SAYS_TAGGED AND songId IS NOT NULL AND $ITS_TAG_IS_THERE AND NOT $HAS_ITS_TAG",
    )
    suspend fun noticeTakenOff()

    /** The same for a few songs alone. */
    @Query(
        "UPDATE imported_song SET state = ${ImportedCode.TAKEN_OFF} " +
            "WHERE songId IN (:songIds) AND $SAYS_TAGGED AND $ITS_TAG_IS_THERE AND NOT $HAS_ITS_TAG",
    )
    suspend fun noticeTakenOff(songIds: List<Long>)

    /** The same for a few songs and the tag [tagId], which songs can carry, alone. */
    @Query(
        """
        UPDATE imported_song SET state = ${ImportedCode.TAKEN_OFF}
        WHERE songId IN (:songIds) AND $SAYS_TAGGED AND playlistId IN (SELECT id FROM imported_playlist WHERE tagId = :tagId)
        AND NOT EXISTS (SELECT 1 FROM song_tag st WHERE st.songId = imported_song.songId AND st.tagId = :tagId)
        """,
    )
    suspend fun noticeTakenOff(tagId: Long, songIds: List<Long>)

    /**
     * Where the user took the tag off and has put it on again, it is their own. That shows by the song having the
     * tag, so it only has to be written down for songs that are about to go.
     */
    @Query("UPDATE imported_song SET state = ${ImportedCode.OWN} WHERE songId IN (:songIds) AND state = ${ImportedCode.TAKEN_OFF} AND $HAS_ITS_TAG")
    suspend fun noticePutOnAgain(songIds: List<Long>)

    /** The user wants the tag [tagId] back on these songs: no playlist with it holds against it any more that they took it off. */
    @Query(
        "UPDATE imported_song SET state = ${ImportedCode.PLACED} WHERE songId IN (:songIds) AND state = ${ImportedCode.TAKEN_OFF} " +
            "AND playlistId IN (SELECT id FROM imported_playlist WHERE tagId = :tagId)",
    )
    suspend fun putOnAgain(tagId: Long, songIds: List<Long>)

    /** The songs of the playlists with the tag [tagId] lost it, and are to get it again. */
    @Query(
        "UPDATE imported_song SET state = ${ImportedCode.OPEN} " +
            "WHERE $SAYS_TAGGED AND playlistId IN (SELECT id FROM imported_playlist WHERE tagId = :tagId)",
    )
    suspend fun reopen(tagId: Long)

    /** The same for all songs that are without the tag they should have. */
    @Query(
        "UPDATE imported_song SET state = ${ImportedCode.OPEN} " +
            "WHERE $SAYS_TAGGED AND songId IS NOT NULL AND $ITS_TAG_IS_THERE AND NOT $HAS_ITS_TAG",
    )
    suspend fun reopenUntagged()

    /**
     * For two songs that become one: where a playlist put its tag on [songId], but the other has it as the
     * user's own, it is the user's from now on. To be asked both ways, before the tags are handed over.
     */
    @Query(
        """
        UPDATE imported_song SET state = ${ImportedCode.OWN} WHERE songId = :songId AND state = ${ImportedCode.PLACED}
        AND EXISTS (
            SELECT 1 FROM song_tag st JOIN imported_playlist p ON p.tagId = st.tagId
            WHERE p.id = imported_song.playlistId AND st.songId = :otherId
        )
        AND NOT EXISTS (
            SELECT 1 FROM imported_song o JOIN imported_playlist op ON op.id = o.playlistId
            WHERE o.songId = :otherId AND o.state = ${ImportedCode.PLACED}
                AND op.tagId = (SELECT tagId FROM imported_playlist WHERE id = imported_song.playlistId)
        )
        """,
    )
    suspend fun yieldToOwn(songId: Long, otherId: Long)

    @Query("UPDATE imported_song SET songId = :toSongId WHERE songId = :fromSongId")
    suspend fun move(fromSongId: Long, toSongId: Long)

    /**
     * For two tags that become one: the songs a playlist put [tagId] on, but which have the other as the
     * user's own. As with [yieldToOwn], to be asked both ways.
     */
    @Query(
        """
        SELECT s.* FROM imported_song s JOIN imported_playlist p ON p.id = s.playlistId
        WHERE p.tagId = :tagId AND s.state = ${ImportedCode.PLACED}
        AND EXISTS (SELECT 1 FROM song_tag WHERE songId = s.songId AND tagId = :otherId)
        AND NOT EXISTS (
            SELECT 1 FROM imported_song o JOIN imported_playlist op ON op.id = o.playlistId
            WHERE o.songId = s.songId AND o.state = ${ImportedCode.PLACED} AND op.tagId = :otherId
        )
        """,
    )
    suspend fun getOwnOnOther(tagId: Long, otherId: Long): List<ImportedSong>

    /** Changes the state of a song only if it still has the one [from]. */
    @Query("UPDATE imported_song SET state = :to WHERE playlistId = :playlistId AND itemId = :itemId AND state = :from")
    suspend fun setState(playlistId: Long, itemId: String, from: Int, to: Int)

    @Query("SELECT id FROM imported_playlist WHERE tagId = :tagId")
    suspend fun getIdsWithTag(tagId: Long): List<Long>

    /** Changes the tag of a playlist only if it still has the one [from]. */
    @Query("UPDATE imported_playlist SET tagId = :to WHERE id = :id AND tagId = :from")
    suspend fun setTag(id: Long, from: Long, to: Long)
}

/** That a song of the library is matched with one of a platform. */
data class MatchedItem(val songId: Long, val itemId: String)

data class TagFilterRow(val id: Long, val filterState: Int)

data class TagSongCount(val tagId: Long, val songCount: Int)

/**
 * Tags. Apart from the filter states and [observeTagRows], the queries for tags cover only the user's
 * own: the app's (`Tag.appKey`), those of artists among them, can't be listed, renamed, deleted or
 * nested through them.
 *
 * Songs are linked to the user's tags and to the app's tag "Hidden from Tagi", and to no other
 * (see [takesSongs]). What the AI changes, or undoing that puts back, must leave the links to that
 * one alone: [getTagIdsOfSong], [deleteLinksOfSong] and [getAllLinks] don't know them. The queries
 * that take a tag's id and those that hand over what a song has do.
 *
 * What is observed leaves out songs waiting for their files (negative ids, see [Song]). The other
 * queries include them, so that they follow when a tag is deleted, merged or put back.
 */
@Dao
interface TagDao {
    /**
     * Every row, the app's own tags included (with [TagWithCount.appKey] set), so the user's tags
     * and the app's filter states come in one read: `TagRepository` splits them.
     */
    @Query(
        """
        SELECT t.id, t.name, t.filterState, t.createdAt, t.isGroup, t.appKey, COUNT(st.songId) AS songCount
        FROM tags t LEFT JOIN song_tag st ON st.tagId = t.id AND st.songId > 0
        GROUP BY t.id
        ORDER BY t.createdAt, t.id
        """,
    )
    fun observeTagRows(): Flow<List<TagWithCount>>

    @Query("SELECT * FROM song_tag WHERE songId > 0")
    fun observeLinks(): Flow<List<SongTag>>

    /** The links [observeLinks] leaves out. */
    @Query("SELECT * FROM song_tag WHERE songId < 0")
    fun observeWaitingLinks(): Flow<List<SongTag>>

    /** The app's tag that is put on songs included. */
    @Query("SELECT tagId FROM song_tag WHERE songId = :songId")
    fun observeTagIdsOfSong(songId: Long): Flow<List<Long>>

    /** The user's tags on a song. */
    @Query("SELECT tagId FROM song_tag WHERE songId = :songId AND tagId IN (SELECT id FROM tags WHERE appKey IS NULL)")
    suspend fun getTagIdsOfSong(songId: Long): List<Long>

    /** Takes the user's tags off a song. */
    @Query("DELETE FROM song_tag WHERE songId = :songId AND tagId IN (SELECT id FROM tags WHERE appKey IS NULL)")
    suspend fun deleteLinksOfSong(songId: Long)

    /** Whether songs can carry a tag: a plain one of the user's, or the app's one for that. */
    @Query(
        "SELECT EXISTS (SELECT 1 FROM tags WHERE id = :id AND isGroup = 0 " +
            "AND (appKey IS NULL OR appKey = '$HIDDEN_FROM_TAGI_KEY'))",
    )
    suspend fun takesSongs(id: Long): Boolean

    @Query("SELECT id FROM tags WHERE isGroup = 1 AND appKey IS NULL")
    suspend fun getGroupIds(): List<Long>

    @Query("SELECT * FROM tags WHERE id = :id AND appKey IS NULL")
    suspend fun getTag(id: Long): Tag?

    @Query("SELECT * FROM tags WHERE appKey IS NULL")
    suspend fun getAllTags(): List<Tag>

    /** Every link to the user's tags. */
    @Query("SELECT * FROM song_tag WHERE tagId IN (SELECT id FROM tags WHERE appKey IS NULL)")
    suspend fun getAllLinks(): List<SongTag>

    /** Also drops every song and hierarchy link (cascade). */
    @Query("DELETE FROM tags WHERE appKey IS NULL")
    suspend fun deleteAllTags()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTags(tags: List<Tag>)

    @Query("SELECT name FROM tags WHERE appKey IS NULL")
    suspend fun getAllNames(): List<String>

    @Query("SELECT songId FROM song_tag WHERE tagId = :tagId")
    suspend fun getSongIdsOfTag(tagId: Long): List<Long>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTag(tag: Tag): Long

    @Query("UPDATE tags SET name = :name WHERE id = :id AND appKey IS NULL")
    suspend fun renameTag(id: Long, name: String)

    /** The row of an artist that was put under another is there until the app is closed, but is no artist any more. */
    @Query(
        "UPDATE tags SET filterState = :state WHERE id = :id " +
            "AND (appKey IS NULL OR appKey != '$ARTIST_KEY' OR EXISTS (SELECT 1 FROM artist WHERE id = :id))",
    )
    suspend fun setFilterState(id: Long, state: Int)

    @Query("UPDATE tags SET isGroup = :isGroup WHERE id = :id AND appKey IS NULL")
    suspend fun setGroup(id: Long, isGroup: Boolean)

    @Query("DELETE FROM song_tag WHERE tagId = :tagId")
    suspend fun deleteLinksOfTag(tagId: Long)

    /** The tags whose filter state isn't neutral, the app's own tags included. */
    @Query("SELECT id, filterState FROM tags WHERE filterState != 0")
    suspend fun getActiveFilterStates(): List<TagFilterRow>

    /** Resets every tag, the app's own tags included. */
    @Query("UPDATE tags SET filterState = 0")
    suspend fun resetFilterStates()

    @Query("DELETE FROM tags WHERE id = :id AND appKey IS NULL")
    suspend fun deleteTag(id: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLink(link: SongTag)

    @Query("DELETE FROM song_tag WHERE songId = :songId AND tagId = :tagId")
    suspend fun deleteLink(songId: Long, tagId: Long)

    /** Links [songIds] to a tag, skipping songs that no longer exist; never to an app tag songs can't carry. */
    @Query(
        "INSERT OR IGNORE INTO song_tag (songId, tagId) SELECT id, :tagId FROM songs WHERE id IN (:songIds) " +
            "AND EXISTS (SELECT 1 FROM tags WHERE id = :tagId AND (appKey IS NULL OR appKey = '$HIDDEN_FROM_TAGI_KEY'))",
    )
    suspend fun linkExistingSongs(tagId: Long, songIds: List<Long>)

    /** Gives [toSongId] the tags of [fromSongId] that it lacks, the app's among them. */
    @Query("INSERT OR IGNORE INTO song_tag (songId, tagId) SELECT :toSongId, tagId FROM song_tag WHERE songId = :fromSongId")
    suspend fun copyLinks(fromSongId: Long, toSongId: Long)

    @Query("SELECT id FROM tags WHERE appKey IS NULL ORDER BY createdAt, id")
    suspend fun getAllTagIds(): List<Long>

    @Query("SELECT * FROM tag_parent")
    fun observeTagEdges(): Flow<List<TagParent>>

    @Query("SELECT * FROM tag_parent")
    suspend fun getTagEdges(): List<TagParent>

    @Query("SELECT parentId FROM tag_parent WHERE childId = :childId")
    suspend fun getParentIds(childId: Long): List<Long>

    @Query("SELECT childId FROM tag_parent WHERE parentId = :parentId")
    suspend fun getChildIds(parentId: Long): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTagEdge(edge: TagParent)

    @Query("DELETE FROM tag_parent WHERE parentId = :parentId AND childId = :childId")
    suspend fun deleteTagEdge(parentId: Long, childId: Long)

    // For many songs at once; [songIds] are to come in parts, as SQLite takes only so many

    @Query("DELETE FROM song_tag WHERE tagId = :tagId AND songId IN (:songIds)")
    suspend fun deleteLinks(tagId: Long, songIds: List<Long>)

    /** How many of [songIds] each tag is on, the app's among them; none for a tag that is on none. */
    @Query("SELECT tagId, COUNT(*) AS songCount FROM song_tag WHERE songId IN (:songIds) GROUP BY tagId")
    suspend fun countTagsOf(songIds: List<Long>): List<TagSongCount>

    @Query("SELECT id FROM tags WHERE name = :name AND appKey IS NULL")
    suspend fun getIdByName(name: String): Long?
}

/** A row for each name of each stored artist: the artist that was added first comes first, and so does its first name. */
private const val ARTISTS_WITH_NAMES =
    "SELECT a.id, a.name, n.name AS alias FROM artist a JOIN artist_name n ON n.artistId = a.id ORDER BY a.id DESC, n.rowid"

/** The artists that are stored, see [Artist]. */
@Dao
interface ArtistDao {
    @Query(ARTISTS_WITH_NAMES)
    fun observe(): Flow<List<ArtistWithName>>

    @Query(ARTISTS_WITH_NAMES)
    suspend fun getAll(): List<ArtistWithName>

    /** The id given last; they count down. One of an artist who was put under another isn't given again, see [dissolve]. */
    @Query("SELECT MIN(id) FROM tags WHERE appKey = '$ARTIST_KEY'")
    suspend fun getLastId(): Long?

    /** The row an [Artist] needs first. */
    @Insert
    suspend fun insertRow(tag: Tag)

    @Insert
    suspend fun insert(artist: Artist)

    @Insert
    suspend fun insertName(name: ArtistName)

    @Query("UPDATE artist SET name = :name WHERE id = :id")
    suspend fun setShownName(id: Long, name: String)

    @Query("DELETE FROM artist_name WHERE name = :name")
    suspend fun deleteName(name: String)

    @Query("UPDATE artist_name SET artistId = :to WHERE artistId = :from")
    suspend fun moveNames(from: Long, to: Long)

    @Query("UPDATE artist_name SET artistId = :to WHERE name = :name")
    suspend fun moveName(name: String, to: Long)

    /** Whether the row in `tags` is there that the artist [id] needs, or needed, see [dissolve]. */
    @Query("SELECT EXISTS (SELECT 1 FROM tags WHERE id = :id AND appKey = '$ARTIST_KEY')")
    suspend fun hasRow(id: Long): Boolean

    @Query("SELECT id, filterState FROM tags WHERE id IN (:ids) AND filterState != 0")
    suspend fun getFilterStates(ids: List<Long>): List<TagFilterRow>

    /** Gives the artist [to] the filter state of [from], unless it has one itself. */
    @Query("UPDATE tags SET filterState = (SELECT filterState FROM tags WHERE id = :from) WHERE id = :to AND filterState = 0")
    suspend fun passFilterState(from: Long, to: Long)

    /**
     * Ends an artist whose names another has now, in the filter and in rules too. Its row in `tags` stays until the
     * database is opened again: something that still knows the id must not find another artist by it.
     */
    @Transaction
    suspend fun dissolve(id: Long) {
        clearFilterState(id)
        deleteRules(id)
        delete(id)
    }

    @Query("UPDATE tags SET filterState = 0 WHERE id = :id")
    suspend fun clearFilterState(id: Long)

    @Query("DELETE FROM preset_tag WHERE tagId = :id")
    suspend fun deleteRules(id: Long)

    @Query("DELETE FROM artist WHERE id = :id")
    suspend fun delete(id: Long)
}

/** The songs that wait for their files and have anything to hand over: a tag, a play, a match, a preset's cover or a place in a playlist. */
private const val WAITING_WITH_SOMETHING = """
    FROM songs s WHERE s.id < 0 AND (
        EXISTS (SELECT 1 FROM song_tag WHERE songId = s.id)
        OR EXISTS (SELECT 1 FROM play_history WHERE songId = s.id)
        OR EXISTS (SELECT 1 FROM song_match WHERE songId = s.id)
        OR EXISTS (SELECT 1 FROM imported_song WHERE songId = s.id)
        OR EXISTS (SELECT 1 FROM presets WHERE coverSongId = s.id)
    )
"""

/**
 * For backups, and for the songs of one that wait for their files (negative ids, see [Song]): these
 * queries include them.
 */
@Dao
interface BackupDao {
    @Query("SELECT id, path, size, title, artist, durationMs, album FROM songs")
    suspend fun getTraits(): List<SongTraits>

    @Query("SELECT id, path, size, title, artist, durationMs, album FROM songs")
    fun observeTraits(): Flow<List<SongTraits>>

    @Query("SELECT EXISTS (SELECT 1 FROM songs WHERE id < 0)")
    suspend fun hasWaiting(): Boolean

    /** How many songs wait for their files, those left with nothing to hand over not counted. */
    @Query("SELECT COUNT(*) $WAITING_WITH_SOMETHING")
    fun observeWaitingCount(): Flow<Int>

    /** The songs [observeWaitingCount] counts. */
    @Query("SELECT s.id $WAITING_WITH_SOMETHING")
    suspend fun getWaitingWithSomething(): List<Long>

    /** Their tags, plays and matches go with them (cascade), but not the covers presets have from them. */
    @Query("DELETE FROM songs WHERE id < 0")
    suspend fun deleteWaiting()

    @Query("SELECT songId FROM restored_song")
    suspend fun getRestored(): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markRestored(songs: List<RestoredSong>)

    /** Hands the mark of one song to another. */
    @Query("UPDATE OR IGNORE restored_song SET songId = :toSongId WHERE songId = :fromSongId")
    suspend fun moveRestored(fromSongId: Long, toSongId: Long)

    @Query("DELETE FROM restored_song")
    suspend fun clearRestored()

    /** Returns -1 for each link that was there already. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLinks(links: List<SongTag>): List<Long>

    @Query("SELECT * FROM play_history ORDER BY startedAt, id")
    suspend fun getPlays(): List<PlayRecord>

    @Query("SELECT startedAt FROM play_history")
    suspend fun getPlayTimes(): List<Long>

    @Insert
    suspend fun insertPlays(plays: List<PlayRecord>)

    /** Also those of songs that wait for their files. */
    @Query("SELECT DISTINCT songId FROM song_match")
    suspend fun getMatchedSongIds(): List<Long>

    /** The matches of a few songs, as each may be large. */
    @Query("SELECT * FROM song_match WHERE songId IN (:songIds)")
    suspend fun getMatches(songIds: List<Long>): List<SongMatch>

    /** Returns -1 for each song that has a match on the platform already, which stays. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMatches(matches: List<SongMatch>): List<Long>

    @Query("SELECT * FROM presets ORDER BY createdAt, id")
    suspend fun getPresets(): List<Preset>
}

@Dao
interface AiSuggestionDao {
    @Query("SELECT * FROM ai_suggestion WHERE songId = :songId")
    suspend fun get(songId: Long): AiSuggestionCache?

    @Upsert
    suspend fun upsert(entry: AiSuggestionCache)

    /** Hands what was suggested for one song to another that has nothing yet. */
    @Query("UPDATE OR IGNORE ai_suggestion SET songId = :toSongId WHERE songId = :fromSongId")
    suspend fun move(fromSongId: Long, toSongId: Long)
}

@Dao
interface PresetDao {
    @Query("SELECT * FROM presets")
    fun observePresets(): Flow<List<Preset>>

    @Query("SELECT * FROM preset_tag")
    fun observePresetTags(): Flow<List<PresetTag>>

    @Query("SELECT name FROM presets")
    suspend fun getAllNames(): List<String>

    @Query("SELECT * FROM presets WHERE id = :id")
    suspend fun getPreset(id: Long): Preset?

    @Insert
    suspend fun insertPreset(preset: Preset): Long

    @Query("UPDATE presets SET name = :name WHERE id = :id")
    suspend fun renamePreset(id: Long, name: String)

    @Query("DELETE FROM presets WHERE id = :id")
    suspend fun deletePreset(id: Long)

    @Query("UPDATE presets SET coverSongId = :songId WHERE id = :id")
    suspend fun setCover(id: Long, songId: Long?)

    /** Presets that chose the cover of [fromSongId] get that of [toSongId]. */
    @Query("UPDATE presets SET coverSongId = :toSongId WHERE coverSongId = :fromSongId")
    suspend fun moveCovers(fromSongId: Long, toSongId: Long)

    /** Presets whose cover is that of a song waiting for its file (negative id, see [Song]) have none chosen then. */
    @Query("UPDATE presets SET coverSongId = NULL WHERE coverSongId < 0")
    suspend fun clearWaitingCovers()

    @Query("UPDATE presets SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean)

    @Query("SELECT * FROM preset_tag WHERE presetId = :presetId")
    suspend fun getTagsOfPreset(presetId: Long): List<PresetTag>

    @Query("SELECT * FROM preset_tag WHERE tagId IN (:tagIds)")
    suspend fun getPresetTagsOfTags(tagIds: List<Long>): List<PresetTag>

    @Query("SELECT * FROM preset_tag")
    suspend fun getAllPresetTags(): List<PresetTag>

    @Upsert
    suspend fun upsertPresetTag(presetTag: PresetTag)

    @Query("DELETE FROM preset_tag WHERE presetId = :presetId AND tagId = :tagId")
    suspend fun deletePresetTag(presetId: Long, tagId: Long)

    /** Puts rules back, skipping the ones whose preset or tag is gone meanwhile, or whose artist, see [ArtistDao.dissolve]. */
    @Query(
        """
        INSERT OR IGNORE INTO preset_tag (presetId, tagId, state)
        SELECT :presetId, :tagId, :state
        WHERE EXISTS (SELECT 1 FROM presets WHERE id = :presetId) AND EXISTS (
            SELECT 1 FROM tags WHERE id = :tagId
            AND (appKey IS NULL OR appKey != '$ARTIST_KEY' OR EXISTS (SELECT 1 FROM artist WHERE id = :tagId))
        )
        """,
    )
    suspend fun restorePresetTag(presetId: Long, tagId: Long, state: Int)

    /** Gives [toTagId] the states [fromTagId] has in the presets, where it has none of its own. */
    @Query(
        """
        INSERT OR IGNORE INTO preset_tag (presetId, tagId, state)
        SELECT presetId, :toTagId, state FROM preset_tag WHERE tagId = :fromTagId
        """,
    )
    suspend fun copyPresetTags(fromTagId: Long, toTagId: Long)
}
