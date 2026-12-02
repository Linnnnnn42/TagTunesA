package io.github.linnnnnn42.tagtunesa.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class LyricWordsTest {
    private fun word(text: String) = LyricPiece(text, isWord = true)
    private fun gap(text: String) = LyricPiece(text, isWord = false)

    @Test
    fun `a line is split into words and what lies between them`() {
        assertEquals(
            listOf(word("I"), gap(" "), word("love"), gap(" "), word("you"), gap(",")),
            LyricWords.split("I love you,", Locale.ENGLISH),
        )
        assertEquals(emptyList<LyricPiece>(), LyricWords.split(""))
    }

    // 我们 一起 去 看海 ， 好吗
    private val chinese = listOf(word("我们"), word("一起"), word("去"), word("看海"), gap("，"), word("好吗"))

    @Test
    fun `words picked side by side make one phrase`() {
        assertEquals(listOf("一起去"), LyricWords.phrases(chinese, setOf(1, 2)))
        assertEquals(listOf("我们", "看海"), LyricWords.phrases(chinese, setOf(0, 3)))
        assertEquals(listOf("看海", "好吗"), LyricWords.phrases(chinese, setOf(3, 5)))
        assertEquals(emptyList<String>(), LyricWords.phrases(chinese, emptySet()))
    }

    @Test
    fun `spaces between picked words stay in the phrase`() {
        val english = LyricWords.split("I love  you, baby", Locale.ENGLISH)
        val index = { text: String -> english.indexOfFirst { it.text == text } }
        assertEquals(listOf("love  you"), LyricWords.phrases(english, setOf(index("love"), index("you"))))
        assertEquals(listOf("I", "you"), LyricWords.phrases(english, setOf(index("I"), index("you"))))
        assertEquals(listOf("you", "baby"), LyricWords.phrases(english, setOf(index("you"), index("baby"))))
    }
}
