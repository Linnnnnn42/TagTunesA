package io.github.linnnnnn42.tagtunesa.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [Song::class, Tag::class, SongTag::class, TagParent::class, PlayRecord::class, AiSuggestionCache::class],
    version = 5,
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
    ],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun tagDao(): TagDao
    abstract fun playDao(): PlayDao
    abstract fun aiSuggestionDao(): AiSuggestionDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "tagtunes.db").build()
    }
}
