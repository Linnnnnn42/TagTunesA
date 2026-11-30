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

/** A new tag suggested by the AI, as it answered (names, not ids). */
data class AiTagProposal(
    val name: String,
    val isGroup: Boolean,
    val parents: List<String>,
    val children: List<String>,
    val reason: String,
)

/** Reference from a proposed tag to another tag: an existing one, or another new one by name. */
sealed interface AiTagRef {
    val name: String

    data class Existing(val id: Long, override val name: String) : AiTagRef
    data class New(override val name: String) : AiTagRef
}

/** A proposal checked against the library: invalid names and unknown references are dropped. */
data class AiPlannedTag(
    val name: String,
    val isGroup: Boolean,
    val parents: List<AiTagRef>,
    /** Only existing tags: new tags name their parents instead. */
    val children: List<AiTagRef.Existing>,
    val reason: String,
)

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

    /**
     * Checks proposals against the existing tags: names that are invalid or already taken are
     * skipped (the first of duplicate proposals wins), references are resolved to existing tags
     * or other kept proposals, and the result is ordered so every new tag comes after the new
     * tags it is placed under. References that would make a cycle among new tags are dropped.
     */
    fun plan(proposals: List<AiTagProposal>, existing: List<AiTagInfo>): List<AiPlannedTag> {
        val existingByName = existing.associateBy { it.name.trim().lowercase() }
        val names = existing.map { it.name }.toMutableList()
        val kept = ArrayList<AiTagProposal>()
        for (p in proposals) {
            val name = p.name.trim()
            if (TagNameValidator.validate(name, names) != null) continue
            names += name
            kept += p.copy(name = name)
        }
        val newNames = kept.associateBy { it.name.lowercase() }

        fun ref(name: String, self: String): AiTagRef? {
            val key = name.trim().lowercase()
            if (key == self.lowercase()) return null
            existingByName[key]?.let { return AiTagRef.Existing(it.id, it.name) }
            newNames[key]?.let { return AiTagRef.New(it.name) }
            return null
        }

        val resolved = kept.map { p ->
            AiPlannedTag(
                name = p.name,
                isGroup = p.isGroup,
                parents = p.parents.mapNotNull { ref(it, p.name) }.distinct(),
                children = p.children.mapNotNull { ref(it, p.name) as? AiTagRef.Existing }.distinct(),
                reason = p.reason.trim(),
            )
        }

        // Order parents first; a parent link that points back into the path would loop, drop it.
        val byName = resolved.associateBy { it.name.lowercase() }
        val ordered = LinkedHashMap<String, AiPlannedTag>()
        val visiting = HashSet<String>()
        fun visit(tag: AiPlannedTag) {
            val key = tag.name.lowercase()
            if (key in ordered) return
            visiting += key
            val parents = tag.parents.filter { parent ->
                if (parent !is AiTagRef.New) return@filter true
                val parentKey = parent.name.lowercase()
                if (parentKey in visiting) return@filter false
                visit(byName.getValue(parentKey))
                true
            }
            visiting -= key
            ordered[key] = tag.copy(parents = parents)
        }
        resolved.forEach(::visit)
        return ordered.values.toList()
    }

    /**
     * [plan] narrowed to the tags the user kept: links to new tags that were left out are dropped.
     * Keeps the parents-first order.
     */
    fun select(planned: List<AiPlannedTag>, keep: Set<String>): List<AiPlannedTag> {
        val keys = keep.mapTo(HashSet()) { it.lowercase() }
        return planned.filter { it.name.lowercase() in keys }.map { tag ->
            tag.copy(parents = tag.parents.filter { it !is AiTagRef.New || it.name.lowercase() in keys })
        }
    }
}
