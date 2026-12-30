package io.github.linnnnnn42.tagtunesa.data.db

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.room.useReaderConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Upgrades of the database keep the user's data: the tags they gave their songs can't be scanned
 * again. Runs every migration against the schemas exported to app/schemas, so a new database
 * version without a migration (or with a broken one) fails here instead of on the users' phones.
 *
 * Uses Room's driver API: its older SupportSQLite API compares database paths by their last `/`,
 * which fails on Windows.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    /** The newest exported schema, which is the database's current version. */
    private val latest: Int = instrumentation.context.assets
        .list(AppDatabase::class.java.canonicalName!!).orEmpty()
        .mapNotNull { it.removeSuffix(".json").toIntOrNull() }
        .max()

    private fun helper(name: String) = MigrationTestHelper(
        instrumentation = instrumentation,
        file = context.getDatabasePath(name),
        driver = AndroidSQLiteDriver(),
        databaseClass = AppDatabase::class,
    )

    @Test
    fun everyVersionUpgradesToTheNext() {
        assertTrue("expected exported schemas from version 1 up", latest >= 2)
        for (version in 1 until latest) {
            val helper = helper("step-$version")
            helper.createDatabase(version).close()
            helper.runMigrationsAndValidate(version + 1).close()
        }
    }

    @Test
    fun songsAndTagsFromTheFirstVersionSurvive() {
        val helper = helper("from-1")
        helper.createDatabase(1).use { db ->
            db.insertSong(1, "Song A")
            db.insertSong(2, "Song B")
            db.execSQL("INSERT INTO tags (id, name, filterState, createdAt) VALUES (1, 'Calm', 0, 100), (2, 'Rain', 1, 200)")
            db.execSQL("INSERT INTO song_tag (songId, tagId) VALUES (1, 1), (1, 2), (2, 2)")
        }

        helper.runMigrationsAndValidate(latest).use { db ->
            assertEquals(listOf("1:Song A", "2:Song B"), db.rows("SELECT id || ':' || title FROM songs ORDER BY id"))
            // Tags gained isGroup (version 4), which old tags start without, and the app's own
            // tags (version 9), apart from the user's.
            assertEquals(
                listOf("1:Calm:0:0", "2:Rain:1:0"),
                db.rows("SELECT id || ':' || name || ':' || filterState || ':' || isGroup FROM tags WHERE appKey IS NULL ORDER BY id"),
            )
            assertEquals(
                listOf("1-1", "1-2", "2-2"),
                db.rows("SELECT songId || '-' || tagId FROM song_tag ORDER BY songId, tagId"),
            )
        }
        assertRoomOpens("from-1")
    }

    @Test
    fun presetsFromTheirFirstVersionSurvive() {
        val helper = helper("from-6")
        helper.createDatabase(6).use { db ->
            db.insertSong(1, "Song A")
            db.execSQL("INSERT INTO tags (id, name, filterState, createdAt, isGroup) VALUES (1, 'Calm', 0, 100, 0)")
            db.execSQL("INSERT INTO presets (id, name, createdAt) VALUES (1, 'Evening', 300)")
            db.execSQL("INSERT INTO preset_tag (presetId, tagId, state) VALUES (1, 1, 1)")
        }

        helper.runMigrationsAndValidate(latest).use { db ->
            // Presets gained a cover (version 7) and pinning (version 8): none and unpinned.
            assertEquals(
                listOf("1:Evening:null:0"),
                db.rows("SELECT id || ':' || name || ':' || ifnull(coverSongId, 'null') || ':' || pinned FROM presets"),
            )
            assertEquals(listOf("1-1-1"), db.rows("SELECT presetId || '-' || tagId || '-' || state FROM preset_tag"))
        }
        assertRoomOpens("from-6")
    }

    @Test
    fun theAppsOwnTagsJoinTheUsersTags() {
        val helper = helper("from-8")
        helper.createDatabase(8).use { db ->
            db.insertSong(1, "Song A")
            // A user tag may well be called like one of the app's own: its row is apart.
            db.execSQL("INSERT INTO tags (id, name, filterState, createdAt, isGroup) VALUES (1, 'Untagged', 1, 100, 0)")
            db.execSQL("INSERT INTO song_tag (songId, tagId) VALUES (1, 1)")
            db.execSQL("INSERT INTO presets (id, name, createdAt, pinned) VALUES (1, 'Evening', 300, 1)")
            db.execSQL("INSERT INTO preset_tag (presetId, tagId, state) VALUES (1, 1, 2)")
        }

        helper.runMigrationsAndValidate(latest).use { db ->
            assertEquals(
                listOf("-3:hidden_from_tagi:0", "-2:all_songs:0", "-1:untagged:0", "1:null:1"),
                db.rows("SELECT id || ':' || ifnull(appKey, 'null') || ':' || filterState FROM tags ORDER BY id"),
            )
            assertEquals(listOf("Untagged"), db.rows("SELECT name FROM tags WHERE appKey IS NULL"))
            assertEquals(listOf("1-1"), db.rows("SELECT songId || '-' || tagId FROM song_tag"))
            assertEquals(listOf("1-1-2"), db.rows("SELECT presetId || '-' || tagId || '-' || state FROM preset_tag"))
            // Presets can use them like any tag.
            db.execSQL("INSERT INTO preset_tag (presetId, tagId, state) VALUES (1, -1, 1)")
        }
        assertRoomOpens("from-8")
    }

    @Test
    fun everythingFromBeforeBackupsSurvives() {
        val helper = helper("from-9")
        helper.createDatabase(9).use { db ->
            db.insertSong(1, "Song A")
            db.execSQL("INSERT INTO tags (id, name, filterState, createdAt, isGroup) VALUES (1, 'Calm', 0, 100, 0), (2, 'Mood', 0, 90, 1)")
            db.execSQL("INSERT INTO tag_parent (parentId, childId) VALUES (2, 1)")
            db.execSQL("INSERT INTO song_tag (songId, tagId) VALUES (1, 1)")
            db.execSQL("INSERT INTO presets (id, name, createdAt, coverSongId, pinned) VALUES (1, 'Evening', 300, 1, 1)")
            db.execSQL("INSERT INTO preset_tag (presetId, tagId, state) VALUES (1, 1, 2)")
            db.execSQL("INSERT INTO play_history (id, songId, startedAt, listenedMs, durationMs, counted) VALUES (1, 1, 400, 5, 6, 1)")
        }

        helper.runMigrationsAndValidate(latest).use { db ->
            assertEquals(listOf("1:Song A"), db.rows("SELECT id || ':' || title FROM songs"))
            assertEquals(
                listOf("1:Calm:0", "2:Mood:1"),
                db.rows("SELECT id || ':' || name || ':' || isGroup FROM tags WHERE appKey IS NULL ORDER BY id"),
            )
            assertEquals(listOf("2-1"), db.rows("SELECT parentId || '-' || childId FROM tag_parent"))
            assertEquals(listOf("1-1"), db.rows("SELECT songId || '-' || tagId FROM song_tag"))
            assertEquals(listOf("1:Evening:1:1"), db.rows("SELECT id || ':' || name || ':' || coverSongId || ':' || pinned FROM presets"))
            assertEquals(listOf("1-1-2"), db.rows("SELECT presetId || '-' || tagId || '-' || state FROM preset_tag"))
            assertEquals(listOf("1:400:5:6:1"), db.rows("SELECT songId || ':' || startedAt || ':' || listenedMs || ':' || durationMs || ':' || counted FROM play_history"))
            assertEquals(emptyList<String>(), db.rows("SELECT songId FROM restored_song"))
        }
        assertRoomOpens("from-9")
    }

    @Test
    fun theTagHiddenFromTagiJoinsWithoutTouchingAnything() {
        val helper = helper("from-10")
        helper.createDatabase(10).use { db ->
            db.insertSong(1, "Song A")
            // One of a restored backup that waits for its file.
            db.insertSong(-1, "Song B")
            db.execSQL("INSERT INTO tags (id, name, filterState, createdAt, isGroup, appKey) VALUES (-1, '\u200Duntagged', 2, 0, 0, 'untagged')")
            db.execSQL("INSERT INTO tags (id, name, filterState, createdAt, isGroup, appKey) VALUES (-2, '\u200Dall_songs', 1, 0, 0, 'all_songs')")
            // The user has tags called like it already: they stay theirs, with their songs.
            db.execSQL(
                "INSERT INTO tags (id, name, filterState, createdAt, isGroup) " +
                    "VALUES (1, '不给 Tagi 看', 1, 100, 0), (2, 'Hidden from Tagi', 0, 200, 0)",
            )
            db.execSQL("INSERT INTO song_tag (songId, tagId) VALUES (1, 1), (-1, 1), (1, 2)")
            db.execSQL("INSERT INTO presets (id, name, createdAt, pinned) VALUES (1, 'Evening', 300, 1)")
            db.execSQL("INSERT INTO preset_tag (presetId, tagId, state) VALUES (1, -1, 1), (1, 1, 2)")
            db.execSQL("INSERT INTO restored_song (songId) VALUES (1)")
        }

        helper.runMigrationsAndValidate(11).use { db ->
            assertEquals(
                listOf(
                    "-3:hidden_from_tagi:0", "-2:all_songs:1", "-1:untagged:2",
                    "1:null:1", "2:null:0",
                ),
                db.rows("SELECT id || ':' || ifnull(appKey, 'null') || ':' || filterState FROM tags ORDER BY id"),
            )
            assertEquals(listOf("不给 Tagi 看", "Hidden from Tagi"), db.rows("SELECT name FROM tags WHERE appKey IS NULL ORDER BY id"))
            assertEquals(listOf("-1-1", "1-1", "1-2"), db.rows("SELECT songId || '-' || tagId FROM song_tag ORDER BY songId, tagId"))
            assertEquals(listOf("1--1-1", "1-1-2"), db.rows("SELECT presetId || '-' || tagId || '-' || state FROM preset_tag ORDER BY tagId"))
            assertEquals(listOf("1"), db.rows("SELECT songId FROM restored_song"))
            db.execSQL("INSERT INTO song_tag (songId, tagId) VALUES (1, -3)")
        }
        assertRoomOpens("from-10")
    }

    @Test
    fun everythingFromVersion160Survives() {
        val helper = helper("from-11")
        helper.createDatabase(11).use { db ->
            db.insertSong(1, "Song A")
            // One of a restored backup that waits for its file.
            db.insertSong(-1, "Song B")
            db.execSQL("INSERT INTO tags (id, name, filterState, createdAt, isGroup) VALUES (1, 'Calm', 1, 100, 0), (2, 'Mood', 0, 90, 1)")
            db.execSQL("INSERT INTO tags (id, name, filterState, createdAt, isGroup, appKey) VALUES (-3, '\u200Dhidden_from_tagi', 2, 0, 0, 'hidden_from_tagi')")
            db.execSQL("INSERT INTO tag_parent (parentId, childId) VALUES (2, 1)")
            db.execSQL("INSERT INTO song_tag (songId, tagId) VALUES (1, 1), (-1, 1), (1, -3)")
            db.execSQL("INSERT INTO presets (id, name, createdAt, coverSongId, pinned) VALUES (1, 'Evening', 300, 1, 1)")
            db.execSQL("INSERT INTO preset_tag (presetId, tagId, state) VALUES (1, 1, 2)")
            db.execSQL("INSERT INTO play_history (id, songId, startedAt, listenedMs, durationMs, counted) VALUES (1, 1, 400, 5, 6, 1), (2, -1, 500, 5, 6, 0)")
            db.execSQL("INSERT INTO ai_suggestion (songId, tagIds, libraryKey, createdAt) VALUES (1, '1', 'k', 7)")
            db.execSQL("INSERT INTO restored_song (songId) VALUES (1)")
        }

        helper.runMigrationsAndValidate(latest).use { db ->
            assertEquals(listOf("-1:Song B", "1:Song A"), db.rows("SELECT id || ':' || title FROM songs ORDER BY id"))
            assertEquals(
                listOf("-3:2:0", "1:1:0", "2:0:1"),
                db.rows("SELECT id || ':' || filterState || ':' || isGroup FROM tags ORDER BY id"),
            )
            assertEquals(listOf("2-1"), db.rows("SELECT parentId || '-' || childId FROM tag_parent"))
            assertEquals(listOf("-1-1", "1--3", "1-1"), db.rows("SELECT songId || '-' || tagId FROM song_tag ORDER BY songId, tagId"))
            assertEquals(listOf("1:Evening:1:1"), db.rows("SELECT id || ':' || name || ':' || coverSongId || ':' || pinned FROM presets"))
            assertEquals(listOf("1-1-2"), db.rows("SELECT presetId || '-' || tagId || '-' || state FROM preset_tag"))
            assertEquals(listOf("1:400:1", "-1:500:0"), db.rows("SELECT songId || ':' || startedAt || ':' || counted FROM play_history ORDER BY id"))
            assertEquals(listOf("1:1:k:7"), db.rows("SELECT songId || ':' || tagIds || ':' || libraryKey || ':' || createdAt FROM ai_suggestion"))
            assertEquals(listOf("1"), db.rows("SELECT songId FROM restored_song"))
        }
        assertRoomOpens("from-11")
    }

    @Test
    fun matchesJoinWithoutTouchingAnything() {
        val helper = helper("from-12")
        helper.createDatabase(12).use { db ->
            db.insertSong(1, "Song A")
            // One of a restored backup that waits for its file.
            db.insertSong(-1, "Song B")
            db.execSQL("INSERT INTO tags (id, name, filterState, createdAt, isGroup) VALUES (1, 'Calm', 1, 100, 0)")
            db.execSQL("INSERT INTO song_tag (songId, tagId) VALUES (1, 1), (-1, 1)")
            db.execSQL("INSERT INTO play_history (id, songId, startedAt, listenedMs, durationMs, counted) VALUES (1, 1, 400, 5, 6, 1)")
        }

        helper.runMigrationsAndValidate(latest).use { db ->
            assertEquals(listOf("-1:Song B", "1:Song A"), db.rows("SELECT id || ':' || title FROM songs ORDER BY id"))
            assertEquals(listOf("-1-1", "1-1"), db.rows("SELECT songId || '-' || tagId FROM song_tag ORDER BY songId"))
            assertEquals(listOf("1:400:1"), db.rows("SELECT songId || ':' || startedAt || ':' || counted FROM play_history"))
            for (table in listOf("song_match", "match_proposal", "match_check", "match_miss")) {
                assertEquals(emptyList<String>(), db.rows("SELECT songId FROM $table"))
            }
            db.execSQL(
                "INSERT INTO song_match (songId, platform, itemId, title, artist, album, createdAt, raw) " +
                    "VALUES (1, 'P', '7', 'Song A', '', '', 1000, '{}'), (-1, 'P', '8', 'Song B', '', '', 1000, '{}')",
            )
        }
        assertRoomOpens("from-12")
    }

    @Test
    fun whatWasNotFoundIsKeptWithItsPlatform() {
        val helper = helper("from-13")
        helper.createDatabase(13).use { db ->
            for (id in 1L..3L) db.insertSong(id, "Song $id")
            db.execSQL(
                "INSERT INTO song_match (songId, platform, itemId, title, artist, album, createdAt, raw) " +
                    "VALUES (3, 'P', '7', 'Song 3', '', '', 1000, '{}')",
            )
            db.execSQL(
                "INSERT INTO match_proposal (songId, platform, state, isTicked, words, itemId, title, artist, album, alias, candidates, " +
                    "forTitle, forArtist, forAlbum, forDurationMs) VALUES " +
                    "(1, 'P', 2, 0, 'w', '', '', '', '', '', '[]', 'Song 1', 'A', NULL, 5), " +
                    "(2, 'P', 1, 1, 'w', 'x', 'X', '', '', '', '[{}]', 'Song 2', NULL, 'B', 6)",
            )
        }

        helper.runMigrationsAndValidate(latest).use { db ->
            assertEquals(
                listOf("1:P:Song 1:A:-:5"),
                db.rows(
                    "SELECT songId || ':' || platform || ':' || forTitle || ':' || forArtist || ':' || ifnull(forAlbum, '-') " +
                        "|| ':' || forDurationMs FROM match_miss",
                ),
            )
            assertEquals(listOf("1:2:0", "2:1:1"), db.rows("SELECT songId || ':' || state || ':' || isTicked FROM match_proposal ORDER BY songId"))
            assertEquals(listOf("3:P:7"), db.rows("SELECT songId || ':' || platform || ':' || itemId FROM song_match"))
        }
        assertRoomOpens("from-13")
    }

    @Test
    fun importedPlaylistsStartEmptyAndTheRestStays() {
        val helper = helper("from-14")
        helper.createDatabase(14).use { db ->
            db.insertSong(1, "Song A")
            db.execSQL("INSERT INTO song_tag (songId, tagId) SELECT 1, id FROM tags LIMIT 1")
            db.execSQL(
                "INSERT INTO song_match (songId, platform, itemId, title, artist, album, createdAt, raw) " +
                    "VALUES (1, 'P', '7', 'Song A', '', '', 1000, '{}')",
            )
        }

        helper.runMigrationsAndValidate(latest).use { db ->
            assertEquals(listOf("1:P:7"), db.rows("SELECT songId || ':' || platform || ':' || itemId FROM song_match"))
            for (table in listOf("imported_playlist", "imported_song")) {
                assertEquals(listOf("0"), db.rows("SELECT CAST(count(*) AS TEXT) FROM $table"))
            }
            db.execSQL(
                "INSERT INTO imported_playlist (id, link, platform, tagId, tagName, songCount, createdAt) " +
                    "VALUES (1, 'l', 'P', NULL, 't', 1, 1000)",
            )
            db.execSQL("INSERT INTO imported_song (playlistId, itemId, songId, state) VALUES (1, '7', 1, 1), (1, '8', NULL, 4)")
        }
        assertRoomOpens("from-14")
    }

    @Test
    fun onlyTheCommentsGo() {
        val helper = helper("from-15")
        val tables = listOf(
            "songs", "tags", "song_tag", "tag_parent", "play_history", "ai_suggestion", "presets", "preset_tag", "restored_song",
            "song_match", "match_proposal", "match_check", "match_miss", "imported_playlist", "imported_song",
        )
        val before = helper.createDatabase(15).use { db ->
            db.insertSong(1, "Song A")
            // One of a restored backup that waits for its file, and has nothing but a comment.
            db.insertSong(-1, "Song B")
            db.execSQL("INSERT INTO song_comment (id, songId, text, createdAt) VALUES (1, 1, 'Mine', 800), (2, -1, 'Waiting', 900)")
            db.execSQL("INSERT INTO tags (id, name, filterState, createdAt, isGroup) VALUES (1, 'Calm', 1, 100, 0), (2, 'Mood', 0, 90, 1)")
            db.execSQL("INSERT INTO song_tag (songId, tagId) VALUES (1, 1)")
            db.execSQL("INSERT INTO tag_parent (parentId, childId) VALUES (2, 1)")
            db.execSQL("INSERT INTO play_history (id, songId, startedAt, listenedMs, durationMs, counted) VALUES (1, 1, 400, 5, 6, 1)")
            db.execSQL("INSERT INTO ai_suggestion (songId, tagIds, libraryKey, createdAt) VALUES (1, '1', 'k', 7)")
            db.execSQL("INSERT INTO presets (id, name, createdAt, coverSongId, pinned) VALUES (1, 'Evening', 300, 1, 1)")
            db.execSQL("INSERT INTO preset_tag (presetId, tagId, state) VALUES (1, 1, 2)")
            db.execSQL("INSERT INTO restored_song (songId) VALUES (1)")
            db.execSQL(
                "INSERT INTO song_match (songId, platform, itemId, title, artist, album, createdAt, raw) " +
                    "VALUES (1, 'P', '7', 'Song A', '', '', 1000, '{}')",
            )
            db.execSQL(
                "INSERT INTO match_proposal (songId, platform, state, isTicked, words, itemId, title, artist, album, alias, candidates, " +
                    "forTitle, forArtist, forAlbum, forDurationMs) VALUES (1, 'Q', 1, 1, 'w', 'x', 'X', '', '', '', '[{}]', 'Song A', NULL, 'B', 6)",
            )
            db.execSQL("INSERT INTO match_check (songId, dateModified) VALUES (1, 1)")
            db.execSQL("INSERT INTO match_miss (songId, platform, forTitle, forArtist, forAlbum, forDurationMs) VALUES (1, 'R', 'Song A', 'A', NULL, 5)")
            db.execSQL(
                "INSERT INTO imported_playlist (id, link, platform, tagId, tagName, songCount, createdAt) VALUES (1, 'l', 'P', 1, 'Calm', 1, 1000)",
            )
            db.execSQL("INSERT INTO imported_song (playlistId, itemId, songId, state) VALUES (1, '7', 1, 1), (1, '8', NULL, 4)")
            tables.associateWith { db.content(it) }
        }
        assertEquals("there is something in every table", emptySet<String>(), before.filterValues { it.isEmpty() }.keys)

        helper.runMigrationsAndValidate(16).use { db ->
            assertEquals(before, tables.associateWith { db.content(it) })
            assertEquals(emptyList<String>(), db.rows("SELECT name FROM sqlite_master WHERE name LIKE '%song_comment%'"))
            assertEquals(emptyList<String>(), db.rows("SELECT 'broken' FROM pragma_foreign_key_check"))
        }
        assertRoomOpens("from-15")
    }

    @Test
    fun artistsJoinAndTheFilterAndThePresetsStay() {
        val tables = listOf("songs", "tags", "tag_parent", "song_tag", "presets", "preset_tag")
        val helper = helper("from-16")
        val before = helper.createDatabase(16).use { db ->
            db.insertSong(1, "Song A")
            AppDatabase.insertAppTags(db)
            db.execSQL("UPDATE tags SET filterState = 1 WHERE appKey = 'untagged'")
            db.execSQL("INSERT INTO tags (id, name, filterState, createdAt, isGroup) VALUES (1, 'Calm', 2, 100, 0), (2, 'Mood', 0, 90, 1)")
            db.execSQL("INSERT INTO tag_parent (parentId, childId) VALUES (2, 1)")
            db.execSQL("INSERT INTO song_tag (songId, tagId) VALUES (1, 1)")
            db.execSQL("INSERT INTO presets (id, name, createdAt, pinned) VALUES (1, 'Evening', 300, 1)")
            db.execSQL("INSERT INTO preset_tag (presetId, tagId, state) VALUES (1, 1, 3), (1, -2, 1)")
            tables.associateWith { db.content(it) }
        }
        helper.runMigrationsAndValidate(17).use { db ->
            assertEquals(before, tables.associateWith { db.content(it) })
            // In the filter, in the preset's rule, and in neither.
            for ((id, state) in listOf(-1000 to 1, -1001 to 0, -1002 to 0)) {
                db.execSQL("INSERT INTO tags (id, name, filterState, createdAt, isGroup, appKey) VALUES ($id, 'row $id', $state, 0, 0, 'artist')")
                db.execSQL("INSERT INTO artist (id, name) VALUES ($id, 'Artist $id')")
                db.execSQL("INSERT INTO artist_name (name, artistId) VALUES ('Artist $id', $id)")
            }
            db.execSQL("INSERT INTO preset_tag (presetId, tagId, state) VALUES (1, -1001, 1)")
        }
        val kept = listOf(StoredName(-1000), StoredName(-1001))
        assertEquals(kept, opened("from-16") { db -> db.artistDao().getAll().map { StoredName(it.id, it.alias) } })
        assertRoomOpens("from-16")
    }

    private data class StoredName(val id: Long, val name: String = "Artist $id")

    /** What [read] finds in the file once the app has opened it. */
    private fun <T> opened(name: String, read: suspend (AppDatabase) -> T): T {
        val db = Room.databaseBuilder(context, AppDatabase::class.java, context.getDatabasePath(name).path)
            .setDriver(AndroidSQLiteDriver())
            .addCallback(AppDatabase.AppTagRows)
            .build()
        return try {
            runBlocking { read(db) }
        } finally {
            db.close()
        }
    }

    @Test
    fun missingAppTagRowsComeBackWhenTheDatabaseOpens() {
        // A database of the current version made from its schema alone has none of the rows.
        helper("reopen").createDatabase(latest).use { db -> db.insertSong(1, "Song A") }

        val db = Room.databaseBuilder(context, AppDatabase::class.java, context.getDatabasePath("reopen").path)
            .setDriver(AndroidSQLiteDriver())
            .addCallback(AppDatabase.AppTagRows)
            .build()
        try {
            val keys = runBlocking {
                db.useReaderConnection { connection ->
                    connection.usePrepared("SELECT appKey FROM tags WHERE appKey IS NOT NULL ORDER BY id") { statement ->
                        buildList { while (statement.step()) add(statement.getText(0)) }
                    }
                }
            }
            assertEquals(listOf("hidden_from_tagi", "all_songs", "untagged"), keys)
        } finally {
            db.close()
        }
    }

    /** The app's own database class accepts the upgraded file, its schema identity included. */
    private fun assertRoomOpens(name: String) {
        val db = Room.databaseBuilder(context, AppDatabase::class.java, context.getDatabasePath(name).path)
            .setDriver(AndroidSQLiteDriver())
            .build()
        try {
            val songs = runBlocking {
                db.useReaderConnection { connection ->
                    connection.usePrepared("SELECT count(*) FROM songs") { it.step(); it.getLong(0) }
                }
            }
            assertTrue(songs > 0)
        } finally {
            db.close()
        }
    }

    private fun SQLiteConnection.insertSong(id: Long, title: String) = execSQL(
        "INSERT INTO songs (id, uri, path, filename, inMusicDir, title, durationMs, dateModified, dateAdded, size) " +
            "VALUES ($id, 'content://media/$id', '/music/$id.mp3', '$id.mp3', 1, '$title', 180000, 1, 1, 1000)",
    )

    /** Every row of [table], whole. */
    private fun SQLiteConnection.content(table: String): List<List<String?>> = prepare("SELECT * FROM $table ORDER BY rowid").use { statement ->
        buildList {
            while (statement.step()) add(List(statement.getColumnCount()) { if (statement.isNull(it)) null else statement.getText(it) })
        }
    }

    private fun SQLiteConnection.rows(sql: String): List<String> = prepare(sql).use { statement ->
        buildList { while (statement.step()) add(statement.getText(0)) }
    }
}
