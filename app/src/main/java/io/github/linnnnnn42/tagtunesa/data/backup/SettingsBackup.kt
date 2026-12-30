package io.github.linnnnnn42.tagtunesa.data.backup

import android.content.Context
import android.os.Environment
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import io.github.linnnnnn42.tagtunesa.data.AppSettings
import io.github.linnnnnn42.tagtunesa.data.AiTask
import io.github.linnnnnn42.tagtunesa.data.ArtistSplitCodec
import io.github.linnnnnn42.tagtunesa.data.NotSameArtistsCodec
import io.github.linnnnnn42.tagtunesa.data.SettingsRepository
import io.github.linnnnnn42.tagtunesa.data.SettingsRepository.Keys
import io.github.linnnnnn42.tagtunesa.data.ZenFlowCodec
import io.github.linnnnnn42.tagtunesa.data.ai.AiPromptId
import io.github.linnnnnn42.tagtunesa.data.ai.AiPromptSet
import io.github.linnnnnn42.tagtunesa.data.setArtistSplits
import io.github.linnnnnn42.tagtunesa.data.setZenFlow
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.LibraryFolders
import io.github.linnnnnn42.tagtunesa.domain.MixSuggestions
import io.github.linnnnnn42.tagtunesa.domain.NotSameArtists
import io.github.linnnnnn42.tagtunesa.domain.StoragePath
import io.github.linnnnnn42.tagtunesa.domain.ZenDisplay
import io.github.linnnnnn42.tagtunesa.playback.ZenBellPlayer
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.util.TreeMap

/** What settings from another phone have to be fitted to. */
interface BackupPhone {
    /** The root folder of the internal storage. */
    val internalRoot: String

    /** The names of the memory cards that are in, such as `1234-ABCD`. */
    fun cards(): Set<String>

    /** Whether the system sound at [uri] is still, or also here, the one called [name]. */
    fun hasSound(uri: String, name: String?): Boolean
}

class ThisPhone(private val context: Context) : BackupPhone {
    override val internalRoot: String get() = Environment.getExternalStorageDirectory().path

    override fun cards(): Set<String> =
        context.getExternalFilesDirs(null).mapNotNullTo(HashSet()) { folder -> folder?.let { StoragePath.of(it.path).card } }

    override fun hasSound(uri: String, name: String?): Boolean {
        val title = ZenBellPlayer.titleOf(context, uri) ?: return false
        return name == null || title == name
    }
}

/**
 * The settings of a backup: the options as they are, also those never changed, so that they come
 * out the same on a phone where they were; the AI's prompts as far as the user edited them; what they
 * said of how artist names are split and of which artists aren't the same one; and Zen mode's flow,
 * look and total time. Only what is listed here gets in: not the API key, nor anything about this
 * phone's files or this moment.
 */
class SettingsBackup(private val settings: SettingsRepository, private val phone: BackupPhone) {
    private class Current(val settings: AppSettings, val zen: ZenDisplay)

    /** An option, named in the backup as in the settings. [put] leaves values alone it doesn't know. */
    private class Option(val name: String, val get: (Current) -> Any, val put: MutablePreferences.(Any) -> Unit)

    private inline fun <reified E : Enum<E>> choice(key: Preferences.Key<String>, noinline get: (Current) -> E) =
        Option(key.name, { get(it).name }) { value -> enumValues<E>().firstOrNull { it.name == value }?.let { this[key] = it.name } }

    /** [orNone]: whether the settings let the last one be taken out; otherwise an empty list changes nothing. */
    private inline fun <reified E : Enum<E>> choices(
        key: Preferences.Key<Set<String>>,
        orNone: Boolean = false,
        noinline get: (Current) -> Set<E>,
    ) = Option(key.name, { current -> JSONArray(get(current).map { it.name }.sorted()) }) { value ->
        val listed = (value as? JSONArray)?.items()
        val names = listed.orEmpty().mapNotNullTo(HashSet()) { name -> enumValues<E>().firstOrNull { it.name == name }?.name }
        if (names.isNotEmpty() || (orNone && listed?.isEmpty() == true)) this[key] = names
    }

    private fun switch(key: Preferences.Key<Boolean>, get: (Current) -> Boolean) =
        Option(key.name, get) { value -> if (value is Boolean) this[key] = value }

    private val options: List<Option> = listOf(
        choice(Keys.libraryScope) { it.settings.libraryScope },
        // Null for the default folders, those of a phone where none were picked.
        Option(Keys.libraryFolders.name, { current -> current.settings.libraryFolders?.let(::foldersToJson) ?: JSONObject.NULL }) { value ->
            if (value == JSONObject.NULL) remove(Keys.libraryFolders)
            if (value is JSONArray) this[Keys.libraryFolders] = foldersFromJson(value)
        },
        choice(Keys.themeMode) { it.settings.themeMode },
        choice(Keys.themeColorSource) { it.settings.themeColorSource },
        choice(Keys.themePreset) { it.settings.themePreset },
        choice(Keys.songThemeStyle) { it.settings.songThemeStyle },
        choice(Keys.sortOrder) { it.settings.sortOrder },
        choices(Keys.searchFields) { it.settings.searchFields },
        choice(Keys.miniLyricsMode) { it.settings.miniLyricsMode },
        switch(Keys.miniLyricsWordByWord) { it.settings.miniLyricsWordByWord },
        switch(Keys.lyricsWordByWord) { it.settings.lyricsWordByWord },
        switch(Keys.lineLyricsWordByWord) { it.settings.lineLyricsWordByWord },
        switch(Keys.lyricsPronunciation) { it.settings.lyricsPronunciation },
        switch(Keys.statusBarLyrics) { it.settings.statusBarLyrics },
        switch(Keys.roundedNotificationIcons) { it.settings.roundedNotificationIcons },
        choice(Keys.locateFallback) { it.settings.locateFallback },
        choice(Keys.presetView) { it.settings.presetView },
        choice(Keys.artistOrder) { it.settings.artistOrder },
        switch(Keys.pluginsHttpsOnly) { it.settings.pluginsHttpsOnly },
        choice(Keys.aiModel) { it.settings.ai.model },
        choices(Keys.aiSongFields) { it.settings.ai.songFields },
        choices(Keys.aiLibraryFields) { it.settings.ai.libraryFields },
        choices(Keys.aiHiddenFields, orNone = true) { it.settings.ai.hiddenFields },
        choice(Keys.tagiShape) { it.settings.ai.tagiStyle.shape },
        choice(Keys.tagiMotion) { it.settings.ai.tagiStyle.motion },
        switch(Keys.aiAutoSuggest) { it.settings.ai.autoSuggest },
        switch(Keys.aiAutoUntaggedOnly) { it.settings.ai.autoSuggestUntaggedOnly },
        Option(Keys.aiMixCount.name, { it.settings.ai.mixCount }) { value ->
            (value as? Number)?.toInt()?.takeIf { it in MixSuggestions.COUNTS }?.let { this[Keys.aiMixCount] = it }
        },
        choice(Keys.zenStyle) { it.zen.style },
        choice(Keys.zenClock) { it.zen.clock },
        choice(Keys.zenChart) { it.zen.chart },
        switch(Keys.zenKeepScreenOn) { it.zen.keepScreenOn },
        choice(Keys.zenStartPage) { it.settings.zenStartPage },
    ) + AiTask.entries.map { task -> choice(Keys.aiSpeed(task)) { it.settings.ai.speed(task) } }

    /** The settings now. Zen mode's phases go by the names of their presets, [presetNames] by id. */
    suspend fun collect(presetNames: Map<Long, String>): JSONObject {
        val current = Current(settings.current(), settings.zenDisplay.first())
        val json = JSONObject()
        options.forEach { json.put(it.name, it.get(current)) }
        val prompts = JSONObject()
        AiPromptId.entries.forEach { id ->
            val parts = current.settings.ai.prompts.custom[id].orEmpty()
            if (parts.isNotEmpty()) prompts.put(id.key, JSONObject(parts))
        }
        json.put(AI_PROMPTS, prompts)
        json.put(Keys.artistSplits.name, ArtistSplitCodec.encode(settings.artistNames.first().splits))
        // Versions of the app that don't suggest artists in groups skip it, and miss nothing.
        settings.notSameArtists.first().let { if (it.isNotEmpty()) json.put(Keys.notSameArtists.name, NotSameArtistsCodec.encode(it)) }
        json.put(ZEN_FLOW, JSONObject(ZenFlowCodec.encode(settings.zenFlow.first())).also { flow ->
            flow.eachBlock { block ->
                if (block.has(PRESET)) {
                    val name = presetNames[block.getLong(PRESET)]
                    if (name == null) block.remove(PRESET) else block.put(PRESET, name)
                }
            }
        })
        json.put(Keys.zenTotal.name, settings.zenTotalMs.first())
        return json
    }

    /**
     * Puts the settings of [backup] in the place of those now; what isn't in it stays. A phase of
     * Zen mode whose preset isn't among [presetIds] (name -> id) keeps what plays, and a bell whose
     * system sound isn't here gets the built-in one. The larger total time of Zen mode counts. Of the artist
     * names, those said something of here and not in the backup stay as they are, and so do the
     * artists that aren't to be suggested as one.
     */
    suspend fun restore(backup: JSONObject, presetIds: Map<String, Long>) {
        val idsByName = TreeMap<String, Long>(String.CASE_INSENSITIVE_ORDER).apply { putAll(presetIds) }
        val flow = backup.optJSONObject(ZEN_FLOW)?.let { stored ->
            val json = JSONObject(stored.toString())
            json.eachBlock { block ->
                if (block.has(PRESET)) {
                    val id = idsByName[block.get(PRESET).toString()]
                    if (id == null) block.remove(PRESET) else block.put(PRESET, id)
                }
                // Only what the system's picker gives: not a file, nor an address on the net.
                val sound = (block.opt(SOUND) as? String)?.takeIf { it.startsWith("content://") }
                if (sound == null || !phone.hasSound(sound, block.opt(SOUND_NAME) as? String)) {
                    block.remove(SOUND)
                    block.remove(SOUND_NAME)
                }
            }
            ZenFlowCodec.decode(json.toString())
        }
        val notSame = (backup.opt(Keys.notSameArtists.name) as? JSONArray)?.let(NotSameArtistsCodec::fromBackup).orEmpty()
        settings.replace { prefs ->
            options.forEach { option -> backup.opt(option.name)?.let { option.put(prefs, it) } }
            // What older versions of the app kept in their place.
            if (Keys.libraryScope in prefs) prefs.remove(Keys.onlyMusicDir)
            if (Keys.tagiShape in prefs && Keys.tagiMotion in prefs) prefs.remove(Keys.legacyTagiStyle)

            backup.optJSONObject(AI_PROMPTS)?.let { prompts ->
                AiPromptId.entries.forEach { id ->
                    val parts = prompts.optJSONObject(id.key) ?: return@forEach
                    val texts = parts.keys().asSequence().mapNotNull { key -> (parts.opt(key) as? String)?.let { key to it } }.toMap()
                    if (AiPromptSet.customParts(id, texts).isNotEmpty()) with(settings) { prefs.setAiPrompt(id, texts) }
                }
            }
            (backup.opt(Keys.artistSplits.name) as? JSONArray)?.let { stored ->
                // Of two for a name the last one counts.
                prefs.setArtistSplits(ArtistNames(ArtistSplitCodec.decode(prefs[Keys.artistSplits]) + ArtistSplitCodec.decode(stored)).splits)
            }
            if (notSame.isNotEmpty()) {
                val here = NotSameArtistsCodec.decode(prefs[Keys.notSameArtists])
                prefs[Keys.notSameArtists] = NotSameArtistsCodec.encode(NotSameArtists.addAll(here, notSame)).toString()
            }
            if (flow != null) prefs.setZenFlow(flow)
            val total = (backup.opt(Keys.zenTotal.name) as? Number)?.toLong() ?: 0L
            if (total <= MAX_ZEN_TOTAL_MS && total > (prefs[Keys.zenTotal] ?: 0L)) prefs[Keys.zenTotal] = total
        }
    }

    private fun foldersToJson(folders: Set<String>) = JSONArray(
        folders.sorted().map { folder ->
            val place = StoragePath.of(folder)
            JSONObject().putOpt("card", place.card).put("path", place.path)
        },
    )

    /**
     * The folders on this phone. Those of a card that isn't in are taken to be on the one that is, if
     * there is just one; otherwise they wait for theirs.
     */
    private fun foldersFromJson(json: JSONArray): Set<String> {
        val cards = phone.cards()
        val folders = json.items().filterIsInstance<JSONObject>().mapNotNull { folder ->
            val path = folder.opt("path") as? String ?: return@mapNotNull null
            val card = (folder.opt("card") as? String)?.let { if (it in cards) it else cards.singleOrNull() ?: it }
            StoragePath(card, path).absolute(phone.internalRoot)
        }.toSet()
        // One inside another is chosen with it.
        return folders.filterNotTo(HashSet()) { folder -> folders.any { it != folder && LibraryFolders.isUnder(folder, it) } }
    }

    /** Calls [change] with every block of a flow as [ZenFlowCodec] writes it, those in loops included. */
    private fun JSONObject.eachBlock(change: (JSONObject) -> Unit) {
        optJSONArray("items")?.items().orEmpty().filterIsInstance<JSONObject>().forEach { item ->
            change(item)
            item.optJSONArray("blocks")?.items().orEmpty().filterIsInstance<JSONObject>().forEach(change)
        }
    }

    private fun JSONArray.items(): List<Any> = List(length()) { get(it) }

    private companion object {
        const val AI_PROMPTS = "ai_prompts"
        const val ZEN_FLOW = "zen_flow"
        const val PRESET = "preset"
        const val SOUND = "sound"
        const val SOUND_NAME = "name"

        /** Ten years on end: nobody's total. */
        const val MAX_ZEN_TOTAL_MS = 10L * 365 * 24 * 60 * 60 * 1000
    }
}
