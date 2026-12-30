package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song

/** An artist as the songs' artist tags name one: worked out from them, and nothing the user made. */
class LibraryArtist(
    /** What tells it from others, see [TitleText.key]: the same whatever capitals and widths it is written with. */
    val key: String,
    /** The way most of its songs write it. */
    val name: String,
    val songIds: LongArray,
) {
    val songCount: Int get() = songIds.size
}

/** Every artist of a library. It holds the songs' ids alone, and never changes: for other songs or [ArtistNames] there is a new one. */
class ArtistIndex private constructor(private val byKey: Map<String, LibraryArtist>) {
    /** In no particular order. */
    val artists: Collection<LibraryArtist> get() = byKey.values

    /** The one with this [LibraryArtist.key]. */
    operator fun get(key: String): LibraryArtist? = byKey[key]

    /** How many artists there are, each of those with several names ([merged]) counting once. */
    fun countWith(merged: Collection<StoredArtist>): Int =
        byKey.size - merged.sumOf { artist -> (artist.keys.count { it in byKey } - 1).coerceAtLeast(0) }

    /** The songs of whoever goes by one of these [keys]; none for names that no song has (any more). */
    fun songIdsOf(keys: Collection<String>): Set<Long> =
        keys.flatMapTo(HashSet()) { byKey[it]?.songIds?.asList().orEmpty() }

    private class Found {
        val songIds = ArrayList<Long>(1)
        val spellings = HashMap<String, Int>(2)
    }

    companion object {
        fun of(songs: List<Song>, names: ArtistNames): ArtistIndex {
            val found = HashMap<String, Found>()
            // Many songs have the same tag, and telling its artists apart is what takes time.
            songs.groupBy { ArtistNames.textOf(it) }.forEach { (text, same) ->
                names.split(text).groupBy(TitleText::key).forEach { (key, spellings) ->
                    val artist = found.getOrPut(key, ::Found)
                    same.mapTo(artist.songIds) { it.id }
                    artist.spellings.merge(spellings.first(), same.size, Int::plus)
                }
            }
            return ArtistIndex(
                found.mapValues { (key, artist) ->
                    // Of two used as often always the same one, whatever order the songs come in.
                    val name = artist.spellings.entries.maxWith(compareBy<Map.Entry<String, Int>> { it.value }.thenByDescending { it.key }).key
                    LibraryArtist(key, name, artist.songIds.toLongArray())
                },
            )
        }
    }
}

/**
 * An artist that a filter or a preset's rule has, kept by its [names]: which songs those are is worked out from
 * the library at the moment, and may be none. Its [id] stands beside the tags' in rules.
 */
data class StoredArtist(
    val id: Long,
    /** What it is shown as. */
    val name: String,
    /** The names songs have it by. */
    val names: List<String>,
) {
    /** The [names] as they are compared. Worked out rather than stored, so that comparing them otherwise takes no migration. */
    val keys: Set<String> = names.mapTo(LinkedHashSet(), TitleText::key)
}

/** How artists and tags are told apart in rules, which know both by their ids. */
object ArtistIds {
    /** The first one; those that follow count down, so that they never meet a tag of the user's or one of [AppTag]. */
    const val FIRST = -1_000L

    fun isArtist(id: Long): Boolean = id <= FIRST
}
