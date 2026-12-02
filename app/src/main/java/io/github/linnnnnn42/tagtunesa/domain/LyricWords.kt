package io.github.linnnnnn42.tagtunesa.domain

import java.text.BreakIterator
import java.util.Locale

/** A piece of a lyric line split into words: a word, or what lies between two words. */
data class LyricPiece(val text: String, val isWord: Boolean)

/**
 * Splits lyric lines into words for picking some to search for ("big bang"). On Android the word
 * breaker is ICU's, which finds Chinese and Japanese words with a dictionary.
 */
object LyricWords {
    fun split(line: String, locale: Locale = Locale.getDefault()): List<LyricPiece> {
        if (line.isEmpty()) return emptyList()
        val breaker = BreakIterator.getWordInstance(locale)
        breaker.setText(line)
        val pieces = mutableListOf<LyricPiece>()
        var start = breaker.first()
        var end = breaker.next()
        while (end != BreakIterator.DONE) {
            val text = line.substring(start, end)
            pieces += LyricPiece(text, isWord = text.any(Char::isLetterOrDigit))
            start = end
            end = breaker.next()
        }
        return pieces
    }

    /**
     * What the [picked] words (indices into [pieces]) say: words picked one after another, with
     * nothing or only spaces between them, read as one phrase ("一起" "去" → "一起去", "love"
     * "you" → "love you"); anything else between them parts them.
     */
    fun phrases(pieces: List<LyricPiece>, picked: Set<Int>): List<String> {
        val phrases = mutableListOf<String>()
        val current = StringBuilder()
        var gap = StringBuilder() // what lies since the last picked word of the current phrase
        for ((i, piece) in pieces.withIndex()) {
            when {
                i in picked && piece.isWord -> {
                    if (current.isNotEmpty()) current.append(gap)
                    current.append(piece.text)
                    gap = StringBuilder()
                }
                current.isEmpty() -> Unit
                !piece.isWord && piece.text.isBlank() -> gap.append(piece.text)
                else -> {
                    phrases += current.toString()
                    current.clear()
                    gap = StringBuilder()
                }
            }
        }
        if (current.isNotEmpty()) phrases += current.toString()
        return phrases
    }
}
