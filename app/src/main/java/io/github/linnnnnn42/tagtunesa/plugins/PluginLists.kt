package io.github.linnnnnn42.tagtunesa.plugins

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONException
import org.json.JSONObject

/** A plugin in a [PluginSource]'s list; its [version] is only what the list says. */
data class ListedPlugin(val name: String, val url: String, val version: String?)

/** A plugin that a sync found and that can be added, or put in the place of the one there is ([installed]). */
data class PluginOffer(
    val listed: ListedPlugin,
    /** The name of the source. */
    val source: String,
    val installed: InstalledPlugin?,
    /**
     * Whether it only has the name of [installed] and is at an address that one has nothing to do
     * with: someone else's plugin maybe, and no update.
     */
    val isReplacing: Boolean,
    /** Whether it's ticked to begin with. */
    val isTicked: Boolean,
)

/** Reads lists of plugins, `{"plugins": [{"name", "url", "version"}]}`, and compares them to what is there. */
object PluginLists {
    private const val MAX_LISTED = 1_000
    private const val MAX_NAME = 200
    private const val MAX_ADDRESS = 2_000
    private const val MAX_VALUES = 20_000

    /** The plugins in [text], which was found at [url]; null if that's no such list. */
    fun parse(text: String, url: String): List<ListedPlugin>? {
        val json = text.removePrefix("\uFEFF")
        if (jsonProblem(json, MAX_VALUES) != null) return null
        val list = try {
            JSONObject(json).optJSONArray("plugins") ?: return null
        } catch (_: JSONException) {
            return null
        }
        val base = url.toHttpUrlOrNull()
        return (0 until minOf(list.length(), MAX_LISTED)).mapNotNull { index ->
            val entry = list.optJSONObject(index) ?: return@mapNotNull null
            val written = (entry.opt("url") as? String)?.trim()?.ifEmpty { null } ?: return@mapNotNull null
            if (written.length > MAX_ADDRESS) return@mapNotNull null
            val address = (if (base != null) base.resolve(written) else written.toHttpUrlOrNull()) ?: return@mapNotNull null
            if (address.toString().length > MAX_ADDRESS) return@mapNotNull null
            ListedPlugin(
                name = entry.line("name") ?: address.pathSegments.last().removeSuffix(".js").ifEmpty { address.host },
                url = address.toString(),
                version = entry.line("version"),
            )
        }.distinctBy { it.url }
    }

    private fun JSONObject.line(key: String): String? = when (val value = opt(key)) {
        is String -> PluginAnswers.line(value, MAX_NAME)
        is Number -> value.toString()
        else -> null
    }

    /**
     * An address as the user typed it, in the form addresses are kept and compared in; null if it's
     * none of http or https.
     */
    fun addressOf(typed: String): String? {
        val text = typed.trim()
        if (text.length > MAX_ADDRESS) return null
        val full = if ("://" in text) text else "https://$text"
        return full.takeIf { it.none(Char::isWhitespace) }?.toHttpUrlOrNull()?.toString()?.takeIf { it.length <= MAX_ADDRESS }
    }

    /** Whether [listed] is [plugin] itself: at an address it came from or names. */
    private fun isSame(listed: ListedPlugin, plugin: InstalledPlugin): Boolean = listed.url in plugin.updateLinks

    /**
     * Whether what is [listed] was looked at in this version already, and is another plugin for a
     * platform there is one for. That says nothing about whose version it is: see [isSame].
     */
    private fun isSettled(listed: ListedPlugin, state: PluginsState): Boolean =
        state.plugins.any { it.settled[listed.url] == listed.version.orEmpty() }

    /** Whether [listed] promises a newer version than [plugin], and hasn't been found not to have one. */
    private fun isNewer(listed: ListedPlugin, plugin: InstalledPlugin): Boolean =
        PluginVersions.isNewer(listed.version, plugin.info.version) && plugin.settled[listed.url] != listed.version

    /** Whether [listed] promises an update of [plugin]. */
    fun isUpdate(listed: ListedPlugin, plugin: InstalledPlugin): Boolean = isSame(listed, plugin) && isNewer(listed, plugin)

    /**
     * What there is to add, update or replace in the [lists]. Each plugin comes once, in the newest
     * version, but an update before anything else of its name. Updates come first and are ticked, and
     * so are new ones unless the user left them out or deleted them before. What would replace a
     * plugin by another of the same name never is.
     */
    fun offers(lists: List<Pair<PluginSource, List<ListedPlugin>>>, state: PluginsState): List<PluginOffer> {
        val found = lists.flatMap { (source, plugins) ->
            plugins.mapNotNull { listed ->
                val same = state.plugins.find { isSame(listed, it) }
                val installed = same ?: state.ofPlatform(listed.name)
                if (if (installed != null) !isNewer(listed, installed) else isSettled(listed, state)) return@mapNotNull null
                // Left out, or most likely still for a platform there is a plugin for
                val isUnwanted = listed.name in state.leftOut || listed.url in state.leftOut || state.plugins.any { listed.url in it.settled }
                PluginOffer(
                    listed = listed,
                    source = source.name,
                    installed = installed,
                    isReplacing = installed != null && same == null,
                    isTicked = if (installed != null) same != null else !isUnwanted,
                )
            }
        }
        // Of the same version, the one from the first source
        return found.groupBy { it.installed?.platform ?: it.listed.name }.values
            .map { all -> all.filterNot { it.isReplacing }.ifEmpty { all } }
            .map { all -> all.reduce { best, other -> if (PluginVersions.isNewer(other.listed.version, best.listed.version)) other else best } }
            .sortedBy { if (it.installed == null) 2 else if (it.isReplacing) 1 else 0 }
            .distinctBy { it.listed.url }
    }
}
