package io.github.linnnnnn42.tagtunesa.plugins

/**
 * What's wrong with [json], or null if it can be parsed without harm. To be asked before parsing
 * whatever comes from a plugin, as the parser (org.json) has no limits of its own: it calls itself
 * for every level, so that running out of stack would end the app, and a small text can become a
 * tree many times its size, which [maxValues] is against (keys count too).
 *
 * Strict on purpose. Android's parser also takes comments, single quotes, text without quotes and
 * numbers there are no names for in JSON; a check that knew less than the parser could be misled, so
 * only what is JSON by the letter (RFC 8259) passes, which every parser reads alike.
 */
internal fun jsonProblem(json: String, maxValues: Int): String? = JsonCheck(json, maxValues).run()

private class JsonCheck(private val text: String, private val maxValues: Int) {
    private var at = 0
    private var values = 0

    /** Whether each open bracket is an object's. */
    private val open = BooleanArray(MAX_DEPTH)
    private var depth = 0

    fun run(): String? {
        while (true) {
            space()
            if (++values > maxValues) return "has too many values"
            when (peek()) {
                '{', '[' -> {
                    if (depth == MAX_DEPTH) return "is nested too deep"
                    val isObject = text[at++] == '{'
                    open[depth++] = isObject
                    space()
                    if (!skip(if (isObject) '}' else ']')) {
                        if (isObject && !key()) return NOT_JSON
                        continue
                    }
                    depth--
                }

                '"' -> if (!string()) return NOT_JSON
                't' -> if (!word("true")) return NOT_JSON
                'f' -> if (!word("false")) return NOT_JSON
                'n' -> if (!word("null")) return NOT_JSON
                else -> if (!number()) return NOT_JSON
            }
            // After a value: the end of what it's in, any number of times, or the next one
            while (true) {
                space()
                if (depth == 0) return if (at == text.length) null else NOT_JSON
                val isObject = open[depth - 1]
                if (skip(',')) {
                    space()
                    if (isObject && !key()) return NOT_JSON
                    break
                }
                if (!skip(if (isObject) '}' else ']')) return NOT_JSON
                depth--
            }
        }
    }

    /** The character that's next; at the end one that JSON has nowhere. */
    private fun peek(): Char = if (at < text.length) text[at] else '\u0000'

    private fun skip(char: Char): Boolean = (at < text.length && text[at] == char).also { if (it) at++ }

    private fun space() {
        while (at < text.length && (text[at] == ' ' || text[at] == '\n' || text[at] == '\r' || text[at] == '\t')) at++
    }

    private fun word(word: String): Boolean = text.startsWith(word, at).also { at += word.length }

    private fun key(): Boolean {
        values++
        if (!string()) return false
        space()
        return skip(':')
    }

    private fun string(): Boolean {
        if (!skip('"')) return false
        while (at < text.length) {
            when (text[at++]) {
                '"' -> return true
                in '\u0000'..'\u001f' -> return false
                '\\' -> when (peek()) {
                    '"', '\\', '/', 'b', 'f', 'n', 'r', 't' -> at++
                    'u' -> {
                        at++
                        repeat(4) {
                            if (peek().let { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) at++ else return false
                        }
                    }

                    else -> return false
                }
            }
        }
        return false
    }

    private fun number(): Boolean {
        val start = at
        skip('-')
        if (!skip('0') && !digits()) return false
        if (skip('.') && !digits()) return false
        val hasExponent = skip('e') || skip('E')
        if (hasExponent) {
            if (!skip('+')) skip('-')
            if (!digits()) return false
        }
        if (at - start > MAX_NUMBER) return false
        // JSON has numbers that are too large to be any here, and org.json can't write infinity.
        return !hasExponent || text.substring(start, at).toDouble().isFinite()
    }

    private fun digits(): Boolean {
        val start = at
        while (peek() in '0'..'9') at++
        return at > start
    }

    private companion object {
        const val MAX_DEPTH = 40
        const val MAX_NUMBER = 100
        const val NOT_JSON = "isn't JSON"
    }
}
