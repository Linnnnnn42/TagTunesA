package io.github.linnnnnn42.tagtunesa.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ShownArtists
import java.io.File

/** What the notification, the lock screen and other apps are told of a song. */
internal data class SongMetadata(val title: String, val artist: String?, val album: String?, val coverPath: String?) {
    constructor(song: Song, shown: ShownArtists) : this(song.title, shown.line(song), song.album, song.coverPath)

    private val artworkUri: Uri? get() = coverPath?.let { Uri.fromFile(File(it)) }

    fun isIn(metadata: MediaMetadata): Boolean = metadata.title?.toString() == title &&
        metadata.artist?.toString() == artist &&
        metadata.albumTitle?.toString() == album &&
        metadata.artworkUri == artworkUri

    fun putInto(metadata: MediaMetadata.Builder): MediaMetadata.Builder =
        metadata.setTitle(title).setArtist(artist).setAlbumTitle(album).setArtworkUri(artworkUri)
}

/** These songs' metadata by their ids, for [toSongMetadata]. */
internal fun Map<Long, SongMetadata>.toBundle(): Bundle {
    val songs = entries.toList()
    fun texts(of: (SongMetadata) -> String?) = Array(songs.size) { of(songs[it].value) }
    return Bundle().apply {
        putLongArray(PlaybackService.KEY_SONG_IDS, LongArray(songs.size) { songs[it].key })
        putStringArray(KEY_TITLES, texts { it.title })
        putStringArray(KEY_ARTISTS, texts { it.artist })
        putStringArray(KEY_ALBUMS, texts { it.album })
        putStringArray(KEY_COVERS, texts { it.coverPath })
    }
}

internal fun Bundle.toSongMetadata(): Map<Long, SongMetadata> {
    val ids = getLongArray(PlaybackService.KEY_SONG_IDS) ?: return emptyMap()
    val (titles, artists, albums, covers) = listOf(KEY_TITLES, KEY_ARTISTS, KEY_ALBUMS, KEY_COVERS)
        .map { key -> getStringArray(key)?.takeIf { it.size == ids.size } ?: return emptyMap() }
    return ids.indices.associate { ids[it] to SongMetadata(titles[it].orEmpty(), artists[it], albums[it], covers[it]) }
}

/**
 * Gives the songs in the queue the metadata [changed] has for them, by their ids. In one step however many they are,
 * as with each the player makes a list of the whole queue anew. The songs stay the same ones to the player, so that
 * what plays goes on untouched.
 */
internal fun Player.updateMetadata(changed: Map<Long, SongMetadata>) {
    fun of(item: MediaItem) = item.mediaId.toLongOrNull()?.let(changed::get)?.takeIf { !it.isIn(item.mediaMetadata) }
    val places = (0 until mediaItemCount).filter { of(getMediaItemAt(it)) != null }
    if (places.isEmpty()) return
    val items = (places.first()..places.last()).map { place ->
        val item = getMediaItemAt(place)
        val metadata = of(item) ?: return@map item
        item.buildUpon().setMediaMetadata(metadata.putInto(item.mediaMetadata.buildUpon()).build()).build()
    }
    replaceMediaItems(places.first(), places.last() + 1, items)
}

private const val KEY_TITLES = "titles"
private const val KEY_ARTISTS = "artists"
private const val KEY_ALBUMS = "albums"
private const val KEY_COVERS = "covers"
