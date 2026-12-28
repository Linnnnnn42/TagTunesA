package io.github.linnnnnn42.tagtunesa.data.backup

import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater

/**
 * Text that takes less memory than a string, for thousands of long ones at once, of which only a few are
 * needed at a time. Two are equal when their texts are.
 */
class PackedText private constructor(private val packed: ByteArray) {
    val text: String
        get() {
            val inflater = Inflater()
            try {
                inflater.setInput(packed)
                val out = ByteArrayOutputStream(packed.size * 4)
                val part = ByteArray(4096)
                while (!inflater.finished()) out.write(part, 0, inflater.inflate(part))
                return out.toString("UTF-8")
            } finally {
                inflater.end()
            }
        }

    // The same text is always packed the same way.
    override fun equals(other: Any?): Boolean = other is PackedText && packed.contentEquals(other.packed)
    override fun hashCode(): Int = packed.contentHashCode()
    override fun toString(): String = text

    companion object {
        fun of(text: String): PackedText {
            val deflater = Deflater(Deflater.BEST_SPEED)
            try {
                val out = ByteArrayOutputStream(text.length / 2 + 16)
                DeflaterOutputStream(out, deflater).use { it.write(text.toByteArray()) }
                return PackedText(out.toByteArray())
            } finally {
                deflater.end()
            }
        }
    }
}
