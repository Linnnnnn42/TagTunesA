package io.github.linnnnnn42.tagtunesa.domain

/** A tag as the AI helper sees it. */
data class AiTagInfo(val id: Long, val name: String, val isGroup: Boolean)

/** How suggested tags are put on a song. */
enum class AiApplyMode {
    /** Keep the song's tags and add the suggested ones. */
    Merge,

    /** Replace the song's tags with the suggested ones. */
    Overwrite,
}

/** A tag in a plan: an existing one (by id), or one the plan creates (by name). */
sealed interface AiTagRef {
    val name: String

    data class Existing(val id: Long, override val name: String) : AiTagRef
    data class New(override val name: String) : AiTagRef
}

object AiTagging {
    /**
     * Turns the tag names the AI picked for a song into tag ids: names are matched ignoring case
     * and surrounding spaces, unknown names and group tags are dropped, and a tag is dropped when
     * one of its descendants was picked too (the song already counts under it).
     */
    fun resolveSongTags(names: List<String>, tags: List<AiTagInfo>, graph: TagGraph): Set<Long> {
        val byName = tags.filter { !it.isGroup }.associateBy { it.name.trim().lowercase() }
        val ids = names.mapNotNullTo(LinkedHashSet()) { byName[it.trim().lowercase()]?.id }
        return ids.filterTo(LinkedHashSet()) { id -> graph.descendants(id).none { it in ids } }
    }

    /**
     * Fingerprint of the tag library as the AI sees it (names, groups and nesting). Suggestions
     * made for another fingerprint may name tags that changed, so they are asked for again.
     * [prompt] is the fingerprint of the prompt the suggestions are asked with, empty for the
     * factory one (which leaves the key as it was before prompts could be edited).
     */
    fun libraryKey(tags: List<AiTagInfo>, graph: TagGraph, prompt: String = ""): String {
        val text = tags.sortedBy { it.id }.joinToString("\n") { tag ->
            "${tag.id}|${tag.name}|${tag.isGroup}|${graph.parents(tag.id).sorted().joinToString(",")}"
        } + if (prompt.isEmpty()) "" else "\nprompt|$prompt"
        val digest = java.security.MessageDigest.getInstance("SHA-1").digest(text.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** The tags a song ends up with when [suggested] is applied in [mode]. */
    fun applied(current: Set<Long>, suggested: Set<Long>, mode: AiApplyMode): Set<Long> = when (mode) {
        AiApplyMode.Merge -> current + suggested
        AiApplyMode.Overwrite -> suggested
    }

    /**
     * [applied], leaving out the changes the user [dropped] (tag ids): a dropped tag stays as the
     * song has it now, not added if it doesn't carry it, not removed if it does.
     */
    fun applied(current: Set<Long>, suggested: Set<Long>, mode: AiApplyMode, dropped: Set<Long>): Set<Long> {
        val final = applied(current, suggested, mode)
        return (final - dropped) + (current intersect dropped)
    }

    /** Whether the user may drop the change to [tagId], for a song going from [current] to [final]. */
    fun droppable(tagId: Long, current: Set<Long>, final: Set<Long>, mode: AiApplyMode): Boolean = when {
        tagId in final && tagId !in current -> true
        // Only Overwrite takes tags off; then keeping one is a change of its own.
        tagId in current && tagId !in final -> mode == AiApplyMode.Overwrite
        else -> false
    }
}
