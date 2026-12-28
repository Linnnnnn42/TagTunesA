package io.github.linnnnnn42.tagtunesa.plugins

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONException
import org.json.JSONObject

/** A plugin in a [PluginSource]'s list; its [version] is only what the list says. */
data class ListedPlugin(val name: String, val url: String, val version: String?)

/** A plugin that a sync found and that can be added, or updated if there is one ([installed]). */
data class PluginOffer(
    val listed: ListedPlugin,
    /** The name of the source. */
    val source: String,
    val installed: InstalledPlugin?,
    /** Whether it's ticked to begin with. */
    val isTicked: Boolean,
)

/** Reads lists of plugins, `{"plugins": [{"name", "url", "version"}]}`, and compares them to what is there. */
object PluginLists {
    private const val MAX_LISTED = 1_000
    private const val MAX_NAME = 200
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
            val address = (if (base != null) base.resolve(written) else written.toHttpUrlOrNull()) ?: return@mapNotNull null
            ListedPlugin(
                name = entry.line("name") ?: address.pathSegments.last().removeSuffix(".js").ifEmpty { address.host },
                url = address.toString(),
                version = entry.line("version"),
            )
        }.distinctBy { it.url }
    }

    private fun JSONObject.line(key: String): String? = when (val value = opt(key)) {
        is String -> value.filterNot { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }.trim().take(MAX_NAME).ifEmpty { null }
        is Number -> value.toString()
        else -> null
    }

    /**
     * An address as the user typed it, in the form addresses are kept and compared in; null if it's
     * none of http or https.
     */
    fun addressOf(typed: String): String? {
        val text = typed.trim()
        val full = if ("://" in text) text else "https://$text"
        return full.takeIf { it.none(Char::isWhitespace) }?.toHttpUrlOrNull()?.toString()
    }

    /** The plugin that [listed] is a version of: known by its address, or else by the platform's name. */
    fun installed(listed: ListedPlugin, state: PluginsState): InstalledPlugin? =
        state.plugins.find { listed.url in it.updateLinks || listed.url in it.settled } ?: state.ofPlatform(listed.name)

    /** Whether [listed] promises a newer version of [plugin], and hasn't been found not to have one. */
    fun isUpdate(listed: ListedPlugin, plugin: InstalledPlugin): Boolean =
        PluginVersions.isNewer(listed.version, plugin.info.version) && plugin.settled[listed.url] != listed.version

    /**
     * What there is to add or update in the [lists]. Each plugin comes once, in the newest version;
     * updates come first. New ones are ticked unless the user left them out or deleted them before.
     */
    fun offers(lists: List<Pair<PluginSource, List<ListedPlugin>>>, state: PluginsState): List<PluginOffer> {
        val found = lists.flatMap { (source, plugins) ->
            plugins.mapNotNull { listed ->
                val installed = installed(listed, state)
                if (installed != null && !isUpdate(listed, installed)) return@mapNotNull null
                PluginOffer(
                    listed = listed,
                    source = source.name,
                    installed = installed,
                    isTicked = installed != null || (listed.name !in state.leftOut && listed.url !in state.leftOut),
                )
            }
        }
        // Of the same version, the one from the first source
        return found.groupBy { it.installed?.platform ?: it.listed.name }.values
            .map { same -> same.reduce { best, other -> if (PluginVersions.isNewer(other.listed.version, best.listed.version)) other else best } }
            .distinctBy { it.listed.url }
            .sortedBy { it.installed == null }
    }
}
