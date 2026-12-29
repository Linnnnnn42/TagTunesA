package io.github.linnnnnn42.tagtunesa.plugins

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * A plugin with the questions the app can ask it and checked answers. Pages count from 1. Everything
 * may throw a [PluginException]; a plugin without the method is [PluginException.Kind.Unsupported],
 * which [PluginInfo.methods] tells beforehand. Fine to call from any thread: the work is done on others.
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
            ask(PluginMethod.Search, { listOf(query, page, name) }) { PluginAnswers.page(it, item) }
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
        ask(PluginMethod.MusicInfo, { listOf(of(song)) }) { answer ->
            PluginAnswers.single(answer) { more ->
                // Only what's new comes; who it is never changes.
                val merged = of(song)
                for (key in more.keys()) if (key != "id" && key != "platform") merged.put(key, more.get(key))
                PluginAnswers.song(merged)
            }
        }

    suspend fun lyrics(song: PlatformSong): PlatformLyrics? =
        ask(PluginMethod.Lyrics, { listOf(of(song)) }) { PluginAnswers.lyrics(it) }

    suspend fun album(album: PlatformAlbum, page: Int = 1): PlatformSongs<PlatformAlbum> =
        ask(PluginMethod.AlbumInfo, { listOf(of(album), page) }) { answer ->
            PluginAnswers.songs(answer, "albumItem") { PluginAnswers.album(completed(it, album)) }
        }

    suspend fun playlist(playlist: PlatformPlaylist, page: Int = 1): PlatformSongs<PlatformPlaylist> =
        ask(PluginMethod.PlaylistInfo, { listOf(of(playlist), page) }) { answer ->
            PluginAnswers.songs(answer, "playlistItem", "sheetItem") { PluginAnswers.playlist(completed(it, playlist)) }
        }

    suspend fun songsOf(artist: PlatformArtist, page: Int = 1): PlatformPage<PlatformSong> =
        ask(PluginMethod.ArtistWorks, { listOf(of(artist), page, PlatformType.Song.jsName) }) {
            PluginAnswers.page(it, PluginAnswers::song)
        }

    suspend fun albumsOf(artist: PlatformArtist, page: Int = 1): PlatformPage<PlatformAlbum> =
        ask(PluginMethod.ArtistWorks, { listOf(of(artist), page, PlatformType.Album.jsName) }) {
            PluginAnswers.page(it, PluginAnswers::album)
        }

    /** The song that [link] leads to, which may be a whole shared text with a link in it. */
    suspend fun importSong(link: String): PlatformSong? =
        ask(PluginMethod.ImportSong, { listOf(link) }) { PluginAnswers.single(it, PluginAnswers::song) }

    suspend fun importPlaylist(link: String): PlatformPage<PlatformSong> =
        ask(PluginMethod.ImportPlaylist, { listOf(link) }, IMPORT_TIMEOUT_MS) { PluginAnswers.songs(it) }

    suspend fun comments(song: PlatformSong, page: Int = 1): PlatformPage<PlatformComment> =
        ask(PluginMethod.Comments, { listOf(of(song), page) }) { PluginAnswers.page(it, PluginAnswers::comment) }

    private suspend fun <T> ask(
        method: PluginMethod,
        arguments: () -> List<Any>,
        timeoutMs: Long = PluginEngine.CALL_TIMEOUT_MS,
        read: (String) -> T,
    ): T = withContext(Dispatchers.Default) {
        val answer = engine.call(script, method, JSONArray(arguments()).toString(), timeoutMs)
        reading.withLock { PluginAnswers.reading { read(answer) } }
    }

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

        /** Answers are taken apart one at a time, since a large one takes many times its size for that. */
        private val reading = Mutex()

        /** Loads [script] to see what it is; [PluginException.Kind.NotLoaded] if it's no plugin. */
        suspend fun load(engine: PluginEngine, script: PluginScript): MusicPlugin =
            withContext(Dispatchers.Default) {
                val facts = engine.load(script)
                MusicPlugin(engine, script, reading.withLock { PluginAnswers.reading { PluginAnswers.info(facts) } })
            }
    }
}
