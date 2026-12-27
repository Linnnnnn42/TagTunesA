package io.github.linnnnnn42.tagtunesa.playback

/** Counts the songs that failed to play in a row, so that skipping them comes to an end. */
internal class FailureStreak {
    private var length = 0

    /**
     * A song failed to play. Whether to go on with the next: not once as many have failed as the
     * queue has songs, or repeating it would never end. The count starts over then.
     */
    fun goOnAfterFailure(queueSize: Int): Boolean {
        length++
        if (length < queueSize) return true
        length = 0
        return false
    }

    /** A song plays, or the user started something else. */
    fun end() {
        length = 0
    }
}
