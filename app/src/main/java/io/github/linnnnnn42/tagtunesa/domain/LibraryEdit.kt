package io.github.linnnnnn42.tagtunesa.domain

/** A change to the tag library proposed by the AI, as it answered: tags by name. */
sealed interface LibraryOp {
    val reason: String

    data class Create(
        val name: String,
        val isGroup: Boolean,
        val parents: List<String>,
        val children: List<String>,
        override val reason: String,
    ) : LibraryOp

    data class Rename(val tag: String, val to: String, override val reason: String) : LibraryOp

    data class Delete(val tag: String, override val reason: String) : LibraryOp

    /** [tags] become one: [into], an existing tag (maybe one of [tags]) or a new name. */
    data class Merge(val tags: List<String>, val into: String, override val reason: String) : LibraryOp

    /** Puts [tag] under [addParents] and takes it out of [removeParents]. */
    data class Move(
        val tag: String,
        val addParents: List<String>,
        val removeParents: List<String>,
        override val reason: String,
    ) : LibraryOp

    /**
     * Shares the songs of the plain tag [tag] out among [parts] (existing plain tags or new
     * names). With [keepAsGroup] the tag becomes a group holding the new parts; otherwise it is
     * deleted and the new parts take its place. Songs given to no part lose the tag.
     */
    data class Split(
        val tag: String,
        val parts: List<SplitPart>,
        val keepAsGroup: Boolean,
        override val reason: String,
    ) : LibraryOp
}

/** A part of a split: a tag name and the songs (by id) that go to it. */
data class SplitPart(val name: String, val songs: List<Long>)

/**
 * The AI's [answer] to its [previous] operations, of which it was only shown [sent]: the songs taken
 * out of the parts of a split for that go back to where they were, wherever the answer still splits
 * the same tag into a part of the same name. The AI doesn't know that they were there.
 */
fun keepUnsentSongs(answer: List<LibraryOp>, previous: List<LibraryOp>, sent: List<LibraryOp>): List<LibraryOp> {
    fun key(split: LibraryOp.Split, part: SplitPart) = split.tag.trim().lowercase() to part.name.trim().lowercase()
    val unsent = HashMap<Pair<String, String>, List<Long>>()
    previous.zip(sent) { before, shown ->
        if (before !is LibraryOp.Split || shown !is LibraryOp.Split) return@zip
        before.parts.zip(shown.parts) { part, shownPart ->
            unsent.merge(key(before, part), part.songs - shownPart.songs.toSet()) { a, b -> a + b }
        }
    }
    return answer.map { op ->
        if (op !is LibraryOp.Split) return@map op
        op.copy(parts = op.parts.map { it.copy(songs = (it.songs + unsent[key(op, it)].orEmpty()).distinct()) })
    }
}

/**
 * A checked change, ready to apply. Tags are [AiTagRef]s: existing ones by id, new ones by the
 * name they were created with. The names are those at that point of the plan, for display.
 */
sealed interface LibraryStep {
    data class Create(
        val tag: AiTagRef.New,
        val isGroup: Boolean,
        val parents: List<AiTagRef>,
        val parentNames: List<String>,
        val children: List<AiTagRef>,
        val childNames: List<String>,
    ) : LibraryStep

    data class Rename(val tag: AiTagRef, val from: String, val to: String) : LibraryStep

    data class Delete(val tag: AiTagRef, val name: String, val songCount: Int, val childCount: Int) : LibraryStep

    data class Merge(
        val sources: List<AiTagRef>,
        val sourceNames: List<String>,
        val into: AiTagRef,
        val intoName: String,
        /** [into] is created by this step, under [newParents], as a group when [newIsGroup]. */
        val createsInto: Boolean,
        val newIsGroup: Boolean,
        val newParents: List<AiTagRef>,
        /** Songs that gain [into]. */
        val songCount: Int,
    ) : LibraryStep

    data class Move(
        val tag: AiTagRef,
        val name: String,
        val add: List<AiTagRef>,
        val addNames: List<String>,
        val remove: List<AiTagRef>,
        val removeNames: List<String>,
    ) : LibraryStep

    /**
     * [tag]'s songs go to [parts]; new parts are created under [tag] when [keepAsGroup] (it
     * becomes a group), or else under its parents (it is deleted). [songs]: all songs it carried;
     * those in no part ([unsorted]) lose it. So do the [waiting] songs of a backup that carry it:
     * nobody can sort them, as they aren't in the library yet.
     */
    data class Split(
        val tag: AiTagRef,
        val name: String,
        val parts: List<Part>,
        val keepAsGroup: Boolean,
        val songs: List<Long>,
        val waiting: Int = 0,
    ) : LibraryStep {
        data class Part(val tag: AiTagRef, val name: String, val creates: Boolean, val songs: Set<Long>)

        val unsorted: List<Long> get() = songs.filter { id -> parts.none { id in it.songs } }
    }
}

/**
 * A step of a plan, with the index of the operation it came from and the AI's reason.
 * [dependsOn]: earlier operations it relies on, because it names a tag they created (or a name
 * they gave), or moves a tag they already placed (the two together make one move, like "into a
 * new group, then out of the old one"); without them it can't be done as proposed.
 */
data class PlannedEdit(val opIndex: Int, val step: LibraryStep, val reason: String, val dependsOn: Set<Int> = emptySet())

/** Why an operation of the AI was left out. */
enum class DropReason {
    /** It names a tag that doesn't exist (at that point of the plan). */
    UnknownTag,

    /** The new name is invalid or taken. */
    BadName,

    /** Only tags of a different kind (group / plain) to merge. */
    MixedKinds,

    /** Nothing would change. */
    NoEffect,

    /** A group tag to split; groups carry no songs. */
    SplitGroup,
}

data class DroppedOp(val opIndex: Int, val reason: DropReason, val detail: String)

/** Something odd about the library after a plan, worth a second look. */
sealed interface PlanIssue {
    /** [tag] lost every parent and ends up at the top level. */
    data class Stranded(val tag: String, val formerParents: List<String>) : PlanIssue

    /** The group [tag] holds nothing. */
    data class EmptyGroup(val tag: String) : PlanIssue

    /** [tag] sits both under [parent] and under [ancestor], which is above [parent] already. */
    data class Redundant(val tag: String, val parent: String, val ancestor: String) : PlanIssue

    /**
     * [count] songs of [tag], which was split, went to none of its parts and lose it. So do
     * [waiting] songs of a backup that aren't in the library yet, and [hidden] ones the AI wasn't
     * told about, which only the user can sort.
     */
    data class Unsorted(val tag: String, val count: Int, val waiting: Int = 0, val hidden: Int = 0) : PlanIssue
}

/** A tag in [LibraryTree]: what it is after the plan and what the plan changed about it. */
data class TreeTag(
    val id: Long,
    val name: String,
    val isGroup: Boolean,
    val songCount: Int,
    val isNew: Boolean,
    val renamedFrom: String?,
    val moved: Boolean,
    val gainedSongs: Int,
    /** An existing plain tag that became a group (split into its sub-tags). */
    val becameGroup: Boolean = false,
)

/**
 * The library as it would be after a plan. New tags have negative ids. [deleted] and [merged]
 * name the existing tags that are gone.
 */
data class LibraryTree(
    val tags: Map<Long, TreeTag>,
    val graph: TagGraph,
    val deleted: List<String>,
    val merged: List<String>,
)

data class LibraryPlan(
    val edits: List<PlannedEdit>,
    val dropped: List<DroppedOp>,
    val issues: List<PlanIssue>,
    val after: LibraryTree,
) {
    /** The [issues] the AI can do something about: it can't sort songs that wait or are hidden from it. */
    val issuesForAi: List<PlanIssue> get() = issues.filterNot { it is PlanIssue.Unsorted && it.count == 0 }

    /** How much there is for the AI to take another look at. */
    val problemCount: Int get() = dropped.size + issuesForAi.size
}

/**
 * Checks the AI's operations by playing them, in order, on a copy of the library. Operations that
 * can't work there (unknown tags, names that are invalid or taken, nothing left to do) are
 * dropped; links that would make a cycle are left out of the operation. Later operations see the
 * effect of earlier ones, so a tag created or renamed earlier can be referred to by its new name.
 */
object LibraryPlanner {
    private class Node(val ref: AiTagRef, var name: String, var isGroup: Boolean, val songs: MutableSet<Long>) {
        /** Songs of a backup that carry it but aren't in the library yet. */
        val waiting = HashSet<Long>()

        /** The operation that created this tag, if the plan did. */
        var createdBy: Int? = null

        /** The operation that gave it its current name, if the plan did. */
        var renamedBy: Int? = null

        /** The last operation that changed its parents, if the plan did. */
        var placedBy: Int? = null

        val originalName = name
        val originalIsGroup = isGroup
        val originalSongCount = songs.size
        var originalParents: Set<Node> = emptySet()
        var hadChildren = false
    }

    private class Model(
        tags: List<AiTagInfo>,
        graph: TagGraph,
        songsByTag: Map<Long, Set<Long>>,
        waitingByTag: Map<Long, Set<Long>>,
        /** Whether the AI wasn't told about a song. */
        val isHidden: (Long) -> Boolean,
    ) {
        val nodes = LinkedHashMap<AiTagRef, Node>()
        val edges = LinkedHashSet<Pair<Node, Node>>()

        init {
            tags.forEach {
                val ref = AiTagRef.Existing(it.id, it.name)
                val node = Node(ref, it.name, it.isGroup, songsByTag[it.id].orEmpty().toMutableSet())
                node.waiting += waitingByTag[it.id].orEmpty()
                nodes[ref] = node
            }
            val byId = nodes.values.associateBy { (it.ref as AiTagRef.Existing).id }
            tags.forEach { tag ->
                graph.children(tag.id).forEach { child ->
                    val parent = byId[tag.id]
                    val node = byId[child]
                    if (parent != null && node != null) edges += parent to node
                }
            }
            nodes.values.forEach { node ->
                node.originalParents = parents(node).toSet()
                node.hadChildren = children(node).isNotEmpty()
            }
        }

        /** Why the operation being planned was dropped. */
        var why: DropReason? = null
        var whyDetail = ""
        val deletedNames = ArrayList<String>()
        val mergedNames = ArrayList<String>()

        /** Split tags and how many of their songs went to none of the parts. */
        val unsorted = ArrayList<PlanIssue.Unsorted>()

        fun drop(reason: DropReason, detail: String = ""): LibraryStep? {
            why = reason
            whyDetail = detail
            return null
        }

        fun ancestors(node: Node): Set<Node> {
            val seen = HashSet<Node>()
            val stack = ArrayDeque(parents(node))
            while (stack.isNotEmpty()) {
                val n = stack.removeLast()
                if (seen.add(n)) stack.addAll(parents(n))
            }
            return seen
        }

        fun issues(): List<PlanIssue> = buildList {
            for (node in nodes.values) {
                val parents = parents(node)
                if (node.originalParents.isNotEmpty() && parents.isEmpty()) {
                    add(PlanIssue.Stranded(node.name, node.originalParents.map { it.name }))
                }
                if (node.isGroup && children(node).isEmpty() && (node.ref is AiTagRef.New || node.hadChildren)) {
                    add(PlanIssue.EmptyGroup(node.name))
                }
                for (parent in parents) {
                    val above = parents.firstOrNull { it !== parent && it in ancestors(parent) } ?: continue
                    add(PlanIssue.Redundant(node.name, parent.name, above.name))
                    break
                }
            }
            addAll(unsorted)
        }

        fun tree(): LibraryTree {
            var nextNew = -1L
            val ids = nodes.values.associateWith { node ->
                (node.ref as? AiTagRef.Existing)?.id ?: nextNew--
            }
            val tags = nodes.values.associate { node ->
                val id = ids.getValue(node)
                val existing = node.ref is AiTagRef.Existing
                id to TreeTag(
                    id = id,
                    name = node.name,
                    isGroup = node.isGroup,
                    songCount = node.songs.size,
                    isNew = !existing,
                    renamedFrom = node.originalName.takeIf { existing && it != node.name },
                    moved = existing && parents(node).toSet() != node.originalParents,
                    gainedSongs = if (existing && !node.isGroup) node.songs.size - node.originalSongCount else 0,
                    becameGroup = existing && node.isGroup && !node.originalIsGroup,
                )
            }
            val graph = TagGraph(
                nodes.values.map { ids.getValue(it) },
                edges.map { (parent, child) -> TagEdge(ids.getValue(parent), ids.getValue(child)) },
            )
            return LibraryTree(tags, graph, deletedNames.toList(), mergedNames.toList())
        }

        /** The operation being planned, and the earlier ones it relies on so far. */
        var current = 0
        val deps = HashSet<Int>()

        fun names(): List<String> = nodes.values.map { it.name }

        /** The tag called [name]; notes the operations that made it exist under that name. */
        fun find(name: String): Node? {
            val key = name.trim().lowercase()
            val node = nodes.values.firstOrNull { it.name.trim().lowercase() == key } ?: return null
            node.createdBy?.takeIf { it != current }?.let { deps += it }
            node.renamedBy?.takeIf { it != current }?.let { deps += it }
            return node
        }

        fun parents(node: Node): List<Node> = edges.filter { it.second === node }.map { it.first }
        fun children(node: Node): List<Node> = edges.filter { it.first === node }.map { it.second }

        /** Whether [parent] -> [child] keeps the graph free of cycles. */
        fun canLink(parent: Node, child: Node): Boolean {
            if (parent === child || (parent to child) in edges) return false
            // The child must not be above the parent already.
            val seen = HashSet<Node>()
            val stack = ArrayDeque(listOf(parent))
            while (stack.isNotEmpty()) {
                val n = stack.removeLast()
                if (n === child) return false
                if (seen.add(n)) stack.addAll(parents(n))
            }
            return true
        }

        /** Notes that the operation being planned changes [node]'s parents. */
        fun place(node: Node) {
            node.placedBy?.takeIf { it != current }?.let { deps += it }
            node.placedBy = current
        }

        fun remove(node: Node, merged: Boolean = false) {
            if (node.ref is AiTagRef.Existing) (if (merged) mergedNames else deletedNames) += node.originalName
            nodes.remove(node.ref)
            edges.removeAll { it.first === node || it.second === node }
        }
    }

    fun plan(
        ops: List<LibraryOp>,
        tags: List<AiTagInfo>,
        graph: TagGraph,
        songsByTag: Map<Long, Set<Long>>,
    ): List<PlannedEdit> = simulate(ops, tags, graph, songsByTag).edits

    /**
     * [plan], plus what was dropped and why, what looks odd afterwards, and the resulting tree.
     * [waitingByTag]: the songs of a backup that carry a tag but aren't in the library yet; they only
     * count where they would lose it.
     */
    fun simulate(
        ops: List<LibraryOp>,
        tags: List<AiTagInfo>,
        graph: TagGraph,
        songsByTag: Map<Long, Set<Long>>,
        waitingByTag: Map<Long, Set<Long>> = emptyMap(),
        isHidden: (Long) -> Boolean = { false },
    ): LibraryPlan {
        val model = Model(tags, graph, songsByTag, waitingByTag, isHidden)
        val edits = ArrayList<PlannedEdit>()
        val dropped = ArrayList<DroppedOp>()
        ops.forEachIndexed { index, op ->
            model.current = index
            model.deps.clear()
            model.why = null
            model.whyDetail = ""
            val step = when (op) {
                is LibraryOp.Create -> create(model, op)
                is LibraryOp.Rename -> rename(model, op)
                is LibraryOp.Delete -> delete(model, op)
                is LibraryOp.Merge -> merge(model, op)
                is LibraryOp.Move -> move(model, op)
                is LibraryOp.Split -> split(model, op)
            }
            if (step != null) {
                edits += PlannedEdit(index, step, op.reason.trim(), model.deps.toSet())
            } else {
                dropped += DroppedOp(index, model.why ?: DropReason.NoEffect, model.whyDetail)
            }
        }
        return LibraryPlan(edits, dropped, model.issues(), model.tree())
    }

    private fun create(model: Model, op: LibraryOp.Create): LibraryStep? {
        val name = op.name.trim()
        if (TagNameValidator.validate(name, model.names()) != null) return model.drop(DropReason.BadName, name)
        val node = Node(AiTagRef.New(name), name, op.isGroup, mutableSetOf()).also { it.createdBy = model.current }
        // Resolve before adding the node, so it can't name itself.
        val parents = op.parents.mapNotNull(model::find).distinct()
        val children = op.children.mapNotNull(model::find).distinct()
        model.nodes[node.ref] = node
        val linkedParents = parents.filter { model.canLink(it, node) }.onEach { model.edges += it to node }
        val linkedChildren = children.filter { model.canLink(node, it) }.onEach {
            model.edges += node to it
            model.place(it)
        }
        return LibraryStep.Create(
            tag = node.ref as AiTagRef.New,
            isGroup = op.isGroup,
            parents = linkedParents.map { it.ref },
            parentNames = linkedParents.map { it.name },
            children = linkedChildren.map { it.ref },
            childNames = linkedChildren.map { it.name },
        )
    }

    private fun rename(model: Model, op: LibraryOp.Rename): LibraryStep? {
        val node = model.find(op.tag) ?: return model.drop(DropReason.UnknownTag, op.tag)
        val to = op.to.trim()
        if (to == node.name) return model.drop(DropReason.NoEffect)
        if (TagNameValidator.validate(to, model.names(), renamingFrom = node.name) != null) return model.drop(DropReason.BadName, to)
        val from = node.name
        node.name = to
        node.renamedBy = model.current
        return LibraryStep.Rename(node.ref, from, to)
    }

    private fun delete(model: Model, op: LibraryOp.Delete): LibraryStep? {
        val node = model.find(op.tag) ?: return model.drop(DropReason.UnknownTag, op.tag)
        val step = LibraryStep.Delete(node.ref, node.name, node.songs.size, model.children(node).size)
        model.remove(node)
        return step
    }

    private fun merge(model: Model, op: LibraryOp.Merge): LibraryStep? {
        val found = op.tags.mapNotNull(model::find).distinct()
        if (found.isEmpty()) return model.drop(DropReason.UnknownTag, op.tags.joinToString())
        val existing = model.find(op.into)
        val target: Node
        val creates: Boolean
        if (existing != null) {
            target = existing
            creates = false
        } else {
            val name = op.into.trim()
            if (TagNameValidator.validate(name, model.names()) != null) return model.drop(DropReason.BadName, name)
            // A new tag takes the place of the first tag merged into it.
            target = Node(AiTagRef.New(name), name, found.first().isGroup, mutableSetOf()).also { it.createdBy = model.current }
            creates = true
        }
        // Songs can't sit on groups, so only tags of the same kind merge.
        val sources = found.filter { it !== target && it.isGroup == target.isGroup }
        if (sources.isEmpty()) {
            return model.drop(if (found.any { it !== target }) DropReason.MixedKinds else DropReason.NoEffect)
        }

        val newParents = if (creates) model.parents(sources.first()).filter { it !in sources } else emptyList()
        if (creates) {
            model.nodes[target.ref] = target
            newParents.forEach { model.edges += it to target }
        }
        val gained = sources.flatMapTo(HashSet()) { it.songs } - target.songs
        target.songs += gained
        sources.forEach { target.waiting += it.waiting }
        for (source in sources) {
            model.children(source).forEach { child ->
                if (child !in sources) {
                    model.edges.remove(source to child)
                    if (model.canLink(target, child)) model.edges += target to child
                    model.place(child)
                }
            }
        }
        val sourceNames = sources.map { it.name }
        sources.forEach { model.remove(it, merged = true) }
        return LibraryStep.Merge(
            sources = sources.map { it.ref },
            sourceNames = sourceNames,
            into = target.ref,
            intoName = target.name,
            createsInto = creates,
            newIsGroup = target.isGroup,
            newParents = newParents.map { it.ref },
            songCount = gained.size,
        )
    }

    private fun move(model: Model, op: LibraryOp.Move): LibraryStep? {
        val node = model.find(op.tag) ?: return model.drop(DropReason.UnknownTag, op.tag)
        val current = model.parents(node)
        val remove = op.removeParents.mapNotNull(model::find).distinct().filter { it in current }
        remove.forEach { model.edges.remove(it to node) }
        val add = op.addParents.mapNotNull(model::find).distinct().filter { model.canLink(it, node) }
        add.forEach { model.edges += it to node }
        if (add.isEmpty() && remove.isEmpty()) {
            val unknown = (op.addParents + op.removeParents).filter { model.find(it) == null }
            return if (unknown.isNotEmpty()) model.drop(DropReason.UnknownTag, unknown.joinToString()) else model.drop(DropReason.NoEffect)
        }
        model.place(node)
        return LibraryStep.Move(
            tag = node.ref,
            name = node.name,
            add = add.map { it.ref },
            addNames = add.map { it.name },
            remove = remove.map { it.ref },
            removeNames = remove.map { it.name },
        )
    }

    private fun split(model: Model, op: LibraryOp.Split): LibraryStep? {
        val node = model.find(op.tag) ?: return model.drop(DropReason.UnknownTag, op.tag)
        if (node.isGroup) return model.drop(DropReason.SplitGroup, node.name)
        val songs = node.songs.toList()
        // Resolve the parts first: one bad part drops the whole split, so no song gets lost.
        class Resolved(val existing: Node?, val name: String, val songs: Set<Long>)
        val parts = ArrayList<Resolved>()
        val taken = model.names().toMutableList()
        for (part in op.parts) {
            val partSongs = part.songs.filterTo(LinkedHashSet()) { it in node.songs }
            val found = model.find(part.name)
            if (found != null) {
                if (found === node) return model.drop(DropReason.NoEffect)
                if (found.isGroup) return model.drop(DropReason.MixedKinds, found.name)
                if (parts.any { it.existing === found }) continue
                parts += Resolved(found, found.name, partSongs)
            } else {
                val name = part.name.trim()
                if (TagNameValidator.validate(name, taken) != null) return model.drop(DropReason.BadName, name)
                taken += name
                parts += Resolved(null, name, partSongs)
            }
        }
        if (parts.isEmpty()) return model.drop(DropReason.NoEffect)

        val home = if (op.keepAsGroup) listOf(node) else model.parents(node)
        val stepParts = parts.map { part ->
            val target = part.existing ?: Node(AiTagRef.New(part.name), part.name, false, mutableSetOf()).also { created ->
                created.createdBy = model.current
                model.nodes[created.ref] = created
                home.forEach { model.edges += it to created }
            }
            target.songs += part.songs
            LibraryStep.Split.Part(target.ref, target.name, part.existing == null, part.songs)
        }
        val step = LibraryStep.Split(node.ref, node.name, stepParts, op.keepAsGroup, songs, node.waiting.size)
        val (hidden, unsorted) = step.unsorted.partition(model.isHidden)
        if (step.unsorted.size + step.waiting > 0) {
            model.unsorted += PlanIssue.Unsorted(node.name, unsorted.size, step.waiting, hidden.size)
        }
        if (op.keepAsGroup) {
            node.isGroup = true
            node.songs.clear()
            node.waiting.clear()
        } else {
            model.remove(node)
        }
        return step
    }
}
