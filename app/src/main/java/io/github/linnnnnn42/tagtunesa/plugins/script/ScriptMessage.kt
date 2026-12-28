package io.github.linnnnnn42.tagtunesa.plugins.script

import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction

/**
 * What the app and the plugins' process tell each other. All kinds have the same fields. [load] is the
 * number the app gave to this load of a plugin: after a reload the plugin has another one, so that
 * nothing said about the old one can reach the new one. [id] is the call's or the request's number,
 * and what [name] and [text] are depends on the kind.
 */
data class ScriptMessage(
    val kind: Kind,
    val load: Int,
    val id: Int = 0,
    val name: String = "",
    val text: String = "",
) {
    enum class Kind {
        // From the app
        /** Load the plugin: its environment as JSON in [name], its source in [text]. */
        Load,

        /** Call the method [name] with [text], a JSON array of arguments. */
        Call,
        Cancel,

        /** The answer to a [Request]: what PluginNetwork says of it as JSON in [name], the body in [text]. */
        Reply,
        Unload,

        // From the plugins' process
        /** The answer to a [Load] or [Call], as JSON. */
        Done,

        /** A [Load] or [Call] went wrong: a [ScriptFailure] in [name], and what it said. */
        Failed,

        /** The engine of this load is gone, after the [Failed] of its calls. */
        Gone,

        /** The plugin asks for [name] with [text] as its JSON arguments. */
        Request,

        /** A [Request] isn't needed any more. */
        Abort,

        /** The plugin keeps [text] under the key [name], or nothing any more if [id] is 0. */
        Store,

        /** The plugin wrote [text] to its console, at level [name]. */
        Log,
    }

    /** As many bytes as [encode] gives. */
    fun size(): Long = HEAD_BYTES + utf8Size(name) + utf8Size(text)

    /**
     * Gives the message as bytes to [take], in parts of at most [partBytes], so that a long text
     * isn't in memory a second time as a whole.
     */
    fun encode(partBytes: Int, take: (part: ByteArray, last: Boolean) -> Unit) {
        var left = size()
        val part = ByteBuffer.allocate(minOf(left, partBytes.toLong()).toInt())
        fun flush() {
            left -= part.position()
            take(part.array().copyOf(part.position()), left == 0L)
            part.clear()
        }
        part.put(kind.ordinal.toByte()).putInt(load).putInt(id)
        for (field in arrayOf(name, text)) {
            if (part.remaining() < Int.SIZE_BYTES) flush()
            part.putInt(utf8Size(field).toInt())
            val encoder = Charsets.UTF_8.newEncoder()
                .onMalformedInput(CodingErrorAction.REPLACE).onUnmappableCharacter(CodingErrorAction.REPLACE)
            val chars = CharBuffer.wrap(field)
            while (encoder.encode(chars, part, true).isOverflow) flush()
        }
        flush()
    }

    companion object {
        /** The longest messages the app sends and takes, in bytes. */
        const val MAX_TO_PLUGINS = 24 shl 20
        const val MAX_FROM_PLUGINS = 8 shl 20

        private const val HEAD_BYTES = 1L + 4 * Int.SIZE_BYTES

        /** Half a pair of surrogates becomes a question mark, as everywhere in Java. */
        private fun utf8Size(text: String): Long {
            var size = 0L
            var i = 0
            while (i < text.length) {
                val char = text[i++]
                size += when {
                    char < '\u0080' -> 1
                    char < '\u0800' -> 2
                    !char.isSurrogate() -> 3
                    char.isHighSurrogate() && i < text.length && text[i].isLowSurrogate() -> 4.also { i++ }
                    else -> 1
                }
            }
            return size
        }

        /** Reads a message; [IOException] if it isn't one, as the other side isn't to be trusted. */
        fun decode(bytes: ByteArray, length: Int = bytes.size): ScriptMessage {
            val input = DataInputStream(ByteArrayInputStream(bytes, 0, length))
            val kind = Kind.entries.getOrNull(input.readUnsignedByte()) ?: throw IOException("Unknown message")
            val load = input.readInt()
            val id = input.readInt()
            fun field(): String {
                val size = input.readInt()
                val left = input.available()
                if (size !in 0..left) throw IOException("Broken message")
                input.skipBytes(size)
                return String(bytes, length - left, size, Charsets.UTF_8)
            }
            return ScriptMessage(kind, load, id, field(), field())
        }
    }
}

/** Why a load or a call failed inside the plugins' process. */
enum class ScriptFailure {
    /** The plugin threw something, or its promise was rejected. */
    Threw,

    /** It isn't a plugin, or its outermost code failed. */
    NotLoaded,
    NoSuchMethod,
    TooLong,
    OutOfMemory,
    AnswerTooLarge,
}
