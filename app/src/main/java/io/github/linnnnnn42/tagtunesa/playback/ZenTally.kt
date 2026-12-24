package io.github.linnnnnn42.tagtunesa.playback

/**
 * Hands on the time a session runs, to be added to what Zen mode has run in all: a part at a time,
 * so that little is lost if the process is killed, and each part once.
 */
internal class ZenTally(private val onRan: (ms: Long) -> Unit) {
    /** How much of the session's time has been handed on. */
    private var handedOnMs = 0L

    /**
     * The session has run [totalMs] so far. What is new of it is handed on once it makes [PART_MS], or
     * right away with [all]: where the session stops for a while or for good.
     */
    fun note(totalMs: Long, all: Boolean = false) {
        val new = totalMs - handedOnMs
        if (new <= 0L || (!all && new < PART_MS)) return
        handedOnMs = totalMs
        onRan(new)
    }

    companion object {
        const val PART_MS = 60_000L
    }
}
