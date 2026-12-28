package io.github.linnnnnn42.tagtunesa.plugins.script

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/**
 * What the app and the plugins' process tell each other. All kinds have the same fields; [id] is the
 * call's or the request's number, and what [name] and [text] are depends on the kind.
 */
data class ScriptMessage(
    val kind: Kind,
    val plugin: String,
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

        /** The answer to a [Request]: `ok` or `error` in [name]. */
        Reply,
        Unload,

        // From the plugins' process
        /** The answer to a [Load] or [Call], as JSON. */
        Done,

        /** A [Load] or [Call] went wrong: a [ScriptFailure] in [name], and what it said. */
        Failed,

        /** The plugin's engine is gone, and is to be loaded again before another call. */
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

    fun encode(): ByteArray {
        val bytes = ByteArrayOutputStream(text.length + name.length + 64)
        DataOutputStream(bytes).run {
            writeByte(kind.ordinal)
            writeInt(id)
            for (field in listOf(plugin, name, text)) {
                val encoded = field.toByteArray()
                writeInt(encoded.size)
                write(encoded)
            }
        }
        return bytes.toByteArray()
    }

    companion object {
        /** The longest message either side takes, in bytes. */
        const val MAX_BYTES = 24 shl 20

        /** Reads a message; [IOException] if it isn't one, as the other side isn't to be trusted. */
        fun decode(bytes: ByteArray): ScriptMessage {
            val input = DataInputStream(ByteArrayInputStream(bytes))
            val kind = Kind.entries.getOrNull(input.readUnsignedByte()) ?: throw IOException("Unknown message")
            val id = input.readInt()
            fun field(): String {
                val size = input.readInt()
                if (size !in 0..input.available()) throw IOException("Broken message")
                return ByteArray(size).also(input::readFully).decodeToString()
            }
            return ScriptMessage(kind, field(), id, field(), field())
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
