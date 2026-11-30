package io.github.linnnnnn42.tagtunesa.domain

sealed interface TagNameError {
    data object Empty : TagNameError
    data object ContainsEmoji : TagNameError
    data object AlreadyExists : TagNameError
    data class TooLong(val limit: Int) : TagNameError
}

object TagNameValidator {
    /** Tag names must be strictly shorter than this many characters. */
    const val LENGTH_LIMIT = 25

    /**
     * Validates a new tag name. [existing] are the current tag names; comparison is
     * case-insensitive. [renamingFrom] is the current name when renaming a tag, so that
     * changing only the letter case of a name is allowed.
     */
    fun validate(name: String, existing: Collection<String>, renamingFrom: String? = null): TagNameError? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return TagNameError.Empty
        if (containsEmoji(trimmed)) return TagNameError.ContainsEmoji
        if (trimmed.codePointCount(0, trimmed.length) >= LENGTH_LIMIT) return TagNameError.TooLong(LENGTH_LIMIT)
        val clash = existing.any {
            it.equals(trimmed, ignoreCase = true) && !it.equals(renamingFrom, ignoreCase = true)
        }
        if (clash) return TagNameError.AlreadyExists
        return null
    }

    fun containsEmoji(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (isEmojiCodePoint(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    private fun isEmojiCodePoint(cp: Int): Boolean =
        cp == 0x00A9 || cp == 0x00AE || // © ®
            cp == 0x200D || // zero width joiner (emoji sequences)
            cp == 0x20E3 || // combining enclosing keycap
            cp == 0xFE0F || // emoji variation selector
            cp in 0x2190..0x21FF || // arrows
            cp in 0x2300..0x23FF || // misc technical (⌚ ⏰ ...)
            cp in 0x2460..0x24FF || // enclosed alphanumerics
            cp in 0x25A0..0x27BF || // geometric shapes, misc symbols, dingbats
            cp in 0x2900..0x297F || // supplemental arrows-B
            cp in 0x2B00..0x2BFF || // misc symbols and arrows (⭐ ⬆ ...)
            cp in 0x3297..0x3299 || // circled ideograph secret / congratulation
            cp in 0x1F000..0x1FAFF || // mahjong, cards, emoticons, pictographs, transport, ...
            cp in 0xE0020..0xE007F // tag characters (flag sequences)
}
