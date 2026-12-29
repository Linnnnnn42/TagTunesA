package io.github.linnnnnn42.tagtunesa.data.match

import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.Likeness
import io.github.linnnnnn42.tagtunesa.domain.SongCandidates
import io.github.linnnnnn42.tagtunesa.domain.SongFacts
import io.github.linnnnnn42.tagtunesa.plugins.InstalledPlugin
import io.github.linnnnnn42.tagtunesa.plugins.MusicPlugin
import io.github.linnnnnn42.tagtunesa.plugins.PlatformSong
import io.github.linnnnnn42.tagtunesa.plugins.PlatformType
import io.github.linnnnnn42.tagtunesa.plugins.PluginException
import io.github.linnnnnn42.tagtunesa.plugins.PluginsState
import io.github.linnnnnn42.tagtunesa.plugins.finder
import io.github.linnnnnn42.tagtunesa.plugins.findsSongs
import io.github.linnnnnn42.tagtunesa.plugins.pluginFor
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What a platform found for a song, the likeliest first. */
data class FoundSongs(val platform: String, val songs: List<Pair<PlatformSong, Likeness>>)

/** There is no plugin that can look for songs. */
class NoFinderException : Exception()

/**
 * Looks for songs with the first of the user's plugins that can. That one stays open from one search to
 * the next, for as long as it's the same: a plugin that was changed, switched off or deleted since isn't
 * asked again. For one search after another of the same kind, such as a run or a sheet on the screen.
 */
class SongSearch(
    private val plugins: suspend () -> PluginsState,
    private val artistNames: suspend () -> ArtistNames,
    private val open: suspend (id: String) -> MusicPlugin,
) {
    private class Opened(val plugin: InstalledPlugin, val asked: MusicPlugin)

    private val mutex = Mutex()
    private var opened: Opened? = null

    /** What to search for to find [song]. */
    suspend fun wordsFor(song: SongFacts): String = SongCandidates.words(song, artistNames())

    /**
     * What the platform has for [words], compared with [song]. If [platform] has a plugin that can look
     * for songs it is that one, else the first, or, if [isOnly], none. Throws a [NoFinderException], or a [PluginException].
     */
    suspend fun find(words: String, song: SongFacts, platform: String? = null, isOnly: Boolean = false): FoundSongs = try {
        search(words, song, platform, isOnly)
    } catch (e: PluginException) {
        // It was changed or updated at this very moment; what is there now may well answer.
        if (e.kind != PluginException.Kind.Unloaded) throw e
        mutex.withLock { opened = null }
        search(words, song, platform, isOnly)
    }

    private suspend fun search(words: String, song: SongFacts, platform: String?, isOnly: Boolean): FoundSongs {
        val plugin = opened(platform, isOnly)
        val found = plugin.asked.search(words, PlatformType.Song).items.filterIsInstance<PlatformSong>().distinctBy { it.id }
        return FoundSongs(plugin.plugin.platform, SongCandidates.rank(song, found.take(MAX_COMPARED), artistNames(), PlatformSong::facts))
    }

    private suspend fun opened(platform: String?, isOnly: Boolean): Opened = mutex.withLock {
        val state = plugins()
        val asked = platform?.let(state::pluginFor)?.takeIf { it.findsSongs }
        if (asked == null && isOnly) throw PluginException(PluginException.Kind.NotLoaded)
        val plugin = asked ?: state.finder ?: throw NoFinderException()
        opened?.takeIf { it.plugin.isSameAs(plugin) } ?: Opened(plugin, open(plugin.id)).also { opened = it }
    }

    private fun InstalledPlugin.isSameAs(other: InstalledPlugin) =
        id == other.id && hash == other.hash && variables == other.variables

    private companion object {
        /** Of one page of results, which has 20 to 50 with most. */
        const val MAX_COMPARED = 100
    }
}
