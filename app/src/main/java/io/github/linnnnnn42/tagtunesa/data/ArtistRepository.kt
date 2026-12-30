package io.github.linnnnnn42.tagtunesa.data

import androidx.room.withTransaction
import io.github.linnnnnn42.tagtunesa.data.db.ARTIST_KEY
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Artist
import io.github.linnnnnn42.tagtunesa.data.db.ArtistDao
import io.github.linnnnnn42.tagtunesa.data.db.ArtistName
import io.github.linnnnnn42.tagtunesa.data.db.ArtistWithName
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.domain.ArtistIds
import io.github.linnnnnn42.tagtunesa.domain.ArtistIndex
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.StoredArtist
import io.github.linnnnnn42.tagtunesa.domain.TitleText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import java.lang.ref.WeakReference

/**
 * The artists of the library, and those of them that the filter and the presets' rules have. The app keeps them
 * by itself: they are no tags of the user's, and Tagi is never told of them.
 */
class ArtistRepository(
    private val db: AppDatabase,
    /** The shared list, see `LibraryRepository.songs`. */
    songs: Flow<List<Song>>,
    artistNames: Flow<ArtistNames>,
    /** Shares what is worked out; as long as the app process. */
    scope: CoroutineScope,
) {
    // Let go of together with the songs once nobody looks any more, so that nothing holds on to those.
    private val whileNeeded = SharingStarted.WhileSubscribed(KEEP_MS, replayExpirationMillis = 0)

    /** An index with what it was made of. It keeps no songs in memory. */
    private class Made(songs: List<Song>, private val names: ArtistNames, val index: ArtistIndex) {
        private val songs = WeakReference(songs)

        fun isOf(songs: List<Song>, names: ArtistNames) = this.songs.get() === songs && this.names == names
    }

    /** Kept when nobody looks, so that opening a page again doesn't go through all songs again. */
    @Volatile
    private var made: Made? = null

    /**
     * All artists, worked out once per change for all who collect it. Nobody needs it before the user has chosen
     * an artist or looks at them, so that it costs nothing until then.
     */
    val index: Flow<ArtistIndex> = combine(songs, artistNames, ::Pair).conflate()
        .map { (songs, names) ->
            (made?.takeIf { it.isOf(songs, names) } ?: Made(songs, names, ArtistIndex.of(songs, names)).also { made = it }).index
        }
        .flowOn(Dispatchers.Default)
        .shareIn(scope, whileNeeded, replay = 1)

    /** Those that are or were chosen since the app was started, whatever their state now, in the order they were first. */
    val stored: Flow<List<StoredArtist>> = db.artistDao().observe().map { it.toArtists() }.distinctUntilChanged()

    /** The id of each of [stored] -> its songs now. It waits for the songs only when there is an artist. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val songIdsByArtist: Flow<Map<Long, Set<Long>>> = stored
        .flatMapLatest { artists ->
            if (artists.isEmpty()) flowOf(emptyMap()) else index.map { index -> artists.associate { it.id to index.songIdsOf(it.keys) } }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .shareIn(scope, whileNeeded, replay = 1)

    /**
     * The id of the artist called [name], who is stored first if need be, for a filter or a rule. Its songs are
     * known by then: with the id alone there would be none for a moment.
     */
    suspend fun idOf(name: String): Long {
        val id = db.withTransaction { db.artistDao().idOf(name) }
        songIdsByArtist.first { id in it }
        return id
    }

    private companion object {
        const val KEEP_MS = 5_000L
    }
}

internal fun List<ArtistWithName>.toArtists(): List<StoredArtist> =
    groupBy { it.id }.map { (id, names) -> StoredArtist(id, names.first().name, names.map { it.alias }) }

/** The stored artist that goes by [name], however that is written. */
internal suspend fun ArtistDao.find(name: String): StoredArtist? =
    TitleText.key(name).let { key -> getAll().toArtists().firstOrNull { key in it.keys } }

/** The id of the artist called [name], who is stored if need be. To be run in a transaction. */
internal suspend fun ArtistDao.idOf(name: String): Long {
    find(name)?.let { return it.id }
    val id = getLastId()?.let { it - 1 } ?: ArtistIds.FIRST
    insertRow(Tag(id = id, name = "$ARTIST_ROW_NAME$id", createdAt = 0, appKey = ARTIST_KEY))
    insert(Artist(id, name))
    insertName(ArtistName(name, id))
    return id
}

/** What the names of the artists' rows begin with. They are never shown, and a user can't take one for a tag (a ZWJ is refused). */
internal const val ARTIST_ROW_NAME = "\u200Dartist/"
