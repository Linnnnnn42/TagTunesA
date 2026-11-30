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
}

/**
 * A step of a plan, with the index of the operation it came from and the AI's reason.
 * [dependsOn]: earlier operations it relies on, because it names a tag they created (or a name
 * they gave), or moves a tag they already placed (the two together make one move, like "into a
 * new group, then out of the old one"); without them it can't be done as proposed.
 */
data class PlannedEdit(val opIndex: Int, val step: LibraryStep, val reason: String, val dependsOn: Set<Int> = emptySet())

/**
 * Checks the AI's operations by playing them, in order, on a copy of the library. Operations that
 * can't work there (unknown tags, names that are invalid or taken, nothing left to do) are
 * dropped; links that would make a cycle are left out of the operation. Later operations see the
 * effect of earlier ones, so a tag created or renamed earlier can be referred to by its new name.
 */
object LibraryPlanner {
    private class Node(val ref: AiTagRef, var name: String, val isGroup: Boolean, val songs: MutableSet<Long>) {
        /** The operation that created this tag, if the plan did. */
        var createdBy: Int? = null

        /** The operation that gave it its current name, if the plan did. */
        var renamedBy: Int? = null

        /** The last operation that changed its parents, if the plan did. */
        var placedBy: Int? = null
    }

    private class Model(tags: List<AiTagInfo>, graph: TagGraph, songsByTag: Map<Long, Set<Long>>) {
        val nodes = LinkedHashMap<AiTagRef, Node>()
        val edges = LinkedHashSet<Pair<Node, Node>>()

        init {
            tags.forEach {
                val ref = AiTagRef.Existing(it.id, it.name)
                nodes[ref] = Node(ref, it.name, it.isGroup, songsByTag[it.id].orEmpty().toMutableSet())
            }
            val byId = nodes.values.associateBy { (it.ref as AiTagRef.Existing).id }
            tags.forEach { tag ->
                graph.children(tag.id).forEach { child ->
                    val parent = byId[tag.id]
                    val node = byId[child]
                    if (parent != null && node != null) edges += parent to node
                }
            }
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

        fun remove(node: Node) {
            nodes.remove(node.ref)
            edges.removeAll { it.first === node || it.second === node }
        }
    }

    fun plan(
        ops: List<LibraryOp>,
        tags: List<AiTagInfo>,
        graph: TagGraph,
        songsByTag: Map<Long, Set<Long>>,
    ): List<PlannedEdit> {
        val model = Model(tags, graph, songsByTag)
        return ops.mapIndexedNotNull { index, op ->
            model.current = index
            model.deps.clear()
            val step = when (op) {
                is LibraryOp.Create -> create(model, op)
                is LibraryOp.Rename -> rename(model, op)
                is LibraryOp.Delete -> delete(model, op)
                is LibraryOp.Merge -> merge(model, op)
                is LibraryOp.Move -> move(model, op)
            }
            step?.let { PlannedEdit(index, it, op.reason.trim(), model.deps.toSet()) }
        }
    }

    private fun create(model: Model, op: LibraryOp.Create): LibraryStep? {
        val name = op.name.trim()
        if (TagNameValidator.validate(name, model.names()) != null) return null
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
        val node = model.find(op.tag) ?: return null
        val to = op.to.trim()
        if (to == node.name) return null
        if (TagNameValidator.validate(to, model.names(), renamingFrom = node.name) != null) return null
        val from = node.name
        node.name = to
        node.renamedBy = model.current
        return LibraryStep.Rename(node.ref, from, to)
    }

    private fun delete(model: Model, op: LibraryOp.Delete): LibraryStep? {
        val node = model.find(op.tag) ?: return null
        val step = LibraryStep.Delete(node.ref, node.name, node.songs.size, model.children(node).size)
        model.remove(node)
        return step
    }

    private fun merge(model: Model, op: LibraryOp.Merge): LibraryStep? {
        val found = op.tags.mapNotNull(model::find).distinct()
        if (found.isEmpty()) return null
        val existing = model.find(op.into)
        val target: Node
        val creates: Boolean
        if (existing != null) {
            target = existing
            creates = false
        } else {
            val name = op.into.trim()
            if (TagNameValidator.validate(name, model.names()) != null) return null
            // A new tag takes the place of the first tag merged into it.
            target = Node(AiTagRef.New(name), name, found.first().isGroup, mutableSetOf()).also { it.createdBy = model.current }
            creates = true
        }
        // Songs can't sit on groups, so only tags of the same kind merge.
        val sources = found.filter { it !== target && it.isGroup == target.isGroup }
        if (sources.isEmpty()) return null

        val newParents = if (creates) model.parents(sources.first()).filter { it !in sources } else emptyList()
        if (creates) {
            model.nodes[target.ref] = target
            newParents.forEach { model.edges += it to target }
        }
        val gained = sources.flatMapTo(HashSet()) { it.songs } - target.songs
        target.songs += gained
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
        sources.forEach(model::remove)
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
        val node = model.find(op.tag) ?: return null
        val current = model.parents(node)
        val remove = op.removeParents.mapNotNull(model::find).distinct().filter { it in current }
        remove.forEach { model.edges.remove(it to node) }
        val add = op.addParents.mapNotNull(model::find).distinct().filter { model.canLink(it, node) }
        add.forEach { model.edges += it to node }
        if (add.isEmpty() && remove.isEmpty()) return null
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
}
