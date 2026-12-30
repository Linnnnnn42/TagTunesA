package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.Song
import java.text.Collator
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

enum class DuplicateKind(val key: String) {
    /** The same recording as far as the names and the length tell. */
    Certain("certain"),

    /** The same song, but maybe another version of it (live, instrumental, sped up…). */
    Versions("versions"),
}

/** Songs that may be copies of each other. A song is in at most one group of each kind. */
data class DuplicateGroup(val kind: DuplicateKind, val songs: List<Song>) {
    val ids: Set<Long> = songs.mapTo(LinkedHashSet()) { it.id }
}

/**
 * Finds songs that are in the library more than once, by their titles, artists, albums and
 * durations alone. Any two songs of a group have an artist in common, however an "&" in it is
 * written and whichever of the artist's names it is, and are at most [MAX_GAP_MS] apart in length. Beyond that:
 * - [DuplicateKind.Certain]: the same title, and the same version words (see [SongVersions]) in
 *   the title and the album.
 * - [DuplicateKind.Versions]: the same title but for what stands in brackets or names a version, or
 *   different version words. Such a group holds whole certain groups, never a part of one.
 */
object Duplicates {
    const val MAX_GAP_MS = 2_000L

    /** What players write for a missing artist; no artist to have in common. */
    private val noArtist = setOf("<unknown>", "unknown", "unknownartist", "未知", "未知歌手", "未知艺术家", "未知艺人")

    /** Whether [artist] only says that there is none. */
    internal fun isNoArtist(artist: String): Boolean = TitleText.key(artist).let { it.isEmpty() || it in noArtist }

    private class Entry(val song: Song, val title: String, names: List<String>, shown: ShownArtists) {
        val artists: Set<String> = names.mapTo(HashSet(), shown::keyOf)

        /** What others may write as several artists, see [ArtistNames.apart]: "Simon" and "Garfunkel". */
        private val joined: List<Set<String>> =
            names.map { shown.names.apart(it).mapTo(HashSet(), shown::keyOf) }.filter { it.size > 1 }
        private val singleArtists: Set<String> = if (joined.isEmpty()) artists else artists + joined.flatten()

        fun hasArtistOf(other: Entry): Boolean =
            artists.any { it in other.artists } || namesAllOfOne(other) || other.namesAllOfOne(this)

        /** "Simon&Garfunkel" and "Simon/Garfunkel" are "Simon & Garfunkel" too, but "Simon" isn't. */
        private fun namesAllOfOne(other: Entry): Boolean = other.joined.any { singleArtists.containsAll(it) }
    }

    /** Songs known to be the same recording, often just one. */
    private class Recording(val entries: List<Entry>) {
        /** The shortest of its titles without the version: "A (x)" and "A x" are the same title. */
        val baseTitle: String = entries.map { SongVersions.baseTitle(it.song.title) }.minWith(compareBy({ it.length }, { it }))
        val shortestMs: Long = entries.minOf { it.song.durationMs }
    }

    fun find(songs: List<Song>, shown: ShownArtists, locale: Locale = Locale.getDefault()): List<DuplicateGroup> {
        val entries = songs.mapNotNull { song ->
            val artists = shown.names.of(song).filter { TitleText.key(it) !in noArtist }
            if (song.durationMs <= 0 || artists.isEmpty()) null else Entry(song, TitleText.key(song.title), artists, shown)
        }
        // Only songs whose names agree are compared with each other, never every pair.
        val recordings = entries.groupBy { it.title }.values.flatMap { sameTitle ->
            val byVersion = if (sameTitle.size == 1) listOf(sameTitle) else sameTitle.groupBy { SongVersions.of(it.song) }.values
            byVersion.flatMap { same -> cluster(same.map(::listOf), { it.first().song.durationMs }, { it }) }
                .map { Recording(it.flatten()) }
        }
        val certain = recordings.filter { it.entries.size > 1 }.map { group(DuplicateKind.Certain, it.entries) }
        val versions = recordings.groupBy { it.baseTitle }.values
            .filter { it.size > 1 }
            .flatMap { same -> cluster(same, { it.shortestMs }, { it.entries }) }
            .filter { it.size > 1 }
            .map { same -> group(DuplicateKind.Versions, same.flatMap { it.entries }) }

        val collator = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
        val byTitle = Comparator<DuplicateGroup> { a, b -> collator.compare(a.songs.first().title, b.songs.first().title) }
            .thenBy { it.songs.first().id }
        return certain.sortedWith(byTitle) + versions.sortedWith(byTitle)
    }

    private fun group(kind: DuplicateKind, entries: List<Entry>) =
        DuplicateGroup(kind, entries.map { it.song }.sortedWith(compareBy({ it.title.length }, { it.title }, { it.id })))

    /**
     * Puts [items] together so that every song of a cluster fits every other one: comparing only
     * neighbours would let a chain of small gaps join songs far apart in length.
     */
    private fun <T> cluster(items: List<T>, length: (T) -> Long, entries: (T) -> List<Entry>): List<List<T>> {
        val clusters = mutableListOf<MutableList<T>>()
        for (item in items.sortedWith(compareBy({ length(it) }, { entries(it).first().song.id }))) {
            val fitting = clusters.firstOrNull { cluster ->
                cluster.all { other -> entries(other).all { a -> entries(item).all { b -> fits(a, b) } } }
            }
            if (fitting != null) fitting += item else clusters += mutableListOf(item)
        }
        return clusters
    }

    private fun fits(a: Entry, b: Entry): Boolean =
        abs(a.song.durationMs - b.song.durationMs) <= MAX_GAP_MS && a.hasArtistOf(b)
}

/** Brings names to one form to compare them. */
internal object TitleText {
    private val punctuation = setOf(
        CharCategory.CONNECTOR_PUNCTUATION, CharCategory.DASH_PUNCTUATION, CharCategory.START_PUNCTUATION,
        CharCategory.END_PUNCTUATION, CharCategory.INITIAL_QUOTE_PUNCTUATION, CharCategory.FINAL_QUOTE_PUNCTUATION,
        CharCategory.OTHER_PUNCTUATION, CharCategory.CONTROL, CharCategory.FORMAT,
    )

    /** One width and one case, spaces and punctuation kept. */
    fun fold(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT)

    /**
     * [fold] without spaces and punctuation; a name made of nothing else keeps it. "#" stays, as it
     * tells keys apart (C and C#).
     */
    fun key(text: String): String {
        val folded = fold(text)
        return folded.filterNot { it != '#' && (it.isWhitespace() || it in "~`^|" || it.category in punctuation) }
            .ifEmpty { folded.trim() }
    }
}

/** The words that tell one version of a song from another, in its title or on its album. */
internal object SongVersions {
    // The patterns run on Android's own regex engine (ICU) but are tested on Java's: keep to the
    // syntax they share, and escape brackets inside character classes.

    /** An English word standing by itself; Chinese right next to it is fine ("DJ版"). */
    private fun word(pattern: String) = "(?<![a-z])(?:$pattern)(?![a-z])"

    /** What marks a version -> its pattern in text brought to one form by [TitleText.fold]. */
    private val patterns: Map<String, String> = mapOf(
        // Also "djx0.9".
        "dj" to """(?<![a-z])dj(?=x?[0-9]|[^a-z]|$)""",
        // Plurals too: albums say "Instrumentals" or "The Remixes".
        "remix" to word("re-?mix(?:es|ed)?|mix(?:es)?") + "|混音",
        "live" to word("live") + "|现场|現場|演唱会|演唱會|音乐会|音樂會",
        "backing" to "(?<![无無])伴奏|" + word("instrumentals?|inst|karaoke|off(?: |-)?vocals?|backing tracks?") +
            "|カラオケ|卡拉ok|无人声|無人聲|消音",
        "music" to "纯音乐|純音樂",
        "a cappella" to "清唱|[无無]伴奏|" + word("a ?capp?ellas?"),
        "cantonese" to """[粤粵][语語]|[粤粵]版|[(\[【]\s*[粤粵]\s*[)\]】]|""" + word("cantonese"),
        "mandarin" to """[国國][语語]|普通话|普通話|[国國]版|[(\[【]\s*[国國]\s*[)\]】]|""" + word("mandarin"),
        "female" to "女版|女声|女聲|女生版|女调|女調",
        "male" to "男版|男声|男聲|男生版|男调|男調",
        "duet" to "合唱|对唱|對唱|" + word("duet"),
        "speed" to "[变變加减減慢倍]速|" + word("sped ?-?up|speed ?-?up|slowed|nightcore") +
            """|[x×]\s*[0-2]\.[0-9]+|(?<![0-9.])[0-2]\.[0-9]+\s*[x×倍]""",
        "pitch" to "[变變升降][调調]|[升降]key",
        "acoustic" to "不插电|不插電|吉他版|钢琴版|鋼琴版|" + word("acoustics?|unplugged|piano ver(?:sions?)?"),
        "cover" to "翻唱|翻自|" + word("covers?"),
        "demo" to "小样|小樣|" + word("demos?"),
        "edit" to word("extended|edit|tv size"),
        "remaster" to "重制版|重製版|重录|重錄|" + word("remaster(?:ed)?|re-?recorded|taylor.?s version"),
        "surround" to "环绕|環繞|(?<![a-z0-9])[38]d(?![a-z0-9])",
    )
    private val versions: Map<String, Regex> = patterns.mapValues { Regex(it.value) }
    private val anyVersion = Regex(patterns.values.joinToString("|"))

    /** "(…版)": a version this list doesn't know, unless it only names the edition of an album. */
    private val otherVersion = Regex("""[(\[【]([^()\[\]【】]*版)[)\]】]""")
    private val edition = Regex("豪华|豪華|典藏|珍藏|收藏|精选|精選|数字|數字|数位|數位|纪念|紀念|标准|標準|限定|限量|普通|完整|正式|首版|再版|专辑|專輯")

    private val bracketed = Regex("""\([^()]*\)|\[[^\[\]]*\]|\{[^\{\}]*\}|【[^【】]*】|〔[^〔〕]*〕|〖[^〖〗]*〗|<[^<>]*>""")
    /** What follows the last dash. */
    private val dashTail = Regex("""\s[\-–—]\s(?:(?!\s[\-–—]\s).)*$""")
    /** What may follow the last version at a title's end; "本" is left of "粤版本". */
    private val versionEnd = Regex("""(?:本|[^()]{0,4}?(?:版本?|versions?|ver\.?|mix|edit))?\s*""")
    private const val MAX_VERSION_GAP = 4

    /** The versions [song] claims to be, in its title and its album together; most claim none. */
    fun of(song: Song): Set<String> = of(song.title, song.album)

    fun of(title: String, album: String?): Set<String> = of(title) + album?.let { of(it) }.orEmpty()

    /** Whether a song of these [versions] is one without its singer, which is as long as the one with. */
    fun isWithoutVoice(versions: Set<String>): Boolean = "backing" in versions || "music" in versions

    private fun of(text: String): Set<String> {
        val folded = TitleText.fold(text)
        val found = versions.filterValues { it.containsMatchIn(folded) }.keys
        val others = otherVersion.findAll(folded).map { it.groupValues[1] }
            .filter { !anyVersion.containsMatchIn(it) && !edition.containsMatchIn(it) }
        return found + others.map { TitleText.key(it) }
    }

    /**
     * [title] (as [TitleText.key] has it) without its bracketed parts and the version at its end:
     * "离人赋(DJx0.9降调版)", "离人赋 DJ版" and "离人赋" all give "离人赋". A title that is
     * nothing else stays whole.
     */
    fun baseTitle(title: String): String {
        var text = TitleText.fold(title)
        while (true) { // From the inside out, for brackets in brackets.
            val next = bracketed.replace(text, " ")
            if (next == text) break
            text = next
        }
        text = text.orIfBlank(TitleText.fold(title))
        dashTail.find(text)?.takeIf { anyVersion.containsMatchIn(it.value) }?.let { tail ->
            text = text.removeRange(tail.range).orIfBlank(text)
        }
        text = withoutVersionTail(text).orIfBlank(text)
        return TitleText.key(text)
    }

    /**
     * [text] without the versions it ends with, each close to the next. Step by step rather than
     * with one pattern, which would try every way to split a title full of version words.
     */
    private fun withoutVersionTail(text: String): String {
        val found = anyVersion.findAll(text).map { it.range }.toList()
        val last = found.lastOrNull()?.takeIf { versionEnd.matches(text.substring(it.last + 1)) } ?: return text
        var start = last.first
        for (range in found.asReversed().drop(1)) {
            val between = text.substring(range.last + 1, start)
            if (between.length > MAX_VERSION_GAP || between.any { it == '(' || it == ')' }) break
            start = range.first
        }
        return text.substring(0, start)
    }

    private fun String.orIfBlank(whole: String) = if (TitleText.key(this).none { it.isLetterOrDigit() }) whole else this
}
