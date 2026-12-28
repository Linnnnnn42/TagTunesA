package io.github.linnnnnn42.tagtunesa.domain

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/** What a song can be recognised by on another phone, where its [id] means another file or none. */
data class SongTraits(
    val id: Long,
    /** Absolute file path, on the phone the song is or was on. */
    val path: String,
    val size: Long,
    val title: String,
    val artist: String?,
    val durationMs: Long,
    val album: String? = null,
)

/**
 * A file or folder on shared storage, told apart from the phone it is on: [path] from the root of
 * the internal storage, or of the memory card called [card]. A [path] beginning with a slash is on
 * neither, and taken as it is.
 */
data class StoragePath(val card: String?, val path: String) {
    fun absolute(internalRoot: String = INTERNAL_ROOT): String = when {
        card == null && path.startsWith('/') -> path
        else -> (if (card == null) internalRoot else "/storage/$card").let { if (path.isEmpty()) it else "$it/$path" }
    }

    companion object {
        const val INTERNAL_ROOT = "/storage/emulated/0"

        fun of(absolute: String): StoragePath {
            // The root of a volume counts as a folder on it too.
            val volume = LibraryFolders.volumeOf("$absolute/") ?: return StoragePath(null, absolute)
            val card = if (LibraryFolders.isInternal(volume)) null else volume.substringAfterLast('/')
            return StoragePath(card, absolute.removePrefix(volume).removePrefix("/"))
        }
    }
}

/**
 * Recognises songs in another library, each time by the first of these that finds one: the path on
 * its storage volume, the file's name and size, the title, artist and length. The last doesn't take
 * one version of a song for another, going by the words for it in the title and the album (see
 * [SongVersions]). Each song is matched with one other at most. Where several fit, the closest is
 * taken if it stands out; if none does, none is taken, as tags on the wrong song are worse than
 * tags on none.
 */
object SongMatcher {
    /** The lengths of the same recording, as different systems or encoders give them, are no further apart. */
    private const val SAME_FILE_GAP_MS = 2_000L
    private const val SAME_SONG_GAP_MS = 1_000L

    private class Entry(val song: SongTraits) {
        private val place = StoragePath.of(fold(song.path))
        val volume: String? = place.card
        val path: String = place.path
        val filename: String = path.substringAfterLast('/')
        val folder: String = path.substringBeforeLast('/', "").substringAfterLast('/')
        val title: String = TitleText.fold(song.title).trim()
        val artist: String = song.artist?.takeUnless { Duplicates.isNoArtist(it) }?.let { TitleText.fold(it).trim() }.orEmpty()
        val versions: Set<String> by lazy(LazyThreadSafetyMode.NONE) { SongVersions.of(song.title, song.album) }

        private fun fold(path: String) = Normalizer.normalize(path, Normalizer.Form.NFC).lowercase(Locale.ROOT)
    }

    /**
     * One way to recognise a song: songs with the same [key] that also [fits]. Among several, those
     * that agree on the first of [closer] are looked at first, and so on.
     */
    private class Way(
        val key: (Entry) -> Any?,
        val fits: (Entry, Entry) -> Boolean,
        val closer: List<(Entry, Entry) -> Boolean>,
    )

    private val ways = listOf(
        // Another song may lie at the path by now: something else has to agree.
        Way(
            key = { it.path.ifEmpty { null } },
            fits = { a, b -> sameSize(a, b) || gap(a, b)?.let { it <= SAME_FILE_GAP_MS } ?: sameNames(a, b) },
            closer = listOf({ a, b -> a.volume == b.volume && sameSize(a, b) }, { a, b -> a.volume == b.volume }, ::sameSize),
        ),
        Way(
            key = { if (it.song.size > 0 && it.filename.isNotEmpty()) it.filename to it.song.size else null },
            fits = { a, b -> (gap(a, b) ?: 0) <= SAME_FILE_GAP_MS },
            closer = listOf(::sameFolder, ::sameNames),
        ),
        Way(
            key = { if (it.title.isNotEmpty() && it.artist.isNotEmpty()) it.title to it.artist else null },
            fits = { a, b -> (gap(a, b) ?: Long.MAX_VALUE) <= SAME_SONG_GAP_MS && a.versions == b.versions },
            closer = listOf({ a, b -> a.filename == b.filename }, ::sameFolder, { a, b -> gap(a, b) == 0L }),
        ),
    )

    private fun sameSize(a: Entry, b: Entry) = a.song.size > 0 && a.song.size == b.song.size
    private fun sameFolder(a: Entry, b: Entry) = a.folder == b.folder
    private fun sameNames(a: Entry, b: Entry) = a.title == b.title && a.artist.isNotEmpty() && a.artist == b.artist

    /** How far apart their lengths are, null when one isn't known. */
    private fun gap(a: Entry, b: Entry): Long? =
        if (a.song.durationMs > 0 && b.song.durationMs > 0) abs(a.song.durationMs - b.song.durationMs) else null

    /**
     * Which of [others] each of the [songs] may be: all that [match] could ever take for it, also
     * where it takes none because several fit. Songs that none fits are left out.
     */
    fun mayBe(songs: List<SongTraits>, others: List<SongTraits>): Map<Long, Set<Long>> {
        if (songs.isEmpty()) return emptyMap()
        val known = songs.map(::Entry)
        val candidates = others.map(::Entry)
        val result = HashMap<Long, MutableSet<Long>>()
        for (way in ways) {
            val knownByKey = known.groupBy(way.key)
            for (b in candidates) {
                val key = way.key(b) ?: continue
                knownByKey[key].orEmpty().filter { a -> way.fits(a, b) }
                    .forEach { a -> result.getOrPut(a.song.id, ::HashSet) += b.song.id }
            }
        }
        return result
    }

    /** Which of [others] the [songs] are: id -> id. */
    fun match(songs: List<SongTraits>, others: List<SongTraits>): Map<Long, Long> {
        val result = LinkedHashMap<Long, Long>()
        var left = songs.map(::Entry)
        var free = others.map(::Entry)
        for (way in ways) {
            if (left.isEmpty() || free.isEmpty()) break
            val freeByKey = free.groupBy(way.key)
            val taken = HashSet<Long>()
            for ((key, group) in left.groupBy(way.key)) {
                val candidates = if (key == null) continue else freeByKey[key] ?: continue
                for (isCloser in way.closer + { _, _ -> true }) {
                    val pairs = group.filter { it.song.id !in result }.flatMap { a ->
                        candidates.filter { b -> b.song.id !in taken && way.fits(a, b) && isCloser(a, b) }.map { b -> a.song.id to b.song.id }
                    }
                    val perSong = pairs.groupingBy { it.first }.eachCount()
                    val perOther = pairs.groupingBy { it.second }.eachCount()
                    pairs.filter { perSong[it.first] == 1 && perOther[it.second] == 1 }.forEach { (id, other) ->
                        result[id] = other
                        taken += other
                    }
                }
            }
            left = left.filter { it.song.id !in result }
            free = free.filter { it.song.id !in taken }
        }
        return result
    }
}
