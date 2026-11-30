package io.github.linnnnnn42.tagtunesa.domain

/** One timed line of synchronised lyrics. */
data class LyricLine(val timeMs: Long, val text: String)

/** Parsed lyrics of a song. */
sealed interface Lyrics {
    data object None : Lyrics

    /** Lyrics without timing information. */
    data class Plain(val text: String) : Lyrics

    /** Time-synchronised lyrics, sorted by [LyricLine.timeMs]. */
    data class Synced(val lines: List<LyricLine>) : Lyrics
}

/**
 * Parser for the LRC lyrics format (also used for lyrics embedded in tags such as ID3 USLT,
 * Vorbis `LYRICS` / `UNSYNCEDLYRICS` and MP4 `©lyr`).
 *
 * Supports multiple time tags per line (`[00:01.00][00:20.00]chorus`), `[mm:ss]`, `[mm:ss.xx]`,
 * `[mm:ss.xxx]` and `[mm:ss:xx]`, the `[offset:±ms]` tag, enhanced-LRC word timestamps
 * (`<mm:ss.xx>`, stripped) and ignores ID tags such as `[ar:...]`.
 */
/** Unicode byte order mark (U+FEFF), stripped from the start of lyrics text. */
internal val BOM: Char = 0xFEFF.toChar()

object LrcParser {
    private val leadingTimeTag = Regex("""^\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val offsetTag = Regex("""^\[offset:\s*([+-]?\d+)\s*]$""", RegexOption.IGNORE_CASE)
    private val idTag = Regex("""^\[[a-zA-Z#]+:.*]$""")
    private val wordTimeTag = Regex("""<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>""")

    fun parse(raw: String?): Lyrics {
        if (raw.isNullOrBlank()) return Lyrics.None
        val text = raw.replace("\r\n", "\n").replace('\r', '\n').trimStart(BOM)

        var offsetMs = 0L
        val synced = mutableListOf<LyricLine>()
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
            } else {
                val content = rest.replace(wordTimeTag, "").trim()
                stamps.forEach { synced += LyricLine(it, content) }
            }
        }

        if (synced.isNotEmpty()) {
            // Lines sharing a timestamp (typically original + translation) are merged into one
            // multi-line entry. A positive LRC offset makes the lyrics show up earlier.
            val merged = synced
                .groupBy { it.timeMs }
                .map { (time, group) ->
                    val texts = group.map { it.text }.filter { it.isNotEmpty() }
                    LyricLine(
                        timeMs = (time - offsetMs).coerceAtLeast(0L),
                        text = texts.joinToString("\n"),
                    )
                }
                .sortedBy { it.timeMs }
            return Lyrics.Synced(merged)
        }

        val plain = plainLines.joinToString("\n").trim()
        return if (plain.isEmpty()) Lyrics.None else Lyrics.Plain(plain)
    }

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

    private val instrumentalHints = listOf(
        "纯音乐", "純音樂", "instrumental", "此歌曲为没有填词的纯音乐",
    )

    /**
     * Text used when searching by lyrics: all lyric lines joined by a space (timestamps removed).
     * Very short lyrics are treated as an instrumental piece, like the original app did.
     * Returns null when the song has no lyrics at all.
     */
    fun searchText(lyrics: Lyrics): String? = when (lyrics) {
        Lyrics.None -> null
        is Lyrics.Plain ->
            if (isInstrumental(lyrics)) INSTRUMENTAL else lyrics.text.replace('\n', ' ')

        is Lyrics.Synced ->
            if (isInstrumental(lyrics)) INSTRUMENTAL
            else lyrics.lines.joinToString(" ") { it.text.replace('\n', ' ') }.trim()
    }

    fun isInstrumental(lyrics: Lyrics): Boolean = when (lyrics) {
        Lyrics.None -> false
        is Lyrics.Plain -> lyrics.text.length <= 5 || looksInstrumental(lyrics.text.lines())
        is Lyrics.Synced ->
            lyrics.lines.size <= 5 || looksInstrumental(lyrics.lines.flatMap { it.text.lines() })
    }

    /** Lyrics that only consist of credits plus an "instrumental, please enjoy" note. */
    private fun looksInstrumental(lines: List<String>): Boolean {
        val meaningful = lines.map { it.trim() }
            .filter { it.isNotEmpty() && !it.contains(':') && !it.contains('：') }
        return meaningful.size <= 2 &&
            meaningful.any { line -> instrumentalHints.any { line.contains(it, ignoreCase = true) } }
    }
}
