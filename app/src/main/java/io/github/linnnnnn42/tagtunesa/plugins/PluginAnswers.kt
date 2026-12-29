package io.github.linnnnnn42.tagtunesa.plugins

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Reads what plugins answer. It is a stranger's data: every field is checked for its type, cut to a
 * length that makes sense for it and cleared of control characters; an item without what it can't
 * do without is left out, and only an answer that is something else altogether is an error.
 */
internal object PluginAnswers {
    /** Keys and values of all kinds; on Android one takes about 100 bytes besides its text. */
    private const val MAX_VALUES = 250_000

    /** Of a list no more is read. */
    const val MAX_ITEMS = 10_000
    private const val MAX_NAME = 500
    private const val MAX_TEXT = 10_000
    private const val MAX_PLATFORM = 100
    private const val MAX_URL = 2_000
    private const val MAX_LYRICS = 200_000
    private const val MAX_LINES = 3_000
    private const val MAX_PARTS = 300
    private const val MAX_RAW = 32_000
    private const val MAX_REPLIES = 100

    /**
     * Does [read], which takes an answer apart. Whatever goes wrong there that nobody thought of is
     * the answer's fault, and no reason for the app to end.
     */
    inline fun <T> reading(read: () -> T): T = try {
        read()
    } catch (e: PluginException) {
        throw e
    } catch (e: Exception) {
        throw PluginException(PluginException.Kind.BadAnswer, "The answer can't be read", e)
    } catch (e: OutOfMemoryError) {
        throw PluginException(PluginException.Kind.BadAnswer, "The answer is too large", e)
    } catch (e: StackOverflowError) {
        throw PluginException(PluginException.Kind.BadAnswer, "The answer is nested too deep", e)
    }

    fun info(json: String): PluginInfo {
        val facts = root(json) as? JSONObject ?: throw notThat("a plugin")
        val hints = facts.optJSONObject("hints")
        return PluginInfo(
            platform = facts.platform() ?: throw notThat("a plugin"),
            version = facts.name("version", 50) ?: "0.0.0",
            author = facts.name("author", 100),
            description = facts.text("description", MAX_TEXT),
            sourceUrl = facts.url("srcUrl"),
            methods = facts.optJSONArray("methods").strings()
                .mapNotNullTo(mutableSetOf()) { name -> PluginMethod.entries.find { it.jsName == name } },
            searchTypes = facts.optJSONArray("supportedSearchType")?.strings()
                ?.mapNotNullTo(mutableSetOf(), ::typeOf),
            variables = facts.optJSONArray("userVariables").objects().take(50).mapNotNull {
                val key = it.name("key", 100) ?: return@mapNotNull null
                PluginVariable(key, it.name("name", 100) ?: key, it.text("hint", MAX_NAME))
            }.distinctBy { it.key }.toList(),
            songHints = hints.hints("importMusicItem"),
            playlistHints = hints.hints("importPlaylist").ifEmpty { hints.hints("importMusicSheet") },
        )
    }

    /** Playlists were called sheets once. */
    fun typeOf(jsName: String): PlatformType? =
        if (jsName == "sheet") PlatformType.Playlist else PlatformType.entries.find { it.jsName == jsName }

    fun <T> page(json: String, item: (JSONObject) -> T?): PlatformPage<T> = page(root(json), "data", item)

    private fun <T> page(answer: Any?, list: String, item: (JSONObject) -> T?): PlatformPage<T> = when (answer) {
        // Nothing found, or only the list itself, which some plugins give
        null -> PlatformPage(emptyList(), isLast = true)
        is JSONArray -> PlatformPage(answer.objects().mapNotNull(item).toList(), isLast = true)
        is JSONObject -> PlatformPage(
            answer.optJSONArray(list).objects().mapNotNull(item).toList(),
            isLast = answer.opt("isEnd") != false,
        )

        else -> throw notThat("a list")
    }

    /** The songs of an album or playlist, with what the plugin adds [about] it under one of the names. */
    fun <T : PlatformItem> songs(json: String, vararg about: String, item: (JSONObject) -> T?): PlatformSongs<T> {
        val answer = root(json)
        return PlatformSongs(
            about = (answer as? JSONObject)?.let { all -> about.firstNotNullOfOrNull { all.optJSONObject(it) } }?.let(item),
            songs = page(answer, "musicList", ::song),
        )
    }

    /** The songs of an imported playlist; not the last page when there are as many as are read at most. */
    fun songs(json: String): PlatformPage<PlatformSong> {
        val answer = root(json)
        val list = answer as? JSONArray ?: (answer as? JSONObject)?.optJSONArray("musicList")
        return page(answer, "musicList", ::song).copy(isLast = list == null || list.length() < MAX_ITEMS)
    }

    /** One item, or null if the plugin found none. */
    fun <T> single(json: String, item: (JSONObject) -> T?): T? = when (val answer = root(json)) {
        null -> null
        is JSONObject -> item(answer)
        else -> throw notThat("an item")
    }

    fun song(json: JSONObject): PlatformSong? = json.name("title")?.let { song(json, it) }

    private fun song(json: JSONObject, title: String): PlatformSong? = PlatformSong(
        id = json.id() ?: return null,
        title = title,
        artist = json.name("artist").orEmpty(),
        album = json.name("album").orEmpty(),
        durationMs = json.number("duration")?.takeIf { it > 0 && it < 24 * 60 * 60 }?.let { (it * 1000).toLong() }?.takeIf { it > 0 },
        coverUrl = json.url("artwork"),
        alias = json.name("alias"),
        raw = json.raw(),
    )

    /** The song that [json], from wherever it is, says it is on the platform it names. It is called [title] if it has none. */
    fun songOnPlatform(json: JSONObject, title: String): SongOnPlatform? =
        SongOnPlatform(json.platform() ?: return null, song(json, json.name("title") ?: line(title).orEmpty()) ?: return null)

    fun album(json: JSONObject): PlatformAlbum? = PlatformAlbum(
        id = json.id() ?: return null,
        title = json.name("title") ?: return null,
        artist = json.name("artist").orEmpty(),
        coverUrl = json.url("artwork"),
        date = json.name("date", 50),
        description = json.text("description", MAX_TEXT),
        songCount = json.count("worksNum"),
        raw = json.raw(),
    )

    fun artist(json: JSONObject): PlatformArtist? = PlatformArtist(
        id = json.id() ?: return null,
        name = json.name("name") ?: return null,
        pictureUrl = json.url("avatar"),
        description = json.text("description", MAX_TEXT),
        songCount = json.count("worksNum"),
        raw = json.raw(),
    )

    fun playlist(json: JSONObject): PlatformPlaylist? = PlatformPlaylist(
        id = json.id() ?: return null,
        title = json.name("title") ?: return null,
        creator = json.name("artist").orEmpty(),
        coverUrl = json.url("artwork") ?: json.url("coverImg"),
        description = json.text("description", MAX_TEXT),
        songCount = json.count("worksNum"),
        raw = json.raw(),
    )

    fun item(type: PlatformType): (JSONObject) -> PlatformItem? = when (type) {
        PlatformType.Song, PlatformType.Lyrics -> ::song
        PlatformType.Album -> ::album
        PlatformType.Artist -> ::artist
        PlatformType.Playlist -> ::playlist
    }

    fun lyrics(json: String): PlatformLyrics? {
        val answer = root(json) ?: return null
        if (answer !is JSONObject) throw notThat("lyrics")
        val lyrics = PlatformLyrics(
            text = answer.text("rawLrc", MAX_LYRICS),
            translation = answer.text("translation", MAX_LYRICS),
            romanization = answer.text("romanization", MAX_LYRICS),
            lines = answer.optJSONArray("lines").objects().take(MAX_LINES).mapNotNull(::lyricLine).toList()
                .sortedBy { it.startMs },
        )
        return lyrics.takeIf { it.text != null || it.lines.isNotEmpty() }
    }

    private fun lyricLine(json: JSONObject): PlatformLyricLine? {
        val start = json.time("start") ?: return null
        return PlatformLyricLine(
            startMs = start,
            endMs = json.time("end")?.takeIf { it > start },
            text = lyricText(json.opt("original")) ?: return null,
            translation = lyricText(json.opt("translation")),
            romanization = lyricText(json.opt("romanization")),
            isBackground = json.opt("isBackground") == true,
        )
    }

    private fun lyricText(value: Any?): PlatformLyricText? {
        if (value is String) return clean(value, MAX_NAME).trim().ifEmpty { null }?.let { PlatformLyricText(it) }
        if (value !is JSONArray) return null
        val parts = value.objects().take(MAX_PARTS).toList().map { part ->
            val text = (part.opt("text") as? String)?.let { clean(it, MAX_NAME) } ?: return null
            val start = part.time("start")
            PlatformLyricText.Part(start ?: -1, part.time("end")?.takeIf { it > (start ?: 0) }, text)
        }
        val text = parts.joinToString("") { it.text }.ifBlank { return null }
        // Times that are missing or run backwards are worse than none.
        val areInOrder = parts.all { it.startMs >= 0 } && parts.zipWithNext().all { (a, b) -> a.startMs <= b.startMs }
        return PlatformLyricText(text, if (areInOrder) parts else emptyList())
    }

    fun comment(json: JSONObject): PlatformComment? = comment(json, withReplies = true)

    private fun comment(json: JSONObject, withReplies: Boolean): PlatformComment? = PlatformComment(
        user = json.name("nickName", 100).orEmpty(),
        text = (json.opt("comment") as? String)?.let { lines(withLineBreaks(it), MAX_TEXT) } ?: return null,
        pictureUrl = json.url("avatar"),
        likes = json.number("like")?.toLong()?.takeIf { it >= 0 },
        time = (json.number("createAt") ?: json.number("createdAt"))?.toLong()?.takeIf { it > 0 },
        place = json.name("location", 100),
        replies = if (withReplies) {
            json.optJSONArray("replies").objects().take(MAX_REPLIES).mapNotNull { comment(it, withReplies = false) }.toList()
        } else {
            emptyList()
        },
    )

    /** Some platforms escape line breaks twice, which leaves a backslash and a letter in the text. */
    private fun withLineBreaks(text: String): String =
        text.replace("\\r\\n", "\n").replace("\\n", "\n").replace("\\r", "\n")

    // --- JSON

    private fun notThat(what: String) = PluginException(PluginException.Kind.BadAnswer, "The answer isn't $what")

    /** The answer as an object, an array, a plain value or null. */
    private fun root(json: String): Any? {
        jsonProblem(json, MAX_VALUES)?.let { throw PluginException(PluginException.Kind.BadAnswer, "The answer $it") }
        return try {
            JSONTokener(json).nextValue().takeIf { it != JSONObject.NULL }
        } catch (e: JSONException) {
            throw PluginException(PluginException.Kind.BadAnswer, "The answer isn't JSON", e)
        }
    }

    private fun JSONArray?.objects(): Sequence<JSONObject> =
        if (this == null) emptySequence() else (0 until minOf(length(), MAX_ITEMS)).asSequence().mapNotNull(::optJSONObject)

    private fun JSONArray?.strings(): List<String> =
        if (this == null) emptyList() else (0 until minOf(length(), 100)).mapNotNull { opt(it) as? String }

    private fun JSONObject?.hints(name: String): List<String> =
        this?.optJSONArray(name).strings().take(20).mapNotNull { clean(it, MAX_NAME).trim().ifEmpty { null } }

    /** What a plugin is called, or an item says it is from: the two are compared. */
    private fun JSONObject.platform(): String? = name("platform", MAX_PLATFORM)

    private fun JSONObject.id(): String? = when (val id = opt("id")) {
        is String -> id.takeIf { it.isNotBlank() && it.length <= MAX_NAME }
        is Int, is Long -> id.toString()
        // A whole number too large for JSON's integers here
        is Number -> id.toDouble().takeIf { it.isFinite() && it % 1 == 0.0 }?.let { java.math.BigDecimal(it).toPlainString() }
        else -> null
    }

    /** Text on one line. */
    private fun JSONObject.name(key: String, max: Int = MAX_NAME): String? = when (val value = opt(key)) {
        is String -> line(value, max)
        is Number -> value.toString()
        else -> null
    }

    /** What a stranger calls something, fit to be shown on one line; null if nothing is left of it. */
    fun line(text: String, max: Int = MAX_NAME): String? = clean(text, max).replace('\n', ' ').trim().ifEmpty { null }

    private fun JSONObject.text(key: String, max: Int): String? =
        (opt(key) as? String)?.let { lines(it, max) }

    /** Text on as many lines as it has; null if nothing is left of it. */
    private fun lines(text: String, max: Int): String? = clean(text, max).trim().ifEmpty { null }

    private fun JSONObject.number(key: String): Double? = when (val value = opt(key)) {
        is Number -> value.toDouble()
        is String -> value.trim().toDoubleOrNull()
        else -> null
    }?.takeIf { it.isFinite() }

    private fun JSONObject.count(key: String): Int? =
        number(key)?.takeIf { it >= 0 && it <= Int.MAX_VALUE }?.toInt()

    private fun JSONObject.time(key: String): Long? =
        (opt(key) as? Number)?.toDouble()?.takeIf { it >= 0 && it < 24 * 60 * 60 * 1000 }?.toLong()

    private fun JSONObject.url(key: String): String? {
        val text = (opt(key) as? String)?.trim() ?: return null
        val url = if (text.startsWith("//")) "https:$text" else text
        return url.takeIf {
            it.length <= MAX_URL && it.none { char -> char <= ' ' } &&
                (it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true))
        }
    }

    /** The whole object if it's of a sensible size, or else its short fields, which have the ids. */
    private fun JSONObject.raw(max: Int = MAX_RAW): String {
        val whole = toString()
        if (whole.length <= max) return whole
        val short = JSONObject()
        for (key in keys()) {
            val value = opt(key)
            if (value is Number || value is Boolean || (value is String && value.length <= MAX_NAME)) short.put(key, value)
        }
        return short.toString().takeIf { it.length <= max } ?: JSONObject().put("id", opt("id")).toString()
    }

    /** [song] with no more than [max] characters of what the plugin gave, for keeping many. */
    fun shortened(song: PlatformSong, max: Int): PlatformSong {
        if (song.raw.length <= max) return song
        // It stays a song, however long its title was.
        return song.copy(raw = JSONObject(JSONObject(song.raw).raw(max / 2)).put("title", song.title).toString())
    }

    /** The songs in [json], an array of what [PlatformItem.raw] had. */
    fun kept(json: String): List<PlatformSong> = try {
        JSONArray(json).objects().mapNotNull(::song).toList()
    } catch (_: JSONException) {
        emptyList()
    }

    /** The song in [raw], which is called [title] if that doesn't say; null if it can't be read. */
    fun kept(raw: String, title: String): PlatformSong? = try {
        JSONObject(raw).let { song(it, it.name("title") ?: title) }
    } catch (_: JSONException) {
        null
    }

    /**
     * The short texts and the whole numbers right in the object [raw], by their names. Numbers that are too large
     * to be exact are left out.
     */
    fun plainFields(raw: String): Map<String, String> = try {
        val json = JSONObject(raw)
        json.keys().asSequence().mapNotNull { key ->
            when (val value = json.opt(key)) {
                is String -> value.takeIf { it.length <= MAX_NAME }
                is Int, is Long -> value.toString()
                else -> null
            }?.let { key to it }
        }.toMap()
    } catch (_: JSONException) {
        emptyMap()
    }

    /** Without control characters and marks that turn the direction of the text after them. */
    private fun clean(text: String, max: Int): String {
        val cut = if (text.length <= max) text else text.take(if (text[max - 1].isHighSurrogate()) max - 1 else max)
        return cut.replace("\r\n", "\n").replace('\r', '\n').filterNot {
            (it < ' ' && it != '\n' && it != '\t') || it == '\u007f' || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069'
        }
    }
}
