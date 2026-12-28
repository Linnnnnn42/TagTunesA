package io.github.linnnnnn42.tagtunesa.plugins

import org.json.JSONArray
import org.json.JSONObject

/**
 * A plugin with the questions the app can ask it and checked answers. Pages count from 1. Everything
 * may throw a [PluginException]; a plugin without the method is [PluginException.Kind.Unsupported],
 * which [PluginInfo.methods] tells beforehand.
 */
class MusicPlugin private constructor(
    private val engine: PluginEngine,
    val script: PluginScript,
    val info: PluginInfo,
) {
    /** What the plugin calls a playlist in a search, once that's known. */
    @Volatile
    private var playlistName: String? = null

    suspend fun search(query: String, type: PlatformType, page: Int = 1): PlatformPage<PlatformItem> {
        val item = PluginAnswers.item(type)
        suspend fun ask(name: String) =
            PluginAnswers.page(call(PluginMethod.Search, query, page, name), item)
        if (type != PlatformType.Playlist) return ask(type.jsName)

        // Old plugins know playlists as sheets. One that doesn't say what it knows is asked for both.
        playlistName?.let { return ask(it) }
        val found = try {
            ask(type.jsName)
        } catch (e: PluginException) {
            if (e.kind != PluginException.Kind.Failed) throw e
            null
        }
        if (found != null && found.items.isNotEmpty()) return found.also { playlistName = type.jsName }
        val old = ask(OLD_PLAYLIST)
        if (old.items.isNotEmpty()) playlistName = OLD_PLAYLIST
        return old
    }

    /** What the plugin knows about [song] beyond what it had when it was found, or null if nothing. */
    suspend fun songInfo(song: PlatformSong): PlatformSong? =
        PluginAnswers.single(call(PluginMethod.MusicInfo, of(song))) { more ->
            // Only what's new comes; who it is never changes.
            val merged = of(song)
            for (key in more.keys()) if (key != "id" && key != "platform") merged.put(key, more.get(key))
            PluginAnswers.song(merged)
        }

    suspend fun lyrics(song: PlatformSong): PlatformLyrics? =
        PluginAnswers.lyrics(call(PluginMethod.Lyrics, of(song)))

    suspend fun album(album: PlatformAlbum, page: Int = 1): PlatformSongs<PlatformAlbum> =
        PluginAnswers.songs(call(PluginMethod.AlbumInfo, of(album), page), "albumItem") {
            PluginAnswers.album(completed(it, album))
        }

    suspend fun playlist(playlist: PlatformPlaylist, page: Int = 1): PlatformSongs<PlatformPlaylist> =
        PluginAnswers.songs(call(PluginMethod.PlaylistInfo, of(playlist), page), "playlistItem", "sheetItem") {
            PluginAnswers.playlist(completed(it, playlist))
        }

    suspend fun songsOf(artist: PlatformArtist, page: Int = 1): PlatformPage<PlatformSong> =
        PluginAnswers.page(call(PluginMethod.ArtistWorks, of(artist), page, PlatformType.Song.jsName), PluginAnswers::song)

    suspend fun albumsOf(artist: PlatformArtist, page: Int = 1): PlatformPage<PlatformAlbum> =
        PluginAnswers.page(call(PluginMethod.ArtistWorks, of(artist), page, PlatformType.Album.jsName), PluginAnswers::album)

    /** The song that [link] leads to, which may be a whole shared text with a link in it. */
    suspend fun importSong(link: String): PlatformSong? =
        PluginAnswers.single(call(PluginMethod.ImportSong, link), PluginAnswers::song)

    suspend fun importPlaylist(link: String): List<PlatformSong> =
        PluginAnswers.songs(call(PluginMethod.ImportPlaylist, link, timeoutMs = IMPORT_TIMEOUT_MS))

    suspend fun comments(song: PlatformSong, page: Int = 1): PlatformPage<PlatformComment> =
        PluginAnswers.page(call(PluginMethod.Comments, of(song), page), PluginAnswers::comment)

    private suspend fun call(
        method: PluginMethod,
        vararg arguments: Any,
        timeoutMs: Long = PluginEngine.CALL_TIMEOUT_MS,
    ): String = engine.call(script, method, JSONArray(arguments.asList()).toString(), timeoutMs)

    /** The item as the plugin gave it. */
    private fun of(item: PlatformItem): JSONObject = JSONObject(item.raw).put("platform", info.platform)

    /** What the plugin adds to [item], with the rest of it. */
    private fun completed(more: JSONObject, item: PlatformItem): JSONObject {
        val all = of(item)
        for (key in more.keys()) if (key != "id") all.put(key, more.get(key))
        return all
    }

    companion object {
        private const val OLD_PLAYLIST = "sheet"

        /** Long playlists take many requests. */
        private const val IMPORT_TIMEOUT_MS = 90_000L

        /** Loads [script] to see what it is; [PluginException.Kind.NotLoaded] if it's no plugin. */
        suspend fun load(engine: PluginEngine, script: PluginScript): MusicPlugin =
            MusicPlugin(engine, script, PluginAnswers.info(engine.load(script)))
    }
}
