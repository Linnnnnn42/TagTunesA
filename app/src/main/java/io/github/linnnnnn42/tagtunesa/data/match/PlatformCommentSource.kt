package io.github.linnnnnn42.tagtunesa.data.match

import io.github.linnnnnn42.tagtunesa.plugins.MusicPlugin
import io.github.linnnnnn42.tagtunesa.plugins.PlatformComment
import io.github.linnnnnn42.tagtunesa.plugins.PlatformPage
import io.github.linnnnnn42.tagtunesa.plugins.PlatformPlace
import io.github.linnnnnn42.tagtunesa.plugins.PluginMethod
import io.github.linnnnnn42.tagtunesa.plugins.PluginsState
import io.github.linnnnnn42.tagtunesa.plugins.SongOnPlatform
import io.github.linnnnnn42.tagtunesa.plugins.findsSongs
import io.github.linnnnnn42.tagtunesa.plugins.placesOf
import io.github.linnnnnn42.tagtunesa.plugins.supports
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** Where platforms have comments on a song. */
data class CommentPlaces(
    /** To be asked in this order, which is the user's. */
    val places: List<PlatformPlace>,
    /** What would help if there are no [places]; null if nothing would. */
    val missing: MissingMatch? = null,
)

/** A match the song needs: [on] this platform, or, for one without any, wherever it is found. */
data class MissingMatch(val on: String?)

/** Reads what others wrote on a song on the platforms it is matched on. Nothing of it is stored. */
class PlatformCommentSource(
    private val matches: MatchRepository,
    /** Not asked for before it is needed: that starts the plugins. */
    private val plugins: () -> StateFlow<PluginsState?>,
    private val open: suspend (id: String) -> MusicPlugin,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** As they are now and whenever they change, as when the song is matched. Asks no plugin. */
    fun placesOf(songId: Long): Flow<CommentPlaces> {
        val matched = matches.ofSong(songId)
            .map { all -> all.map { SongOnPlatform(it.platform, it.song()) } }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)
        return flow { emitAll(plugins()) }.filterNotNull().combine(matched) { state, on ->
            val places = state.placesOf(on, PluginMethod.Comments)
            CommentPlaces(places, if (places.isEmpty()) state.missingFor(isMatched = on.isNotEmpty()) else null)
        }.distinctUntilChanged()
    }

    private fun PluginsState.missingFor(isMatched: Boolean): MissingMatch? {
        val able = plugins.filter { it.supports(PluginMethod.Comments) }
        // It has a match, which doesn't help: only one on a platform with comments does.
        return if (isMatched) able.find { it.findsSongs }?.let { MissingMatch(it.platform) } else MissingMatch(null).takeIf { able.isNotEmpty() }
    }

    /** One [page], counted from 1. Throws a `PluginException`. A plugin that was deleted meanwhile isn't run again. */
    suspend fun page(place: PlatformPlace, page: Int): PlatformPage<PlatformComment> {
        val answer = open(place.plugin.id).comments(place.song, page)
        return PlatformPage(answer.items.map(::shown), answer.isLast)
    }

    /** Without what the app doesn't show, and with a time that can be one. */
    private fun shown(comment: PlatformComment): PlatformComment = comment.copy(
        pictureUrl = null,
        place = null,
        time = comment.time?.let(::timeOf),
        replies = comment.replies.map(::shown),
    )

    /** Some plugins give seconds. */
    private fun timeOf(given: Long): Long? =
        (if (given < MAX_SECONDS) given * 1000 else given).takeIf { it in EARLIEST..now() + DAY_MS }

    private companion object {
        /** In milliseconds this is in 1973, and in seconds far ahead. */
        const val MAX_SECONDS = 100_000_000_000L

        /** The year 2000, before any of the platforms. */
        const val EARLIEST = 946_684_800_000L
        const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}
