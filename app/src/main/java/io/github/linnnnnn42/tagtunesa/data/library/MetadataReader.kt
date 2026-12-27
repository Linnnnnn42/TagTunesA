package io.github.linnnnnn42.tagtunesa.data.library

import android.content.Context
import android.media.MediaMetadataRetriever
import android.util.Log
import io.github.linnnnnn42.tagtunesa.domain.LrcParser
import io.github.linnnnnn42.tagtunesa.domain.LyricLine
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.id3.AbstractID3v2Tag
import org.jaudiotagger.tag.id3.AbstractTagFrame
import org.jaudiotagger.tag.id3.framebody.FrameBodySYLT
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.util.logging.Level
import java.util.logging.Logger

/** Tag data read from an audio file. Every field is optional. */
data class AudioMetadata(
    val title: String? = null,
    val artist: String? = null,
    val artists: String? = null,
    val album: String? = null,
    val lyrics: String? = null,
    val bpm: String? = null,
    val grouping: String? = null,
    val cover: ByteArray? = null,
)

/**
 * Reads tags with jaudiotagger (lyrics incl. ID3 SYLT, artwork, multi-value artists...), falling
 * back to Android's [MediaMetadataRetriever] when the file can't be parsed. A sidecar `.lrc`
 * file next to the audio file is used when the tags contain no synchronised lyrics.
 */
class MetadataReader(private val context: Context) {

    init {
        // jaudiotagger is extremely chatty on java.util.logging.
        Logger.getLogger("org.jaudiotagger").level = Level.OFF
    }

    fun read(audio: AudioFile): AudioMetadata {
        val file = audio.path.takeIf { it.isNotEmpty() }?.let(::File)
        val fromTags = file?.takeIf { it.canRead() }?.let { readWithJAudioTagger(it) }
        val base = fromTags ?: readWithRetriever(audio)

        val lyrics = chooseLyrics(base.lyrics, file?.let(::readSidecarLrc))
        return base.copy(lyrics = lyrics)
    }

    private fun readWithJAudioTagger(file: File): AudioMetadata? = try {
        val tag: Tag? = AudioFileIO.read(file).tag
        if (tag == null) {
            AudioMetadata()
        } else {
            val artists = runCatching { tag.getAll(FieldKey.ARTISTS) }.getOrNull()
                ?.flatMap { it.split('\u0000') }
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.distinct()
                .orEmpty()
                .ifEmpty {
                    runCatching { tag.getAll(FieldKey.ARTIST) }.getOrNull().orEmpty()
                        .map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                }

            AudioMetadata(
                title = tag.field(FieldKey.TITLE),
                artist = tag.field(FieldKey.ARTIST),
                artists = artists.takeIf { it.size > 1 }?.joinToString(" / "),
                album = tag.field(FieldKey.ALBUM),
                lyrics = readSyltLyrics(tag)
                    ?: tag.field(FieldKey.LYRICS)
                    ?: tag.rawField("UNSYNCEDLYRICS")
                    ?: tag.rawField("UNSYNCED LYRICS"),
                bpm = tag.field(FieldKey.BPM),
                grouping = tag.field(FieldKey.GROUPING),
                cover = runCatching { tag.firstArtwork?.binaryData }.getOrNull()?.takeIf { it.isNotEmpty() },
            )
        }
    } catch (t: Throwable) {
        // Unsupported container (e.g. opus), broken tags, OOM on huge artwork...
        Log.w(TAG, "jaudiotagger failed for ${file.name}: ${t.javaClass.simpleName}: ${t.message}")
        null
    }

    private fun Tag.field(key: FieldKey): String? =
        runCatching { getFirst(key) }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    private fun Tag.rawField(id: String): String? =
        runCatching { getFirst(id) }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    /** ID3v2 SYLT (synchronised lyrics) frame -> LRC text. Only millisecond timestamps are supported. */
    private fun readSyltLyrics(tag: Tag): String? {
        val id3 = tag as? AbstractID3v2Tag ?: return null
        val body = runCatching { id3.getFrame("SYLT") }.getOrNull()
            ?.firstNotNullOfOrNull { (it as? AbstractTagFrame)?.body as? FrameBodySYLT }
            ?: return null
        if (body.timeStampFormat != 2) return null // 1 = MPEG frames, not supported
        val entries = parseSylt(body.lyrics ?: return null, body.textEncoding.toInt())
        return entries.takeIf { it.isNotEmpty() }?.let(LrcParser::toLrc)
    }

    private fun readWithRetriever(audio: AudioFile): AudioMetadata {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, audio.uri)
            AudioMetadata(
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()?.ifEmpty { null },
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim()?.ifEmpty { null },
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim()?.ifEmpty { null },
                cover = retriever.embeddedPicture,
            )
        } catch (t: Throwable) {
            Log.w(TAG, "MediaMetadataRetriever failed for ${audio.filename}: ${t.message}")
            AudioMetadata()
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** Best effort: on Android 11+ non-media files are usually not readable through paths. */
    private fun readSidecarLrc(audioFile: File): String? {
        return runCatching { sidecarLrc(audioFile)?.let { decodeText(it.readBytes()) } }.getOrNull()
    }

    /** Synced lyrics win over plain ones; embedded lyrics win over the sidecar file. */
    private fun chooseLyrics(embedded: String?, sidecar: String?): String? {
        val candidates = listOfNotNull(embedded, sidecar).filter { it.isNotBlank() }
        return candidates.firstOrNull { LrcParser.isSynced(it) } ?: candidates.firstOrNull()
    }

    companion object {
        private const val TAG = "MetadataReader"

        /** The `.lrc` file beside a song, null when there is none or it can't be read. */
        fun sidecarLrc(audioFile: File): File? =
            File(audioFile.parentFile, audioFile.nameWithoutExtension + ".lrc")
                .takeIf { it.isFile && it.canRead() && it.length() < 1_000_000 }

        /** Parses the raw lyrics payload of a SYLT frame: (text, terminator, 4-byte timestamp)*. */
        fun parseSylt(data: ByteArray, encoding: Int): List<LyricLine> {
            val charset: Charset = when (encoding) {
                0 -> Charsets.ISO_8859_1
                1 -> Charsets.UTF_16
                2 -> Charsets.UTF_16BE
                else -> Charsets.UTF_8
            }
            val wide = encoding == 1 || encoding == 2
            val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
            val result = mutableListOf<LyricLine>()
            var bomCharset: Charset? = null
            while (buffer.remaining() > 4) {
                val start = buffer.position()
                var end = start
                if (wide) {
                    while (end + 1 < data.size && !(data[end] == 0.toByte() && data[end + 1] == 0.toByte())) end += 2
                } else {
                    while (end < data.size && data[end] != 0.toByte()) end++
                }
                var textBytes = data.copyOfRange(start, minOf(end, data.size))
                // UTF-16 with BOM: only the first string is guaranteed to carry the BOM.
                var cs = charset
                if (encoding == 1) {
                    if (textBytes.size >= 2 && (textBytes[0] == 0xFF.toByte() && textBytes[1] == 0xFE.toByte())) {
                        bomCharset = Charsets.UTF_16LE
                        textBytes = textBytes.copyOfRange(2, textBytes.size)
                    } else if (textBytes.size >= 2 && (textBytes[0] == 0xFE.toByte() && textBytes[1] == 0xFF.toByte())) {
                        bomCharset = Charsets.UTF_16BE
                        textBytes = textBytes.copyOfRange(2, textBytes.size)
                    }
                    cs = bomCharset ?: Charsets.UTF_16LE
                }
                val terminatorSize = if (wide) 2 else 1
                val next = end + terminatorSize
                if (next + 4 > data.size) break
                buffer.position(next)
                val time = buffer.int.toLong() and 0xFFFFFFFFL
                val text = String(textBytes, cs).trim().trimStart('\n')
                result += LyricLine(time, text)
            }
            return result
        }

        /** Decodes text files that may be UTF-8 (with/without BOM), UTF-16 with BOM, or GBK. */
        fun decodeText(bytes: ByteArray): String {
            if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            }
            if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
            val utf8 = Charsets.UTF_8.newDecoder()
            return try {
                utf8.decode(ByteBuffer.wrap(bytes)).toString().trimStart(0xFEFF.toChar())
            } catch (_: Exception) {
                runCatching { String(bytes, Charset.forName("GBK")) }.getOrElse { String(bytes) }
            }
        }
    }
}
