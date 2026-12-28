package io.github.linnnnnn42.tagtunesa.data.match

import android.util.Log
import io.github.linnnnnn42.tagtunesa.data.db.SongMatch
import io.github.linnnnnn42.tagtunesa.domain.SongCandidates
import io.github.linnnnnn42.tagtunesa.domain.TitleText
import io.github.linnnnnn42.tagtunesa.plugins.MusicPlugin
import io.github.linnnnnn42.tagtunesa.plugins.PlatformSong
import io.github.linnnnnn42.tagtunesa.plugins.PluginException
import io.github.linnnnnn42.tagtunesa.plugins.PluginMethod
import org.json.JSONObject

/** What a plugin calls a song of a platform it may or may not know. */
data class TriedSong(
    val title: String,
    /** What the plugin has under the song's id; null if it doesn't say. */
    val answer: String?,
    /** Null if that can't be told. */
    val isSame: Boolean?,
)

data class TrialResult(val songs: List<TriedSong>) {
    enum class Verdict { Same, Different, Unknown }

    /** One that differs outweighs others: small numbers are songs on every platform. */
    val verdict: Verdict
        get() = when {
            songs.any { it.isSame == false } -> Verdict.Different
            songs.any { it.isSame == true } -> Verdict.Same
            else -> Verdict.Unknown
        }
}

/**
 * Tries whether a plugin knows the songs of a platform of another name, by asking it for a few of them
 * by their ids. What they are called is kept from it: many plugins give back what they are given.
 */
object AliasTrial {
    private const val TAG = "AliasTrial"

    /** How many songs are tried. */
    const val COUNT = 3

    /** What makes a song known by something else than its id. */
    private val TELLING = listOf("title", "artist", "album", "artwork", "duration", "alias", "name", "singer", "songName", "platform")
    private val titleTag = Regex("""\[ti:([^\]]*)]""", RegexOption.IGNORE_CASE)
    private val timeTag = Regex("""\[[\d:.]+]""")
    private const val FIRST_LINES = 5

    suspend fun run(plugin: MusicPlugin, matches: List<SongMatch>): TrialResult =
        TrialResult(matches.take(COUNT).map { ask(plugin, it) })

    private suspend fun ask(plugin: MusicPlugin, match: SongMatch): TriedSong {
        val song = match.song().let { it.copy(raw = withoutNames(it)) }
        val methods = plugin.info.methods
        if (PluginMethod.MusicInfo in methods) {
            val title = attempt { plugin.songInfo(song) }?.title
            if (title != null) return TriedSong(match.title, title, SongCandidates.haveSameTitle(match.title, title))
        }
        if (PluginMethod.Lyrics in methods) {
            val lyrics = attempt { plugin.lyrics(song) }
            val text = lyrics?.text ?: lyrics?.lines?.joinToString("\n") { it.text.text }
            if (text != null) return byLyrics(match.title, text)
        }
        return TriedSong(match.title, null, null)
    }

    /** Lyrics often begin with the title; that they don't says nothing. */
    private fun byLyrics(title: String, lyrics: String): TriedSong {
        val named = titleTag.find(lyrics)?.groupValues?.get(1)?.trim().orEmpty()
        if (named.isNotEmpty()) return TriedSong(title, named, SongCandidates.haveSameTitle(title, named))
        val key = TitleText.key(title)
        val line = lyrics.lineSequence().map { it.replace(timeTag, "").trim() }.filter { it.isNotEmpty() }.take(FIRST_LINES)
            .find { key.length > 1 && key in TitleText.key(it) }
        return TriedSong(title, line, if (line != null) true else null)
    }

    private fun withoutNames(song: PlatformSong): String =
        JSONObject(song.raw).apply { TELLING.forEach { remove(it) } }.toString()

    private suspend fun <T> attempt(ask: suspend () -> T): T? = try {
        ask()
    } catch (e: PluginException) {
        Log.w(TAG, "The plugin has no answer", e)
        null
    }
}
