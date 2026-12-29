package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song

/** An artist tag, or a name the user said something of, with the [artists] it is split into. */
data class ArtistTag(val text: String, val artists: List<String>, val songCount: Int)

/** What there is to say about the artist tags of a library, the most used first. */
data class ArtistTagsOverview(
    /** Those that may well be split wrong, see [ArtistNames.isDoubtful]. */
    val doubtful: List<ArtistTag>,
    /** The names the user has said something of, with the songs it counts for; maybe none any more. */
    val said: List<ArtistTag>,
)

/** The different artist tags of some songs, without the songs themselves. */
class ArtistTags private constructor(private val tags: List<Tag>) {
    private class Tag(val text: String, val songCount: Int, val isJoined: Boolean)

    fun overview(names: ArtistNames): ArtistTagsOverview {
        val counts = HashMap<ArtistSplit, Int>()
        if (names.splits.isNotEmpty()) {
            tags.forEach { tag -> names.splitsIn(tag.text).distinct().forEach { counts.merge(it, tag.songCount, Int::plus) } }
        }
        return ArtistTagsOverview(
            doubtful = tags.filter { names.isDoubtful(it.text, it.isJoined) }.map { it.shown(names) },
            said = names.splits.map { ArtistTag(it.name, names.split(it.name), counts[it] ?: 0) }.sortedWith(mostUsed),
        )
    }

    /** The tags with [query] in them. */
    fun find(query: String, names: ArtistNames): List<ArtistTag> =
        tags.filter { it.text.contains(query, ignoreCase = true) }.map { it.shown(names) }

    private fun Tag.shown(names: ArtistNames) = ArtistTag(text, names.split(text), songCount)

    companion object {
        private val mostUsed = compareByDescending<ArtistTag> { it.songCount }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.text }

        /** Whether the app itself has joined several values to the artist tag [text] of the [songs]. */
        fun isJoined(text: String, songs: List<Song>): Boolean = isJoined(songs.filter { ArtistNames.textOf(it)?.trim() == text })

        private fun isJoined(same: List<Song>) = same.isNotEmpty() && same.all { it.artists != null }

        fun of(songs: List<Song>): ArtistTags {
            val byText = songs.groupBy { ArtistNames.textOf(it)?.trim().orEmpty() } - ""
            return ArtistTags(
                byText.map { (text, same) -> Tag(text, same.size, isJoined(same)) }
                    .sortedWith(compareByDescending<Tag> { it.songCount }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.text }),
            )
        }
    }
}
