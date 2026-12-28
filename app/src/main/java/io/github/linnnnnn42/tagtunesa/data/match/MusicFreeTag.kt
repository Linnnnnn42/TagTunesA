package io.github.linnnnnn42.tagtunesa.data.match

import io.github.linnnnnn42.tagtunesa.plugins.PluginAnswers
import io.github.linnnnnn42.tagtunesa.plugins.SongOnPlatform
import io.github.linnnnnn42.tagtunesa.plugins.jsonProblem
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.id3.AbstractID3v2Tag
import org.jaudiotagger.tag.id3.AbstractTagFrame
import org.jaudiotagger.tag.id3.Id3SupportingTag
import org.jaudiotagger.tag.id3.framebody.FrameBodyTXXX
import org.jaudiotagger.tag.mp4.Mp4Tag
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.util.logging.Level
import java.util.logging.Logger

/**
 * What MusicFree (from version 1.0) writes into the songs it downloads: which song on which platform
 * the file is, as JSON in a tag of its own, `{"v": 1, "item": {"platform": …, "id": …, …}}`. It is only
 * ever read here. Anyone can edit a file, so it is checked like the answer of a plugin; what isn't as it
 * should be counts as no tag at all.
 */
object MusicFreeTag {
    private const val KEY = "MF_MUSICITEM"

    /** The key in an MP4 file, where tags without a place of their own have one like this. */
    private const val MP4_KEY = "----:com.apple.iTunes:$KEY"
    private const val VERSION = 1.0

    /** In characters. MusicFree writes no more either. */
    private const val MAX_LENGTH = 8192

    init {
        Logger.getLogger("org.jaudiotagger").level = Level.OFF
    }

    /** The song [file] says it is, or null if it doesn't or can't be read. [title] is for one without a title there. */
    fun read(file: File, title: String): SongOnPlatform? = try {
        AudioFileIO.read(file).tag?.let(::textIn)?.let { parse(it, title) }
    } catch (_: Exception) {
        // A kind of file that isn't known, or a damaged one.
        null
    } catch (_: OutOfMemoryError) {
        // A picture of many megabytes in it, say.
        null
    }

    private fun textIn(tag: Tag): String? = when (tag) {
        is AbstractID3v2Tag -> tag.getFields("TXXX")
            .mapNotNull { (it as? AbstractTagFrame)?.body as? FrameBodyTXXX }
            .firstOrNull { it.description.equals(KEY, ignoreCase = true) }?.firstTextValue
        is Id3SupportingTag -> tag.iD3Tag?.let(::textIn)
        is Mp4Tag -> tag.getFirst(MP4_KEY)
        else -> tag.getFirst(KEY)
    }

    fun parse(text: String, title: String): SongOnPlatform? {
        if (text.length > MAX_LENGTH || jsonProblem(text, MAX_LENGTH) != null) return null
        val item = try {
            val json = JSONObject(text)
            if ((json.opt("v") as? Number)?.toDouble() != VERSION) return null
            json.optJSONObject("item") ?: return null
        } catch (_: JSONException) {
            return null
        }
        return PluginAnswers.songOnPlatform(item, title)
    }
}
