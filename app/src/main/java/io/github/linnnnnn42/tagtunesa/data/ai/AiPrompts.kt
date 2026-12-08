package io.github.linnnnnn42.tagtunesa.data.ai

import io.github.linnnnnn42.tagtunesa.data.AiField
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import io.github.linnnnnn42.tagtunesa.domain.DropReason
import io.github.linnnnnn42.tagtunesa.domain.LibraryOp
import io.github.linnnnnn42.tagtunesa.domain.LibraryPlan
import io.github.linnnnnn42.tagtunesa.domain.PlanIssue
import io.github.linnnnnn42.tagtunesa.domain.SplitPart
import io.github.linnnnnn42.tagtunesa.domain.TagNameValidator
import org.json.JSONArray
import org.json.JSONObject

/** A tag as described to the AI; [songCount] is how many songs carry it directly. */
data class AiTagDescription(val name: String, val isGroup: Boolean, val parents: List<String>, val songCount: Int? = null)

/**
 * A song as described to the AI; [id] is its number within the request (for library edits, the
 * song's own id, so that splits can name songs across revisions).
 */
data class AiSongDescription(val id: Int, val song: Song, val tags: List<String>)

/**
 * A tag to find songs for (a target), with its neighbours in the tag tree and [examples] of songs
 * that carry it ("Title — Artist"), so the AI sees what it means to the user.
 */
data class AiSweepTag(
    val name: String,
    val parents: List<String>,
    val siblings: List<String>,
    val children: List<String>,
    val examples: List<String>,
)

/**
 * The [targets] (tag ids, in the order to send) described for the AI. Siblings and children that
 * are targets themselves are left out of each other's descriptions (their own "parents" show
 * where they sit), to keep requests small. Examples are songs carrying the tag itself first, then
 * those of its sub-tags; about [exampleBudget] in all, between 1 and [maxExamples] per target.
 * [directSongIds]: tag id -> songs carrying it directly. Tags that are gone are skipped.
 */
fun describeTargets(
    targets: List<Long>,
    tags: List<TagWithCount>,
    graph: TagGraph,
    directSongIds: Map<Long, Set<Long>>,
    songs: List<Song>,
    exampleBudget: Int = 60,
    maxExamples: Int = 10,
): List<AiSweepTag> {
    val names = tags.associate { it.id to it.name }
    val byId = songs.associateBy { it.id }
    val existing = targets.filter { it in names }
    val targetSet = existing.toSet()
    val perTarget = (exampleBudget / existing.size.coerceAtLeast(1)).coerceIn(1, maxExamples)
    return existing.map { tagId ->
        val name = names.getValue(tagId)
        val parents = graph.parents(tagId)
        val siblings = parents.flatMap { graph.children(it) }.distinct() - tagId
        val direct = directSongIds[tagId].orEmpty()
        val underIt = graph.songIdsOf(tagId, directSongIds)
        val examples = (direct.asSequence() + (underIt - direct).asSequence())
            .mapNotNull(byId::get)
            .take(perTarget)
            .map { song -> listOfNotNull(song.title, song.artists ?: song.artist).joinToString(" — ") }
            .toList()
        AiSweepTag(
            name = name,
            parents = parents.mapNotNull(names::get),
            siblings = siblings.filter { it !in targetSet }.mapNotNull(names::get),
            children = graph.children(tagId).filter { it !in targetSet }.mapNotNull(names::get),
            examples = examples,
        )
    }
}

/** Prompts and answer parsing for the AI tag helper. Answers are JSON objects (JSON mode). */
object AiPrompts {
    private const val SONG_LYRICS_LIMIT = 1_200
    private const val LIBRARY_LYRICS_LIMIT = 160
    private const val SWEEP_LYRICS_LIMIT = 300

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

    fun tagSweepSystem(): String = """
        You help someone organize their personal music library with their own tags.
        You get some of the user's tags, the "targets", each with the tags above it ("parents"),
        beside it ("siblings": other tags under the same parents) and below it ("children"), and
        some songs the user has already given it ("examples"), which show what it means to them.
        Siblings and children that are targets themselves are not repeated there: a target's
        "parents" show where it sits among the others. Then a list of songs.

        Sort the songs into the targets, judging from the information given (title, artist,
        album, lyrics, their current tags; some may be missing). Rules:
        - Only use target names, written exactly as listed. Never other tags.
        - Go by what each target means to this user: its examples and its place among the other
          tags.
        - Choose the most specific target that fits: when a target and one of its descendants
          both fit, choose only the descendant. Choose a broader target only when the song fits
          it but none of the targets below it.
        - A song may get several targets when each clearly fits (a song in two languages, say).
        - Choose only clear fits. Leave out a song that only fits a tag that is not a target, and
          any song you are unsure about.
        - Never choose a target the song already has, or one below which its current tags are.

        Reply with json only, only the songs that get a target, like:
        {"songs": [{"id": 3, "tags": ["Target A"]}, {"id": 17, "tags": ["Target B", "Target C"]}]}
    """.trimIndent()

    /** The user message for sorting [songs] into the [targets]. */
    fun tagSweepUser(targets: List<AiSweepTag>, songs: List<AiSongDescription>, fields: Set<AiField>): String = JSONObject()
        .put(
            "targets",
            JSONArray().apply {
                targets.forEach { tag ->
                    put(
                        JSONObject().put("name", tag.name).apply {
                            if (tag.parents.isNotEmpty()) put("parents", JSONArray(tag.parents))
                            if (tag.siblings.isNotEmpty()) put("siblings", JSONArray(tag.siblings))
                            if (tag.children.isNotEmpty()) put("children", JSONArray(tag.children))
                            if (tag.examples.isNotEmpty()) put("examples", JSONArray(tag.examples))
                        },
                    )
                }
            },
        )
        .put("songs", JSONArray().apply { songs.forEach { put(songJson(it, fields - AiField.Cover, SWEEP_LYRICS_LIMIT)) } })
        .toString()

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
        - {"op": "split", "tag": "...", "into": [{"name": "...", "songs": [song ids]}, ...], "keep_as_group": true}
          For a plain tag that lumps different things together: its songs are shared out among
          the "into" tags (existing plain tags or new names), each listing the ids of the songs
          (from "songs") that go to it; a song may go to several. Songs given to none lose the
          tag. With "keep_as_group": true the tag becomes a group holding the new tags;
          otherwise it is deleted and the new tags take its place. Only possible when the songs'
          tags are given; give every song carrying the tag somewhere to go unless it really
          fits none.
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
                DropReason.SplitGroup -> "it splits a group tag, which carries no songs"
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
                    is PlanIssue.Unsorted ->
                        "${issue.count} songs of \"${issue.tag}\" go to none of the tags it is split into and lose it."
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
                    is LibraryOp.Split -> JSONObject().put("op", "split").put("tag", op.tag)
                        .put(
                            "into",
                            JSONArray(op.parts.map { JSONObject().put("name", it.name).put("songs", JSONArray(it.songs)) }),
                        )
                        .put("keep_as_group", op.keepAsGroup)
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
                "split" -> {
                    val into = e.optJSONArray("into")
                    val parts = if (into == null) {
                        emptyList()
                    } else {
                        (0 until into.length()).mapNotNull { j ->
                            val part = into.optJSONObject(j) ?: return@mapNotNull null
                            val name = part.optString("name").trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                            SplitPart(name, ids(part.optJSONArray("songs")))
                        }
                    }
                    text("tag")?.takeIf { parts.isNotEmpty() }?.let {
                        LibraryOp.Split(it, parts, e.optBoolean("keep_as_group", true), reason)
                    }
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

    /** Song ids given as numbers or strings. */
    private fun ids(array: JSONArray?): List<Long> =
        if (array == null) emptyList()
        else (0 until array.length()).mapNotNull { array.opt(it)?.toString()?.trim()?.toLongOrNull() }.distinct()

    private fun excerpt(text: String, limit: Int): String =
        if (text.length <= limit) text else text.take(limit).trimEnd() + "…"
}
