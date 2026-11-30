package io.github.linnnnnn42.tagtunesa.domain

/** Parent -> child link between two tags. */
data class TagEdge(val parentId: Long, val childId: Long)

/**
 * Plain tags shown together under the group path [groupPath] (outermost group first; empty for
 * the tags under no group). See [TagGraph.sections].
 */
data class TagSection(val groupPath: List<Long>, val tagIds: List<Long>)

/**
 * One visible row of the tag tree: the tag at the end of [path], indented by [depth].
 *
 * [lastFlags] has one entry per level below the root: `lastFlags[i]` tells whether `path[i + 1]`
 * is the last child of `path[i]`, which is what drawing tree connector lines needs.
 */
data class TagTreeRow(
    val path: List<Long>,
    val hasChildren: Boolean,
    val lastFlags: List<Boolean> = emptyList(),
) {
    val tagId: Long get() = path.last()
    val depth: Int get() = path.size - 1

    /** Unique per row, even when a tag shows up under several parents. */
    val key: String get() = path.joinToString("/")
}

/**
 * The tag hierarchy, a directed acyclic graph: a tag may sit under several parents (e.g.
 * "Cantonese" under both "Chinese" and "Hong Kong"), but never under itself.
 *
 * A song belongs to a tag when it carries the tag itself or any of its descendants, so a song
 * tagged "Cantonese" also counts as "Chinese".
 *
 * [tagIds] gives the display order; edges to unknown tags and self-links are ignored. The graph is
 * expected to be acyclic, but every traversal tolerates cycles so bad data can't hang the app.
 */
class TagGraph(tagIds: List<Long>, edges: Collection<TagEdge> = emptyList()) {
    val tagIds: List<Long> = tagIds.distinct()

    private val order: Map<Long, Int> = this.tagIds.withIndex().associate { it.value to it.index }
    private val childrenOf: Map<Long, List<Long>>
    private val parentsOf: Map<Long, List<Long>>

    init {
        val valid = edges.filter { it.parentId != it.childId && it.parentId in order && it.childId in order }
        childrenOf = valid.groupBy({ it.parentId }, { it.childId })
            .mapValues { (_, ids) -> ids.distinct().sortedBy { order.getValue(it) } }
        parentsOf = valid.groupBy({ it.childId }, { it.parentId })
            .mapValues { (_, ids) -> ids.distinct().sortedBy { order.getValue(it) } }
    }

    /**
     * Top-level tags: those without parents, plus (defensively) any tag only reachable through a
     * cycle, so that every tag shows up in the tree.
     */
    val roots: List<Long> = run {
        val top = this.tagIds.filter { parentsOf[it].isNullOrEmpty() }
        val reached = HashSet<Long>()
        top.forEach { reached += it; reached += descendants(it) }
        val stranded = ArrayList<Long>()
        for (id in this.tagIds) {
            if (id !in reached) {
                stranded += id
                reached += id
                reached += descendants(id)
            }
        }
        top + stranded
    }

    val edges: List<TagEdge>
        get() = childrenOf.flatMap { (parent, children) -> children.map { TagEdge(parent, it) } }

    operator fun contains(tagId: Long): Boolean = tagId in order

    fun children(tagId: Long): List<Long> = childrenOf[tagId].orEmpty()

    fun parents(tagId: Long): List<Long> = parentsOf[tagId].orEmpty()

    /** All tags below [tagId], excluding itself. */
    fun descendants(tagId: Long): Set<Long> = reach(tagId, childrenOf)

    /** All tags above [tagId], excluding itself. */
    fun ancestors(tagId: Long): Set<Long> = reach(tagId, parentsOf)

    /** Whether [childId] may be put under [parentId] without creating a cycle. */
    fun canLink(parentId: Long, childId: Long): Boolean =
        parentId != childId && parentId in order && childId in order && parentId !in descendants(childId)

    /** Songs belonging to [tagId]: its own plus those of all its descendants. */
    fun songIdsOf(tagId: Long, directSongIds: Map<Long, Set<Long>>): Set<Long> {
        val result = HashSet(directSongIds[tagId].orEmpty())
        descendants(tagId).forEach { result += directSongIds[it].orEmpty() }
        return result
    }

    /** [songIdsOf] for every tag. */
    fun songIdsByTag(directSongIds: Map<Long, Set<Long>>): Map<Long, Set<Long>> =
        tagIds.associateWith { songIdsOf(it, directSongIds) }

    /** Tags a song belongs to only through a descendant of a tag in [attachedIds]. */
    fun inheritedTagIds(attachedIds: Set<Long>): Set<Long> =
        attachedIds.flatMapTo(HashSet()) { ancestors(it) } - attachedIds

    /** Every tag once, in tree order (depth first, children right after their first parent). */
    fun preorder(): List<Long> {
        val seen = LinkedHashSet<Long>()
        fun visit(id: Long) {
            if (!seen.add(id)) return
            children(id).forEach(::visit)
        }
        roots.forEach(::visit)
        return seen.toList()
    }

    /**
     * Rows of the tree as shown in a list. A tag with several parents appears under each of them.
     * Children of a row are hidden when its [TagTreeRow.key] is in [collapsed].
     */
    fun rows(collapsed: Set<String> = emptySet()): List<TagTreeRow> {
        val rows = ArrayList<TagTreeRow>()
        fun visit(path: List<Long>, lastFlags: List<Boolean>) {
            val id = path.last()
            val children = children(id).filter { it !in path }
            val row = TagTreeRow(path, hasChildren = children.isNotEmpty(), lastFlags = lastFlags)
            rows += row
            if (row.key !in collapsed) {
                children.forEachIndexed { i, child -> visit(path + child, lastFlags + (i == children.lastIndex)) }
            }
        }
        roots.forEach { visit(listOf(it), emptyList()) }
        return rows
    }

    /**
     * Plain tags split into sections by the groups above them, for picking tags for a song.
     * The first section ([TagSection.groupPath] empty) holds the tags under no group; then each
     * group (or nested group) gets a section with the plain tags under it that aren't under a
     * deeper group. A tag under several groups shows up in each of their sections. Sections
     * without tags are left out; order follows the tree.
     */
    fun sections(isGroup: (Long) -> Boolean): List<TagSection> {
        val sections = LinkedHashMap<List<Long>, LinkedHashSet<Long>>()
        sections[emptyList()] = LinkedHashSet()
        fun visit(id: Long, groupPath: List<Long>, visited: Set<Long>) {
            if (id in visited) return
            val next = visited + id
            if (isGroup(id)) {
                val path = groupPath + id
                sections.getOrPut(path) { LinkedHashSet() }
                children(id).forEach { visit(it, path, next) }
            } else {
                sections.getValue(groupPath) += id
                children(id).forEach { visit(it, groupPath, next) }
            }
        }
        roots.forEach { visit(it, emptyList(), emptySet()) }
        return sections.filterValues { it.isNotEmpty() }.map { (path, ids) -> TagSection(path, ids.toList()) }
    }

    private fun reach(start: Long, next: Map<Long, List<Long>>): Set<Long> {
        val seen = LinkedHashSet<Long>()
        val stack = ArrayDeque(next[start].orEmpty())
        while (stack.isNotEmpty()) {
            val id = stack.removeLast()
            if (id == start || !seen.add(id)) continue
            stack.addAll(next[id].orEmpty())
        }
        return seen
    }
}
