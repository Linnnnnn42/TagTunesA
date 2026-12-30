package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song
import java.util.concurrent.ConcurrentHashMap

/**
 * What the songs' artists are shown as, where the user has put several names under one artist: each of them as that
 * artist's own. The songs and their files keep what they have; what is shown is worked out from it when it is asked
 * for, and only for lines that name such an artist. It never changes, so any thread can ask it; when the user changes
 * something there is a new one, see `AppContainer.shownArtists`.
 *
 * Without such an artist ([isPlain]) everything is as the file has it, and nothing is worked out or kept.
 */
class ShownArtists(
    /** How artist tags are split. */
    val names: ArtistNames,
    artists: Collection<StoredArtist> = emptyList(),
) {
    /** The artists with several names. */
    private val merged: List<StoredArtist> = artists.filter { it.keys.size > 1 }
    private val byKey: Map<String, StoredArtist> = merged.flatMap { artist -> artist.keys.map { it to artist } }.toMap()
    private val shownKeys: Map<Long, String> = merged.associate { it.id to TitleText.key(it.name) }

    val isPlain: Boolean get() = merged.isEmpty()

    /** Whether a name consists of nothing but punctuation, which [mayName] can't look for. */
    private val hasOddName = byKey.keys.any { key -> key.none { it.isLetterOrDigit() } }

    /** A song's artist line as shown, and where its artists are in it. */
    private class Line(val text: String, val links: List<Pair<String, IntRange>>, val artists: Set<StoredArtist>)

    /** By the texts of a song: many songs share theirs. [Unchanged] for a line that stays as it is. */
    private val lines = ConcurrentHashMap<Any, Line>()

    /** What tells an artist called [name] from others: the same for all names of one, see [TitleText.key]. */
    fun keyOf(name: String): String = TitleText.key(name).let { key -> byKey[key]?.let { shownKeys[it.id] } ?: key }

    /** The keys (see [TitleText.key]) of all names that an artist called [name] goes by. */
    fun keysOf(name: String): Set<String> = TitleText.key(name).let { key -> byKey[key]?.keys ?: setOf(key) }

    /** What an artist called [name] is shown as. */
    fun nameOf(name: String): String = if (isPlain) name else byKey[TitleText.key(name)]?.name ?: name

    /** The song's artist line as shown; null when it has none. */
    fun line(song: Song): String? = song.artist?.let { changed(song)?.text ?: it }

    /** The artists in [line] by the names they are shown with, and where they are in it. */
    fun links(song: Song): List<Pair<String, IntRange>> = changed(song)?.links ?: names.links(song)

    /** Those of the song's artists who have several names. */
    fun mergedOf(song: Song): Set<StoredArtist> = changed(song)?.artists.orEmpty()

    /** The artist lines that are shown otherwise than the files have them, by the songs' ids. */
    fun changedLines(songs: Collection<Song>): Map<Long, String> {
        if (isPlain) return emptyMap()
        val changed = HashMap<Long, String>()
        for (song in songs) line(song)?.let { if (it != song.artist) changed[song.id] = it }
        return changed
    }

    /** Null for a song that none of the artists with several names is on. */
    private fun changed(song: Song): Line? {
        if (isPlain) return null
        val artists = song.artists
        val key: Any = (if (artists == null) song.artist else song.artist to artists) ?: return null
        return lines.getOrPut(key) { read(song) }.takeIf { it !== Unchanged }
    }

    private fun read(song: Song): Line {
        if (!mayName(song.artist) && !mayName(song.artists)) return Unchanged
        val artists = names.of(song)
        val merged = artists.mapNotNullTo(LinkedHashSet()) { byKey[TitleText.key(it)] }
        if (merged.isEmpty()) return Unchanged
        val text = song.artist ?: return Line("", emptyList(), merged)
        val places = if (song.artists == null) names.places(text) else placesOf(text, artists).ifEmpty { names.links(song) }
        return replaced(text, places, merged)
    }

    /** Whether [text] may well name one of the artists with several names: a quick look, before it is split. */
    private fun mayName(text: String?): Boolean {
        if (text == null) return false
        if (hasOddName) return true
        val key = TitleText.key(text)
        return byKey.keys.any { it in key }
    }

    /**
     * Where the [artists] of a song with several values are in its line [text]. First those that stand between
     * separators there, then the others wherever they are found, but never within a longer word.
     */
    private fun placesOf(text: String, artists: List<String>): List<Pair<String, IntRange>> {
        val keys = artists.mapTo(HashSet(), ::keyOf)
        val places = names.places(text).filterTo(mutableListOf()) { keyOf(it.first) in keys }
        val found = places.mapTo(HashSet()) { keyOf(it.first) }
        for (artist in artists.filter { keyOf(it) !in found }.sortedByDescending { it.length }) {
            val range = generateSequence(text.indexOf(artist, ignoreCase = true)) { text.indexOf(artist, it + 1, ignoreCase = true) }
                .takeWhile { it >= 0 }
                .map { it until it + artist.length }
                .firstOrNull { range -> isWholeWord(text, range) && places.none { it.second.first <= range.last && range.first <= it.second.last } }
            if (range != null) places += artist to range
        }
        return places.sortedBy { it.second.first }
    }

    private fun isWholeWord(text: String, range: IntRange): Boolean =
        text.getOrNull(range.first - 1)?.isLetterOrDigit() != true && text.getOrNull(range.last + 1)?.isLetterOrDigit() != true

    /**
     * [text] with the names of the [merged] artists that are at [places] replaced; what is between them stays. An
     * artist that would be there twice then, as in "罗大佑/Lo Ta-You", is there once.
     */
    private fun replaced(text: String, places: List<Pair<String, IntRange>>, merged: Set<StoredArtist>): Line {
        val shown = StringBuilder()
        val links = mutableListOf<Pair<String, IntRange>>()
        val seen = HashSet<Long>()
        var next = 0
        // An opening bracket with what is around it, as " (feat. ", after which only artists that go have come so far.
        var opening: String? = null
        for ((name, range) in places) {
            if (range.first < next) continue
            val before = text.substring(next, range.first)
            val isSeparator = separator.matches(before)
            val artist = byKey[TitleText.key(name)]
            if (artist != null && !seen.add(artist.id) && isSeparator) {
                // Goes with the separator before it. A bracket waits for something that stays in it, or goes as well.
                next = range.last + 1
                if (opening == null && before.any { it in OPENING }) opening = before
                if (opening != null && text.getOrNull(next)?.let { it in CLOSING } == true) {
                    opening = null
                    next++
                }
                continue
            }
            shown.append(
                when {
                    opening == null -> before
                    // The separator stood after one that went.
                    isSeparator -> opening
                    else -> opening + before.trimStart()
                },
            )
            opening = null
            val now = artist?.name ?: text.substring(range)
            links += (artist?.name ?: name) to (shown.length until shown.length + now.length)
            shown.append(now)
            next = range.last + 1
        }
        val rest = text.substring(next)
        if (opening == null) shown.append(rest) else if (rest.isNotBlank()) shown.append(opening).append(rest.trimStart())
        return Line(shown.toString(), links, merged)
    }

    override fun equals(other: Any?): Boolean = other is ShownArtists && other.merged == merged && other.names == names
    override fun hashCode(): Int = 31 * names.hashCode() + merged.hashCode()

    companion object {
        /** Every name as the files have it, split by the rules alone. */
        val Plain = ShownArtists(ArtistNames.Automatic)

        private val Unchanged = Line("", emptyList(), emptySet())
        private const val OPENING = "(（["
        private const val CLOSING = ")）]"

        /** What can stand between two artists. */
        private val separator = Regex("""[\s/／、,，;；&＆\u0000(（\[]*(?:(?:feat\.?|ft\.?|featuring|and)\s+)?""", RegexOption.IGNORE_CASE)
    }
}
