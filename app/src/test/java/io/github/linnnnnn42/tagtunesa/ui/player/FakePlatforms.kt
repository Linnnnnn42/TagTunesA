package io.github.linnnnnn42.tagtunesa.ui.player

import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.match.MatchRepository
import io.github.linnnnnn42.tagtunesa.data.match.PlatformCommentSource
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.plugins.InstalledPlugin
import io.github.linnnnnn42.tagtunesa.plugins.MusicPlugin
import io.github.linnnnnn42.tagtunesa.plugins.PlatformSong
import io.github.linnnnnn42.tagtunesa.plugins.PluginEngine
import io.github.linnnnnn42.tagtunesa.plugins.PluginException
import io.github.linnnnnn42.tagtunesa.plugins.PluginMethod
import io.github.linnnnnn42.tagtunesa.plugins.PluginScript
import io.github.linnnnnn42.tagtunesa.plugins.PluginsState
import io.github.linnnnnn42.tagtunesa.plugins.SongOnPlatform
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** Plugins with made up comments, named after their platforms. */
class FakePlatforms(db: AppDatabase) {
    val state = MutableStateFlow<PluginsState?>(PluginsState())

    /** Every page that was asked for, as "platform song page". */
    val asked = CopyOnWriteArrayList<String>()

    /** What a platform answers for a page; one that isn't here fails. */
    val answers = ConcurrentHashMap<String, (page: Int) -> String>()

    /** Platforms that answer only once they are let. */
    val gates = ConcurrentHashMap<String, CompletableDeferred<Unit>>()

    private val engine = object : PluginEngine {
        override suspend fun load(script: PluginScript) = script.source
        override suspend fun call(script: PluginScript, method: PluginMethod, arguments: String, timeoutMs: Long): String {
            val platform = JSONObject(script.source).getString("platform")
            val (song, page) = JSONArray(arguments).let { it.getJSONObject(0).getString("id") to it.getInt(1) }
            asked += "$platform $song $page"
            // Heedless of being dropped, as the worst engine would be.
            gates[platform]?.let { withContext(NonCancellable) { it.await() } }
            return answers[platform]?.invoke(page) ?: throw PluginException(PluginException.Kind.Failed)
        }
        override fun unload(id: String) = Unit
        override fun close() = Unit
    }

    val matches = MatchRepository(db, plugins = { state.value!! }, artistNames = { ArtistNames.Automatic })
    val source = PlatformCommentSource(matches, { state }, open = { id ->
        MusicPlugin.load(engine, PluginScript(id, codeOf(state.value!!.plugin(id)!!)))
    }, now = { NOW })

    private fun codeOf(plugin: InstalledPlugin) = code(plugin.platform, plugin.info.methods)

    private fun code(platform: String, methods: Set<PluginMethod>) =
        JSONObject().put("platform", platform).put("methods", JSONArray(methods.map { it.jsName })).toString()

    fun install(vararg platforms: String, methods: Set<PluginMethod> = setOf(PluginMethod.Search, PluginMethod.Comments)) = runBlocking {
        val new = platforms.map { InstalledPlugin("id-$it", MusicPlugin.load(engine, PluginScript("x", code(it, methods))).info, hash = "1") }
        state.value = state.value!!.let { it.copy(plugins = it.plugins + new) }
    }

    fun match(songId: Long, platform: String, item: String = "s$songId") = runBlocking {
        check(matches.set(songId, SongOnPlatform(platform, PlatformSong(item, "Song", "by", "", null, null, null, """{"id":"$item"}"""))))
    }

    companion object {
        const val NOW = 1_800_000_000_000L

        fun comment(text: String, user: String = "someone", more: String = "") = """{"nickName":"$user","comment":"$text"$more}"""

        fun page(vararg comments: String, isEnd: Boolean) = """{"isEnd":$isEnd,"data":[${comments.joinToString()}]}"""

        /** A page of [count] comments called "[name] 1" and so on. */
        fun page(name: String, count: Int, isEnd: Boolean) =
            page(*(1..count).map { comment("$name $it") }.toTypedArray(), isEnd = isEnd)
    }
}
