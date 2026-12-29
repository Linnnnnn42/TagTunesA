package io.github.linnnnnn42.tagtunesa.domain

import java.util.Locale

/**
 * Zen mode, a focus timer in the style of the Pomodoro technique: phases of focus and rest with
 * bells between them, each phase with the music that plays anyway, a preset's, or none. [ZenFlow] is the order they
 * are set up in, [ZenSession] a running one.
 */
enum class ZenPhaseKind { Focus, Rest }

/**
 * A phase of a Zen session: focus or rest. [round] counts the focus phases so far, this one included;
 * a rest is in the round of the focus before it, or in the first. [index] is its place in the session,
 * from 0, which no other phase of it has: two rests in a row differ only in that. [block] is the
 * [ZenPhaseBlock] it plays.
 */
data class ZenPhase(val kind: ZenPhaseKind, val round: Int, val index: Int = 0, val block: Long = 0L)

/**
 * The two bells: by default the start bell opens a focus phase and the end bell closes one. A session
 * ended early rings an end bell.
 */
enum class ZenBellKind { Start, End }

/** A focus or rest phase as set up: how long it lasts, and its music (see [choice]). */
data class ZenStage(
    val minutes: Int,
    /** False for no music. */
    val music: Boolean = true,
    /** The preset whose songs play; null to keep what plays. */
    val presetId: Long? = null,
)

/** The music of a phase, as chosen. */
sealed interface ZenMusicChoice {
    /** Whatever plays goes on, and nothing starts by itself. */
    data object Keep : ZenMusicChoice

    data object None : ZenMusicChoice

    data class Preset(val id: Long) : ZenMusicChoice
}

/** The music chosen for the phase; a preset not among [presets] (it was deleted) counts as keeping what plays. */
fun ZenStage.choice(presets: Collection<Long>): ZenMusicChoice = when {
    !music -> ZenMusicChoice.None
    presetId != null && presetId in presets -> ZenMusicChoice.Preset(presetId)
    else -> ZenMusicChoice.Keep
}

fun ZenStage.with(choice: ZenMusicChoice): ZenStage =
    copy(music = choice != ZenMusicChoice.None, presetId = (choice as? ZenMusicChoice.Preset)?.id)

/** A bell as set up: on or off, and its sound, the built-in one unless a system sound was picked. */
data class ZenBell(
    val enabled: Boolean = true,
    /** A system sound (a `content://` uri from the ringtone picker); null for the built-in bell. */
    val soundUri: String? = null,
    /** The system sound's name, as the picker gave it, to show without looking it up again. */
    val soundName: String? = null,
)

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

/** The rules of how many times a flow is gone through. */
object ZenRounds {
    const val MIN = 1
    const val MAX = 12
    const val DEFAULT = 4

    fun stepUp(times: Int): Int = (times + 1).coerceIn(MIN, MAX)

    fun stepDown(times: Int): Int = (times - 1).coerceIn(MIN, MAX)
}

/**
 * A running Zen session, going through [flow] as it was at the start: which phase it is in and how
 * much of it is left. Pure: the time comes in as [now], a monotonic clock in milliseconds
 * (`SystemClock.elapsedRealtime`, which goes on while the phone sleeps), so it can be tested without
 * waiting.
 *
 * A phase starts the moment the one before it ends (or is skipped); whoever runs it may hold its
 * clock (pause it) while the music fades and the bells ring, so it begins after them. Pausing stops the
 * clock; skipping or ending works paused or not, and a phase skipped to starts running.
 */
class ZenSession(private val flow: ZenFlow) {
    init {
        require(flow.hasFocus) { "Nothing to focus on" }
    }

    /** The changes to come, worked out as they do: without a limit they never end. */
    private val changes = ZenWalk.changes(flow).iterator()

    /** How many focus phases the session has; null without a limit. */
    val rounds: Int? = ZenWalk.rounds(flow)

    /** Whether ending the session early rings a bell: the flow has an end bell that is on. */
    val endRings: Boolean = ZenWalk.endBellAfter(flow, from = 0L) != null

    /** The change out of the current phase; null once finished. */
    private var ahead: ZenChange? = changes.next()

    var phase: ZenPhase? = null
        private set

    /** The phase after the current one (the first, before the start); null when there is none. */
    val next: ZenPhase? get() = ahead?.to

    var finished = false
        private set

    /** When the running phase started, less the time it spent paused; null while paused. */
    private var runningSince: Long? = null

    /** Time the phase had run up to its last pause. */
    private var elapsedBeforePause = 0L

    /** Focus time that ran in the focus phases already left (skipped ones only as far as they ran). */
    private var focusBeforeMs = 0L

    /** The same for all the phases already left, rests included. */
    private var totalBeforeMs = 0L

    val started: Boolean get() = phase != null || finished

    val paused: Boolean get() = phase != null && !finished && runningSince == null

    /** The length of the current phase. */
    val phaseMs: Long get() = lengthOf(phase)

    fun start(now: Long): ZenChange {
        check(!started) { "Already started" }
        return advance(now)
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

    /**
     * The time the session has run at [now]: every phase so far, focus or rest, as far as it ran; time
     * paused (or held between phases) doesn't count. It never goes back, and stays once finished.
     */
    fun totalMs(now: Long): Long = totalBeforeMs + ranMs(now)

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

    /** The change to make now that time has passed: to the next phase once this one is over, else null. */
    fun tick(now: Long): ZenChange? {
        if (phase == null || finished || paused) return null
        return if (remainingMs(now) <= 0L) advance(now) else null
    }

    /** Ends the current phase early and moves on, as when its time is up. */
    fun skip(now: Long): ZenChange? {
        if (phase == null || finished) return null
        return advance(now)
    }

    /**
     * Ends the session at [now], with the next end bell of the flow (see [ZenWalk.endBellAfter]) after
     * the phase it is in, or after [leaving] when it is still on its way out of that one. Null if it
     * already ended.
     */
    fun end(now: Long, leaving: ZenPhase? = null): ZenChange? {
        val from = phase ?: return null
        if (finished) return null
        leave(now)
        finish()
        return ZenChange(from, null, listOfNotNull(ZenWalk.endBellAfter(flow, (leaving ?: from).block)))
    }

    private fun advance(now: Long): ZenChange {
        val change = checkNotNull(ahead)
        leave(now)
        if (change.to == null) finish() else enter(change.to, now)
        return change
    }

    /** How long the current phase has run, at most its length. */
    private fun ranMs(now: Long): Long = elapsedMs(now).coerceAtMost(phaseMs)

    /** The current phase is left at [now]: the time it ran is the session's, and a focus phase's its focus too. */
    private fun leave(now: Long) {
        val ran = ranMs(now)
        totalBeforeMs += ran
        if (phase?.kind == ZenPhaseKind.Focus) focusBeforeMs += ran
    }

    private fun enter(next: ZenPhase, now: Long) {
        phase = next
        ahead = changes.next()
        elapsedBeforePause = 0L
        runningSince = now
    }

    private fun finish() {
        finished = true
        ahead = null
        runningSince = null
        elapsedBeforePause = 0L
    }

    /** The length of [phase] (0 for none). */
    fun lengthOf(phase: ZenPhase?): Long {
        val block = phase?.let { flow.phaseBlock(it.block) } ?: return 0L
        return ZenDurations.clamp(block.stage.minutes) * 60_000L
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
