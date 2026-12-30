package io.github.linnnnnn42.tagtunesa.ui

import io.github.linnnnnn42.tagtunesa.data.AiSettings
import io.github.linnnnnn42.tagtunesa.data.ai.AiTagHelper
import io.github.linnnnnn42.tagtunesa.data.ai.SongDisclosure
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.AiScope
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.ArtistIds
import io.github.linnnnnn42.tagtunesa.domain.ArtistIndex
import io.github.linnnnnn42.tagtunesa.domain.ShownArtists
import io.github.linnnnnn42.tagtunesa.domain.TagFilter
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.domain.TagFinding
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** What Tagi is to be asked: which songs, and which tags to put on them. */
data class AiRequest(
    val scope: AiScope,
    /** The song that [AiScope.lone] stands for at the moment. */
    val loneSong: Song? = null,
    /** The ticked tags, when only those are to be put on songs; null for all tags. */
    val tags: Set<Long>? = null,
)

/** Why there is nothing to ask. */
enum class AiNothingToAsk { NothingChosen, NoSongs, NoTags, AllTagged, AllHidden }

/** What a request comes to with the songs and tags there are. */
class AiAsked(
    /** The songs of the scope, in the order of the library. */
    val songs: List<Song>,
    /** How many of [songs] are skipped, as nothing may be sent about them. */
    val hidden: Int,
    /** How many songs Tagi gets to see: with ticked tags, only those that don't have all of them. */
    val toCheck: Int,
    val nothing: AiNothingToAsk?,
)

/** Works out what requests come to, off the main thread. */
class AiScopeSongs(
    private val songs: Flow<List<Song>>,
    private val tags: Flow<List<TagWithCount>>,
    private val graph: Flow<TagGraph>,
    /** The songs of the user's tags. */
    private val songIdsByTag: Flow<Map<Long, Set<Long>>>,
    private val artists: Flow<ArtistIndex>,
    /** Which names are one artist. */
    private val shownArtists: Flow<ShownArtists>,
    private val disclosure: Flow<SongDisclosure>,
    private val settings: Flow<AiSettings>,
    private val helper: AiTagHelper,
) {
    private class Library(val songs: List<Song>, val tags: List<TagWithCount>, val graph: TagGraph, val songIdsByTag: Map<Long, Set<Long>>)

    /** What the latest of the [requests] comes to, kept up to date. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun asked(requests: Flow<AiRequest>): Flow<AiAsked> = combine(requests, shownArtists, ::Pair).distinctUntilChanged().flatMapLatest { (asked, shown) ->
        val request = asked.copy(scope = asked.scope.shownAs(shown))
        combine(
            combine(songs, tags, graph, songIdsByTag, ::Library),
            songIdsByArtist(request.scope, shown),
            disclosure,
            settings,
        ) { library, byArtist, disclosure, settings ->
            val fields = if (request.tags != null) helper.sweepFields(settings) else helper.songFields(settings)
            work(request, library, byArtist) { disclosure.skips(it.id, fields) }
        }
    }.conflate().flowOn(Dispatchers.Default)

    /** The songs of the artists in [scope] by their ids there. Nobody goes through the songs for them while there are none. */
    private fun songIdsByArtist(scope: AiScope, shown: ShownArtists): Flow<Map<Long, Set<Long>>> {
        val chosen = scope.artistsById.filter { (id, _) -> id in scope.states }
        if (chosen.isEmpty()) return flowOf(emptyMap())
        return artists.map { index -> chosen.associate { (id, name) -> id to index.songIdsOf(shown.keysOf(name)) } }
    }

    private fun work(request: AiRequest, library: Library, byArtist: Map<Long, Set<Long>>, isHidden: (Song) -> Boolean): AiAsked {
        val scope = request.scope
        // Tags deleted meanwhile have no chip any more.
        val states = scope.states.filterKeys { it in library.graph || AppTag.of(it) != null || ArtistIds.isArtist(it) }
        val songs = if (scope.lone != null) {
            listOfNotNull(request.loneSong)
        } else {
            TagFilter.apply(library.songs, { it.id }, library.songIdsByTag + byArtist, states, library.graph)
        }
        val ticked = request.tags?.let { tags -> library.tags.filter { it.id in tags && !it.isGroup }.map { it.id } }
        val open = if (ticked == null) songs else TagFinding.withOpenTarget(songs, { it.id }, library.songIdsByTag, ticked, library.graph)
        val toCheck = open.count { !isHidden(it) }
        return AiAsked(
            songs = songs,
            hidden = songs.count(isHidden),
            toCheck = toCheck,
            nothing = when {
                scope.lone == null && states.values.none { it == TagFilterState.Include || it == TagFilterState.Require } ->
                    AiNothingToAsk.NothingChosen
                songs.isEmpty() -> AiNothingToAsk.NoSongs
                ticked?.isEmpty() == true -> AiNothingToAsk.NoTags
                open.isEmpty() -> AiNothingToAsk.AllTagged
                toCheck == 0 -> AiNothingToAsk.AllHidden
                else -> null
            },
        )
    }
}
