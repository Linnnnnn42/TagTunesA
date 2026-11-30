package io.github.linnnnnn42.tagtunesa.domain

/**
 * When a listen counts as a play, following the common scrobbling rule: the song must be longer
 * than 30 seconds and have been played for half its length or for 4 minutes, whichever is
 * shorter. With an unknown duration, 30 seconds of listening is enough.
 */
object PlayCounting {
    const val MIN_SONG_MS = 30_000L
    const val ENOUGH_MS = 4 * 60_000L

    /** Listens shorter than this are not recorded at all. */
    const val MIN_RECORDED_MS = 5_000L

    fun counts(listenedMs: Long, durationMs: Long): Boolean {
        if (durationMs <= 0) return listenedMs >= MIN_SONG_MS
        if (durationMs <= MIN_SONG_MS) return false
        return listenedMs >= minOf(durationMs / 2, ENOUGH_MS)
    }
}
