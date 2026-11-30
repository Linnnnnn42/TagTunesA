package io.github.linnnnnn42.tagtunesa.data.ai

import io.github.linnnnnn42.tagtunesa.data.AiField
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.AiTagProposal
import io.github.linnnnnn42.tagtunesa.domain.TagNameValidator
import org.json.JSONArray
import org.json.JSONObject

/** A tag as described to the AI. */
data class AiTagDescription(val name: String, val isGroup: Boolean, val parents: List<String>)

/** A song as described to the AI; [id] is its number within the request. */
data class AiSongDescription(val id: Int, val song: Song, val tags: List<String>)

/** What the new-tag suggestion is for. */
enum class AiTagPlanMode {
    /** Few or no tags yet: propose a whole tag system. */
    Setup,

    /** An established tag system: propose a few missing tags. */
    Extend,
}

/** Prompts and answer parsing for the AI tag helper. Answers are JSON objects (JSON mode). */
object AiPrompts {
    private const val SONG_LYRICS_LIMIT = 1_200
    private const val LIBRARY_LYRICS_LIMIT = 160

    private val tagListRules = """
        The user's tags come as a list. A tag may have parents (several are allowed), and a song
        carrying a tag also counts under all of the tag's ancestors. Tags marked "group": true
        only organize their sub-tags and can never be put on a song directly.
    """.trimIndent()

    fun songTagsSystem(): String = """
        You help someone organize their personal music library with their own tags.
        $tagListRules

        For every song, choose the user's tags that fit it, judging from the information given
        (title, artist, album, lyrics, cover, its current tags; some may be missing). Rules:
        - Only use tag names from the list, written exactly as listed. Never invent tags.
        - Never choose group tags.
        - Prefer the most specific fitting tag; don't also choose its ancestors.
        - Choose every tag that clearly fits, and none that is only a guess. An empty list is fine.
        - When current tags are given, include those that still fit: your list is the song's
          complete set of tags.

        Reply with json only, one entry per song id, like:
        {"songs": [{"id": 1, "tags": ["Tag A", "Tag B"]}, {"id": 2, "tags": []}]}
    """.trimIndent()

    fun newTagsSystem(mode: AiTagPlanMode, language: String): String {
        val task = when (mode) {
            AiTagPlanMode.Setup -> """
                The user is just starting out. Propose a complete, well organized tag system for
                this library, about 10 to 30 tags: for example top-level group tags such as by
                language, genre, mood or occasion, with concrete tags under them. Every song should
                end up fitting some tags. Existing tags may be placed under the new ones.
            """.trimIndent()

            AiTagPlanMode.Extend -> """
                The user already has a tag system. Suggest at most 8 new tags that would be
                genuinely useful for this library and are missing, fitting them into the existing
                tree. Don't suggest tags that mean the same as an existing one.
            """.trimIndent()
        }
        return """
            You help someone organize their personal music library with their own tags.
            $tagListRules

            $task

            Rules:
            - Names are short (under ${TagNameValidator.LENGTH_LIMIT} characters, no emoji) and in
              the language the existing tags use; if there are none, in $language.
            - Never repeat an existing tag name.
            - "parents": names of existing or other new tags to put the tag under (may be empty or
              several). "children": names of existing tags to put under the new tag, only when that
              clearly helps.
            - "group": true when the tag only organizes sub-tags and should not be put on songs.
            - "reason": one short sentence in $language saying why, e.g. which songs it fits.

            Reply with json only, like:
            {"tags": [{"name": "By mood", "group": true, "parents": [], "children": [], "reason": "..."},
                      {"name": "Calm", "group": false, "parents": ["By mood"], "children": [], "reason": "..."}]}
        """.trimIndent()
    }

    fun tagsJson(tags: List<AiTagDescription>): JSONArray = JSONArray().apply {
        tags.forEach { tag ->
            put(
                JSONObject().put("name", tag.name).apply {
                    if (tag.parents.isNotEmpty()) put("parents", JSONArray(tag.parents))
                    if (tag.isGroup) put("group", true)
                },
            )
        }
    }

    /** One song's information, limited to [fields]. Covers are sent separately as images. */
    fun songJson(song: AiSongDescription, fields: Set<AiField>, lyricsLimit: Int): JSONObject {
        val s = song.song
        return JSONObject().put("id", song.id).apply {
            if (AiField.Title in fields) put("title", s.title)
            if (AiField.Artist in fields) (s.artists ?: s.artist)?.let { put("artist", it) }
            if (AiField.Album in fields) s.album?.let { put("album", it) }
            if (AiField.Lyrics in fields) s.lyricsSearchText?.let { put("lyrics", excerpt(it, lyricsLimit)) }
            if (AiField.Tags in fields) put("tags", JSONArray(song.tags))
        }
    }

    /**
     * The user message for suggesting tags for [songs]: text, plus one image part per cover in
     * [covers] (song id -> data URL) when there are any.
     */
    fun songTagsUser(
        tags: List<AiTagDescription>,
        songs: List<AiSongDescription>,
        fields: Set<AiField>,
        covers: Map<Int, String>,
    ): Any {
        val text = JSONObject()
            .put("tags", tagsJson(tags))
            .put("songs", JSONArray().apply { songs.forEach { put(songJson(it, fields, SONG_LYRICS_LIMIT)) } })
            .toString()
        if (covers.isEmpty()) return text
        return JSONArray().apply {
            put(JSONObject().put("type", "text").put("text", text))
            covers.forEach { (id, url) ->
                put(JSONObject().put("type", "text").put("text", "Cover of song $id:"))
                put(
                    JSONObject()
                        .put("type", "image_url")
                        .put("image_url", JSONObject().put("url", url).put("detail", "low")),
                )
            }
        }
    }

    fun newTagsUser(
        tags: List<AiTagDescription>,
        songs: List<AiSongDescription>,
        fields: Set<AiField>,
        request: String,
    ): String = JSONObject()
        .put("existingTags", tagsJson(tags))
        .put("songs", JSONArray().apply { songs.forEach { put(songJson(it, fields, LIBRARY_LYRICS_LIMIT)) } })
        .apply { if (request.isNotBlank()) put("userRequest", request.trim()) }
        .toString()

    /** Song id -> chosen tag names. Entries that don't fit the format are skipped. */
    fun parseSongTags(answer: JSONObject): Map<Int, List<String>> {
        val songs = answer.optJSONArray("songs") ?: return emptyMap()
        val result = HashMap<Int, List<String>>()
        for (i in 0 until songs.length()) {
            val entry = songs.optJSONObject(i) ?: continue
            val id = entry.opt("id")?.toString()?.trim()?.toIntOrNull() ?: continue
            result[id] = strings(entry.optJSONArray("tags"))
        }
        return result
    }

    fun parseNewTags(answer: JSONObject): List<AiTagProposal> {
        val tags = answer.optJSONArray("tags") ?: return emptyList()
        return (0 until tags.length()).mapNotNull { i ->
            val entry = tags.optJSONObject(i) ?: return@mapNotNull null
            val name = entry.optString("name").trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            AiTagProposal(
                name = name,
                isGroup = entry.optBoolean("group", false),
                parents = strings(entry.optJSONArray("parents")),
                children = strings(entry.optJSONArray("children")),
                reason = entry.optString("reason"),
            )
        }
    }

    private fun strings(array: JSONArray?): List<String> =
        if (array == null) emptyList()
        else (0 until array.length()).mapNotNull { array.opt(it) as? String }.map { it.trim() }.filter { it.isNotEmpty() }

    private fun excerpt(text: String, limit: Int): String =
        if (text.length <= limit) text else text.take(limit).trimEnd() + "…"
}
