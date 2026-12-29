package io.github.linnnnnn42.tagtunesa.plugins

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What becomes of single fields of an answer; whole answers are read in [PluginEngineTest]. */
class PluginAnswersTest {
    private fun comment(text: String) = PluginAnswers.comment(JSONObject().put("nickName", "A").put("comment", text))

    @Test
    fun lineBreaksEscapedTwiceAreLineBreaksInAComment() {
        assertEquals("One\nTwo\nThree\nFour", comment("""One\nTwo\r\nThree\rFour""")?.text)
        assertEquals("they stay as many as they were", "One\n\nTwo", comment("""One\n\nTwo""")?.text)
        assertEquals("real ones are as before", "One\nTwo\n\nThree", comment("One\nTwo\r\n\rThree")?.text)
        assertEquals("and so is all else", """One\tTwo &amp; \ N""", comment("""One\tTwo &amp; \ N""")?.text)
    }

    @Test
    fun aCommentNeitherBeginsNorEndsWithLineBreaks() {
        assertEquals("One\nTwo", comment("""\n \r\nOne\nTwo \r\n""" + "\n")?.text)
        assertNull("nothing but line breaks is no comment", comment("""\n \r\n\r"""))
        // Right where a long one is cut
        assertEquals("a".repeat(9_999), comment("a".repeat(9_999) + """\nmore""")?.text)
    }

    @Test
    fun repliesHaveTheirLineBreaksToo() {
        val replies = JSONArray()
            .put(JSONObject().put("nickName", "B").put("comment", """One\nTwo\n"""))
            .put(JSONObject().put("nickName", "C").put("comment", """\n"""))
        val comment = PluginAnswers.comment(JSONObject().put("comment", "Text").put("replies", replies))
        assertEquals(listOf("One\nTwo"), comment?.replies?.map { it.text })
    }

    @Test
    fun onlyCommentsAreReadLikeThat() {
        val named = PluginAnswers.comment(JSONObject().put("nickName", """A\nB""").put("comment", "Text"))
        assertEquals("""A\nB""", named?.user)
        val song = PluginAnswers.song(JSONObject().put("id", "1").put("title", """A\nB"""))
        assertEquals("""A\nB""", song?.title)
        assertEquals("""A\nB""", JSONObject(song!!.raw).getString("title"))
        assertEquals("""A\nB""", PluginAnswers.lyrics(JSONObject().put("rawLrc", """A\nB""").toString())?.text)
    }
}
