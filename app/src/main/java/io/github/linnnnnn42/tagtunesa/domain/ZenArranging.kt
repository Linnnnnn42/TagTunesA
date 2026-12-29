package io.github.linnnnnn42.tagtunesa.domain

/**
 * A row of a flow laid out as one list, as the setup page shows it: a block, or the head or foot of
 * a loop, with the loop's blocks between the two. Moving a block among the rows takes it into and
 * out of loops.
 */
sealed interface ZenRow {
    /** Its own in the flow, and the same wherever it moves. */
    val key: String

    data class Block(val block: ZenBlock) : ZenRow {
        override val key get() = "block ${block.id}"
    }

    data class LoopHead(val id: Long, val times: Int) : ZenRow {
        override val key get() = "loop $id"
    }

    data class LoopFoot(val id: Long) : ZenRow {
        override val key get() = "end of loop $id"
    }
}

/** A flow as [ZenRow]s, and moving them about. A loop moves by its head, whole. */
object ZenRows {
    fun of(items: List<ZenItem>): List<ZenRow> = items.flatMap { item ->
        when (item) {
            is ZenBlock -> listOf(ZenRow.Block(item))
            is ZenLoop -> buildList<ZenRow> {
                add(ZenRow.LoopHead(item.id, item.times))
                item.blocks.forEach { add(ZenRow.Block(it)) }
                add(ZenRow.LoopFoot(item.id))
            }
        }
    }

    /** The flow's items that [rows] show; a loop left empty is gone. */
    fun items(rows: List<ZenRow>): List<ZenItem> = buildList {
        var head: ZenRow.LoopHead? = null
        val inside = ArrayList<ZenBlock>()
        for (row in rows) {
            val loop = head
            when (row) {
                is ZenRow.Block -> if (loop == null) add(row.block) else inside += row.block
                is ZenRow.LoopHead -> head = row
                is ZenRow.LoopFoot -> {
                    if (loop != null && inside.isNotEmpty()) add(ZenLoop(loop.id, inside.toList(), loop.times))
                    inside.clear()
                    head = null
                }
            }
        }
    }

    /** The rows that move with the one of [key]: itself, or for a loop's head the whole loop; empty for no such row. */
    fun span(rows: List<ZenRow>, key: String): IntRange {
        val at = rows.indexOfFirst { it.key == key }
        if (at < 0) return IntRange.EMPTY
        val head = rows[at] as? ZenRow.LoopHead ?: return at..at
        return at..rows.indexOfFirst { it is ZenRow.LoopFoot && it.id == head.id }
    }

    /**
     * Where the row of [key] can go: places among the other rows, each the number of them before it.
     * A block can go anywhere, a loop anywhere but into another one.
     */
    fun slots(rows: List<ZenRow>, key: String): List<Int> {
        val span = span(rows, key)
        val rest = rows.filterIndexed { index, _ -> index !in span }
        if (rows.getOrNull(span.first) !is ZenRow.LoopHead) return (0..rest.size).toList()
        return (0..rest.size).filter { slot ->
            // Inside a loop, the next head or foot is a foot.
            rest.drop(slot).firstOrNull { it !is ZenRow.Block } !is ZenRow.LoopFoot
        }
    }

    /** [rows] with the one of [key] (and what moves with it) at [slot] among the others. */
    fun move(rows: List<ZenRow>, key: String, slot: Int): List<ZenRow> {
        val span = span(rows, key)
        if (span.isEmpty()) return rows
        val rest = rows.filterIndexed { index, _ -> index !in span }
        val at = slot.coerceIn(0, rest.size)
        return rest.take(at) + rows.slice(span) + rest.drop(at)
    }

    /**
     * [rows] with the one of [key] a place further [up] or down: past the row there, or over the edge
     * of a loop; null when there is no further to go.
     */
    fun step(rows: List<ZenRow>, key: String, up: Boolean): List<ZenRow>? {
        val now = span(rows, key).takeUnless { it.isEmpty() }?.first ?: return null
        val slots = slots(rows, key)
        val slot = (if (up) slots.lastOrNull { it < now } else slots.firstOrNull { it > now }) ?: return null
        return move(rows, key, slot)
    }

    /** The keys of the blocks that lie in a loop. */
    fun inLoops(rows: List<ZenRow>): Set<String> = buildSet {
        var inside = false
        for (row in rows) when (row) {
            is ZenRow.LoopHead -> inside = true
            is ZenRow.LoopFoot -> inside = false
            is ZenRow.Block -> if (inside) add(row.key)
        }
    }
}

private fun ZenFlow.newId(): Long = maxOf(items.maxOfOrNull { it.id } ?: 0L, blocks.maxOfOrNull { it.id } ?: 0L) + 1

/** How many more blocks fit in the flow. */
val ZenFlow.room: Int get() = (ZenFlow.MAX_BLOCKS - blocks.size).coerceAtLeast(0)

/** A phase of [kind] added at the end, with the default length; as it is when full. */
fun ZenFlow.addPhase(kind: ZenPhaseKind): ZenFlow =
    if (room < 1) this else copy(items = items + ZenPhaseBlock(newId(), kind))

/**
 * A bell added at the end: an end bell after a focus phase, or else a start bell. As it is when full.
 */
fun ZenFlow.addBell(): ZenFlow {
    if (room < 1) return this
    val afterFocus = blocks.lastOrNull { it is ZenPhaseBlock }?.isFocus == true
    return copy(items = items + ZenBellBlock(newId(), if (afterFocus) ZenBellKind.End else ZenBellKind.Start))
}

/** The blocks a new loop comes with: a focus and a break. */
const val ZEN_NEW_LOOP_BLOCKS = 2

/** A loop added at the end, with a focus and a break in it; as it is when they don't fit. */
fun ZenFlow.addLoop(): ZenFlow {
    if (room < ZEN_NEW_LOOP_BLOCKS) return this
    val id = newId()
    val blocks = listOf(ZenPhaseBlock(id + 1, ZenPhaseKind.Focus), ZenPhaseBlock(id + 2, ZenPhaseKind.Rest))
    return copy(items = items + ZenLoop(id, blocks))
}

/** The flow without the block or loop [id], a loop with all its blocks; a loop left empty goes too. */
fun ZenFlow.remove(id: Long): ZenFlow = copy(
    items = items.filter { it.id != id }.mapNotNull { item ->
        if (item !is ZenLoop) item
        else item.copy(blocks = item.blocks.filter { it.id != id }).takeIf { it.blocks.isNotEmpty() }
    },
)

/** The flow with the loop [id] gone and its blocks in its place. */
fun ZenFlow.unwrap(id: Long): ZenFlow = copy(
    items = items.flatMap { item -> if (item is ZenLoop && item.id == id) item.blocks else listOf(item) },
)

/** The flow with the block [id] changed by [change]. */
fun ZenFlow.updateBlock(id: Long, change: (ZenBlock) -> ZenBlock): ZenFlow = copy(
    items = items.map { item ->
        when (item) {
            is ZenBlock -> if (item.id == id) change(item) else item
            is ZenLoop -> item.copy(blocks = item.blocks.map { if (it.id == id) change(it) else it })
        }
    },
)

/** The flow with no preset picked in any of its phases: those that had one keep what plays. */
fun ZenFlow.withoutPresets(): ZenFlow = blocks.fold(this) { flow, block ->
    flow.updateBlock(block.id) { if (it is ZenPhaseBlock) it.copy(stage = it.stage.copy(presetId = null)) else it }
}

/** The flow with the loop [id] going round [times] times. */
fun ZenFlow.setTimes(id: Long, times: Int): ZenFlow = copy(
    items = items.map { if (it is ZenLoop && it.id == id) it.copy(times = times.coerceIn(ZenLoops.MIN, ZenLoops.MAX)) else it },
)
