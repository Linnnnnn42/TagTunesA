package io.github.linnnnnn42.tagtunesa.plugins

import android.util.Log
import io.github.linnnnnn42.tagtunesa.data.match.MatchLimits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

/** A plugin the user added. There is one per platform: [PluginInfo.platform] is what tells them apart. */
data class InstalledPlugin(
    /** The app's name for it, which stays when it's updated or replaced. */
    val id: String,
    /** What it said about itself when this version of it was added. */
    val info: PluginInfo,
    val isEnabled: Boolean = true,
    /** Where it came from, the latest first; none if it came from a file. */
    val links: List<String> = emptyList(),
    /** Tells the code from any other. */
    val hash: String,
    /** What the user filled in for it. */
    val variables: Map<String, String> = emptyMap(),
    /**
     * What version a list promised at an address when what is there was last looked at, whatever it
     * turned out to be. It isn't offered again, and that is all this is for: the address may be
     * another plugin's for the same platform.
     */
    val settled: Map<String, String> = emptyMap(),
) {
    val platform: String get() = info.platform

    fun settling(listed: List<ListedPlugin>): InstalledPlugin {
        val new = listed.associate { it.url to it.version.orEmpty() }
        return copy(settled = (settled - new.keys + new).entries.toList().takeLast(MAX_SETTLED).associate { it.toPair() })
    }

    /** All addresses to ask for a newer version, the one the plugin names first. */
    val updateLinks: List<String>
        get() = (listOfNotNull(info.sourceUrl) + links).mapNotNull(PluginLists::addressOf).distinct()

    private companion object {
        const val MAX_SETTLED = 100
    }
}

/** A list of plugins on the internet, which the user added. */
data class PluginSource(val name: String, val url: String)

data class PluginsState(
    /** In the user's order: what can be asked of several is asked of the first. */
    val plugins: List<InstalledPlugin> = emptyList(),
    val sources: List<PluginSource> = emptyList(),
    /** Names and addresses of the plugins that the user left out of a sync or deleted. */
    val leftOut: Set<String> = emptySet(),
    /** The user has read what plugins are and agreed to go on. */
    val isNoteRead: Boolean = false,
    /**
     * Other names of platforms, as the user said, with the name of the plugin that knows their songs:
     * authors write the same platform differently. One only counts while there is no plugin of that very
     * name and the other is there (see [pluginFor]), and stays when that changes.
     */
    val aliases: Map<String, String> = emptyMap(),
    /**
     * What the web pages of platforms' songs are called, by the platforms' names. To be asked with [pageOf], which
     * knows the other names. One is there without a plugin too, and stays when the plugin is deleted: the
     * songs are still matched then.
     */
    val pages: Map<String, PageFormat> = emptyMap(),
) {
    fun plugin(id: String): InstalledPlugin? = plugins.find { it.id == id }

    /** The other names that count for the plugin of [platform]. */
    fun aliasesOf(platform: String): List<String> =
        aliases.filter { (name, target) -> target == platform && ofPlatform(name) == null }.keys.sorted()

    /** With the plugins in the order of [ids]; those not among them stay behind the others. */
    fun ordered(ids: List<String>): PluginsState {
        val places = ids.withIndex().associate { (index, id) -> id to index }
        return copy(plugins = plugins.sortedBy { places[it.id] ?: Int.MAX_VALUE })
    }

    /** The latest are kept, far more than there are platforms. */
    fun withAlias(name: String, platform: String): PluginsState =
        if (name == platform) this
        else copy(aliases = ((aliases - name).toList() + (name to platform)).takeLast(MAX_ALIASES).toMap())

    fun ofPlatform(platform: String): InstalledPlugin? = plugins.find { it.platform == platform }

    /** The one name of [platform] and what the user said is the same; unlike for a plugin's, it doesn't matter if that is gone. */
    private fun mainName(platform: String): String = if (ofPlatform(platform) != null) platform else aliases[platform] ?: platform

    /** What the pages of the songs of [platform] are called, whichever of its names that is and it was kept for. */
    fun pageOf(platform: String): PageFormat? {
        val name = mainName(platform)
        return pages[name] ?: pages.filterKeys { mainName(it) == name }.minByOrNull { it.key }?.value
    }

    /** With [page] for [platform] under all its names, or none for null. */
    fun withPage(platform: String, page: PageFormat?): PluginsState {
        val name = mainName(platform)
        return withPages(pages.filterKeys { mainName(it) != name }.toList() + listOfNotNull(page?.let { name to it }))
    }

    /** With just these [pages] of platforms that matches can be on; the latest are kept, as with other names. */
    fun withPages(pages: List<Pair<String, PageFormat>>): PluginsState =
        copy(pages = pages.filter { (name, _) -> name.isNotBlank() && name.length <= MatchLimits.MAX_NAME }.takeLast(MAX_PAGES).toMap())
    fun changed(id: String, change: (InstalledPlugin) -> InstalledPlugin): PluginsState =
        copy(plugins = plugins.map { if (it.id == id) change(it) else it })

    /** The latest [names] and addresses are kept, more than a few long lists have. */
    fun leavingOut(names: Collection<String>): PluginsState =
        copy(leftOut = (leftOut - names.toSet() + names).toList().takeLast(MAX_LEFT_OUT).toSet())

    private companion object {
        const val MAX_LEFT_OUT = 4_000
        const val MAX_ALIASES = 200
        const val MAX_PAGES = 200
    }
}

/**
 * The plugins as files in [directory]: `plugins.json` with everything but the code and what the user
 * filled in, which is in `variables.json` (kept out of Android's backup, as it may be a password),
 * and each plugin's code in `code/`, named after the plugin and its [InstalledPlugin.hash]. The code
 * isn't kept in memory. A change is in the file before it is in [state].
 */
class PluginLibrary(private val directory: File) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow<PluginsState?>(null)

    /** Null until it has been read, see [current]. */
    val state: StateFlow<PluginsState?> = _state.asStateFlow()

    suspend fun current(): PluginsState = _state.value ?: withContext(Dispatchers.IO) { mutex.withLock { read() } }

    /** Changes the state; an [IOException] if it can't be written, and then nothing has changed. */
    suspend fun edit(change: (PluginsState) -> PluginsState): PluginsState = withContext(Dispatchers.IO) {
        mutex.withLock { write(change(read())) }
    }

    /**
     * Puts in the plugin that [change] makes of the state now, together with its [code]. If it gives
     * null, nothing changes. An [IOException] as with [edit].
     */
    suspend fun put(code: String, change: (PluginsState) -> InstalledPlugin?): InstalledPlugin? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val now = read()
            val plugin = change(now) ?: return@withLock null
            writeWhole(codeFile(plugin), code)
            val others = now.plugins.filter { it.id != plugin.id }
            val index = now.plugins.indexOfFirst { it.id == plugin.id }.takeIf { it >= 0 } ?: others.size
            val names = setOf(plugin.platform) + plugin.updateLinks
            write(
                now.copy(
                    plugins = others.toMutableList().apply { add(index, plugin) },
                    leftOut = now.leftOut - names,
                ),
            )
            removeOldCode(plugin.id)
            plugin
        }
    }

    /** Takes a plugin out for good, to be left out of the next syncs. Null if it isn't there. */
    suspend fun remove(id: String): InstalledPlugin? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val now = read()
            val plugin = now.plugin(id) ?: return@withLock null
            write(now.copy(plugins = now.plugins - plugin).leavingOut(listOf(plugin.platform) + plugin.updateLinks))
            removeOldCode(id)
            plugin
        }
    }

    /** The code of [plugin]; an [IOException] if its file is gone. */
    suspend fun code(plugin: InstalledPlugin): String = withContext(Dispatchers.IO) { codeFile(plugin).readText() }

    /** Whether the file with its code is there. Not for the main thread. */
    fun hasCode(plugin: InstalledPlugin): Boolean = codeFile(plugin).isFile

    /**
     * Whether the list of plugins was found damaged once. What is there for plugins that aren't in the
     * new one is then no rubbish, but all that is left of them.
     */
    val wasDamaged: Boolean get() = File(directory, DAMAGED).exists()

    private fun codeFile(plugin: InstalledPlugin) = File(directory, "code/${plugin.id}-${plugin.hash}.js")

    private fun read(): PluginsState {
        _state.value?.let { return it }
        val file = File(directory, INDEX)
        val state = try {
            if (file.exists()) {
                val variables = variables()
                val json = JSONObject(file.readText())
                val state = decode(json, variables)
                // One that can't be read is left out, but not lost.
                if (state.plugins.size < json.getJSONArray("plugins").length()) file.copyTo(File(directory, DAMAGED), overwrite = true)
                clearVariables(variables, state)
                state
            } else {
                PluginsState()
            }
        } catch (e: JSONException) {
            // Whatever happened to it, it isn't written over.
            Log.e(TAG, "The list of plugins is damaged", e)
            if (!file.renameTo(File(directory, DAMAGED))) throw IOException("Can't put the damaged list aside", e)
            PluginsState()
        }
        _state.value = state
        return state
    }

    /** Deletes what is filled in for plugins that are gone: the app may have ended while one was deleted. */
    private fun clearVariables(variables: JSONObject, state: PluginsState) {
        if (wasDamaged || variables.keys().asSequence().all { state.plugin(it) != null }) return
        try {
            writeVariables(state)
        } catch (e: IOException) {
            Log.w(TAG, "The variables of deleted plugins can't be cleared", e)
        }
    }

    private fun variables(): JSONObject = try {
        File(directory, VARIABLES).takeIf { it.exists() }?.let { JSONObject(it.readText()) } ?: JSONObject()
    } catch (e: JSONException) {
        Log.e(TAG, "The plugins' variables are damaged", e)
        JSONObject()
    }

    private fun write(new: PluginsState): PluginsState {
        val old = _state.value
        if (new == old) return new
        if (old == null || variablesOf(new) != variablesOf(old)) writeVariables(new)
        writeWhole(File(directory, INDEX), encode(new).toString())
        _state.value = new
        return new
    }

    private fun variablesOf(state: PluginsState) =
        state.plugins.filter { it.variables.isNotEmpty() }.associate { it.id to it.variables }

    private fun writeVariables(state: PluginsState) =
        writeWhole(File(directory, VARIABLES), JSONObject(variablesOf(state).mapValues { JSONObject(it.value) }).toString())

    /** Either all of [text] is there afterwards, or what was there before, even if the power fails. */
    private fun writeWhole(file: File, text: String) {
        file.parentFile?.mkdirs()
        val new = File(file.path + ".tmp")
        try {
            FileOutputStream(new).use {
                it.write(text.toByteArray())
                it.fd.sync()
            }
            if (!new.renameTo(file)) throw IOException("Can't write ${file.name}")
        } catch (e: IOException) {
            new.delete()
            throw e
        }
    }

    /** Deletes the code that isn't in use any more; if that can't be told of all, only that of the plugin [id]. */
    private fun removeOldCode(id: String) {
        val used = _state.value?.plugins.orEmpty().mapTo(HashSet()) { codeFile(it).name }
        val isAllKnown = !wasDamaged
        File(directory, "code").listFiles().orEmpty()
            .filter { it.name !in used && (isAllKnown || it.name.startsWith("$id-")) }
            .forEach { it.delete() }
    }

    companion object {
        private const val TAG = "PluginLibrary"
        private const val INDEX = "plugins.json"
        private const val DAMAGED = "$INDEX.damaged"
        private const val VARIABLES = "variables.json"

        fun hashOf(code: String): String = MessageDigest.getInstance("SHA-256").digest(code.toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }

        private fun encode(state: PluginsState) = JSONObject()
            .put("plugins", JSONArray(state.plugins.map(::encode)))
            .put("sources", JSONArray(state.sources.map { JSONObject().put("name", it.name).put("url", it.url) }))
            .put("leftOut", JSONArray(state.leftOut))
            .put("noteRead", state.isNoteRead)
            .put("aliases", JSONArray(state.aliases.map { JSONObject().put("name", it.key).put("platform", it.value) }))
            .put(
                "pages",
                JSONArray(state.pages.map { (platform, page) -> JSONObject().put("platform", platform).put("link", page.link).put("field", page.field) }),
            )

        private fun encode(plugin: InstalledPlugin) = JSONObject()
            .put("id", plugin.id)
            .put("info", encode(plugin.info))
            .put("enabled", plugin.isEnabled)
            .put("links", JSONArray(plugin.links))
            .put("hash", plugin.hash)
            .put("settled", JSONObject(plugin.settled))

        /** In the form plugins give it, so that [PluginAnswers.info] reads it back. */
        private fun encode(info: PluginInfo) = JSONObject()
            .put("platform", info.platform)
            .put("version", info.version)
            .putOpt("author", info.author)
            .putOpt("description", info.description)
            .putOpt("srcUrl", info.sourceUrl)
            .put("methods", JSONArray(info.methods.map { it.jsName }))
            .putOpt("supportedSearchType", info.searchTypes?.let { types -> JSONArray(types.map { it.jsName }) })
            .put(
                "userVariables",
                JSONArray(info.variables.map { JSONObject().put("key", it.key).put("name", it.name).putOpt("hint", it.hint) }),
            )
            .put(
                "hints",
                JSONObject().put("importMusicItem", JSONArray(info.songHints)).put("importPlaylist", JSONArray(info.playlistHints)),
            )

        private fun decode(json: JSONObject, variables: JSONObject) = PluginsState(
            plugins = json.getJSONArray("plugins").objects().mapNotNull { plugin(it, variables) }.distinctBy { it.platform },
            sources = json.getJSONArray("sources").objects().map { PluginSource(it.getString("name"), it.getString("url")) },
            leftOut = json.getJSONArray("leftOut").strings().toSet(),
            isNoteRead = json.getBoolean("noteRead"),
            // Files from before there were any have none.
            aliases = json.optJSONArray("aliases")?.objects().orEmpty().associate { it.getString("name") to it.getString("platform") },
        ).withPages(pages(json.optJSONArray("pages")))

        /** One that isn't as it should be is left out, as it is nothing that the rest needs. */
        private fun pages(json: JSONArray?): List<Pair<String, PageFormat>> =
            List(json?.length() ?: 0) { json?.optJSONObject(it) }.filterNotNull().mapNotNull {
                it.optString("platform") to (PageFormat.of(it.optString("link"), it.optString("field")) ?: return@mapNotNull null)
            }

        private fun plugin(json: JSONObject, variables: JSONObject): InstalledPlugin? {
            val id = json.getString("id")
            return InstalledPlugin(
                id = id,
                info = try {
                    PluginAnswers.info(json.getJSONObject("info").toString())
                } catch (e: PluginException) {
                    Log.e(TAG, "What is known of a plugin can't be read", e)
                    return null
                },
                isEnabled = json.getBoolean("enabled"),
                links = json.getJSONArray("links").strings(),
                hash = json.getString("hash"),
                variables = variables.optJSONObject(id)?.strings().orEmpty(),
                settled = json.getJSONObject("settled").strings(),
            )
        }

        private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }
        private fun JSONArray.strings(): List<String> = List(length()) { getString(it) }
        private fun JSONObject.strings(): Map<String, String> = keys().asSequence().associateWith { getString(it) }
    }
}
