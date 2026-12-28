package io.github.linnnnnn42.tagtunesa.domain

/** One word (or syllable) of a word-timed lyric line, sung from [startMs] to [endMs]. */
data class LyricWord(val startMs: Long, val endMs: Long, val text: String)

/**
 * One timed line of synchronised lyrics: the original [text], optionally timed word by word
 * ([words], whose texts join up to [text]), a [pronunciation] (romaji, Jyutping, pinyin, ...)
 * and [translations].
 */
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val words: List<LyricWord> = emptyList(),
    val pronunciation: String? = null,
    val pronunciationWords: List<LyricWord> = emptyList(),
    val translations: List<String> = emptyList(),
) {
    /** The original followed by its translations, one per line. */
    val displayText: String
        get() = if (translations.isEmpty()) text
        else (listOf(text) + translations).filter { it.isNotEmpty() }.joinToString("\n")
}

/** Parsed lyrics of a song. */
sealed interface Lyrics {
    data object None : Lyrics

    /** Lyrics without timing information. */
    data class Plain(val text: String) : Lyrics

    /** Time-synchronised lyrics, sorted by [LyricLine.timeMs]. */
    data class Synced(val lines: List<LyricLine>) : Lyrics
}

/** Unicode byte order mark (U+FEFF), stripped from the start of lyrics text. */
internal val BOM: Char = 0xFEFF.toChar()

/**
 * Parser for the LRC lyrics format (also used for lyrics embedded in tags such as ID3 USLT,
 * Vorbis `LYRICS` / `UNSYNCEDLYRICS` and MP4 `©lyr`).
 *
 * Supports multiple time tags per line (`[00:01.00][00:20.00]chorus`), `[mm:ss]`, `[mm:ss.xx]`,
 * `[mm:ss.xxx]` and `[mm:ss:xx]`, the `[offset:±ms]` tag and ignores ID tags such as `[ar:...]`.
 *
 * Word timing is read from enhanced LRC (`[00:01.00]<00:01.00>one <00:01.50>two <00:02.00>`) and
 * from time tags inside the line (`[00:01.00]one[00:01.50]two[00:02.00]`). Lines sharing a
 * timestamp form one entry: the first (or the word-timed one) is the original, a Latin-script line
 * under a Chinese / Japanese / Korean original is its pronunciation, the rest are translations.
 */
object LrcParser {
    private val leadingTimeTag = Regex("""^\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val offsetTag = Regex("""^\[offset:\s*([+-]?\d+)\s*]$""", RegexOption.IGNORE_CASE)
    private val idTag = Regex("""^\[[a-zA-Z#]+:.*]$""")
    private val wordTimeTag = Regex("""[<\[](\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?[>\]]""")

    /** One LRC line; the last word's end is -1 when the line has no closing time tag. */
    private class RawLine(val timeMs: Long, val text: String, val words: List<LyricWord>)

    fun parse(raw: String?): Lyrics {
        if (raw.isNullOrBlank()) return Lyrics.None
        val text = raw.replace("\r\n", "\n").replace('\r', '\n').trimStart(BOM)

        var offsetMs = 0L
        val synced = mutableListOf<RawLine>()
        val plainLines = mutableListOf<String>()

        for (rawLine in text.split('\n')) {
            val line = rawLine.trim()
            offsetTag.matchEntire(line)?.let { match ->
                offsetMs = match.groupValues[1].toLongOrNull() ?: 0L
                continue
            }

            var rest = line
            val stamps = mutableListOf<Long>()
            while (true) {
                val match = leadingTimeTag.find(rest) ?: break
                stamps += match.toMillis()
                rest = rest.substring(match.range.last + 1).trimStart()
            }

            if (stamps.isEmpty()) {
                if (!idTag.matches(line)) plainLines += line
            } else if (stamps.size == 1 && wordTimeTag.containsMatchIn(rest)) {
                val words = parseWords(stamps[0], rest)
                synced += RawLine(stamps[0], words.joinToString("") { it.text }, words)
            } else {
                val content = rest.replace(wordTimeTag, "").trim()
                stamps.forEach { synced += RawLine(it, content, emptyList()) }
            }
        }

        if (synced.isNotEmpty()) {
            // A positive LRC offset makes the lyrics show up earlier.
            val merged = synced
                .groupBy { it.timeMs }
                .map { (_, group) -> merge(group).shifted(-offsetMs) }
                .sortedBy { it.timeMs }
            return Lyrics.Synced(closeWords(merged))
        }

        val plain = plainLines.joinToString("\n").trim()
        return if (plain.isEmpty()) Lyrics.None else Lyrics.Plain(plain)
    }

    /** Splits [text], which follows the line's [startMs] tag, at its word time tags. */
    private fun parseWords(startMs: Long, text: String): List<LyricWord> {
        val words = mutableListOf<LyricWord>()
        var time = startMs
        var from = 0
        fun add(until: Int, endMs: Long) {
            val word = text.substring(from, until)
            if (word.isNotEmpty()) words += LyricWord(time, endMs, word)
        }
        for (match in wordTimeTag.findAll(text)) {
            val tagTime = match.toMillis()
            add(match.range.first, tagTime)
            time = tagTime
            from = match.range.last + 1
        }
        add(text.length, -1)
        // Drop blanks around the line so the words join up to the trimmed text.
        while (words.isNotEmpty() && words.first().text.isBlank()) words.removeAt(0)
        while (words.isNotEmpty() && words.last().text.isBlank()) words.removeAt(words.lastIndex)
        if (words.isNotEmpty()) {
            words[0] = words[0].copy(text = words[0].text.trimStart())
            words[words.lastIndex] = words.last().copy(text = words.last().text.trimEnd())
        }
        return words
    }

    private fun merge(group: List<RawLine>): LyricLine {
        val time = group.first().timeMs
        val entries = group.filter { it.text.isNotEmpty() }
        val original = entries.firstOrNull { it.words.isNotEmpty() } ?: entries.firstOrNull()
            ?: return LyricLine(time, "")
        val others = entries.filter { it !== original }
        val pronunciation = others.firstOrNull { isPronunciation(it.text, original.text) }
        return LyricLine(
            timeMs = time,
            text = original.text,
            words = original.words,
            pronunciation = pronunciation?.text,
            pronunciationWords = pronunciation?.words.orEmpty(),
            translations = others.filter { it !== pronunciation }.map { it.text },
        )
    }

    private fun LyricLine.shifted(byMs: Long): LyricLine {
        if (byMs == 0L) return this
        fun Long.shift() = (this + byMs).coerceAtLeast(0L)
        fun List<LyricWord>.shift() = map { w ->
            w.copy(startMs = w.startMs.shift(), endMs = if (w.endMs < 0) -1 else w.endMs.shift())
        }
        return copy(timeMs = timeMs.shift(), words = words.shift(), pronunciationWords = pronunciationWords.shift())
    }

    /** A last word without a closing time tag ends when the next line starts. */
    private fun closeWords(lines: List<LyricLine>): List<LyricLine> = lines.mapIndexed { i, line ->
        if (line.words.none { it.endMs < 0 } && line.pronunciationWords.none { it.endMs < 0 }) return@mapIndexed line
        val next = lines.getOrNull(i + 1)?.timeMs
        fun List<LyricWord>.close() = map { w ->
            if (w.endMs >= 0) w else w.copy(endMs = maxOf(w.startMs, next ?: (w.startMs + 1_000)))
        }
        line.copy(words = line.words.close(), pronunciationWords = line.pronunciationWords.close())
    }

    /**
     * Whether [line] reads like the pronunciation of [original]: the original is written in
     * Chinese, Japanese or Korean script, and [line] is in Latin script (romaji, Jyutping,
     * pinyin) with capitalised words only where copied from the original (names, English
     * words). A capitalised English translation therefore stays a translation.
     */
    internal fun isPronunciation(line: String, original: String): Boolean {
        if (!original.any(::isCjk) || line.none { it.isLetter() }) return false
        if (line.any { it.isLetter() && !isLatin(it) }) return false
        return line.split(' ', '\t').filter { token -> token.any { it.isUpperCase() } }.all { token ->
            val word = token.trim { !it.isLetterOrDigit() }
            word.isEmpty() || original.contains(word, ignoreCase = true)
        }
    }

    /** Whether [c] is of a Chinese, Japanese or Korean script. */
    internal fun isCjk(c: Char): Boolean = when (Character.UnicodeScript.of(c.code)) {
        Character.UnicodeScript.HAN,
        Character.UnicodeScript.HIRAGANA,
        Character.UnicodeScript.KATAKANA,
        Character.UnicodeScript.HANGUL,
        Character.UnicodeScript.BOPOMOFO,
        -> true
        else -> false
    }

    private fun isLatin(c: Char): Boolean = Character.UnicodeScript.of(c.code) == Character.UnicodeScript.LATIN

    private fun MatchResult.toMillis(): Long {
        val minutes = groupValues[1].toLong()
        val seconds = groupValues[2].toLong()
        val fraction = groupValues[3]
        val fractionMs = when (fraction.length) {
            0 -> 0L
            1 -> fraction.toLong() * 100
            2 -> fraction.toLong() * 10
            else -> fraction.toLong()
        }
        return (minutes * 60 + seconds) * 1000 + fractionMs
    }

    /**
     * Index of the line that should be displayed at [positionMs]
     * (the last line whose timestamp is <= position), or -1 before the first line.
     */
    fun currentIndex(lines: List<LyricLine>, positionMs: Long): Int {
        var low = 0
        var high = lines.lastIndex
        var result = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }

    /** Converts timed entries (e.g. from an ID3 SYLT frame) to LRC text. */
    fun toLrc(entries: List<LyricLine>): String =
        entries.sortedBy { it.timeMs }.joinToString("\n") { "${formatTag(it.timeMs)}${it.text}" }

    private fun formatTag(ms: Long): String {
        val totalSeconds = ms / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        val hundredths = (ms % 1000) / 10
        return "[%02d:%02d.%02d]".format(minutes, seconds, hundredths)
    }

    /** True when [raw] contains at least one LRC time tag. */
    fun isSynced(raw: String?): Boolean = parse(raw) is Lyrics.Synced
}

/** Helpers to derive search text and instrumental detection from lyrics. */
object LyricsText {
    const val INSTRUMENTAL = "Instrumental - 纯音乐"

    /** Bump when parsing changes what [searchText] returns, so stored search texts get rebuilt. */
    const val VERSION = 2

    private val instrumentalHints = listOf(
        "纯音乐", "純音樂", "instrumental", "此歌曲为没有填词的纯音乐",
    )

    /**
     * Text used when searching by lyrics: all lyric lines and their translations joined by a
     * space (timestamps and pronunciations removed). Very short lyrics are treated as an
     * instrumental piece, like the original app did. Returns null when the song has no lyrics.
     */
    fun searchText(lyrics: Lyrics): String? = when (lyrics) {
        Lyrics.None -> null
        is Lyrics.Plain ->
            if (isInstrumental(lyrics)) INSTRUMENTAL else lyrics.text.replace('\n', ' ')

        is Lyrics.Synced ->
            if (isInstrumental(lyrics)) INSTRUMENTAL
            else lyrics.lines.joinToString(" ") { it.displayText.replace('\n', ' ') }.trim()
    }

    fun isInstrumental(lyrics: Lyrics): Boolean = when (lyrics) {
        Lyrics.None -> false
        is Lyrics.Plain -> lyrics.text.length <= 5 || looksInstrumental(lyrics.text.lines())
        is Lyrics.Synced ->
            lyrics.lines.size <= 5 || looksInstrumental(lyrics.lines.flatMap { it.displayText.lines() })
    }

    /** Lyrics that only consist of credits plus an "instrumental, please enjoy" note. */
    private fun looksInstrumental(lines: List<String>): Boolean {
        val meaningful = lines.map { it.trim() }
            .filter { it.isNotEmpty() && !it.contains(':') && !it.contains('：') }
        return meaningful.size <= 2 &&
            meaningful.any { line -> instrumentalHints.any { line.contains(it, ignoreCase = true) } }
    }
}
