package io.github.linnnnnn42.tagtunesa.data.backup

import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import android.util.MalformedJsonException
import io.github.linnnnnn42.tagtunesa.data.ARTIST_ROW_NAME
import io.github.linnnnnn42.tagtunesa.data.match.MatchLimits
import io.github.linnnnnn42.tagtunesa.data.playlist.PlaylistLimits
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.ImportedState
import io.github.linnnnnn42.tagtunesa.domain.SongTraits
import io.github.linnnnnn42.tagtunesa.domain.StoragePath
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.plugins.PageFormat
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.EOFException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** What reading a file as a backup gave: the backup, or why it isn't one that can be restored. */
sealed interface BackupReadResult {
    data class Read(val data: BackupData) : BackupReadResult

    /** Not JSON, or that of another app. */
    data object NotBackup : BackupReadResult

    /** A backup, but cut short or changed so that it doesn't hold together. */
    data object Damaged : BackupReadResult

    /** Written by a later version of the app, in a format this one doesn't know. */
    data object Newer : BackupReadResult

    /** All that is in it is what the app has no use for any more, see [BackupFile]. */
    data object Outdated : BackupReadResult
}

/**
 * The backup as a JSON file, a line for each song, tag and preset:
 *
 * ```
 * {"format": "tagtunes-backup", "version": 1, "createdAt": 1766800000000,
 *  "songs": [{"id": 1, "path": "Music/Rain.mp3", "size": 5242880, "title": "Rain", "artist": "A", "album": "B", "duration": 215000},
 *            {"id": 2, "card": "1234-ABCD", "path": "Music/Sea.flac", …}],
 *  "tags": [{"name": "Calm", "createdAt": 1700000000000, "group": false, "parents": ["Mood"], "songs": [1, 2]}],
 *  "appTags": [{"appTag": "hidden_from_tagi", "songs": [2]}],
 *  "artists": [{"name": "A", "names": ["A.", "The A"]}],
 *  "presets": [{"name": "Evening", "createdAt": …, "pinned": true, "cover": 1,
 *               "rule": [{"tag": "Calm", "state": "include"}, {"appTag": "untagged", "state": "exclude"}, {"artist": "A", "state": "require"}]}],
 *  "plays": [{"song": 1, "records": [[startedAt, listenedMs, durationMs, 1 if it counts as a play], …]}],
 *  "matches": [{"song": 1, "platform": "Somewhere", "id": "123", "title": "Rain", "artist": "A", "album": "B",
 *               "duration": 215000, "createdAt": 1766700000000, "item": "{…}"}],
 *  "playlists": [{"link": "https://…", "platform": "Somewhere", "tag": "Calm", "songCount": 30, "createdAt": 1766700000000,
 *                 "songs": [["123", 1, "placed"], ["456", null, "rejected"], …]}],
 *  "settings": {…},
 *  "plugins": [{"platform": "Somewhere", "version": "1.0.0", "enabled": true, "links": ["https://…"], "code": "…"}],
 *  "pluginSources": [{"name": "Mine", "url": "https://…"}],
 *  "pluginAliases": [{"name": "Some Where", "platform": "Somewhere"}],
 *  "songPages": [{"platform": "Somewhere", "link": "https://…/{id}", "field": "id"}]}
 * ```
 *
 * A section that was left out has no key; "appTags" goes with "tags", and is only there when songs
 * have such a tag, and "pluginSources", "pluginAliases" and "songPages" go with "plugins". The "item" of a match is the
 * plugin's own object as text, since it is given back as it is. The "songs" of a playlist are ids on its platform,
 * each with the song it is and what became of the tag. Keys that aren't known are skipped, so that
 * something can be added without a new version; that is for changes an older app would get wrong. A
 * backup of nothing but [LATER] sections is one: an app from before them ([FIRST_VERSION]) would find
 * nothing in it and call it damaged, when it only needs an update. So is one with an artist in a preset's
 * rule ([ARTISTS_VERSION]), which an app from before that would call damaged as well. And so is one with
 * "artists" who have several names ([NAMES_VERSION]): an older app would skip those, and a preset with
 * such an artist would get the songs of one name alone. All others stay with the version that older apps read.
 *
 * Files from while the user could write comments may have "comments", which are skipped as well.
 */
object BackupFile {
    const val FORMAT = "tagtunes-backup"
    private const val FIRST_VERSION = 1
    private const val LATER_VERSION = 2
    private const val ARTISTS_VERSION = 3
    private const val NAMES_VERSION = 4

    /** The newest one this app reads. */
    const val VERSION = NAMES_VERSION

    /** What the first version didn't have. */
    private val LATER = setOf(BackupSection.Matches, BackupSection.Playlists, BackupSection.Plugins)

    /** Deeper than anything in the settings. */
    private const val MAX_DEPTH = 32

    fun write(data: BackupData, out: OutputStream) {
        val writer = JsonWriter(out.bufferedWriter())
        writer.setIndent(INDENT)
        writer.beginObject()
        writer.name("format").value(FORMAT)
        // Without any artist in it, that section is nothing an older app would miss.
        val others = data.sections - BackupSection.Artists
        val version = when {
            data.artists != null && (data.artists.isNotEmpty() || others.isEmpty()) -> NAMES_VERSION
            data.presets.orEmpty().any { preset -> preset.rule.any { it.artist != null } } -> ARTISTS_VERSION
            LATER.containsAll(others) -> LATER_VERSION
            else -> FIRST_VERSION
        }
        writer.name("version").value(version)
        writer.name("createdAt").value(data.createdAt)
        writer.lines("songs", data.songs) { song ->
            val place = StoragePath.of(song.path)
            name("id").value(song.id)
            place.card?.let { name("card").value(it) }
            name("path").value(place.path)
            name("size").value(song.size)
            name("title").value(song.title)
            song.artist?.let { name("artist").value(it) }
            song.album?.let { name("album").value(it) }
            name("duration").value(song.durationMs)
        }
        data.tags?.let { tags ->
            writer.lines("tags", tags) { tag ->
                name("name").value(tag.name)
                name("createdAt").value(tag.createdAt)
                name("group").value(tag.isGroup)
                name("parents").array(tag.parents) { value(it) }
                name("songs").array(tag.songs) { value(it) }
            }
            if (data.appTags.isNotEmpty()) {
                writer.lines("appTags", data.appTags) { tag ->
                    name("appTag").value(tag.appKey)
                    name("songs").array(tag.songs) { value(it) }
                }
            }
        }
        data.artists?.let { artists ->
            writer.lines("artists", artists) { artist ->
                name("name").value(artist.name)
                name("names").array(artist.names) { value(it) }
            }
        }
        data.presets?.let { presets ->
            writer.lines("presets", presets) { preset ->
                name("name").value(preset.name)
                name("createdAt").value(preset.createdAt)
                name("pinned").value(preset.pinned)
                preset.cover?.let { name("cover").value(it) }
                name("rule").array(preset.rule) { rule ->
                    beginObject()
                    rule.name?.let { name("tag").value(it) }
                    rule.appKey?.let { name("appTag").value(it) }
                    rule.artist?.let { name("artist").value(it) }
                    name("state").value(STATES.getValue(rule.state))
                    endObject()
                }
            }
        }
        data.plays?.let { plays ->
            writer.lines("plays", plays.groupBy { it.song }.entries) { (song, records) ->
                name("song").value(song)
                name("records").array(records) {
                    beginArray()
                    value(it.startedAt).value(it.listenedMs).value(it.durationMs).value(if (it.counted) 1 else 0)
                    endArray()
                }
            }
        }
        data.matches?.let { matches ->
            writer.lines("matches", matches) { match ->
                name("song").value(match.song)
                name("platform").value(match.platform)
                name("id").value(match.itemId)
                name("title").value(match.title)
                name("artist").value(match.artist)
                name("album").value(match.album)
                match.durationMs?.let { name("duration").value(it) }
                name("createdAt").value(match.createdAt)
                name("item").value(match.raw.text)
            }
        }
        data.playlists?.let { playlists ->
            writer.lines("playlists", playlists) { playlist ->
                name("link").value(playlist.link)
                name("platform").value(playlist.platform)
                name("tag").value(playlist.tag)
                name("songCount").value(playlist.songCount)
                name("createdAt").value(playlist.createdAt)
                name("songs").array(playlist.songs) {
                    beginArray()
                    value(it.itemId)
                    if (it.song == null) nullValue() else value(it.song)
                    value(IMPORTED_STATES.getValue(it.state))
                    endArray()
                }
            }
        }
        data.settings?.let { writer.name("settings").tree(it) }
        data.plugins?.let { (plugins, sources, aliases, pages) ->
            writer.lines("plugins", plugins) { plugin ->
                name("platform").value(plugin.platform)
                name("version").value(plugin.version)
                name("enabled").value(plugin.isEnabled)
                name("links").array(plugin.links) { value(it) }
                name("code").value(plugin.code)
            }
            writer.lines("pluginSources", sources) { source ->
                name("name").value(source.name)
                name("url").value(source.url)
            }
            writer.lines("pluginAliases", aliases.entries) { (name, platform) ->
                name("name").value(name)
                name("platform").value(platform)
            }
            writer.lines("songPages", pages.entries) { (platform, page) ->
                name("platform").value(platform)
                name("link").value(page.link)
                name("field").value(page.field)
            }
        }
        writer.endObject()
        writer.flush()
    }

    /** Reads and checks all of it. Throws an `IOException` when the file itself can't be read. */
    fun read(input: InputStream): BackupReadResult {
        // Text that isn't UTF-8 is an error, or names would come out garbled.
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val reading = Reading(JsonReader(InputStreamReader(input, decoder)))
        return try {
            reading.file()
        } catch (_: MalformedJsonException) {
            reading.failed()
        } catch (_: EOFException) {
            reading.failed()
        } catch (_: CharacterCodingException) {
            reading.failed()
        } catch (_: IllegalStateException) {
            // Something else than expected, such as a text for a list.
            reading.failed()
        } catch (_: IllegalArgumentException) {
            // Not a number where there should be one, or a check that failed.
            reading.failed()
        } catch (_: JSONException) {
            // A number among the settings that JSON doesn't have.
            reading.failed()
        }
    }

    private class Reading(private val json: JsonReader) {
        private var isBackup = false

        /** What the file is when it can't be read any further. */
        fun failed(): BackupReadResult = if (isBackup) BackupReadResult.Damaged else BackupReadResult.NotBackup

        fun file(): BackupReadResult {
            var version = 0
            var createdAt = 0L
            var songs = emptyList<SongTraits>()
            var tags: List<BackupTag>? = null
            var appTags = emptyList<BackupAppTag>()
            var artists: List<BackupArtist>? = null
            var presets: List<BackupPreset>? = null
            var plays: List<BackupPlay>? = null
            var hadComments = false
            var settings: JSONObject? = null
            var plugins: List<BackupPlugin>? = null
            var pluginSources = emptyList<BackupPluginSource>()
            var pluginAliases = emptyList<Pair<String, String>>()
            var songPages = emptyList<Pair<String, PageFormat>>()
            var matches: List<BackupMatch>? = null
            var playlists: List<BackupPlaylist>? = null
            json.beginObject()
            while (json.hasNext()) {
                when (json.nextName()) {
                    "format" -> {
                        if (json.nextString() != FORMAT) return BackupReadResult.NotBackup
                        isBackup = true
                    }
                    "version" -> {
                        version = json.nextInt()
                        if (isBackup && version > VERSION) return BackupReadResult.Newer
                    }
                    "createdAt" -> createdAt = json.nextLong()
                    "songs" -> songs = list(::song)
                    "tags" -> tags = list(::tag)
                    "appTags" -> appTags = list(::appTag)
                    "artists" -> artists = list(::artist)
                    "presets" -> presets = list(::preset)
                    "plays" -> plays = list(::plays).flatten()
                    "comments" -> {
                        hadComments = true
                        json.skipValue()
                    }
                    "settings" -> settings = json.tree(0) as? JSONObject ?: return failed()
                    "plugins" -> plugins = list(::plugin)
                    "pluginSources" -> pluginSources = list(::pluginSource)
                    "pluginAliases" -> pluginAliases = list(::pluginAlias)
                    "songPages" -> songPages = list(::songPage).filterNotNull()
                    "matches" -> matches = list(::match)
                    "playlists" -> playlists = list(::playlist)
                    else -> json.skipValue()
                }
            }
            json.endObject()
            require(json.peek() == JsonToken.END_DOCUMENT)
            if (!isBackup) return BackupReadResult.NotBackup
            if (version > VERSION) return BackupReadResult.Newer
            require(version >= 1)
            val data = BackupData(
                createdAt, songs, tags, appTags, presets, plays, matches, playlists, settings,
                plugins?.let { BackupPlugins(it, pluginSources, pluginAliases.toMap(), songPages.toMap()) }, artists,
            )
            if (hadComments && data.sections.isEmpty()) return BackupReadResult.Outdated
            return BackupReadResult.Read(data.also(::check))
        }

        /** Whether it holds together: nothing refers to what isn't there. */
        private fun check(data: BackupData) {
            require(data.sections.isNotEmpty())
            val songs = data.songs.mapTo(HashSet()) { it.id }
            require(songs.size == data.songs.size)
            data.tags?.let { tags ->
                val names = tags.mapTo(sortedSetOf(String.CASE_INSENSITIVE_ORDER)) { it.name }
                tags.forEach { tag ->
                    require(tag.name.isNotEmpty() && AppTag.entries.none { AppTag.storedName(it).equals(tag.name, ignoreCase = true) })
                    require(!tag.name.startsWith(ARTIST_ROW_NAME, ignoreCase = true))
                    require(names.containsAll(tag.parents) && songs.containsAll(tag.songs))
                }
            }
            data.appTags.forEach { require(songs.containsAll(it.songs)) }
            data.presets?.forEach { preset ->
                require(preset.name.isNotEmpty() && (preset.cover == null || preset.cover in songs))
            }
            data.plays?.forEach { play ->
                require(play.song in songs && play.startedAt > 0 && play.listenedMs >= 0 && play.durationMs >= 0)
            }
            data.matches?.forEach { match ->
                require(match.song in songs && match.createdAt > 0)
            }
            data.playlists?.let { playlists ->
                require(playlists.distinctBy { it.link }.size == playlists.size)
                playlists.forEach { playlist ->
                    require(PlaylistLimits.areKept(playlist.link, playlist.platform, playlist.tag, playlist.songs.map { it.itemId }))
                    require(playlist.songCount >= 0 && playlist.createdAt > 0)
                    require(playlist.songs.all { it.song == null || it.song in songs })
                }
            }
        }

        private fun song(): SongTraits {
            var id: Long? = null
            var card: String? = null
            var path = ""
            var size = 0L
            var title = ""
            var artist: String? = null
            var album: String? = null
            var duration = 0L
            fields { name ->
                when (name) {
                    "id" -> id = json.nextLong()
                    "card" -> card = json.nextString()
                    "path" -> path = json.nextString()
                    "size" -> size = json.nextLong()
                    "title" -> title = json.nextString()
                    "artist" -> artist = json.nextString()
                    "album" -> album = json.nextString()
                    "duration" -> duration = json.nextLong()
                    else -> json.skipValue()
                }
            }
            // One whose path isn't known has none on this phone either.
            val absolute = if (path.isEmpty()) "" else StoragePath(card, path).absolute()
            return SongTraits(requireNotNull(id), absolute, size, title, artist, duration, album)
        }

        private fun tag(): BackupTag {
            var name = ""
            var createdAt = 0L
            var isGroup = false
            var parents = emptyList<String>()
            var songs = emptyList<Long>()
            fields { field ->
                when (field) {
                    "name" -> name = json.nextString().trim()
                    "createdAt" -> createdAt = json.nextLong()
                    "group" -> isGroup = json.nextBoolean()
                    "parents" -> parents = list { json.nextString().trim() }
                    "songs" -> songs = list { json.nextLong() }
                    else -> json.skipValue()
                }
            }
            return BackupTag(name, isGroup, createdAt, parents, songs)
        }

        private fun appTag(): BackupAppTag {
            var appKey: String? = null
            var songs = emptyList<Long>()
            fields { field ->
                when (field) {
                    "appTag" -> appKey = json.nextString()
                    "songs" -> songs = list { json.nextLong() }
                    else -> json.skipValue()
                }
            }
            return BackupAppTag(requireNotNull(appKey), songs)
        }

        private fun artist(): BackupArtist {
            var name = ""
            var names = emptyList<String>()
            fields { field ->
                when (field) {
                    "name" -> name = json.nextString().trim()
                    "names" -> names = list { json.nextString().trim() }
                    else -> json.skipValue()
                }
            }
            require(name.isNotEmpty() && names.none { it.isEmpty() })
            return BackupArtist(name, names)
        }

        private fun preset(): BackupPreset {
            var name = ""
            var createdAt = 0L
            var pinned = false
            var cover: Long? = null
            var rule = emptyList<BackupRule>()
            fields { field ->
                when (field) {
                    "name" -> name = json.nextString().trim()
                    "createdAt" -> createdAt = json.nextLong()
                    "pinned" -> pinned = json.nextBoolean()
                    "cover" -> cover = json.nextLong()
                    "rule" -> rule = list(::rule)
                    else -> json.skipValue()
                }
            }
            return BackupPreset(name, createdAt, pinned, cover, rule)
        }

        private fun rule(): BackupRule {
            var name: String? = null
            var appKey: String? = null
            var artist: String? = null
            var state: TagFilterState? = null
            fields { field ->
                when (field) {
                    "tag" -> name = json.nextString().trim()
                    "appTag" -> appKey = json.nextString()
                    "artist" -> artist = json.nextString().trim()
                    "state" -> {
                        val text = json.nextString()
                        state = STATES.entries.firstOrNull { it.value == text }?.key
                    }
                    else -> json.skipValue()
                }
            }
            require(listOfNotNull(name, appKey, artist).size == 1 && artist?.isEmpty() != true)
            return BackupRule(name, appKey, requireNotNull(state), artist)
        }

        private fun plays(): List<BackupPlay> {
            var song: Long? = null
            var records = emptyList<LongArray>()
            fields { field ->
                when (field) {
                    "song" -> song = json.nextLong()
                    "records" -> records = list {
                        json.beginArray()
                        val record = LongArray(4) { json.nextLong() }
                        while (json.hasNext()) json.skipValue()
                        json.endArray()
                        record
                    }
                    else -> json.skipValue()
                }
            }
            val id = requireNotNull(song)
            return records.map { (startedAt, listenedMs, durationMs, counted) ->
                BackupPlay(id, startedAt, listenedMs, durationMs, counted != 0L)
            }
        }

        private fun match(): BackupMatch {
            var song: Long? = null
            var platform = ""
            var itemId = ""
            var title = ""
            var artist = ""
            var album = ""
            var duration: Long? = null
            var createdAt = 0L
            var raw = ""
            fields { field ->
                when (field) {
                    "song" -> song = json.nextLong()
                    "platform" -> platform = json.nextString()
                    "id" -> itemId = json.nextString()
                    "title" -> title = json.nextString()
                    "artist" -> artist = json.nextString()
                    "album" -> album = json.nextString()
                    "duration" -> duration = json.nextLong()
                    "createdAt" -> createdAt = json.nextLong()
                    "item" -> raw = json.nextString()
                    else -> json.skipValue()
                }
            }
            require(MatchLimits.areKept(platform, itemId, title, artist, album, duration, raw))
            return BackupMatch(requireNotNull(song), platform, itemId, title, artist, album, duration, createdAt, PackedText.of(raw))
        }

        private fun playlist(): BackupPlaylist {
            var link = ""
            var platform = ""
            var tag = ""
            var songCount = 0
            var createdAt = 0L
            var songs = emptyList<BackupPlaylistSong>()
            fields { field ->
                when (field) {
                    "link" -> link = json.nextString()
                    "platform" -> platform = json.nextString()
                    "tag" -> tag = json.nextString()
                    "songCount" -> songCount = json.nextInt()
                    "createdAt" -> createdAt = json.nextLong()
                    "songs" -> songs = list(::playlistSong).filterNotNull()
                    else -> json.skipValue()
                }
            }
            return BackupPlaylist(link, platform, tag, songCount, createdAt, songs)
        }

        /** Null for one with a state of a later version. */
        private fun playlistSong(): BackupPlaylistSong? {
            json.beginArray()
            val itemId = json.nextString()
            val song = if (json.peek() == JsonToken.NULL) null.also { json.nextNull() } else json.nextLong()
            val text = json.nextString()
            while (json.hasNext()) json.skipValue()
            json.endArray()
            return IMPORTED_STATES.entries.firstOrNull { it.value == text }?.let { BackupPlaylistSong(itemId, song, it.key) }
        }

        private fun pluginAlias(): Pair<String, String> {
            var name = ""
            var platform = ""
            fields { field ->
                when (field) {
                    "name" -> name = json.nextString()
                    "platform" -> platform = json.nextString()
                    else -> json.skipValue()
                }
            }
            require(name.isNotEmpty() && platform.isNotEmpty())
            return name to platform
        }

        /** Null for one that may not be used: the user can show the app the link again, so it's no reason to refuse the file. */
        private fun songPage(): Pair<String, PageFormat>? {
            var platform = ""
            var link = ""
            var key = ""
            fields { field ->
                when (field) {
                    "platform" -> platform = json.nextString()
                    "link" -> link = json.nextString()
                    "field" -> key = json.nextString()
                    else -> json.skipValue()
                }
            }
            return PageFormat.of(link, key)?.let { platform to it }
        }

        private fun plugin(): BackupPlugin {
            var platform = ""
            var version = ""
            var isEnabled = true
            var links = emptyList<String>()
            var code = ""
            fields { field ->
                when (field) {
                    "platform" -> platform = json.nextString()
                    "version" -> version = json.nextString()
                    "enabled" -> isEnabled = json.nextBoolean()
                    "links" -> links = list { json.nextString() }
                    "code" -> code = json.nextString()
                    else -> json.skipValue()
                }
            }
            require(platform.isNotEmpty() && code.isNotEmpty())
            return BackupPlugin(platform, version, isEnabled, links, code)
        }

        private fun pluginSource(): BackupPluginSource {
            var name = ""
            var url = ""
            fields { field ->
                when (field) {
                    "name" -> name = json.nextString()
                    "url" -> url = json.nextString()
                    else -> json.skipValue()
                }
            }
            require(url.isNotEmpty())
            return BackupPluginSource(name, url)
        }

        private inline fun fields(read: (String) -> Unit) {
            json.beginObject()
            while (json.hasNext()) read(json.nextName())
            json.endObject()
        }

        private inline fun <T> list(read: () -> T): List<T> {
            val items = ArrayList<T>()
            json.beginArray()
            while (json.hasNext()) items += read()
            json.endArray()
            return items
        }
    }

    private val IMPORTED_STATES = mapOf(
        ImportedState.Open to "open",
        ImportedState.Placed to "placed",
        ImportedState.Own to "own",
        ImportedState.TakenOff to "takenOff",
        ImportedState.Rejected to "rejected",
    )

    private val STATES = mapOf(
        TagFilterState.Include to "include",
        TagFilterState.Exclude to "exclude",
        TagFilterState.Require to "require",
    )

    private const val INDENT = " "

    /** An array under [name] with a line for each of [items], an object with what [write] puts in it. */
    private inline fun <T> JsonWriter.lines(name: String, items: Collection<T>, write: JsonWriter.(T) -> Unit) {
        name(name)
        beginArray()
        items.forEach { item ->
            beginObject()
            setIndent("")
            write(item)
            endObject()
            setIndent(INDENT)
        }
        endArray()
    }

    private inline fun <T> JsonWriter.array(items: Collection<T>, write: JsonWriter.(T) -> Unit) {
        beginArray()
        items.forEach { write(it) }
        endArray()
    }

    private fun JsonWriter.tree(value: Any?) {
        when (value) {
            is JSONObject -> {
                beginObject()
                value.keys().asSequence().sorted().forEach { key ->
                    name(key)
                    tree(value.get(key))
                }
                endObject()
            }
            is JSONArray -> array(List(value.length()) { value.get(it) }) { tree(it) }
            is Boolean -> value(value)
            is Number -> value(value)
            is String -> value(value)
            else -> nullValue()
        }
    }

    /** The next value as a [JSONObject], a [JSONArray], a text, a number, a boolean or [JSONObject.NULL]. */
    private fun JsonReader.tree(depth: Int): Any {
        require(depth <= MAX_DEPTH)
        return when (peek()) {
            JsonToken.BEGIN_OBJECT -> JSONObject().also { json ->
                beginObject()
                while (hasNext()) json.put(nextName(), tree(depth + 1))
                endObject()
            }
            JsonToken.BEGIN_ARRAY -> JSONArray().also { json ->
                beginArray()
                while (hasNext()) json.put(tree(depth + 1))
                endArray()
            }
            JsonToken.BOOLEAN -> nextBoolean()
            // A list would take one that is too large for a number, and couldn't be written any more.
            JsonToken.NUMBER -> nextString().let { text -> text.toLongOrNull() ?: text.toDouble().also { require(it.isFinite()) } }
            JsonToken.NULL -> {
                nextNull()
                JSONObject.NULL
            }
            else -> nextString()
        }
    }
}
