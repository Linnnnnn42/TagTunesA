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
 * [directSongIds]: tag id -> songs carrying it directly. Tags that are gone are skipped, and so are
 * songs that may not be named according to [disclosure], in whose place others come.
 */
fun describeTargets(
    targets: List<Long>,
    tags: List<TagWithCount>,
    graph: TagGraph,
    directSongIds: Map<Long, Set<Long>>,
    songs: List<Song>,
    disclosure: SongDisclosure,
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
            .mapNotNull(disclosure::example)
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

/**
 * User messages and answer parsing for the AI tag helper. Answers are JSON objects (JSON mode).
 * The system prompts are in [AiPromptTemplates], where the user may edit them.
 */
object AiPrompts {
    private const val SONG_LYRICS_LIMIT = 1_200
    private const val LIBRARY_LYRICS_LIMIT = 160
    private const val SWEEP_LYRICS_LIMIT = 300

    /** The user message for sorting [songs] into the [targets]. */
    fun tagSweepUser(targets: List<AiSweepTag>, songs: List<AiOutgoingSong>): String = JSONObject()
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
        .put("songs", JSONArray().apply { songs.forEach { put(songJson(it, SWEEP_LYRICS_LIMIT)) } })
        .toString()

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

    /** One song's information, limited to its fields. Covers are sent separately as images. */
    fun songJson(outgoing: AiOutgoingSong, lyricsLimit: Int): JSONObject {
        val (song, fields) = outgoing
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
        songs: List<AiOutgoingSong>,
        covers: Map<Int, String>,
    ): Any {
        val text = JSONObject()
            .put("tags", tagsJson(tags))
            .put("songs", JSONArray().apply { songs.forEach { put(songJson(it, SONG_LYRICS_LIMIT)) } })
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
        songs: List<AiOutgoingSong>,
        request: String,
        previous: List<LibraryOp>? = null,
        feedback: String? = null,
        previousPlan: LibraryPlan? = null,
    ): String = JSONObject()
        .put("existingTags", tagsJson(tags, withCounts = true))
        .put("songs", JSONArray().apply { songs.forEach { put(songJson(it, LIBRARY_LYRICS_LIMIT)) } })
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
        plan.issuesForAi.forEach { issue ->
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
