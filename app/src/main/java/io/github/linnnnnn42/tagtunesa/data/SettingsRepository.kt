package io.github.linnnnnn42.tagtunesa.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.linnnnnn42.tagtunesa.domain.SearchField
import io.github.linnnnnn42.tagtunesa.domain.SortOrder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

enum class ThemeMode { System, Light, Dark }

/** Which part of a bilingual lyric line the floating player shows. */
enum class MiniLyricsMode { Original, Translation, Both }

data class AppSettings(
    val onlyMusicDir: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.System,
    val sortOrder: SortOrder = SortOrder.Title,
    val searchFields: Set<SearchField> = setOf(SearchField.Title),
    val miniLyricsMode: MiniLyricsMode = MiniLyricsMode.Both,
)

/** Last playback queue, restored (paused) on the next launch. */
data class SavedSession(
    val queue: List<Long>,
    val index: Int,
    val positionMs: Long,
    val repeatMode: Int,
    val shuffle: Boolean,
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val onlyMusicDir = booleanPreferencesKey("only_music_dir")
        val themeMode = stringPreferencesKey("theme_mode")
        val sortOrder = stringPreferencesKey("sort_order")
        val searchFields = stringSetPreferencesKey("search_fields")
        val miniLyricsMode = stringPreferencesKey("mini_lyrics_mode")
        val queue = stringPreferencesKey("session_queue")
        val index = intPreferencesKey("session_index")
        val position = longPreferencesKey("session_position")
        val repeatMode = intPreferencesKey("session_repeat_mode")
        val shuffle = booleanPreferencesKey("session_shuffle")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { it.toSettings() }

    suspend fun current(): AppSettings = settings.first()

    private fun Preferences.toSettings() = AppSettings(
        onlyMusicDir = this[Keys.onlyMusicDir] ?: true,
        themeMode = this[Keys.themeMode]
            ?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } }
            ?: ThemeMode.System,
        sortOrder = this[Keys.sortOrder]
            ?.let { name -> SortOrder.entries.firstOrNull { it.name == name } }
            ?: SortOrder.Title,
        searchFields = this[Keys.searchFields]
            ?.mapNotNull { name -> SearchField.entries.firstOrNull { it.name == name } }
            ?.toSet()
            ?.ifEmpty { null }
            ?: setOf(SearchField.Title),
        miniLyricsMode = this[Keys.miniLyricsMode]
            ?.let { name -> MiniLyricsMode.entries.firstOrNull { it.name == name } }
            ?: MiniLyricsMode.Both,
    )

    suspend fun setOnlyMusicDir(value: Boolean) {
        context.dataStore.edit { it[Keys.onlyMusicDir] = value }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.themeMode] = mode.name }
    }

    suspend fun setMiniLyricsMode(mode: MiniLyricsMode) {
        context.dataStore.edit { it[Keys.miniLyricsMode] = mode.name }
    }

    suspend fun setSortOrder(order: SortOrder) {
        context.dataStore.edit { it[Keys.sortOrder] = order.name }
    }

    suspend fun setSearchFields(fields: Set<SearchField>) {
        context.dataStore.edit { it[Keys.searchFields] = fields.map { f -> f.name }.toSet() }
    }

    suspend fun saveSession(session: SavedSession) {
        context.dataStore.edit {
            it[Keys.queue] = session.queue.joinToString(",")
            it[Keys.index] = session.index
            it[Keys.position] = session.positionMs
            it[Keys.repeatMode] = session.repeatMode
            it[Keys.shuffle] = session.shuffle
        }
    }

    suspend fun loadSession(): SavedSession? {
        val prefs = context.dataStore.data.first()
        val queue = prefs[Keys.queue]
            ?.split(',')
            ?.mapNotNull { it.toLongOrNull() }
            .orEmpty()
        if (queue.isEmpty()) return null
        return SavedSession(
            queue = queue,
            index = prefs[Keys.index] ?: 0,
            positionMs = prefs[Keys.position] ?: 0L,
            repeatMode = prefs[Keys.repeatMode] ?: 0,
            shuffle = prefs[Keys.shuffle] ?: false,
        )
    }
}
