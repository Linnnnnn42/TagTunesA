package io.github.linnnnnn42.tagtunesa.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.DeleteTable
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import io.github.linnnnnn42.tagtunesa.domain.AppTag

@Database(
    entities = [
        Song::class, Tag::class, SongTag::class, TagParent::class, PlayRecord::class, AiSuggestionCache::class,
        Preset::class, PresetTag::class, RestoredSong::class,
        SongMatch::class, MatchProposal::class, MatchCheck::class, MatchMiss::class,
        ImportedPlaylist::class, ImportedSong::class, Artist::class, ArtistName::class,
    ],
    version = 17,
    exportSchema = true,
    autoMigrations = [
        // 2: tag_parent (nested tags)
        AutoMigration(from = 1, to = 2),
        // 3: play_history (listening statistics)
        AutoMigration(from = 2, to = 3),
        // 4: tags.isGroup
        AutoMigration(from = 3, to = 4),
        // 5: ai_suggestion (tags suggested while a song played)
        AutoMigration(from = 4, to = 5),
        // 6: presets and preset_tag (saved tag combinations)
        AutoMigration(from = 5, to = 6),
        // 7: presets.coverSongId (the cover on top of a preset's stack)
        AutoMigration(from = 6, to = 7),
        // 8: presets.pinned
        AutoMigration(from = 7, to = 8),
        // 9: tags.appKey and the rows of the app's own tags ("Untagged", "All songs")
        AutoMigration(from = 8, to = 9, spec = AppDatabase.AddAppTags::class),
        // 10: restored_song (songs that have got what a restored backup had for them)
        AutoMigration(from = 9, to = 10),
        // 11: the row of the app's tag "Hidden from Tagi"; no change to the tables
        AutoMigration(from = 10, to = 11, spec = AppDatabase.AddAppTags::class),
        // 12: song_comment (the user's own comments on songs)
        AutoMigration(from = 11, to = 12),
        // 13: song_match, match_proposal and match_check (which songs of platforms the library's are)
        AutoMigration(from = 12, to = 13),
        // 14: match_miss (on which platforms a song wasn't found)
        AutoMigration(from = 13, to = 14, spec = AppDatabase.AddMisses::class),
        // 15: imported_playlist and imported_song (playlists of platforms, and which tag their songs got)
        AutoMigration(from = 14, to = 15),
        // 16: song_comment is gone again, and what was in it
        AutoMigration(from = 15, to = 16, spec = AppDatabase.DropComments::class),
        // 17: artist and artist_name (the artists that the filter or a preset's rule has)
        AutoMigration(from = 16, to = 17),
    ],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun tagDao(): TagDao
    abstract fun playDao(): PlayDao
    abstract fun aiSuggestionDao(): AiSuggestionDao
    abstract fun presetDao(): PresetDao
    abstract fun backupDao(): BackupDao
    abstract fun matchDao(): MatchDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun artistDao(): ArtistDao

    /** For each version that brings new tags of the app's own. */
    class AddAppTags : AutoMigrationSpec {
        override fun onPostMigrate(connection: SQLiteConnection) = insertAppTags(connection)
    }

    /** What wasn't found before was looked for on the platform it is stored with. */
    class AddMisses : AutoMigrationSpec {
        override fun onPostMigrate(connection: SQLiteConnection) = connection.execSQL(
            // 2: `MatchGroup.NotFound`
            "INSERT INTO match_miss (songId, platform, forTitle, forArtist, forAlbum, forDurationMs) " +
                "SELECT songId, platform, forTitle, forArtist, forAlbum, forDurationMs FROM match_proposal WHERE state = 2",
        )
    }

    /** Users can't write comments on songs any more. */
    @DeleteTable(tableName = "song_comment")
    class DropComments : AutoMigrationSpec

    /**
     * Gives a new database the rows of the app's own tags, and puts back any that went missing each
     * time it opens: presets and the filter write to them, which a missing row would make fail.
     * Artists that nothing uses any more go when it opens, and not before: until the app is closed,
     * undoing something may need their rows again. Those with several names stay, as the user has put
     * these together. Every builder of the database needs this.
     */
    object AppTagRows : Callback() {
        override fun onCreate(connection: SQLiteConnection) = insertAppTags(connection)

        override fun onOpen(connection: SQLiteConnection) {
            insertAppTags(connection)
            connection.execSQL(
                "DELETE FROM tags WHERE appKey = '$ARTIST_KEY' AND filterState = 0 " +
                    "AND NOT EXISTS (SELECT 1 FROM preset_tag WHERE tagId = tags.id) " +
                    "AND (SELECT COUNT(*) FROM artist_name WHERE artistId = tags.id) < 2",
            )
        }
    }

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "tagtunes.db")
                .addCallback(AppTagRows)
                .build()

        /**
         * Adds the rows of the app's own tags (see [AppTag]) that are missing: when the database
         * is created or opened, and when an upgrade brings new ones. Does nothing when they are there.
         */
        internal fun insertAppTags(connection: SQLiteConnection) {
            for (tag in AppTag.entries) {
                // Fixed ids and names that no user tag can have, so nothing clashes.
                connection.execSQL(
                    "INSERT OR IGNORE INTO tags (id, name, filterState, createdAt, isGroup, appKey) " +
                        "VALUES (${tag.id}, '${AppTag.storedName(tag)}', 0, 0, 0, '${tag.key}')",
                )
            }
        }
    }
}
