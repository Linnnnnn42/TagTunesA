package io.github.linnnnnn42.tagtunesa.data.ai

import io.github.linnnnnn42.tagtunesa.data.AiField
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.DropReason
import io.github.linnnnnn42.tagtunesa.domain.LibraryOp
import io.github.linnnnnn42.tagtunesa.domain.LibraryPlan
import io.github.linnnnnn42.tagtunesa.domain.PlanIssue
import io.github.linnnnnn42.tagtunesa.domain.TagNameValidator
import org.json.JSONArray
import org.json.JSONObject

/** A tag as described to the AI; [songCount] is how many songs carry it directly. */
data class AiTagDescription(val name: String, val isGroup: Boolean, val parents: List<String>, val songCount: Int? = null)

/** A song as described to the AI; [id] is its number within the request. */
data class AiSongDescription(val id: Int, val song: Song, val tags: List<String>)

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

    fun libraryEditSystem(language: String): String = """
        You help someone organize their personal music library with their own tags.
        $tagListRules
        Each tag's "songs" is how many songs carry it directly.

        The user says how they want their tag library changed, or leaves it to you. Propose
        operations on the library. They are applied in order, and each one sees the result of
        the ones before it (a tag created or renamed earlier is referred to by its new name):
        - {"op": "create", "name": "...", "group": false, "parents": [...], "children": [...]}
          A new tag under "parents" (existing or earlier new tags; may be empty). "children":
          existing tags to put under it. "group": true for a tag that only organizes sub-tags.
        - {"op": "rename", "tag": "...", "to": "..."}
        - {"op": "delete", "tag": "..."} Songs lose the tag; its sub-tags stay.
        - {"op": "merge", "tags": [...], "into": "..."} The tags become one: their songs and
          sub-tags go to "into", an existing tag (it may be one of "tags") or a new name. Only
          for tags that mean the same or nearly the same.
        - {"op": "move", "tag": "...", "add_parents": [...], "remove_parents": [...]} Puts the
          tag under other tags or takes it out from under them.
        Every operation has "reason": one short sentence in $language saying why.

        Rules:
        - Do what the user asks, and only that. Without a request, suggest the changes that help
          most: missing tags, duplicates, a clearer tree, tags hardly anyone uses. Keep what works.
        - With few or no tags, build a complete tag system: about 10 to 30 tags, groups such as
          by language, genre, mood or occasion with concrete tags under them.
        - Refer to tags by their exact names. New names are short (under
          ${TagNameValidator.LENGTH_LIMIT} characters, no emoji) and in the language the existing
          tags use; if there are none, in $language.
        - To move a tag into a new group, create the group without "children", then move the
          tag with "add_parents" and "remove_parents" in one operation. Use "children" of create
          only when the tags should also stay where they are.
        - Change each tag's place at most once, and never propose operations that undo or
          contradict each other. To give a tag a better name, rename it; don't create a new tag
          to replace it.
        - At most 30 operations. An empty list is fine when nothing should change.
        - When "previousProposal" and "feedback" are given, revise the proposal as the feedback
          says and reply with the complete new list. "resultOfPreviousProposal" shows the tags as
          they would be after it, and "problems" what went wrong; fix those too.
        - When "yourProposal", "result" and "problems" are given, you are checking your own
          proposal: "result" is the library after applying it, "problems" lists operations that
          could not be applied and odd outcomes. Reply with the complete corrected list, keeping
          what was right; leave a problem as it is only when it is really what the user wants.

        Reply with json only, like:
        {"operations": [{"op": "create", "name": "By mood", "group": true, "parents": [], "children": [], "reason": "..."},
                        {"op": "merge", "tags": ["Rock", "Rock music"], "into": "Rock", "reason": "..."}]}
    """.trimIndent()

    fun tagsJson(tags: List<AiTagDescription>, withCounts: Boolean = false): JSONArray = JSONArray().apply {
        tags.forEach { tag ->
            put(
                JSONObject().put("name", tag.name).apply {
                    if (tag.parents.isNotEmpty()) put("parents", JSONArray(tag.parents))
                    if (tag.isGroup) put("group", true)
                    if (withCounts && tag.songCount != null) put("songs", tag.songCount)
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

    /**
     * The user message for editing the library. [previous] and [feedback] ask for a revision of
     * an earlier answer.
     */
    fun libraryEditUser(
        tags: List<AiTagDescription>,
        songs: List<AiSongDescription>,
        fields: Set<AiField>,
        request: String,
        previous: List<LibraryOp>? = null,
        feedback: String? = null,
        previousPlan: LibraryPlan? = null,
    ): String = JSONObject()
        .put("existingTags", tagsJson(tags, withCounts = true))
        .put("songs", JSONArray().apply { songs.forEach { put(songJson(it, fields, LIBRARY_LYRICS_LIMIT)) } })
        .apply {
            if (request.isNotBlank()) put("userRequest", request.trim())
            if (previous != null) put("previousProposal", opsJson(previous))
            if (previous != null && previousPlan != null) {
                put("resultOfPreviousProposal", resultJson(previousPlan))
                put("problems", JSONArray(problems(previous, previousPlan)))
            }
            if (!feedback.isNullOrBlank()) put("feedback", feedback.trim())
        }
        .toString()

    /**
     * The user message for checking a proposal: the library before, the proposal, the library
     * after it ([plan]) and what looks wrong. No songs, to keep it small.
     */
    fun libraryCheckUser(
        tags: List<AiTagDescription>,
        request: String,
        ops: List<LibraryOp>,
        plan: LibraryPlan,
    ): String = JSONObject()
        .put("existingTags", tagsJson(tags, withCounts = true))
        .apply { if (request.isNotBlank()) put("userRequest", request.trim()) }
        .put("yourProposal", opsJson(ops))
        .put("result", resultJson(plan))
        .put("problems", JSONArray(problems(ops, plan)))
        .toString()

    /** The tags after a plan, in the same shape as the existing tags. */
    fun resultJson(plan: LibraryPlan): JSONArray {
        val after = plan.after
        return tagsJson(
            after.graph.preorder().mapNotNull { id ->
                val tag = after.tags[id] ?: return@mapNotNull null
                AiTagDescription(tag.name, tag.isGroup, after.graph.parents(id).mapNotNull { after.tags[it]?.name }, tag.songCount)
            },
            withCounts = true,
        )
    }

    /** What went wrong with [plan], in words for the AI. Operations are numbered from 1. */
    fun problems(ops: List<LibraryOp>, plan: LibraryPlan): List<String> = buildList {
        plan.dropped.forEach { d ->
            val op = opsJson(listOf(ops[d.opIndex])).getJSONObject(0).apply { remove("reason") }
            val why = when (d.reason) {
                DropReason.UnknownTag -> "it names a tag that doesn't exist at that point: ${d.detail}"
                DropReason.BadName -> "the name \"${d.detail}\" is taken or not allowed"
                DropReason.MixedKinds -> "it merges group tags with plain tags"
                DropReason.NoEffect -> "it changes nothing"
            }
            add("Operation ${d.opIndex + 1} $op was not applied: $why.")
        }
        plan.issues.forEach { issue ->
            add(
                when (issue) {
                    is PlanIssue.Stranded ->
                        "\"${issue.tag}\" loses all its parents (${issue.formerParents.joinToString()}) and ends up at the top level."
                    is PlanIssue.EmptyGroup -> "The group \"${issue.tag}\" ends up holding nothing."
                    is PlanIssue.Redundant ->
                        "\"${issue.tag}\" is under both \"${issue.parent}\" and \"${issue.ancestor}\", which is above it already."
                },
            )
        }
    }

    fun opsJson(ops: List<LibraryOp>): JSONArray = JSONArray().apply {
        ops.forEach { op ->
            put(
                when (op) {
                    is LibraryOp.Create -> JSONObject().put("op", "create").put("name", op.name).put("group", op.isGroup)
                        .put("parents", JSONArray(op.parents)).put("children", JSONArray(op.children))
                    is LibraryOp.Rename -> JSONObject().put("op", "rename").put("tag", op.tag).put("to", op.to)
                    is LibraryOp.Delete -> JSONObject().put("op", "delete").put("tag", op.tag)
                    is LibraryOp.Merge -> JSONObject().put("op", "merge").put("tags", JSONArray(op.tags)).put("into", op.into)
                    is LibraryOp.Move -> JSONObject().put("op", "move").put("tag", op.tag)
                        .put("add_parents", JSONArray(op.addParents)).put("remove_parents", JSONArray(op.removeParents))
                }.put("reason", op.reason),
            )
        }
    }

    /** The operations of an answer; entries that don't fit the format are skipped. */
    fun parseLibraryOps(answer: JSONObject): List<LibraryOp> {
        val ops = answer.optJSONArray("operations") ?: return emptyList()
        return (0 until ops.length()).mapNotNull { i ->
            val e = ops.optJSONObject(i) ?: return@mapNotNull null
            val reason = e.optString("reason").trim()
            fun text(key: String) = e.optString(key).trim().takeIf { it.isNotEmpty() }
            when (e.optString("op").trim().lowercase()) {
                "create" -> text("name")?.let {
                    LibraryOp.Create(it, e.optBoolean("group", false), strings(e.optJSONArray("parents")), strings(e.optJSONArray("children")), reason)
                }
                "rename" -> {
                    val tag = text("tag")
                    val to = text("to")
                    if (tag != null && to != null) LibraryOp.Rename(tag, to, reason) else null
                }
                "delete" -> text("tag")?.let { LibraryOp.Delete(it, reason) }
                "merge" -> {
                    val tags = strings(e.optJSONArray("tags"))
                    text("into")?.takeIf { tags.isNotEmpty() }?.let { LibraryOp.Merge(tags, it, reason) }
                }
                "move" -> text("tag")?.let {
                    LibraryOp.Move(it, strings(e.optJSONArray("add_parents")), strings(e.optJSONArray("remove_parents")), reason)
                }
                else -> null
            }
        }
    }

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

    private fun strings(array: JSONArray?): List<String> =
        if (array == null) emptyList()
        else (0 until array.length()).mapNotNull { array.opt(it) as? String }.map { it.trim() }.filter { it.isNotEmpty() }

    private fun excerpt(text: String, limit: Int): String =
        if (text.length <= limit) text else text.take(limit).trimEnd() + "…"
}
