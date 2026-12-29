package io.github.linnnnnn42.tagtunesa.domain

import kotlin.math.abs

/** A song as far as another one can be compared with it. */
data class SongFacts(
    val title: String,
    /** As a tag or a platform has them, one or several. */
    val artist: String?,
    val album: String?,
    /** Null when it isn't known. */
    val durationMs: Long?,
    /** What a platform adds to the title, such as "Live". */
    val alias: String? = null,
)

/** How far something found elsewhere is a song of the library. */
enum class Likeness {
    /** Something else, as far as can be told. */
    Other,

    /** Maybe; for the user to say. */
    Possible,

    /** Title, artist, length and version all agree. */
    Certain,
}

/** Tells which of the songs a platform found for one of the library may be that song. */
object SongCandidates {
    /** Goes up with each change to the order of the possible ones, so that those stored are put in the new one. */
    const val ORDER_VERSION = 3

    /** Two lengths of one recording are no further apart. */
    private const val SAME_GAP_MS = Duplicates.MAX_GAP_MS
    private const val NEAR_GAP_MS = 6_000L

    // The patterns run on Android's regex engine (ICU) too, see SongVersions.
    private const val FEATURING = """(?:feat|ft|featuring)(?:\.\s*|\s+)"""

    /** The guests a title names: "Song (feat. B)", "Song ft. B". */
    private val guests = Regex(
        """\s*[(\[（【]\s*$FEATURING([^()\[\]（）【】]+)[)\]）】]|\s+$FEATURING(.+)$""",
        RegexOption.IGNORE_CASE,
    )

    private class Entry(facts: SongFacts, artistNames: ArtistNames) {
        private val names: List<String> = artistNames.split(facts.artist) + guestsOf(facts.title, artistNames)
        val title: String = TitleText.key(withoutGuests(facts.title))
        val baseTitle: String by lazy(LazyThreadSafetyMode.NONE) { SongVersions.baseTitle(withoutGuests(facts.title)) }
        val artists: Set<String> = names.filterNot(Duplicates::isNoArtist).mapTo(HashSet(), TitleText::key)

        /** With "A & B" taken for two, which platforms write as one, where a file has "A / B". */
        val singleArtists: Set<String> =
            names.flatMap(artistNames::apart).filterNot(Duplicates::isNoArtist).mapTo(HashSet(), TitleText::key)
        val album: String = facts.album?.let(TitleText::key).orEmpty()
        val versions: Set<String> =
            // In brackets, as only there a version that isn't known by name is told: "晴天 (八音盒版)".
            SongVersions.of(facts.title + facts.alias?.let { " ($it)" }.orEmpty(), facts.album)
        val durationMs: Long? = facts.durationMs?.takeIf { it > 0 }
    }

    /** How near the length of a possible song is, the nearest first. */
    private enum class Nearness { Same, Near, Unknown, Apart }

    private class Rating(
        val likeness: Likeness,
        /** By the names, the version and, unless [nearness] tells it, the length. */
        val score: Int,
        /** Only told among the possible ones, and so the same for all others. */
        val nearness: Nearness = Nearness.Same,
        val gapMs: Long = 0,
    )

    /** Among the possible ones the length says more than how much alike the names are: another length is another recording. */
    private val likeliest = compareByDescending<Rating> { it.likeness }
        .thenBy { it.nearness }.thenByDescending { it.score }.thenBy { it.gapMs }

    /** What to search for to find [song]. */
    fun words(song: SongFacts, artistNames: ArtistNames): String {
        val artist = artistNames.split(song.artist).firstOrNull { !Duplicates.isNoArtist(it) }
        return listOfNotNull(withoutGuests(song.title), artist).joinToString(" ").trim()
    }

    /**
     * The [found] ones with how far each is [song], the likeliest first, and otherwise in their order. If that
     * changes for the possible ones, [ORDER_VERSION] has to go up.
     */
    fun <T> rank(song: SongFacts, found: List<T>, artistNames: ArtistNames, factsOf: (T) -> SongFacts): List<Pair<T, Likeness>> {
        val sought = Entry(song, artistNames)
        return found.map { it to rate(sought, Entry(factsOf(it), artistNames)) }
            .sortedWith(compareBy(likeliest) { it.second })
            .map { (item, rating) -> item to rating.likeness }
    }

    /** Whether [a] and [b] can be titles of the same song, whatever version of it. */
    fun haveSameTitle(a: String, b: String): Boolean = titleKey(a) == titleKey(b)

    /** The same for all titles of a song, whatever version of it. */
    fun titleKey(title: String): String = SongVersions.baseTitle(withoutGuests(title))

    /** Whether two lengths are too far apart to be those of one recording; not when one of them isn't known. */
    fun areLengthsApart(aMs: Long?, bMs: Long?): Boolean =
        aMs != null && bMs != null && aMs > 0 && bMs > 0 && abs(aMs - bMs) > SAME_GAP_MS

    private fun rate(song: Entry, other: Entry): Rating {
        val title = when {
            song.title == other.title -> 3
            song.baseTitle == other.baseTitle -> 2
            contains(song.title, other.title) || contains(other.title, song.title) -> 1
            else -> 0
        }
        val artist = when {
            agree(song, other) -> 3
            song.singleArtists.any { it in other.singleArtists } -> 2
            song.artists.any { a -> other.artists.any { contains(a, it) || contains(it, a) } } -> 1
            // A file without tags often has the artist in its name, which is its title then.
            song.artists.isEmpty() && other.artists.any { contains(song.title, it) } -> 1
            else -> 0
        }
        val gap = if (song.durationMs != null && other.durationMs != null) abs(song.durationMs - other.durationMs) else null
        val length = when {
            gap == null -> 0
            gap <= SAME_GAP_MS -> 2
            gap <= NEAR_GAP_MS -> 1
            else -> 0
        }
        val isSameVersion = song.versions == other.versions
        val likeness = when {
            title == 3 && artist == 3 && length == 2 && isSameVersion -> Likeness.Certain
            title > 0 && artist > 0 -> Likeness.Possible
            // Such as an artist written in another language
            title >= 2 && length == 2 -> Likeness.Possible
            else -> Likeness.Other
        }
        val sameAlbum = if (song.album.isNotEmpty() && song.album == other.album) 1 else 0
        val names = 8 * title + 6 * artist + (if (isSameVersion) 6 else 0) + 2 * sameAlbum
        if (likeness != Likeness.Possible) return Rating(likeness, names + 5 * length)

        // A backing track is as long as its song, so between the two an equal length says nothing.
        val isOnlyOneSung = SongVersions.isWithoutVoice(song.versions) != SongVersions.isWithoutVoice(other.versions)
        val nearness = when {
            song.durationMs == null -> Nearness.Unknown
            isOnlyOneSung -> Nearness.Apart
            gap == null -> Nearness.Unknown
            gap <= SAME_GAP_MS -> Nearness.Same
            gap <= NEAR_GAP_MS -> Nearness.Near
            else -> Nearness.Apart
        }
        return Rating(likeness, names, nearness, gapMs = gap?.takeUnless { isOnlyOneSung } ?: Long.MAX_VALUE)
    }

    /**
     * All of one's artists are among the other's: files often name only the first. Where that takes an "&"
     * to be told, which is part of many names, they have to be the same.
     */
    private fun agree(a: Entry, b: Entry): Boolean {
        if (a.artists.isEmpty() || b.artists.isEmpty()) return false
        return a.artists.containsAll(b.artists) || b.artists.containsAll(a.artists) || a.singleArtists == b.singleArtists
    }

    /** One character is in too many titles to say anything. */
    private fun contains(text: String, part: String): Boolean = part.length > 1 && part in text

    private fun withoutGuests(title: String): String = guests.replace(title, "").ifBlank { title }

    private fun guestsOf(title: String, artistNames: ArtistNames): List<String> =
        guests.findAll(title).flatMap { artistNames.split(it.groupValues[1].ifEmpty { it.groupValues[2] }) }.toList()
}
