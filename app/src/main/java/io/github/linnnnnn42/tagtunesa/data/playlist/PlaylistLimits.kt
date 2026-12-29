package io.github.linnnnnn42.tagtunesa.data.playlist

import io.github.linnnnnn42.tagtunesa.data.match.MatchLimits

/**
 * What every stored playlist keeps to, as with [MatchLimits]: a backup with one that doesn't is refused as a
 * whole when it is read.
 */
object PlaylistLimits {
    /** What is pasted may be a whole shared text; anything longer isn't one. */
    const val MAX_LINK = 2_000

    /** The name of the [tag] may be of any length, as in the app. */
    fun areKept(link: String, platform: String, tag: String, itemIds: List<String>): Boolean =
        PlaylistLinks.plain(link, platform).let { it.isNotBlank() && it.length <= MAX_LINK } && isName(platform) && tag.isNotBlank() &&
            itemIds.all(::isName) && itemIds.toHashSet().size == itemIds.size

    /** Plugins' answers are held to it when they are read, see `PluginAnswers`. */
    private fun isName(text: String): Boolean = text.isNotBlank() && text.length <= MatchLimits.MAX_NAME
}
