package io.github.linnnnnn42.tagtunesa.data.match

import io.github.linnnnnn42.tagtunesa.plugins.jsonProblem

/**
 * What every stored match keeps to. A backup with one that doesn't is refused as a whole when it is read, so
 * nothing else may be stored in the first place: both sides ask [areKept].
 */
object MatchLimits {
    /** For a platform's name, and a song's id, title, artist and album there; what plugins say is cut to it too. */
    const val MAX_NAME = 500

    /** What is kept of a plugin's own object, in characters; as much as MusicFree writes into a file. */
    const val MAX_RAW = 8192

    fun areKept(platform: String, itemId: String, title: String, artist: String, album: String, durationMs: Long?, raw: String): Boolean =
        platform.isNotBlank() && itemId.isNotBlank() && (durationMs == null || durationMs > 0) &&
            listOf(platform, itemId, title, artist, album).all { it.length <= MAX_NAME } &&
            raw.startsWith("{") && raw.length <= MAX_RAW && jsonProblem(raw, MAX_RAW) == null
}
