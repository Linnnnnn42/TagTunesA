package io.github.linnnnnn42.tagtunesa.data

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.linnnnnn42.tagtunesa.data.ai.AiPromptId
import io.github.linnnnnn42.tagtunesa.data.ai.AiPromptSet
import io.github.linnnnnn42.tagtunesa.data.library.RemovalJournal
import io.github.linnnnnn42.tagtunesa.data.library.RemovalPlan
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.MixSuggestions
import io.github.linnnnnn42.tagtunesa.domain.NotDuplicates
import io.github.linnnnnn42.tagtunesa.domain.NotSameArtists
import io.github.linnnnnn42.tagtunesa.domain.SearchField
import io.github.linnnnnn42.tagtunesa.domain.SongRemoval
import io.github.linnnnnn42.tagtunesa.domain.SortOrder
import io.github.linnnnnn42.tagtunesa.domain.XiaohanChart
import io.github.linnnnnn42.tagtunesa.domain.ZenClockMode
import io.github.linnnnnn42.tagtunesa.domain.ZenDisplay
import io.github.linnnnnn42.tagtunesa.domain.ZenFlow
import io.github.linnnnnn42.tagtunesa.domain.ZenRingPlace
import io.github.linnnnnn42.tagtunesa.domain.ZenRingStyle
import io.github.linnnnnn42.tagtunesa.domain.ZenStyle
import io.github.linnnnnn42.tagtunesa.domain.withoutPresets
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private val Context.dataStore by preferencesDataStore(name = "settings")

private object SecretKeys {
    val aiApiKey = stringPreferencesKey("ai_api_key")
}

/**
 * Secrets such as the AI API key, kept apart from the other settings so the backup rules
 * (`res/xml/backup_rules.xml`, `data_extraction_rules.xml`) can leave this file out. A key saved
 * by an earlier build in the settings file is moved here.
 */
private val Context.secretsStore by preferencesDataStore(
    name = "secrets",
    produceMigrations = { context ->
        listOf(
            object : DataMigration<Preferences> {
                override suspend fun shouldMigrate(currentData: Preferences) =
                    SecretKeys.aiApiKey in context.dataStore.data.first()

                override suspend fun migrate(currentData: Preferences): Preferences {
                    val old = context.dataStore.data.first()[SecretKeys.aiApiKey]
                    return if (old == null || SecretKeys.aiApiKey in currentData) {
                        currentData
                    } else {
                        currentData.toMutablePreferences().apply { this[SecretKeys.aiApiKey] = old }
                    }
                }

                override suspend fun cleanUp() {
                    context.dataStore.edit { it.remove(SecretKeys.aiApiKey) }
                }
            },
        )
    },
)

enum class ThemeMode { System, Light, Dark }

/** Which songs the library shows. */
enum class LibraryScope {
    /** Only those in the chosen folders (by default, the Music folder). */
    Folders,

    /** Every audio file the system counts as music. */
    All,
}

/** Where the app's colors come from. */
enum class ThemeColorSource {
    /** One of the [ThemePreset]s. */
    Preset,

    /** The cover of the playing song; the preset when it has no usable color. */
    Song,

    /** The system's wallpaper colors (Android 12 and later). */
    Wallpaper,
}

/** How the app takes its colors from the playing song. */
enum class SongThemeStyle {
    /** Material's pick from the whole cover, in a softer scheme. The default. */
    Cover,

    /** The color the player shows, kept vivid: the app matches the player. */
    Player,
}

/** Preset theme colors: the seed each color scheme is made from. */
enum class ThemePreset(val seed: Long) {
    /** The app's own blue, with its hand-tuned scheme. */
    Blue(0xFF00B2FF),
    Teal(0xFF00A99D),
    Green(0xFF43A047),
    Yellow(0xFFFFC107),
    Orange(0xFFFF7A1A),
    Red(0xFFE53935),
    Pink(0xFFEC407A),
    Purple(0xFF7E57C2),
}

/** Which part of a bilingual lyric line the floating player shows. */
enum class MiniLyricsMode { Original, Translation, Both }

/** How the Presets tab shows the presets. */
enum class PresetView {
    /** One at a time, its covers piled up in the middle. */
    Cards,

    /** All of them in a list, under their letters. */
    List,
}

/** How the artists are sorted, on their page and where one is picked. */
enum class ArtistOrder {
    /** Those with the most songs first. */
    SongCount,

    /** A to Z, Chinese names by their pinyin. */
    Name,
}

/** What a long press on the floating player does when the song isn't in the Playing list. */
enum class LocateFallback {
    /** Say so, with a button to find it in the Songs tab. */
    Ask,

    /** Find it in the Songs tab right away. */
    Songs,
}

/** What opens as a Zen session is started. */
enum class ZenStartPage {
    /** Zen mode's page. */
    Zen,

    /** The full player, when there is a song in it to show; otherwise Zen mode's page. */
    Player,
}

/** DeepSeek models the AI tag helper can use. Only Flash can look at covers. */
enum class AiModel(val id: String, val vision: Boolean) {
    Flash("deepseek-flash", vision = true),
    Pro("deepseek-v4-pro", vision = false),
}

/**
 * How long the AI may think before answering: the model's reasoning effort, or no thinking at
 * all for the fastest answers.
 */
enum class AiSpeed(val reasoningEffort: String?) {
    Fast(null),
    Balanced("low"),
    Thorough("high"),
}

/** Kinds of work the AI does, each with its own [AiSpeed]; [defaultSpeed] suits its size. */
enum class AiTask(val defaultSpeed: AiSpeed) {
    /** Tags for the song that is playing: one song, in the background. */
    Playing(AiSpeed.Balanced),

    /** Tags for many songs at once. */
    Songs(AiSpeed.Fast),

    /** Changes to the tag library, and the AI's check of them: one request shapes everything. */
    Library(AiSpeed.Thorough),

    /** Going through the library for the songs one tag fits. */
    TagSweep(AiSpeed.Fast),

    /** Combinations of tags to listen to, three at a time, while the user waits in a sheet. */
    Mix(AiSpeed.Balanced),
}

/** What the AI helper's mascot is drawn with. */
enum class TagiShape {
    /** Pixel art. */
    Pixel,

    /** A smooth tag with a kaomoji face. */
    Kaomoji,
}

/** How the mascot moves. */
enum class TagiMotion {
    /** Glides at the display's frame rate. */
    Smooth,

    /** Jumps from frame to frame, a few times a second, like an old game. */
    Stepped,
}

/** How the AI helper's mascot looks: any shape with any motion. */
data class TagiStyle(val shape: TagiShape = TagiShape.Kaomoji, val motion: TagiMotion = TagiMotion.Smooth) {
    companion object {
        /**
         * The style stored as [shape] and [motion] names. Before they were separate, a single
         * [legacy] option held Smooth or Stepped (both pixel art) or Kaomoji: someone who chose
         * one of those keeps it. With nothing stored at all, the defaults.
         */
        fun from(shape: String?, motion: String?, legacy: String?): TagiStyle {
            val default = TagiStyle()
            return TagiStyle(
                shape = TagiShape.entries.firstOrNull { it.name == shape } ?: when (legacy) {
                    null -> default.shape
                    "Kaomoji" -> TagiShape.Kaomoji
                    else -> TagiShape.Pixel
                },
                motion = TagiMotion.entries.firstOrNull { it.name == motion } ?: when (legacy) {
                    "Stepped" -> TagiMotion.Stepped
                    null -> default.motion
                    else -> TagiMotion.Smooth
                },
            )
        }
    }
}

/** Song information that may be sent to the AI. */
enum class AiField { Title, Artist, Album, Lyrics, Cover, Tags }

data class AiSettings(
    val apiKey: String = "",
    val model: AiModel = AiModel.Flash,
    /** Speeds the user chose; tasks missing here use their default. */
    val speeds: Map<AiTask, AiSpeed> = emptyMap(),
    /** Sent when suggesting tags for songs. */
    val songFields: Set<AiField> = DEFAULT_SONG_FIELDS,
    /** Sent when suggesting new tags from the whole library (never covers). */
    val libraryFields: Set<AiField> = DEFAULT_LIBRARY_FIELDS,
    /**
     * What may be sent of the songs with the app's tag "Hidden from Tagi", among what a task sends of
     * any song. Nothing by default: they are left out. See `SongDisclosure`.
     */
    val hiddenFields: Set<AiField> = emptySet(),
    val tagiStyle: TagiStyle = TagiStyle(),
    /** Ask for tags in the background while a song plays, for the full player to show. */
    val autoSuggest: Boolean = true,
    /** Only do that for songs without tags. */
    val autoSuggestUntaggedOnly: Boolean = true,
    /** The system prompts, as the user edited them. */
    val prompts: AiPromptSet = AiPromptSet.Factory,
    /** How many combinations one Mix suggestion asks for: one of `MixSuggestions.COUNTS`. */
    val mixCount: Int = MixSuggestions.DEFAULT_COUNT,
) {
    fun speed(task: AiTask): AiSpeed = speeds[task] ?: task.defaultSpeed

    companion object {
        val DEFAULT_SONG_FIELDS = AiField.entries.toSet()
        val DEFAULT_LIBRARY_FIELDS = setOf(AiField.Title, AiField.Artist, AiField.Album, AiField.Tags)
    }
}

data class AppSettings(
    val libraryScope: LibraryScope = LibraryScope.Folders,
    /**
     * The folders (absolute paths) of [LibraryScope.Folders]; null until the user picks some,
     * meaning the Music folder of every storage volume.
     */
    val libraryFolders: Set<String>? = null,
    val themeMode: ThemeMode = ThemeMode.System,
    val themeColorSource: ThemeColorSource = ThemeColorSource.Song,
    val themePreset: ThemePreset = ThemePreset.Blue,
    val songThemeStyle: SongThemeStyle = SongThemeStyle.Cover,
    val sortOrder: SortOrder = SortOrder.Title,
    val searchFields: Set<SearchField> = setOf(SearchField.Title),
    val miniLyricsMode: MiniLyricsMode = MiniLyricsMode.Original,
    /** Floating player: sweep the original of its lyric line word by word when it is word-timed. */
    val miniLyricsWordByWord: Boolean = true,
    val ai: AiSettings = AiSettings(),
    /** Full player: sweep the active line word by word when the lyrics are word-timed. */
    val lyricsWordByWord: Boolean = true,
    /**
     * Full player: the same for the single lyric line under the cover and in the side pages'
     * header, apart from [lyricsWordByWord], which is for the scrolling lyrics.
     */
    val lineLyricsWordByWord: Boolean = true,
    /** Full player: show pronunciations (romaji, Jyutping, ...) above the lyrics. */
    val lyricsPronunciation: Boolean = true,
    /** Meizu Flyme: show the current lyric line in the status bar (on devices that support it). */
    val statusBarLyrics: Boolean = true,
    /** The notification's play controls use the app's rounded icons instead of Media3's square ones. */
    val roundedNotificationIcons: Boolean = true,
    val locateFallback: LocateFallback = LocateFallback.Songs,
    val presetView: PresetView = PresetView.Cards,
    val artistOrder: ArtistOrder = ArtistOrder.SongCount,
    /** Plugins only connect by https: http addresses are asked by it instead. */
    val pluginsHttpsOnly: Boolean = true,
    val zenStartPage: ZenStartPage = ZenStartPage.Zen,
    /** Full player: the ring that shows how far Zen mode is. */
    val zenRing: ZenRingStyle = ZenRingStyle(),
)

/** Last playback queue, restored (paused) on the next launch. */
data class SavedSession(
    val queue: List<Long>,
    val index: Int,
    val positionMs: Long,
    val repeatMode: Int,
    val shuffle: Boolean,
)

class SettingsRepository(private val context: Context) : RemovalJournal {
    internal object Keys {
        /** Before folders could be chosen: true showed only the Music folder. */
        val onlyMusicDir = booleanPreferencesKey("only_music_dir")
        val libraryScope = stringPreferencesKey("library_scope")
        val libraryFolders = stringSetPreferencesKey("library_folders")
        val themeMode = stringPreferencesKey("theme_mode")
        val themeColorSource = stringPreferencesKey("theme_color_source")
        val themePreset = stringPreferencesKey("theme_preset")
        val songThemeStyle = stringPreferencesKey("song_theme_style")
        val sortOrder = stringPreferencesKey("sort_order")
        val searchFields = stringSetPreferencesKey("search_fields")
        val miniLyricsMode = stringPreferencesKey("mini_lyrics_mode")
        val lyricsVersion = intPreferencesKey("lyrics_search_version")
        val albumVersion = intPreferencesKey("album_names_version")
        val matchOrderVersion = intPreferencesKey("match_order_version")
        val lyricsWordByWord = booleanPreferencesKey("lyrics_word_by_word")
        val lineLyricsWordByWord = booleanPreferencesKey("line_lyrics_word_by_word")
        val miniLyricsWordByWord = booleanPreferencesKey("mini_lyrics_word_by_word")
        val lyricsPronunciation = booleanPreferencesKey("lyrics_pronunciation")
        val statusBarLyrics = booleanPreferencesKey("status_bar_lyrics")
        val roundedNotificationIcons = booleanPreferencesKey("rounded_notification_icons")
        val locateFallback = stringPreferencesKey("locate_fallback")
        val presetView = stringPreferencesKey("preset_view")
        val artistOrder = stringPreferencesKey("artist_order")
        val pluginsHttpsOnly = booleanPreferencesKey("plugins_https_only")
        val aiModel = stringPreferencesKey("ai_model")
        // The old single "ai_speed" is no longer read: each task has its own now.
        fun aiSpeed(task: AiTask) = stringPreferencesKey("ai_speed_${task.name.lowercase()}")
        val aiSongFields = stringSetPreferencesKey("ai_song_fields")
        val aiLibraryFields = stringSetPreferencesKey("ai_library_fields")
        val aiHiddenFields = stringSetPreferencesKey("ai_hidden_fields")
        /** Before shape and motion were separate: Smooth, Stepped (both pixel art) or Kaomoji. */
        val legacyTagiStyle = stringPreferencesKey("tagi_style")
        val tagiShape = stringPreferencesKey("tagi_shape")
        val tagiMotion = stringPreferencesKey("tagi_motion")
        val aiAutoSuggest = booleanPreferencesKey("ai_auto_suggest")
        val aiAutoUntaggedOnly = booleanPreferencesKey("ai_auto_untagged_only")

        /**
         * A prompt's customised parts, as a JSON object (part key -> text); absent while it is the
         * factory prompt. Not reset with the options: the user wrote them.
         */
        fun aiPrompt(id: AiPromptId) = stringPreferencesKey("ai_prompt_${id.key}")
        val aiMixCount = intPreferencesKey("ai_mix_count")
        val queue = stringPreferencesKey("session_queue")
        val index = intPreferencesKey("session_index")
        val position = longPreferencesKey("session_position")
        val repeatMode = intPreferencesKey("session_repeat_mode")
        val shuffle = booleanPreferencesKey("session_shuffle")

        /** How the running Zen page shows the time: a [ZenStyle], a [ZenClockMode] and a [XiaohanChart], by name. */
        val zenStyle = stringPreferencesKey("zen_style")
        val zenClock = stringPreferencesKey("zen_clock")
        val zenChart = stringPreferencesKey("zen_chart")
        val zenKeepScreenOn = booleanPreferencesKey("zen_keep_screen_on")
        val zenStartPage = stringPreferencesKey("zen_start_page")

        /**
         * The player's Zen ring, see [ZenRingStyle]. Not in the app's own backups, as another phone has its camera
         * elsewhere; Android's backup and its transfer to a new phone do carry it, with the rest of this file.
         */
        val zenRingPlace = stringPreferencesKey("zen_ring_place")
        val zenRingStroke = floatPreferencesKey("zen_ring_stroke")
        val zenRingCornerSize = floatPreferencesKey("zen_ring_corner_size")
        val zenRingGrowth = floatPreferencesKey("zen_ring_growth")
        val zenRingRight = floatPreferencesKey("zen_ring_right")
        val zenRingDown = floatPreferencesKey("zen_ring_down")

        /** A Zen session runs: set at its start, cleared at its end (left set if the system kills it). */
        val zenLive = booleanPreferencesKey("zen_session_live")

        /** How long Zen mode has run in all, in milliseconds. */
        val zenTotal = longPreferencesKey("zen_total_ms")

        /** The groups the user marked as no duplicates, see [NotDuplicates.encode]. */
        val notDuplicates = stringSetPreferencesKey("not_duplicates")

        /** What the user said of how artist names are split, see [ArtistSplitCodec]. Not reset with the options, as it is theirs. */
        val artistSplits = stringPreferencesKey("artist_splits")

        /** The artists that aren't to be suggested as one any more, see [NotSameArtistsCodec]. Not reset with the options either. */
        val notSameArtists = stringPreferencesKey("not_same_artists")

        /** The [RemovalPlan] of the songs the system was asked to move to the trash, as JSON. */
        val removalPlan = stringPreferencesKey("removal_plan")

        /** What "reset to defaults" clears: the options on the settings pages. */
        val resettable: List<Preferences.Key<*>> = listOf(
            onlyMusicDir, libraryScope, libraryFolders, themeMode, themeColorSource, themePreset, songThemeStyle,
            miniLyricsMode, miniLyricsWordByWord, lyricsWordByWord, lineLyricsWordByWord, lyricsPronunciation, statusBarLyrics,
            roundedNotificationIcons, locateFallback, presetView, artistOrder, pluginsHttpsOnly,
            aiModel, aiSongFields, aiLibraryFields, aiHiddenFields, legacyTagiStyle, tagiShape, tagiMotion,
            aiAutoSuggest, aiAutoUntaggedOnly, aiMixCount,
            zenStartPage, zenRingPlace, zenRingStroke, zenRingCornerSize, zenRingGrowth, zenRingRight, zenRingDown,
        ) + AiTask.entries.map { aiSpeed(it) }
    }

    val settings: Flow<AppSettings> = combine(context.dataStore.data, context.secretsStore.data) { prefs, secrets ->
        prefs.toSettings().let { it.copy(ai = it.ai.copy(apiKey = secrets[SecretKeys.aiApiKey].orEmpty())) }
    }

    suspend fun current(): AppSettings = settings.first()

    private val _replaced = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Settings have come from a backup: whoever holds a copy of some has to read them again. */
    val replaced: SharedFlow<Unit> = _replaced.asSharedFlow()

    /** Changes many settings in one go, for a backup that is restored. The API key isn't among them. */
    internal suspend fun replace(change: (MutablePreferences) -> Unit) {
        context.dataStore.edit(change)
        _replaced.emit(Unit)
    }

    private fun Preferences.toSettings() = AppSettings(
        libraryScope = this[Keys.libraryScope]
            ?.let { name -> LibraryScope.entries.firstOrNull { it.name == name } }
            // Before folders could be chosen, a switch limited the library to the Music folder.
            ?: if (this[Keys.onlyMusicDir] == false) LibraryScope.All else LibraryScope.Folders,
        libraryFolders = this[Keys.libraryFolders],
        themeMode = this[Keys.themeMode]
            ?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } }
            ?: ThemeMode.System,
        themeColorSource = this[Keys.themeColorSource]
            ?.let { name -> ThemeColorSource.entries.firstOrNull { it.name == name } }
            ?: ThemeColorSource.Song,
        themePreset = this[Keys.themePreset]
            ?.let { name -> ThemePreset.entries.firstOrNull { it.name == name } }
            ?: ThemePreset.Blue,
        songThemeStyle = this[Keys.songThemeStyle]
            ?.let { name -> SongThemeStyle.entries.firstOrNull { it.name == name } }
            ?: SongThemeStyle.Cover,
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
            ?: MiniLyricsMode.Original,
        miniLyricsWordByWord = this[Keys.miniLyricsWordByWord] ?: true,
        ai = AiSettings(
            model = this[Keys.aiModel]
                ?.let { name -> AiModel.entries.firstOrNull { it.name == name } }
                ?: AiModel.Flash,
            speeds = AiTask.entries.mapNotNull { task ->
                this[Keys.aiSpeed(task)]?.let { name -> AiSpeed.entries.firstOrNull { it.name == name } }?.let { task to it }
            }.toMap(),
            songFields = this[Keys.aiSongFields]?.toAiFields() ?: AiSettings.DEFAULT_SONG_FIELDS,
            libraryFields = this[Keys.aiLibraryFields]?.toAiFields() ?: AiSettings.DEFAULT_LIBRARY_FIELDS,
            hiddenFields = this[Keys.aiHiddenFields]?.toAiFields().orEmpty(),
            tagiStyle = tagiStyle(),
            autoSuggest = this[Keys.aiAutoSuggest] ?: true,
            autoSuggestUntaggedOnly = this[Keys.aiAutoUntaggedOnly] ?: true,
            prompts = aiPrompts(),
            mixCount = MixSuggestions.count(this[Keys.aiMixCount]),
        ),
        lyricsWordByWord = this[Keys.lyricsWordByWord] ?: true,
        lineLyricsWordByWord = this[Keys.lineLyricsWordByWord] ?: true,
        lyricsPronunciation = this[Keys.lyricsPronunciation] ?: true,
        statusBarLyrics = this[Keys.statusBarLyrics] ?: true,
        roundedNotificationIcons = this[Keys.roundedNotificationIcons] ?: true,
        locateFallback = this[Keys.locateFallback]
            ?.let { name -> LocateFallback.entries.firstOrNull { it.name == name } }
            ?: LocateFallback.Songs,
        presetView = this[Keys.presetView]
            ?.let { name -> PresetView.entries.firstOrNull { it.name == name } }
            ?: PresetView.Cards,
        artistOrder = this[Keys.artistOrder]
            ?.let { name -> ArtistOrder.entries.firstOrNull { it.name == name } }
            ?: ArtistOrder.SongCount,
        pluginsHttpsOnly = this[Keys.pluginsHttpsOnly] ?: true,
        zenStartPage = this[Keys.zenStartPage]
            ?.let { name -> ZenStartPage.entries.firstOrNull { it.name == name } }
            ?: ZenStartPage.Zen,
        zenRing = zenRing(),
    )

    private fun Preferences.zenRing(): ZenRingStyle {
        val default = ZenRingStyle()
        return ZenRingStyle(
            place = this[Keys.zenRingPlace]
                ?.let { name -> ZenRingPlace.entries.firstOrNull { it.name == name } }
                ?: default.place,
            stroke = this[Keys.zenRingStroke] ?: default.stroke,
            cornerSize = this[Keys.zenRingCornerSize] ?: default.cornerSize,
            growth = this[Keys.zenRingGrowth] ?: default.growth,
            right = this[Keys.zenRingRight] ?: default.right,
            down = this[Keys.zenRingDown] ?: default.down,
        )
    }

    private fun Preferences.tagiStyle(): TagiStyle =
        TagiStyle.from(this[Keys.tagiShape], this[Keys.tagiMotion], this[Keys.legacyTagiStyle])

    private fun Preferences.aiPrompts(): AiPromptSet = AiPromptSet.of(
        AiPromptId.entries.mapNotNull { id ->
            val stored = this[Keys.aiPrompt(id)] ?: return@mapNotNull null
            val json = try {
                JSONObject(stored)
            } catch (_: JSONException) {
                return@mapNotNull null
            }
            id to json.keys().asSequence().mapNotNull { key -> json.optString(key, null)?.let { key to it } }.toMap()
        }.toMap(),
    )

    /** Sets [id]'s editable parts to [texts] (part key -> text); factory texts aren't stored. */
    suspend fun setAiPrompt(id: AiPromptId, texts: Map<String, String>) {
        setAiPrompts(mapOf(id to texts))
    }

    /** Sets each prompt in [prompts] as [setAiPrompt] does, in one go. */
    suspend fun setAiPrompts(prompts: Map<AiPromptId, Map<String, String>>) {
        context.dataStore.edit { prefs -> prompts.forEach { (id, texts) -> prefs.setAiPrompt(id, texts) } }
    }

    internal fun MutablePreferences.setAiPrompt(id: AiPromptId, texts: Map<String, String>) {
        val parts = AiPromptSet.customParts(id, texts)
        if (parts.isEmpty()) remove(Keys.aiPrompt(id)) else this[Keys.aiPrompt(id)] = JSONObject(parts).toString()
    }

    suspend fun setAiMixCount(count: Int) {
        context.dataStore.edit { it[Keys.aiMixCount] = MixSuggestions.count(count) }
    }

    /** Puts [ids] back to their factory prompts. */
    suspend fun resetAiPrompts(ids: Collection<AiPromptId> = AiPromptId.entries) {
        context.dataStore.edit { prefs -> ids.forEach { prefs.remove(Keys.aiPrompt(it)) } }
    }

    private fun Set<String>.toAiFields(): Set<AiField> =
        mapNotNullTo(HashSet()) { name -> AiField.entries.firstOrNull { it.name == name } }

    suspend fun setAiApiKey(key: String) {
        context.secretsStore.edit { it[SecretKeys.aiApiKey] = key.trim() }
    }

    suspend fun setAiModel(model: AiModel) {
        context.dataStore.edit { it[Keys.aiModel] = model.name }
    }

    suspend fun setAiSpeed(task: AiTask, speed: AiSpeed) {
        context.dataStore.edit { it[Keys.aiSpeed(task)] = speed.name }
    }

    suspend fun setTagiStyle(style: TagiStyle) {
        context.dataStore.edit {
            it[Keys.tagiShape] = style.shape.name
            it[Keys.tagiMotion] = style.motion.name
            it.remove(Keys.legacyTagiStyle)
        }
    }

    suspend fun setAiAutoSuggest(value: Boolean) {
        context.dataStore.edit { it[Keys.aiAutoSuggest] = value }
    }

    suspend fun setAiAutoSuggestUntaggedOnly(value: Boolean) {
        context.dataStore.edit { it[Keys.aiAutoUntaggedOnly] = value }
    }

    suspend fun setAiSongFields(fields: Set<AiField>) {
        context.dataStore.edit { it[Keys.aiSongFields] = fields.map { f -> f.name }.toSet() }
    }

    suspend fun setAiLibraryFields(fields: Set<AiField>) {
        context.dataStore.edit { it[Keys.aiLibraryFields] = fields.map { f -> f.name }.toSet() }
    }

    suspend fun setAiHiddenFields(fields: Set<AiField>) {
        context.dataStore.edit { it[Keys.aiHiddenFields] = fields.map { f -> f.name }.toSet() }
    }

    /**
     * Puts every option on the settings pages (the AI helper's included) back to its default.
     * The API key, the AI's prompts (they have their own reset), the playback session, the sort
     * order and search fields, the groups marked as no duplicates, what the user said of artists, and
     * the library itself are kept.
     */
    suspend fun resetToDefaults() {
        context.dataStore.edit { prefs -> Keys.resettable.forEach { prefs.remove(it) } }
    }

    suspend fun setLibraryScope(scope: LibraryScope) {
        context.dataStore.edit {
            it[Keys.libraryScope] = scope.name
            it.remove(Keys.onlyMusicDir)
        }
    }

    suspend fun setLibraryFolders(folders: Set<String>) {
        context.dataStore.edit { it[Keys.libraryFolders] = folders }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.themeMode] = mode.name }
    }

    suspend fun setThemeColorSource(source: ThemeColorSource) {
        context.dataStore.edit { it[Keys.themeColorSource] = source.name }
    }

    suspend fun setThemePreset(preset: ThemePreset) {
        context.dataStore.edit { it[Keys.themePreset] = preset.name }
    }

    suspend fun setSongThemeStyle(style: SongThemeStyle) {
        context.dataStore.edit { it[Keys.songThemeStyle] = style.name }
    }

    /** Version of the lyrics parser the stored lyrics search texts were built with. */
    suspend fun lyricsSearchVersion(): Int = context.dataStore.data.first()[Keys.lyricsVersion] ?: 1

    suspend fun setLyricsSearchVersion(version: Int) {
        context.dataStore.edit { it[Keys.lyricsVersion] = version }
    }

    /** Version of the rule the stored album names were last chosen or checked with. */
    suspend fun albumNamesVersion(): Int = context.dataStore.data.first()[Keys.albumVersion] ?: 1

    suspend fun setAlbumNamesVersion(version: Int) {
        context.dataStore.edit { it[Keys.albumVersion] = version }
    }

    /** Version of the order the songs found for those of the library are stored in, see `SongCandidates`. */
    suspend fun matchOrderVersion(): Int = context.dataStore.data.first()[Keys.matchOrderVersion] ?: 1

    suspend fun setMatchOrderVersion(version: Int) {
        context.dataStore.edit { it[Keys.matchOrderVersion] = version }
    }

    /** The groups the user marked as no duplicates. */
    val notDuplicates: Flow<Set<NotDuplicates>> =
        context.dataStore.data.map { it.notDuplicates() }.distinctUntilChanged()

    suspend fun updateNotDuplicates(change: (Set<NotDuplicates>) -> Set<NotDuplicates>) {
        context.dataStore.edit { prefs ->
            prefs[Keys.notDuplicates] = change(prefs.notDuplicates()).mapTo(HashSet()) { it.encode() }
        }
    }

    private fun Preferences.notDuplicates(): Set<NotDuplicates> =
        this[Keys.notDuplicates].orEmpty().mapNotNullTo(HashSet()) { NotDuplicates.decode(it) }

    /** How artist tags are split. Read it from `AppContainer.artistNames`, which keeps it. */
    val artistNames: Flow<ArtistNames> =
        context.dataStore.data.map { it[Keys.artistSplits] }.distinctUntilChanged().map { ArtistNames(ArtistSplitCodec.decode(it)) }

    suspend fun updateArtistNames(change: (ArtistNames) -> ArtistNames) {
        context.dataStore.edit { prefs ->
            prefs.setArtistSplits(change(ArtistNames(ArtistSplitCodec.decode(prefs[Keys.artistSplits]))).splits)
        }
    }

    /** The artists the user said needn't be suggested as one. */
    val notSameArtists: Flow<Set<NotSameArtists>> =
        context.dataStore.data.map { it[Keys.notSameArtists] }.distinctUntilChanged().map(NotSameArtistsCodec::decode)

    suspend fun updateNotSameArtists(change: (Set<NotSameArtists>) -> Set<NotSameArtists>) {
        context.dataStore.edit { prefs ->
            prefs[Keys.notSameArtists] = NotSameArtistsCodec.encode(change(NotSameArtistsCodec.decode(prefs[Keys.notSameArtists]))).toString()
        }
    }

    override suspend fun renumberSongs(newIds: Map<Long, Long>) {
        context.dataStore.edit { prefs ->
            prefs[Keys.notDuplicates]?.let {
                prefs[Keys.notDuplicates] = prefs.notDuplicates().mapTo(HashSet()) { marked ->
                    marked.copy(ids = marked.ids.mapTo(HashSet()) { newIds[it] ?: it }).encode()
                }
            }
            prefs.removalPlan()?.let { prefs.setRemovalPlan(it.renumbered(newIds)) }
            prefs[Keys.queue]?.let { queue ->
                prefs[Keys.queue] = queue.split(',').joinToString(",") { (newIds[it.toLongOrNull()] ?: it).toString() }
            }
        }
    }

    /**
     * Forgets the songs stored by their ids, as the library has none: after a move to another phone,
     * which leaves the database behind, those ids are other songs' there. Without any presets
     * ([alsoPresets]), the same goes for those picked in Zen mode's flow.
     */
    suspend fun forgetSongs(alsoPresets: Boolean) {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.queue)
            prefs.remove(Keys.notDuplicates)
            prefs.remove(Keys.removalPlan)
            if (alsoPresets) {
                val flow = prefs.zenFlow()
                val cleared = flow.withoutPresets()
                if (cleared != flow) prefs.setZenFlow(cleared)
            }
        }
    }

    override suspend fun removalPlan(): RemovalPlan? = context.dataStore.data.first().removalPlan()

    private fun Preferences.removalPlan(): RemovalPlan? {
        val stored = this[Keys.removalPlan] ?: return null
        return try {
            val json = JSONObject(stored)
            val songs = json.getJSONObject("songs")
            val plan = RemovalPlan(
                removals = songs.keys().asSequence().map { SongRemoval(it.toLong(), songs.getJSONArray(it).toLongs()) }.toList(),
                createdAt = json.getLong("createdAt"),
            )
            json.optJSONArray("asked")?.let { plan.copy(asked = it.toLongs().toSet()) } ?: plan
        } catch (_: JSONException) {
            null
        }
    }

    private fun JSONArray.toLongs(): List<Long> = List(length()) { getLong(it) }

    override suspend fun setRemovalPlan(plan: RemovalPlan?) {
        context.dataStore.edit { it.setRemovalPlan(plan) }
    }

    private fun MutablePreferences.setRemovalPlan(plan: RemovalPlan?) {
        if (plan == null) {
            remove(Keys.removalPlan)
        } else {
            val songs = JSONObject()
            plan.removals.forEach { songs.put(it.songId.toString(), JSONArray(it.keepers)) }
            this[Keys.removalPlan] = JSONObject().put("createdAt", plan.createdAt).put("songs", songs)
                .put("asked", JSONArray(plan.asked)).toString()
        }
    }

    suspend fun setLyricsWordByWord(value: Boolean) {
        context.dataStore.edit { it[Keys.lyricsWordByWord] = value }
    }

    suspend fun setLineLyricsWordByWord(value: Boolean) {
        context.dataStore.edit { it[Keys.lineLyricsWordByWord] = value }
    }

    suspend fun setMiniLyricsWordByWord(value: Boolean) {
        context.dataStore.edit { it[Keys.miniLyricsWordByWord] = value }
    }

    suspend fun setLyricsPronunciation(value: Boolean) {
        context.dataStore.edit { it[Keys.lyricsPronunciation] = value }
    }

    suspend fun setStatusBarLyrics(value: Boolean) {
        context.dataStore.edit { it[Keys.statusBarLyrics] = value }
    }

    suspend fun setRoundedNotificationIcons(value: Boolean) {
        context.dataStore.edit { it[Keys.roundedNotificationIcons] = value }
    }

    suspend fun setPresetView(value: PresetView) {
        context.dataStore.edit { it[Keys.presetView] = value.name }
    }

    suspend fun setArtistOrder(value: ArtistOrder) {
        context.dataStore.edit { it[Keys.artistOrder] = value.name }
    }

    suspend fun setPluginsHttpsOnly(value: Boolean) {
        context.dataStore.edit { it[Keys.pluginsHttpsOnly] = value }
    }

    suspend fun setLocateFallback(value: LocateFallback) {
        context.dataStore.edit { it[Keys.locateFallback] = value.name }
    }

    suspend fun setZenStartPage(value: ZenStartPage) {
        context.dataStore.edit { it[Keys.zenStartPage] = value.name }
    }

    suspend fun setZenRing(value: ZenRingStyle) {
        context.dataStore.edit {
            it[Keys.zenRingPlace] = value.place.name
            it[Keys.zenRingStroke] = value.stroke
            it[Keys.zenRingCornerSize] = value.cornerSize
            it[Keys.zenRingGrowth] = value.growth
            it[Keys.zenRingRight] = value.right
            it[Keys.zenRingDown] = value.down
        }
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

    /** Zen mode's flow, as last left (not one of the settings pages' options, so not reset with them). */
    val zenFlow: Flow<ZenFlow> = context.dataStore.data.map { it.zenFlow() }

    suspend fun setZenFlow(flow: ZenFlow) {
        context.dataStore.edit { it.setZenFlow(flow) }
    }

    /** How the running Zen page looks, as last left (not a settings-page option either). */
    val zenDisplay: Flow<ZenDisplay> = context.dataStore.data.map {
        ZenDisplay.of(it[Keys.zenStyle], it[Keys.zenClock], it[Keys.zenChart], it[Keys.zenKeepScreenOn])
    }

    suspend fun setZenDisplay(display: ZenDisplay) {
        context.dataStore.edit {
            it[Keys.zenStyle] = display.style.name
            it[Keys.zenClock] = display.clock.name
            it[Keys.zenChart] = display.chart.name
            it[Keys.zenKeepScreenOn] = display.keepScreenOn
        }
    }

    /** How long Zen mode has run in all, in milliseconds: focus and rests, without the pauses. */
    val zenTotalMs: Flow<Long> = context.dataStore.data.map { it[Keys.zenTotal] ?: 0L }

    suspend fun addZenTotal(ms: Long) {
        context.dataStore.edit { it[Keys.zenTotal] = (it[Keys.zenTotal] ?: 0L) + ms }
    }

    suspend fun setZenSessionLive(live: Boolean) {
        context.dataStore.edit { if (live) it[Keys.zenLive] = true else it.remove(Keys.zenLive) }
    }

    /** Whether a Zen session was running when the app last stopped, forgetting it. */
    suspend fun takeZenSessionLive(): Boolean {
        var live = false
        context.dataStore.edit {
            live = it[Keys.zenLive] == true
            it.remove(Keys.zenLive)
        }
        return live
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
