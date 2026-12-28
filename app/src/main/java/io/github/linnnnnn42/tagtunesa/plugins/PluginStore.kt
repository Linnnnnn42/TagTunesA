package io.github.linnnnnn42.tagtunesa.plugins

import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * What the app keeps for each plugin in [directory]: the plugin's own data (`musicfree/storage`)
 * and the hosts it contacted, with when it last did. Both are read once and written a moment after
 * they change, by [write] (which runs the block later, off the main thread).
 */
class PluginStore(
    private val directory: File,
    private val now: () -> Long = System::currentTimeMillis,
    private val write: (() -> Unit) -> Unit,
) {
    private class Kept(val values: LinkedHashMap<String, String>, val hosts: LinkedHashMap<String, Long>) {
        var size = values.entries.sumOf { it.key.length + it.value.length }
        var isWriting = false

        /** Whether the file has all of it. */
        var isSaved = true
    }

    /** Held while a file is written or deleted; before the lock on this, if both are needed. */
    private val files = Any()

    private val plugins = HashMap<String, Kept>()

    /** Ids of plugins that were removed. Something they still had under way mustn't bring their data back. */
    private val removed = HashSet<String>()

    /** The ids of all plugins there is a file for. */
    fun ids(): Set<String> = directory.list().orEmpty().mapTo(HashSet()) { it.substringBefore('.') }.filterTo(HashSet(), ID::matches)

    /** The plugin's own data. */
    @Synchronized
    fun stored(plugin: String): Map<String, String> = LinkedHashMap(kept(plugin).values)

    /** Keeps [value] for the plugin, or forgets it if null. Beyond [MAX_SIZE] nothing is added. */
    @Synchronized
    fun store(plugin: String, key: String, value: String?) {
        if (plugin in removed) return
        val kept = kept(plugin)
        val before = kept.values[key]
        if (before == value) return
        val size = kept.size - (if (before != null) key.length + before.length else 0) +
            (if (value != null) key.length + value.length else 0)
        if (value != null && size > MAX_SIZE) return
        kept.size = size
        if (value == null) kept.values.remove(key) else kept.values[key] = value
        writeLater(plugin, kept)
    }

    /** The hosts the plugin contacted and when, the latest first. */
    @Synchronized
    fun hosts(plugin: String): List<Pair<String, Long>> =
        kept(plugin).hosts.toList().sortedByDescending { it.second }

    @Synchronized
    fun contacted(plugin: String, host: String) {
        if (plugin in removed) return
        val kept = kept(plugin)
        val before = kept.hosts[host]
        val time = now()
        kept.hosts[host] = time
        while (kept.hosts.size > MAX_HOSTS) kept.hosts.remove(kept.hosts.minBy { it.value }.key)
        // When it last was matters to the day at most, and isn't worth a write per request.
        if (before == null || time - before > HOST_WRITE_MS) writeLater(plugin, kept)
    }

    /** Deletes all that was kept for a plugin. */
    fun delete(plugin: String) {
        synchronized(files) {
            synchronized(this) { plugins.remove(plugin) }
            file(plugin).delete()
            File(directory, "$plugin.json.tmp").delete()
        }
    }

    /** Deletes it too, and keeps nothing for a plugin of this id any more: ids aren't used twice. */
    fun remove(plugin: String) {
        synchronized(this) { removed += plugin }
        delete(plugin)
    }

    /** Has the data of a plugin that isn't running any more in its file only. */
    fun release(plugin: String) = write {
        synchronized(this) { if (plugins[plugin]?.isSaved == true) plugins.remove(plugin) }
    }

    private fun kept(plugin: String): Kept = plugins.getOrPut(plugin) {
        val json = try {
            JSONObject(file(plugin).readText())
        } catch (_: IOException) {
            JSONObject()
        } catch (_: JSONException) {
            JSONObject()
        }
        val values = json.optJSONObject("values") ?: JSONObject()
        val hosts = json.optJSONObject("hosts") ?: JSONObject()
        Kept(
            values.keys().asSequence().associateWithTo(LinkedHashMap()) { values.optString(it) },
            hosts.keys().asSequence().associateWithTo(LinkedHashMap()) { hosts.optLong(it) },
        )
    }

    private fun writeLater(plugin: String, kept: Kept) {
        kept.isSaved = false
        if (kept.isWriting) return
        kept.isWriting = true
        write { save(plugin, kept) }
    }

    /** Writes what there is now; one at a time, so that what is written last is the latest. */
    private fun save(plugin: String, kept: Kept): Unit = synchronized(files) {
        val text = synchronized(this) {
            kept.isWriting = false
            if (plugins[plugin] !== kept) return
            JSONObject().put("values", JSONObject(kept.values as Map<*, *>)).put("hosts", JSONObject(kept.hosts as Map<*, *>))
                .toString()
        }
        try {
            directory.mkdirs()
            val new = File(directory, "$plugin.json.tmp")
            new.writeText(text)
            if (new.renameTo(file(plugin))) {
                // Unless it has changed since
                synchronized(this) { kept.isSaved = !kept.isWriting }
            } else {
                new.delete()
            }
        } catch (_: IOException) {
            // Full storage, say: it's kept in memory, and written with the next change.
        }
    }

    private fun file(plugin: String): File {
        require(ID.matches(plugin)) { "Not a plugin's id" }
        return File(directory, "$plugin.json")
    }

    private companion object {
        /** As many characters as MusicFree lets a plugin's session keep; plugins keep tokens and such. */
        const val MAX_SIZE = 1 shl 20
        const val MAX_HOSTS = 200
        const val HOST_WRITE_MS = 60 * 60 * 1_000L
        val ID = Regex("[A-Za-z0-9_-]{1,64}")
    }
}
