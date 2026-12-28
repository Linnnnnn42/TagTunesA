package io.github.linnnnnn42.tagtunesa.data.ai

import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.MixAnswer
import io.github.linnnnnn42.tagtunesa.domain.MixSampling
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

/**
 * A tag as described to the AI for suggesting combinations: [songCount] counts the songs under it
 * in the library scope, its sub-tags' included (as the app shows it); [songs] are some of the
 * songs carrying it directly, as "Title — Artist".
 */
data class AiMixTag(
    val name: String,
    val isGroup: Boolean,
    val parents: List<String>,
    val songCount: Int,
    val songs: List<String>,
)

/** A combination already suggested, by tag names, so that the AI doesn't repeat it. */
data class AiMixSeen(val name: String, val include: List<String>, val require: List<String>, val exclude: List<String>)

/**
 * Prompts and answer parsing for suggesting tag combinations to listen to. Only the tag tree, the
 * songs' counts and some songs' titles and artists are sent: no play data, covers or lyrics. The
 * system prompt is in [AiPromptTemplates].
 */
object AiMixPrompts {
    /** A song as the AI sees it: "Title — Artist", or the title alone when the artist is unknown. */
    fun songLine(song: Song): String {
        val artist = (song.artists ?: song.artist)?.trim()?.takeIf { it.isNotEmpty() }
        return if (artist == null) song.title else "${song.title} — $artist"
    }

    /**
     * The tags as sent to the AI, in tree order. Only songs in [library] (the library scope) are
     * counted and listed; under each tag, the songs carrying it directly ([directIds]: tag id ->
     * song ids), sampled by [MixSampling] with [random] from those that may be named according to
     * [disclosure].
     */
    fun describe(
        tags: List<TagWithCount>,
        graph: TagGraph,
        directIds: Map<Long, Set<Long>>,
        library: List<Song>,
        disclosure: SongDisclosure,
        random: Random,
    ): List<AiMixTag> {
        val names = tags.associate { it.id to it.name }
        val visible = library.mapTo(HashSet()) { it.id }
        val examples = library.mapNotNull(disclosure::example)
        val sampled = MixSampling.sample(MixSampling.directSongs(examples, { it.id }, directIds), random)
        val order = graph.preorder().withIndex().associate { it.value to it.index }
        return tags.sortedBy { order[it.id] ?: Int.MAX_VALUE }.map { tag ->
            AiMixTag(
                name = tag.name,
                isGroup = tag.isGroup,
                parents = graph.parents(tag.id).mapNotNull(names::get),
                songCount = graph.songIdsOf(tag.id, directIds).count { it in visible },
                songs = sampled[tag.id].orEmpty().map(::songLine),
            )
        }
    }

    fun user(tags: List<AiMixTag>, librarySongs: Int, request: String, seen: List<AiMixSeen>): String = JSONObject()
        .put("librarySongs", librarySongs)
        .put(
            "tags",
            JSONArray().apply {
                tags.forEach { tag ->
                    put(
                        JSONObject().put("name", tag.name).apply {
                            if (tag.parents.isNotEmpty()) put("parents", JSONArray(tag.parents))
                            if (tag.isGroup) put("group", true)
                            put("songs", tag.songCount)
                            if (tag.songs.isNotEmpty()) put("examples", JSONArray(tag.songs))
                        },
                    )
                }
            },
        )
        .apply {
            if (request.isNotBlank()) put("userRequest", request.trim())
            if (seen.isNotEmpty()) {
                put(
                    "alreadySuggested",
                    JSONArray().apply {
                        seen.forEach {
                            put(
                                JSONObject().put("name", it.name).put("include", JSONArray(it.include))
                                    .put("require", JSONArray(it.require)).put("exclude", JSONArray(it.exclude)),
                            )
                        }
                    },
                )
            }
        }
        .toString()

    /** The combinations of an answer; entries that don't fit the format are skipped. */
    fun parse(answer: JSONObject): List<MixAnswer> {
        val mixes = answer.optJSONArray("mixes") ?: return emptyList()
        return (0 until mixes.length()).mapNotNull { i ->
            val e = mixes.optJSONObject(i) ?: return@mapNotNull null
            MixAnswer(
                name = e.optString("name").trim(),
                reason = e.optString("reason").trim(),
                include = strings(e.opt("include")),
                require = strings(e.opt("require")),
                exclude = strings(e.opt("exclude")),
            )
        }
    }

    /** A list of names; a single name given as a string is taken as a list of one. */
    private fun strings(value: Any?): List<String> = when (value) {
        is JSONArray -> (0 until value.length()).mapNotNull { value.opt(it) as? String }
        is String -> listOf(value)
        else -> emptyList()
    }.map { it.trim() }.filter { it.isNotEmpty() }
}
