package io.github.linnnnnn42.tagtunesa.domain

/** How much of a tag's subtree is checked, for drawing its checkbox. */
enum class CheckState { On, Partial, Off }

/**
 * Finding songs for tags picked from the tag tree: which tags a tap checks, which songs each
 * checked tag is looked for among, and how the tags found are put on songs.
 *
 * Only plain tags are ever checked: they are the targets the songs are sorted into. A group is
 * never a target, only a way to check (or clear) the plain tags under it.
 */
object TagFinding {
    /** The plain tags in [tagId]'s subtree, itself included when it is plain. */
    fun subtreeTargets(tagId: Long, graph: TagGraph, isGroup: (Long) -> Boolean): Set<Long> =
        (setOf(tagId) + graph.descendants(tagId)).filterTo(LinkedHashSet()) { it in graph && !isGroup(it) }

    /**
     * [checked] after a tap on [tagId]. Checking a tag checks its whole subtree; a checked plain
     * tag is then unchecked alone, so its sub-tags can stay. A group checks its subtree unless all
     * of it is checked already, then clears it.
     */
    fun toggle(checked: Set<Long>, tagId: Long, graph: TagGraph, isGroup: (Long) -> Boolean): Set<Long> {
        val subtree = subtreeTargets(tagId, graph, isGroup)
        return when {
            isGroup(tagId) -> if (checked.containsAll(subtree)) checked - subtree else checked + subtree
            tagId in checked -> checked - tagId
            else -> checked + subtree
        }
    }

    /** How [tagId]'s checkbox looks: a plain tag shows itself, a group the plain tags under it. */
    fun state(checked: Set<Long>, tagId: Long, graph: TagGraph, isGroup: (Long) -> Boolean): CheckState {
        if (!isGroup(tagId)) return if (tagId in checked) CheckState.On else CheckState.Off
        val subtree = subtreeTargets(tagId, graph, isGroup)
        val on = subtree.count { it in checked }
        return when {
            on == 0 -> CheckState.Off
            on == subtree.size -> CheckState.On
            else -> CheckState.Partial
        }
    }

    /**
     * Song id -> the [targets] it may get, for every song that may get at least one: a target is
     * open to a song not already under it (carrying it or one of its sub-tags). A song carrying a
     * parent tag directly is thus open to the parent's children. Order follows [songIds].
     */
    fun candidates(
        songIds: List<Long>,
        tagsBySong: Map<Long, Set<Long>>,
        targets: Set<Long>,
        graph: TagGraph,
    ): Map<Long, Set<Long>> {
        val covered = targets.associateWith { graph.descendants(it) + it }
        val result = LinkedHashMap<Long, Set<Long>>()
        songIds.forEach { songId ->
            val current = tagsBySong[songId].orEmpty()
            val open = targets.filterTo(LinkedHashSet()) { t -> current.none { it in covered.getValue(t) } }
            if (open.isNotEmpty()) result[songId] = open
        }
        return result
    }

    /**
     * Those of [songs] that [candidates] would have, worked out from each tag's songs. It doesn't say which targets
     * are open to them, and so takes far less memory with many songs and targets.
     */
    fun <S> withOpenTarget(
        songs: List<S>,
        songId: (S) -> Long,
        songIdsByTag: Map<Long, Set<Long>>,
        targets: Collection<Long>,
        graph: TagGraph,
    ): List<S> {
        val under = targets.map { graph.songIdsOf(it, songIdsByTag) }
        return songs.filter { song -> songId(song).let { id -> under.any { id !in it } } }
    }

    /**
     * The tags the AI picked for a song, as ids: names matched ignoring case and surrounding spaces,
     * only those in [open] (the targets open to the song), and only the most specific ones (a tag is
     * dropped when one of its descendants was picked too).
     */
    fun resolvePicks(names: List<String>, open: Set<Long>, tagNames: Map<Long, String>, graph: TagGraph): Set<Long> {
        val byName = open.mapNotNull { id -> tagNames[id]?.let { it.trim().lowercase() to id } }.toMap()
        val ids = names.mapNotNullTo(LinkedHashSet()) { byName[it.trim().lowercase()] }
        return ids.filterTo(LinkedHashSet()) { id -> graph.descendants(id).none { it in ids } }
    }

    /**
     * A song's tags once [added] are put on it. Tags it carries directly that are above an added tag
     * go: the added tag brings them along anyway (a song tagged with a parent and sorted into one
     * of its children ends up with the child alone).
     */
    fun withAdded(current: Set<Long>, added: Set<Long>, graph: TagGraph): Set<Long> {
        if (added.isEmpty()) return current
        val above = added.flatMapTo(HashSet()) { graph.ancestors(it) } - added
        return (current - above) + added
    }

    /**
     * A song's tags once the tags [found] for it are added, leaving out those the user [dropped].
     * A dropped tag doesn't replace anything: a parent it would have replaced stays, unless
     * another added tag replaces it.
     */
    fun withFound(current: Set<Long>, found: Set<Long>, dropped: Set<Long>, graph: TagGraph): Set<Long> =
        withAdded(current, found - dropped, graph)

    /** Tags of [current] that [added] would replace (see [withAdded]). */
    fun replaced(current: Set<Long>, added: Set<Long>, graph: TagGraph): Set<Long> =
        current - withAdded(current, added, graph)

    /** What putting [added] on a song carrying [current] changes (see [withAdded]). */
    fun delta(current: Set<Long>, added: Set<Long>, graph: TagGraph): TagDelta {
        val final = withAdded(current, added, graph)
        return TagDelta(added = final - current, removed = current - final)
    }

    /**
     * A song's tags once [delta] is undone: the tags it added go, the ones it replaced come back.
     * Only what that one change did is touched, so several changes can be undone in any order.
     */
    fun undo(current: Set<Long>, delta: TagDelta): Set<Long> = (current - delta.added) + delta.removed
}

/** What one change did to a song's direct tags: [added] put on, [removed] taken off. */
data class TagDelta(val added: Set<Long>, val removed: Set<Long>) {
    val isEmpty: Boolean get() = added.isEmpty() && removed.isEmpty()
}
