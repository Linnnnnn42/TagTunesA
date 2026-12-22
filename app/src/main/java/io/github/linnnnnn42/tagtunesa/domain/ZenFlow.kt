package io.github.linnnnnn42.tagtunesa.domain

/** One entry of a [ZenFlow]: a block, or a loop around some blocks. [id] is its own within the flow. */
sealed interface ZenItem {
    val id: Long
}

/** A block: a phase or a bell. Loops hold only these, so a loop can't hold a loop. */
sealed interface ZenBlock : ZenItem

/** A focus phase or a break, with a length and music of its own. */
data class ZenPhaseBlock(
    override val id: Long,
    val kind: ZenPhaseKind,
    val stage: ZenStage = ZenStage(ZenDurations.default(kind)),
) : ZenBlock

/** A bell between two phases, or at either end of the session, with a sound of its own. */
data class ZenBellBlock(
    override val id: Long,
    val kind: ZenBellKind,
    val bell: ZenBell = ZenBell(),
) : ZenBlock

/** [blocks] gone through [times] times, one lap after another. */
data class ZenLoop(
    override val id: Long,
    val blocks: List<ZenBlock>,
    val times: Int = ZenLoops.DEFAULT,
) : ZenItem

/** The rules of the number of laps of a loop. */
object ZenLoops {
    const val MIN = 2
    const val MAX = 12
    const val DEFAULT = 2

    fun stepUp(times: Int): Int = (times + 1).coerceIn(MIN, MAX)

    fun stepDown(times: Int): Int = (times - 1).coerceIn(MIN, MAX)
}

/**
 * A Zen session as set up: its blocks in order, the whole of them gone through [repeats] times,
 * or until ended when null. It is kept, and comes back next time. See [ZenWalk] for the phases and
 * bells it makes.
 */
data class ZenFlow(
    val items: List<ZenItem> = DEFAULT_ITEMS,
    val repeats: Int? = ZenRounds.DEFAULT,
) {
    /** All its blocks in order, those in loops included, each once. */
    val blocks: List<ZenBlock> by lazy {
        items.flatMap {
            when (it) {
                is ZenBlock -> listOf(it)
                is ZenLoop -> it.blocks
            }
        }
    }

    /** Whether a session can start: there is something to focus on. */
    val hasFocus: Boolean get() = blocks.any { it.isFocus }

    /** The phase block [id]; null when there is none. */
    fun phaseBlock(id: Long): ZenPhaseBlock? = blocks.firstOrNull { it.id == id } as? ZenPhaseBlock

    companion object {
        /** The most blocks a flow has, those in loops included. */
        const val MAX_BLOCKS = 30

        /** Start bell, focus, end bell, break: a round of the Pomodoro technique. */
        fun classic(
            startBell: ZenBell = ZenBell(),
            focus: ZenStage = ZenStage(ZenDurations.DEFAULT_FOCUS),
            endBell: ZenBell = ZenBell(),
            rest: ZenStage = ZenStage(ZenDurations.DEFAULT_REST),
            repeats: Int? = ZenRounds.DEFAULT,
        ) = ZenFlow(
            listOf(
                ZenBellBlock(1, ZenBellKind.Start, startBell),
                ZenPhaseBlock(2, ZenPhaseKind.Focus, focus),
                ZenBellBlock(3, ZenBellKind.End, endBell),
                ZenPhaseBlock(4, ZenPhaseKind.Rest, rest),
            ),
            repeats,
        )

        private val DEFAULT_ITEMS = classic().items
    }
}

internal val ZenBlock.isFocus: Boolean get() = this is ZenPhaseBlock && kind == ZenPhaseKind.Focus

/**
 * A change from one phase to the next that a session goes through: [from] null at the start, [to]
 * null at the end. [bells] ring between them, one after another; those turned off are left out.
 */
data class ZenChange(val from: ZenPhase?, val to: ZenPhase?, val bells: List<ZenBellBlock>)

/** Goes through a [ZenFlow]: the phases and bells of the session it makes, in order. */
object ZenWalk {
    /**
     * Every change of the session, from the one into its first phase to the one out of its last.
     * Worked out one at a time: without a limit it never ends. Nothing for a flow without a focus
     * block, which can't be started.
     *
     * Breaks that [isLeftOut] says so are passed over. Of the bells around them, those before the
     * first such break ring, or, when there are none, those after it.
     */
    fun changes(flow: ZenFlow): Sequence<ZenChange> = sequence {
        if (!flow.hasFocus) return@sequence
        var from: ZenPhase? = null
        var index = 0
        var focuses = 0
        var bells = emptyList<ZenBellBlock>()
        // A break was left out, and bells before it stand for the ones after it too.
        var belled = false
        for (place in places(flow)) {
            when (val block = place.block) {
                is ZenBellBlock -> if (block.bell.enabled && !belled) bells = bells + block
                is ZenPhaseBlock -> {
                    if (isLeftOut(flow, place)) {
                        if (bells.isNotEmpty()) belled = true
                        continue
                    }
                    if (block.isFocus) focuses++
                    val to = ZenPhase(block.kind, round = focuses.coerceAtLeast(1), index = index++, block = block.id)
                    yield(ZenChange(from, to, bells))
                    from = to
                    bells = emptyList()
                    belled = false
                }
            }
        }
        yield(ZenChange(from, null, bells))
    }

    /** How many focus phases the session has in all; null without a limit. */
    fun rounds(flow: ZenFlow): Int? = flow.repeats?.let { repeats ->
        repeats * flow.items.sumOf { item ->
            when (item) {
                is ZenBlock -> if (item.isFocus) 1 else 0
                is ZenLoop -> item.times * item.blocks.count { it.isFocus }
            }
        }
    }

    /**
     * The breaks that never come, being left out each time (see [isLeftOut]). None in a flow
     * without a focus block: that isn't what keeps it from starting.
     */
    fun neverPlayed(flow: ZenFlow): Set<Long> {
        // Without a limit no pass is the last, so all of it comes.
        if (!flow.hasFocus || flow.repeats == null) return emptySet()
        // Two times through have both a last pass and one that isn't.
        val played = changes(flow.copy(repeats = flow.repeats.coerceAtMost(2))).mapNotNull { it.to?.block }.toSet()
        return flow.blocks.filter { it is ZenPhaseBlock && it.id !in played }.map { it.id }.toSet()
    }

    /**
     * The end bell that rings when the session is ended in block [from]: the next one that is on,
     * in the order they are set up, going on from the end to the start; null when there is none.
     */
    fun endBellAfter(flow: ZenFlow, from: Long): ZenBellBlock? {
        val blocks = flow.blocks
        val start = blocks.indexOfFirst { it.id == from } + 1
        return (blocks.drop(start) + blocks.take(start))
            .firstNotNullOfOrNull { block ->
                (block as? ZenBellBlock)?.takeIf { it.kind == ZenBellKind.End && it.bell.enabled }
            }
    }

    /** A [block] as the session comes to it: in [pass] of the flow, at [item], and [lap] of the loop there. */
    private class Place(val pass: Int, val item: Int, val lap: Int, val index: Int, val block: ZenBlock)

    private fun places(flow: ZenFlow): Sequence<Place> {
        val passes = flow.repeats?.let { (0 until it).asSequence() } ?: generateSequence(0) { it + 1 }
        return passes.flatMap { pass ->
            flow.items.asSequence().flatMapIndexed { at, item ->
                when (item) {
                    is ZenBlock -> sequenceOf(Place(pass, at, lap = 0, index = 0, block = item))
                    is ZenLoop -> (0 until item.times).asSequence().flatMap { lap ->
                        item.blocks.asSequence().mapIndexed { index, block -> Place(pass, at, lap, index, block) }
                    }
                }
            }
        }
    }

    /**
     * Whether the phase at [place] is a break that is left out:
     * - one after the session's last focus: a session never ends with a break;
     * - one at the end of a loop's last lap, when a break comes next: that one takes its place.
     */
    private fun isLeftOut(flow: ZenFlow, place: Place): Boolean {
        if (place.block.isFocus) return false
        val loop = flow.items[place.item] as? ZenLoop
        // A focus still to come in this lap, or in the laps after it.
        if (loop != null && loop.blocks.drop(place.index + 1).any { it.isFocus }) return false
        val lastLap = loop == null || place.lap == loop.times - 1
        if (!lastLap && loop.blocks.any { it.isFocus }) return false
        val after = flow.items.drop(place.item + 1)
        val lastPass = flow.repeats != null && place.pass >= flow.repeats - 1
        if (lastPass && after.none { it.hasFocus }) return true
        if (loop == null || !lastLap) return false
        val next = after.firstPhase() ?: flow.items.firstPhase()
        return next?.kind == ZenPhaseKind.Rest
    }

    private val ZenItem.hasFocus: Boolean
        get() = when (this) {
            is ZenBlock -> isFocus
            is ZenLoop -> blocks.any { it.isFocus }
        }

    private fun List<ZenItem>.firstPhase(): ZenPhaseBlock? = ZenFlow(this).blocks.firstNotNullOfOrNull { it as? ZenPhaseBlock }
}
