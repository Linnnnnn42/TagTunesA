package io.github.linnnnnn42.tagtunesa.domain

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

/**
 * How the running Zen page shows the time, in the order they are swiped through; the first is the
 * default. Each style draws one number, the phase's progress (see [ZenProgress]): the same progress
 * always draws the same picture, so a style needs no clock of its own and stands still while paused.
 */
enum class ZenStyle {
    /** The time in digits, in a ring. */
    Digits,

    /** A wall of small squares filling up one by one, like a contribution graph. */
    Wall,

    /** A nine-nines winter chart, coloured in 81 steps: one of the [XiaohanChart]s. */
    WinterChart,
    ;

    companion object {
        val DEFAULT = Digits

        /** A stored name; the default for none or one this build doesn't know. Each chart was a style of its own once. */
        fun fromName(name: String?): ZenStyle = entries.firstOrNull { it.name == name }
            ?: if (XiaohanChart.entries.any { it.name == name }) WinterChart else DEFAULT
    }
}

/** The pictures of the winter chart style, one at a time, see [Xiaohan]; the first is the default. */
enum class XiaohanChart {
    /** A plum branch whose 81 petals are coloured one by one. */
    Plum,

    /** Nine characters of nine strokes, coloured stroke by stroke. */
    Characters,
    ;

    /** The one a tap on this one shows. */
    val other: XiaohanChart get() = if (this == Plum) Characters else Plum

    companion object {
        val DEFAULT = Plum

        fun fromName(name: String?): XiaohanChart = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** What the digits count in a phase: the time left, or the time gone. The phase lasts as long either way. */
enum class ZenClockMode {
    Remaining,
    Elapsed,
    ;

    companion object {
        val DEFAULT = Remaining

        fun fromName(name: String?): ZenClockMode = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** How the running Zen page looks, as last left. Not part of the setup: it changes nothing in a session. */
data class ZenDisplay(
    val style: ZenStyle = ZenStyle.DEFAULT,
    val clock: ZenClockMode = ZenClockMode.DEFAULT,
    /** The picture the winter chart shows. */
    val chart: XiaohanChart = XiaohanChart.DEFAULT,
    /** The screen stays on while the page or the full player shows a session that isn't paused. */
    val keepScreenOn: Boolean = false,
) {
    companion object {
        /** From the stored names, each null if there is none. Before [chart] was kept on its own, the style's name told it. */
        fun of(style: String?, clock: String?, chart: String?, keepScreenOn: Boolean?) = ZenDisplay(
            style = ZenStyle.fromName(style),
            clock = ZenClockMode.fromName(clock),
            chart = XiaohanChart.fromName(chart ?: style),
            keepScreenOn = keepScreenOn ?: false,
        )
    }
}

/** A phase's progress: how much of it has gone, from 0 (just begun) to 1 (over). */
object ZenProgress {
    /** The progress of a phase of [phaseMs] with [remainingMs] left; 0 for a phase without a length. */
    fun of(phaseMs: Long, remainingMs: Long): Float {
        if (phaseMs <= 0L) return 0f
        val elapsed = (phaseMs - remainingMs).coerceIn(0L, phaseMs)
        return (elapsed.toDouble() / phaseMs).toFloat()
    }

    /**
     * How full unit [index] (from 0) of [units] is at [progress], for a style made of units filling
     * one after another (a wall's squares, say): 1 for those already full, 0 for those still to
     * come, and the share of its own time gone for the one filling now.
     */
    fun unitFill(progress: Float, units: Int, index: Int): Float {
        if (units <= 0) return 0f
        return (progress.coerceIn(0f, 1f).toDouble() * units - index).coerceIn(0.0, 1.0).toFloat()
    }

    /** The number of units full at [progress]: the one filling now is this one (from 0). */
    fun fullUnits(progress: Float, units: Int): Int =
        floor(progress.coerceIn(0f, 1f).toDouble() * units).toInt().coerceIn(0, units)

    /** The fewest milliseconds between two looks at the clock: about a frame. */
    const val MIN_TICK_MS = 16L

    /** The most: once a second, as the digits change. */
    const val MAX_TICK_MS = 1_000L

    /**
     * How often a style's picture should be redrawn for a phase of [phaseMs]: often enough that
     * [steps] redraws span the phase (so a unit deepens smoothly), between [MIN_TICK_MS] and [most].
     */
    fun tickMs(phaseMs: Long, steps: Int, most: Long = MAX_TICK_MS): Long =
        if (steps <= 0) MAX_TICK_MS else (phaseMs / steps).coerceIn(MIN_TICK_MS, most)

    /**
     * The steps each unit of a style gets as it fills: each changes its colour by a 128th of the
     * way, too little to see, so its deepening looks smooth.
     */
    const val STEPS_PER_UNIT = 128

    /**
     * Below this a style is redrawn on every frame instead: a unit that fills in a few seconds
     * deepens most smoothly in step with the screen, not at a rate of its own that beats against it.
     */
    const val FRAME_TICK_MS = 50L

    /** Whether a style of [units] units in a phase of [phaseMs] is best redrawn on every frame. */
    fun everyFrame(phaseMs: Long, units: Int): Boolean =
        units > 0 && phaseMs / (units.toLong() * STEPS_PER_UNIT) < FRAME_TICK_MS

    /**
     * How often a style of [units] units should be redrawn in a phase of [phaseMs]: [STEPS_PER_UNIT]
     * times per unit, within the bounds of [tickMs]; once a second while the units aren't known yet.
     */
    fun tickMsForUnits(phaseMs: Long, units: Int, most: Long = MAX_TICK_MS): Long = tickMs(phaseMs, units * STEPS_PER_UNIT, most)

    /**
     * How long a phase cut short (skipped, or left as the session is ended) takes to fill the rest
     * of its way, quickly, like fast-forward: a style shows it filling rather than jumping to full.
     */
    const val SWEEP_MS = 800L

    /** Less than this left to fill isn't worth a sweep: a phase that ran out jumps its last bit. */
    const val SWEEP_MIN = 0.01f

    /**
     * The progress [t] (0 to 1) of the way through a sweep from [from] to [to]: fast at first,
     * easing out, so the unit filling finishes and the ones after it follow ever more gently.
     */
    fun sweep(from: Float, to: Float, t: Float): Float {
        val left = 1f - t.coerceIn(0f, 1f)
        return from + (to - from) * (1f - left * left * left)
    }

    /**
     * How long a full wall (or any style) takes to clear itself for the next phase, like a rewind:
     * clearly quicker than [SWEEP_MS].
     */
    const val CLEAR_MS = 400L

    /** The way through a clearing at [t] (0 to 1): from 1 down to 0, easing in and out. */
    fun clear(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        val eased = if (x < 0.5f) 4f * x * x * x else 1f - (2f - 2f * x).let { it * it * it } / 2f
        return 1f - eased
    }

    /**
     * How long leaving a phase, for the next one or as the session ends, takes on screen when it was
     * left at [from]: a sweep to full if it was cut short, then, if [clears] (another phase follows),
     * a clearing; times stretched by the system's animation [scale].
     */
    fun changeMs(from: Float, clears: Boolean, scale: Float): Long {
        val sweep = if (1f - from >= SWEEP_MIN) SWEEP_MS else 0L
        val clear = if (clears) CLEAR_MS else 0L
        return ((sweep + clear) * scale).toLong()
    }

    /**
     * The progress shown [elapsedMs] into the change from a phase left at [from] (see [changeMs]):
     * sweeping up to full, then clearing down to empty if [clears], and staying there. The sweep is
     * the same either way, so a change under way as the session is ended goes on filling unbroken.
     */
    fun change(from: Float, elapsedMs: Long, clears: Boolean, scale: Float): Float {
        if (scale <= 0f) return if (clears) 0f else 1f
        val sweep = (if (1f - from >= SWEEP_MIN) SWEEP_MS else 0L) * scale
        val t = elapsedMs.coerceAtLeast(0L).toFloat()
        if (t < sweep) return sweep(from, 1f, t / sweep)
        if (!clears) return 1f
        return clear((t - sweep) / (CLEAR_MS * scale))
    }

    /** How long a phase that had begun before a style could show it takes to catch up, from empty. */
    const val CATCH_UP_MS = 400L

    /**
     * What is shown of a phase at [progress] while a style catches up with it: [gap] behind (the
     * progress it had when the style, empty, began to show it) at first, and level with it as [t]
     * goes from 0 to 1.
     */
    fun catchUp(progress: Float, gap: Float, t: Float): Float =
        (progress - (gap - sweep(0f, gap, t))).coerceIn(0f, 1f)
}

/**
 * The progress a style shows, held so that it never goes back within a phase: a new look at the
 * clock (a new state from the session, say) that lands a little earlier than the last one can't
 * lighten the unit filling. A new phase starts afresh.
 */
class ZenProgressHold {
    private var phase: ZenPhase? = null

    /** The progress shown last. */
    var shown: Float = 0f
        private set

    /** What was shown last of [phase]; null if that was another phase, or nothing yet. */
    fun shownIn(phase: ZenPhase): Float? = if (phase == this.phase) shown else null

    /**
     * Shows [progress] of [phase] as it is, even if less than before: for the change to the next
     * phase, which clears the wall on purpose. The hold holds only within a running phase.
     */
    fun place(phase: ZenPhase, progress: Float): Float {
        shown = progress
        this.phase = phase
        return shown
    }

    /** Shows [progress] of [phase]: no less than before, if it is the same phase. */
    fun show(phase: ZenPhase, progress: Float): Float {
        shown = if (phase == this.phase) maxOf(shown, progress) else progress
        this.phase = phase
        return shown
    }
}

/**
 * A contribution wall's layout: [rows] rows of [columns] squares of [cell] pixels, [gap] pixels
 * apart, [width] by [height] in all.
 */
data class ZenWallLayout(val columns: Int, val rows: Int, val cell: Float, val gap: Float) {
    val cells: Int get() = columns * rows
    val width: Float get() = columns * cell + (columns - 1) * gap
    val height: Float get() = rows * cell + (rows - 1) * gap

    /** The column and row of square [index], counted along each row first, top row first. */
    fun place(index: Int): Pair<Int, Int> = index % columns to index / columns
}

/**
 * The contribution wall: rows of squares filling the space they are given, filled along each row,
 * left to right, then the next row down. The whole phase fills the whole wall: each square is an
 * equal share of it, and the last one fills as the phase ends.
 */
object ZenWall {
    /** The fewest rows a wall has: in a low space the squares get smaller for them. */
    const val MIN_ROWS = 3

    /**
     * The wall for a space of [width] by [height] pixels: the fewest columns that span the width
     * with squares of at most [maxCell], but at least [minCell] when the width allows it, and as
     * many rows of them as the height takes. Upright that is a tall wall filling the space. Where
     * fewer than [MIN_ROWS] rows would fit (a phone sideways), the squares shrink until they do,
     * and as many columns as fit span the width. Squares are whole pixels, so all of them look
     * alike, and the wall may come out a few pixels smaller than the space.
     */
    fun layout(width: Float, height: Float, minCell: Float, maxCell: Float, gap: Float): ZenWallLayout {
        fun fit(space: Float, cell: Float) = floor((space + gap) / (cell + gap)).toInt()
        fun cellFor(columns: Int) = floor((width - (columns - 1) * gap) / columns)
        var columns = ceil((width + gap) / (maxCell + gap)).toInt().coerceAtLeast(1)
        while (columns > 1 && cellFor(columns) < minCell) columns--
        var cell = cellFor(columns).coerceAtLeast(1f)
        var rows = fit(height, cell)
        if (rows < MIN_ROWS) {
            // No wider than the space either; in a space too small even for that, fewer rows.
            cell = floor((height - (MIN_ROWS - 1) * gap) / MIN_ROWS)
                .coerceAtMost(floor(width))
                .coerceAtLeast(1f)
            rows = fit(height, cell).coerceIn(1, MIN_ROWS)
            columns = fit(width, cell).coerceAtLeast(1)
        }
        return ZenWallLayout(columns, rows, cell, gap)
    }
}

/**
 * The wall's caption counts a session's focus as contributions, one for each whole minute of it,
 * like a contribution graph's "1,006 contributions in the last year".
 */
object ZenContributions {
    fun of(focusMs: Long): Long = focusMs.coerceAtLeast(0L) / 60_000L

    /** "1,006": written the English way, as the whole caption is, whatever the app's language. */
    fun format(count: Long): String = NumberFormat.getIntegerInstance(Locale.US).format(count)
}
