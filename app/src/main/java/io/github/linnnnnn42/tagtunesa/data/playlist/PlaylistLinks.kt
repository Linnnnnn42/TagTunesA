package io.github.linnnnnn42.tagtunesa.data.playlist

import io.github.linnnnnn42.tagtunesa.data.db.ImportedPlaylist
import io.github.linnnnnn42.tagtunesa.data.db.PlaylistDao

/**
 * How links are stored. The address of a page leads to one playlist, but a mere number, which some plugins
 * take too, is another playlist on each platform. As stored links are all different, such a one has its
 * platform in front of it, on a line of its own; so has an address that another platform has read already.
 */
object PlaylistLinks {
    /** What a plugin is asked with. A number from before platforms were stored with it is there as it is. */
    fun plain(stored: String, platform: String): String = stored.removePrefix(prefix(platform))

    /** What to store for a new playlist, which mustn't be there yet. */
    internal suspend fun toStore(dao: PlaylistDao, link: String, platform: String): String =
        if (PlaylistImports.siteOf(link) != null && dao.getByLink(link) == null) link else prefix(platform) + link

    private fun prefix(platform: String) = "$platform\n"
}

/** What the plugin is asked with. */
val ImportedPlaylist.plainLink: String get() = PlaylistLinks.plain(link, platform)
