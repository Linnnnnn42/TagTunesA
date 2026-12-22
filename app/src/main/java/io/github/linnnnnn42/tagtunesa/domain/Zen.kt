package io.github.linnnnnn42.tagtunesa.domain

import java.util.Locale

/**
 * Zen mode, a focus timer in the style of the Pomodoro technique: rounds of
 * start bell -> focus -> end bell -> rest, each phase with music from a preset or in silence.
 */
enum class ZenPhaseKind { Focus, Rest }

/**
 * A phase of a Zen session: focus or rest. [round] counts the focus phases so far, this one included;
 * a rest is in the round of the focus before it, or in the first. [index] is its place in the session,
 * from 0, which no other phase of it has: two rests in a row differ only in that. [block] is the
 * [ZenPhaseBlock] it plays.
 */
data class ZenPhase(val kind: ZenPhaseKind, val round: Int, val index: Int = 0, val block: Long = 0L)

/** The two bells: the start bell opens a focus phase, the end bell closes one (and the session). */
enum class ZenBellKind { Start, End }

/** A focus or rest phase as set up: how long it lasts, and the preset it plays, if any. */
data class ZenStage(
    val minutes: Int,
    val music: Boolean = true,
    /** The preset whose songs play; null when none was picked (or it was deleted). */
    val presetId: Long? = null,
)

/** A bell as set up: on or off, and its sound, the built-in one unless a system sound was picked. */
data class ZenBell(
    val enabled: Boolean = true,
    /** A system sound (a `content://` uri from the ringtone picker); null for the built-in bell. */
    val soundUri: String? = null,
    /** The system sound's name, as the picker gave it, to show without looking it up again. */
    val soundName: String? = null,
)

/** Everything the Zen setup page sets up. It is kept, and comes back next time. */
data class ZenConfig(
    val focus: ZenStage = ZenStage(ZenDurations.DEFAULT_FOCUS),
    val rest: ZenStage = ZenStage(ZenDurations.DEFAULT_REST),
    val startBell: ZenBell = ZenBell(),
    val endBell: ZenBell = ZenBell(),
    /** How many rounds; null for no limit. */
    val rounds: Int? = ZenRounds.DEFAULT,
) {
    fun stage(kind: ZenPhaseKind): ZenStage = if (kind == ZenPhaseKind.Focus) focus else rest

    fun bell(kind: ZenBellKind): ZenBell = if (kind == ZenBellKind.Start) startBell else endBell
}

/** The rules of a phase's length, in minutes. */
object ZenDurations {
    const val MIN = 1
    const val MAX = 180
    const val STEP = 5
    const val DEFAULT_FOCUS = 50
    const val DEFAULT_REST = 10

    fun default(kind: ZenPhaseKind): Int = if (kind == ZenPhaseKind.Focus) DEFAULT_FOCUS else DEFAULT_REST

    /** One tap on +: the next multiple of [STEP] up, at most [MAX]. */
    fun stepUp(minutes: Int): Int = ((minutes.coerceIn(MIN, MAX) / STEP + 1) * STEP).coerceAtMost(MAX)

    /** One tap on −: the next multiple of [STEP] down, at least [MIN]. */
    fun stepDown(minutes: Int): Int = (((minutes.coerceIn(MIN, MAX) - 1) / STEP) * STEP).coerceAtLeast(MIN)

    /** Minutes typed in: a whole number from [MIN] to [MAX], or null. */
    fun parse(text: String): Int? {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.length > 4 || !trimmed.all { it in '0'..'9' }) return null
        return trimmed.toInt().takeIf { it in MIN..MAX }
    }

    /** A stored value, put back in range. */
    fun clamp(minutes: Int): Int = minutes.coerceIn(MIN, MAX)
}

/** The rules of the number of rounds. */
object ZenRounds {
    const val MIN = 1
    const val MAX = 12
    const val DEFAULT = 4

    fun stepUp(rounds: Int): Int = (rounds + 1).coerceIn(MIN, MAX)

    fun stepDown(rounds: Int): Int = (rounds - 1).coerceIn(MIN, MAX)
}

/** The order of the phases: focus 1, rest 1, focus 2, ...; the session ends after the last focus. */
object ZenSchedule {
    val FIRST = ZenPhase(ZenPhaseKind.Focus, 1)

    /** The phase after [phase], or null when [phase] was the last; [rounds] null for no limit. */
    fun next(phase: ZenPhase, rounds: Int?): ZenPhase? = when (phase.kind) {
        ZenPhaseKind.Focus ->
            if (rounds != null && phase.round >= rounds) null else ZenPhase(ZenPhaseKind.Rest, phase.round)
        ZenPhaseKind.Rest -> ZenPhase(ZenPhaseKind.Focus, phase.round + 1)
    }

    /** The bell that rings before [phase] begins: the start bell before focus, else the end bell. */
    fun bellBefore(phase: ZenPhase?): ZenBellKind =
        if (phase?.kind == ZenPhaseKind.Focus) ZenBellKind.Start else ZenBellKind.End
}

/**
 * A change from one phase to the next that the session asks for: [from] null at the start, [to]
 * null at the end. [bell] is the bell to ring between them.
 */
data class ZenStep(val from: ZenPhase?, val to: ZenPhase?, val bell: ZenBellKind)

/**
 * A running Zen session: which phase it is in and how much of it is left. Pure: the time comes in
 * as [now], a monotonic clock in milliseconds (`SystemClock.elapsedRealtime`, which goes on while
 * the phone sleeps), so it can be tested without waiting.
 *
 * A phase starts the moment the one before it ends (or is skipped); whoever runs it may hold its
 * clock (pause it) while the music fades and the bell rings, so it begins after them. Pausing stops the clock; skipping or ending works paused
 * or not, and a phase skipped to starts running.
 */
class ZenSession(
    private val focusMs: Long,
    private val restMs: Long,
    val rounds: Int?,
) {
    init {
        require(focusMs > 0 && restMs > 0) { "Phases need a length" }
        require(rounds == null || rounds >= 1) { "At least one round" }
    }

    var phase: ZenPhase? = null
        private set

    var finished = false
        private set

    /** When the running phase started, less the time it spent paused; null while paused. */
    private var runningSince: Long? = null

    /** Time the phase had run up to its last pause. */
    private var elapsedBeforePause = 0L

    /** Focus time that ran in the focus phases already left (skipped ones only as far as they ran). */
    private var focusBeforeMs = 0L

    val started: Boolean get() = phase != null || finished

    val paused: Boolean get() = phase != null && !finished && runningSince == null

    /** The length of the current phase. */
    val phaseMs: Long get() = lengthOf(phase)

    fun start(now: Long): ZenStep {
        check(!started) { "Already started" }
        enter(ZenSchedule.FIRST, now)
        return ZenStep(null, ZenSchedule.FIRST, ZenBellKind.Start)
    }

    fun elapsedMs(now: Long): Long {
        if (phase == null || finished) return 0L
        val since = runningSince
        return if (since == null) elapsedBeforePause else elapsedBeforePause + (now - since).coerceAtLeast(0L)
    }

    /**
     * The time spent in focus in this session at [now]: every focus phase so far as far as it ran,
     * the current one included; time paused, and rests, don't count.
     */
    fun focusMs(now: Long): Long = focusBeforeMs + if (phase?.kind == ZenPhaseKind.Focus) ranMs(now) else 0L

    fun remainingMs(now: Long): Long =
        if (phase == null || finished) 0L else (phaseMs - elapsedMs(now)).coerceAtLeast(0L)

    fun pause(now: Long) {
        val since = runningSince ?: return
        if (finished) return
        elapsedBeforePause += (now - since).coerceAtLeast(0L)
        runningSince = null
    }

    fun resume(now: Long) {
        if (phase == null || finished || runningSince != null) return
        runningSince = now
    }

    /** The step to take now that time has passed: the next phase once this one is over, else null. */
    fun tick(now: Long): ZenStep? {
        if (phase == null || finished || paused) return null
        return if (remainingMs(now) <= 0L) advance(now) else null
    }

    /** Ends the current phase early and moves on, as when its time is up. */
    fun skip(now: Long): ZenStep? {
        if (phase == null || finished) return null
        return advance(now)
    }

    /** Ends the session at [now]; null if it already ended. */
    fun end(now: Long): ZenStep? {
        val from = phase ?: return null
        if (finished) return null
        leave(now)
        finish()
        return ZenStep(from, null, ZenBellKind.End)
    }

    private fun advance(now: Long): ZenStep {
        val from = checkNotNull(phase)
        leave(now)
        val next = ZenSchedule.next(from, rounds)
        if (next == null) {
            finish()
            return ZenStep(from, null, ZenBellKind.End)
        }
        enter(next, now)
        return ZenStep(from, next, ZenSchedule.bellBefore(next))
    }

    /** How long the current phase has run, at most its length. */
    private fun ranMs(now: Long): Long = elapsedMs(now).coerceAtMost(phaseMs)

    /** The current phase is left at [now]: a focus phase adds the time it ran to the session's focus. */
    private fun leave(now: Long) {
        if (phase?.kind == ZenPhaseKind.Focus && !finished) focusBeforeMs += ranMs(now)
    }

    private fun enter(next: ZenPhase, now: Long) {
        phase = next
        elapsedBeforePause = 0L
        runningSince = now
    }

    private fun finish() {
        finished = true
        runningSince = null
        elapsedBeforePause = 0L
    }

    /** The length of [phase] (0 for none). */
    fun lengthOf(phase: ZenPhase?): Long = when (phase?.kind) {
        ZenPhaseKind.Focus -> focusMs
        ZenPhaseKind.Rest -> restMs
        null -> 0L
    }

    companion object {
        fun of(config: ZenConfig): ZenSession = ZenSession(
            focusMs = ZenDurations.clamp(config.focus.minutes) * 60_000L,
            restMs = ZenDurations.clamp(config.rest.minutes) * 60_000L,
            rounds = config.rounds,
        )
    }
}

/**
 * "18:42" (or "1:05:00" past an hour) for a time left, rounded up to the second; with [roundUp]
 * false, for a time gone, rounded down, so that the two always add up to the phase.
 */
fun zenClock(ms: Long, roundUp: Boolean = true): String {
    val total = (ms.coerceAtLeast(0L) + if (roundUp) 999L else 0L) / 1000L
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.ROOT, "%02d:%02d", m, s)
}
