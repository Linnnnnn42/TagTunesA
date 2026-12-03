package io.github.linnnnnn42.tagtunesa.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        Song::class, Tag::class, SongTag::class, TagParent::class, PlayRecord::class, AiSuggestionCache::class,
        Preset::class, PresetTag::class,
    ],
    version = 8,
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
    ],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun tagDao(): TagDao
    abstract fun playDao(): PlayDao
    abstract fun aiSuggestionDao(): AiSuggestionDao
    abstract fun presetDao(): PresetDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "tagtunes.db").build()
    }
}
