package io.github.linnnnnn42.tagtunesa.ui.screens

/** A part of a license text, as [licenseBlocks] splits it. */
internal sealed interface LicenseBlock {
    data class Paragraph(val text: String) : LicenseBlock

    /** A line of dashes or the like. */
    data object Rule : LicenseBlock
}

/** The narrowest page among the files: a line that had room on it for the next word was ended on purpose. */
private const val PAGE_WIDTH = 66

/**
 * Splits a license file into paragraphs that wrap to the screen. The files break their lines at some
 * 70 characters, more than a phone shows, so the breaks inside a paragraph go, except those that
 * mean something: after a heading, between two copyright lines, before a list item. The wording
 * stays as it is; only spaces, line breaks and lines drawn with characters change.
 */
internal fun licenseBlocks(text: String): List<LicenseBlock> = buildList {
    var paragraph = mutableListOf<String>()
    fun endParagraph() {
        if (paragraph.isNotEmpty()) add(LicenseBlock.Paragraph(joinWrapped(paragraph)))
        paragraph = mutableListOf()
    }
    for (raw in text.lineSequence()) {
        // In a box drawn with characters, as in Kotlin's NOTICE file, only what is inside counts.
        val boxed = raw.trim().run { startsWith("==") && endsWith("==") }
        val line = if (boxed) raw.trim().removeSurrounding("==").trim() else raw.trimEnd()
        when {
            line.isBlank() -> endParagraph()
            line.length >= 5 && line.none(Char::isLetterOrDigit) -> {
                endParagraph()
                add(LicenseBlock.Rule)
            }
            else -> paragraph += line
        }
    }
    endParagraph()
}

private fun joinWrapped(lines: List<String>): String = buildString {
    lines.forEachIndexed { i, line ->
        val words = line.trim().split(Regex("\\s+"))
        if (i > 0) {
            val wrapped = lines[i - 1].length + 1 + words.first().length > PAGE_WIDTH
            append(if (wrapped && words.first() != "*") ' ' else '\n')
        }
        append(words.joinToString(" "))
    }
}
