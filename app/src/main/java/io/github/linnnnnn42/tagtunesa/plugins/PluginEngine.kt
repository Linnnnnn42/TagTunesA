package io.github.linnnnnn42.tagtunesa.plugins

/** A plugin to run: [id] is the app's name for it, [variables] what the user filled in for it. */
data class PluginScript(
    val id: String,
    val source: String,
    val variables: Map<String, String> = emptyMap(),
)

/**
 * Runs plugins. They are loaded when first needed, and again after whatever ended them, so that
 * callers only ever see a call that answers or throws a [PluginException]. Answers are JSON as the
 * plugin gave it, no more than checked for its length: [MusicPlugin] reads them.
 */
interface PluginEngine : AutoCloseable {
    /** What the plugin says about itself, as JSON. */
    suspend fun load(script: PluginScript): String

    /** Calls [method] with [arguments], a JSON array. Cancelling the caller cancels the call. */
    suspend fun call(
        script: PluginScript,
        method: PluginMethod,
        arguments: String,
        timeoutMs: Long = CALL_TIMEOUT_MS,
    ): String

    /** Forgets a plugin that was changed or removed. Its calls end with [PluginException.Kind.Unloaded]. */
    fun unload(id: String)

    companion object {
        const val CALL_TIMEOUT_MS = 20_000L
    }
}

/**
 * What the app may ask of a plugin, under the names plugins use. There is no `getMediaSource`: the
 * app reads information and never plays or downloads from a platform. Where the interface renamed a
 * method, a plugin with the old name is understood too (see assets/plugins/plugin.js).
 */
enum class PluginMethod(val jsName: String) {
    Search("search"),
    MusicInfo("getMusicInfo"),
    Lyrics("getLyric"),
    AlbumInfo("getAlbumInfo"),
    ArtistWorks("getArtistWorks"),
    ImportSong("importMusicItem"),
    ImportPlaylist("importPlaylist"),
    PlaylistInfo("getPlaylistInfo"),
    Comments("getMusicComments"),
}

class PluginException(val kind: Kind, message: String? = null, cause: Throwable? = null) :
    Exception(message ?: kind.name, cause) {
    enum class Kind {
        /** It isn't a plugin, or fails as soon as it's loaded. */
        NotLoaded,

        /** The user switched it off. */
        Off,

        /** The file with its code is gone. */
        Missing,

        /** The plugin itself reports an error, which the message has. */
        Failed,

        /** The plugin has no such method. */
        Unsupported,

        /** No answer in time, or too much computing. */
        TimedOut,
        OutOfMemory,

        /** The answer is too large, or isn't what the method is to give. */
        BadAnswer,

        /** The plugin was changed or removed during the call. */
        Unloaded,

        /** The plugins' process ended during the call, or can't be started. */
        Crashed,
    }
}
