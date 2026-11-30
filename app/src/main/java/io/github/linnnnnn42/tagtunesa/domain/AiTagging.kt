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
     */
    fun libraryKey(tags: List<AiTagInfo>, graph: TagGraph): String {
        val text = tags.sortedBy { it.id }.joinToString("\n") { tag ->
            "${tag.id}|${tag.name}|${tag.isGroup}|${graph.parents(tag.id).sorted().joinToString(",")}"
        }
        val digest = java.security.MessageDigest.getInstance("SHA-1").digest(text.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** The tags a song ends up with when [suggested] is applied in [mode]. */
    fun applied(current: Set<Long>, suggested: Set<Long>, mode: AiApplyMode): Set<Long> = when (mode) {
        AiApplyMode.Merge -> current + suggested
        AiApplyMode.Overwrite -> suggested
    }
}
