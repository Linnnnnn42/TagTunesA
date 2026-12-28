package io.github.linnnnnn42.tagtunesa.plugins

import android.app.Application
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** With Android's own JSON parser, which takes much that isn't JSON, unlike the one of other tests. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class JsonCheckTest {
    private fun problem(json: String) = jsonProblem(json, maxValues = 1_000)

    @Test
    fun theParserIsAndroids() {
        assertNotNull(JSONObject::class.java.getDeclaredField("nameValuePairs"))
        assertEquals("[\"a\",1]", JSONArray("['a' /* b */, 1 # c\n]").toString())
    }

    @Test
    fun jsonPassesAndIsReadAlike() {
        val good = listOf(
            "null", "true", "false", "0", "-0", "1.5e-7", "12E+3", "\"\"", "\"a\\u00e9\\\"\\\\\\/\\n\"", "[]", "{}", " [ ] ", "\n{\t}\r",
            "[1,2,[3,[]],{}]", "{\"a\":{\"b\":[null,true]},\"\":\"\"}", " { \"a\" : 1 , \"b\" : [ 1 , 2 ] } ", "\"]}//#'/*\"", "[".repeat(40) + "]".repeat(40),
        )
        for (json in good) {
            assertNull(json, problem(json))
            JSONTokener(json).nextValue()
        }
    }

    @Test
    fun whatOnlyTheParserTakesIsRefused() {
        val bad = listOf(
            "", " ", "'a'", "a", "nul", "nulls", "True", "NaN", "Infinity", "-", "-a", "01", "+1", ".5", "1.", "1e", "0x10", "1e999", "-1e999",
            "9".repeat(101), "[1,]", "[,1]", "[1 2]", "[1;2]", "[", "]", "[}", "{]", "[]]", "[] []", "{\"a\"}", "{\"a\":}", "{\"a\":1,}", "{a:1}", "{'a':1}",
            "{\"a\"=1}", "{\"a\"=>1}", "{1:1}", "{\"a\":1 \"b\":2}", "\"a", "\"a\\\"", "\"\\x\"", "\"\\u12g4\"", "\"\\u12", "\"a\nb\"", "\"a\u0000\"",
            "[1]//", "[1]#", "/**/[1]", "[/**/1]", "[1]\u0000", "\uFEFF[]", "\u00a0[]", "['\"',[[1]]]",
        )
        for (json in bad) assertNotNull(json, problem(json))
    }

    @Test
    fun depthAndNumberHaveLimits() {
        assertEquals("is nested too deep", problem("[".repeat(41) + "]".repeat(41)))
        assertEquals("is nested too deep", problem("{\"a\":".repeat(1_000_000)))
        assertNull(problem("[" + "1,".repeat(998) + "1]"))
        assertEquals("has too many values", problem("[" + "1,".repeat(999) + "1]"))
        // Keys count too.
        assertEquals("has too many values", problem("{" + "\"a\":1,".repeat(499) + "\"a\":1}"))
    }

    /** Each of these ended the app: the first two by its stack, the others by a number it can't write. */
    @Test
    fun answersMadeForThisParserAreBadAnswersOnly() {
        val deep = "[".repeat(200_000)
        val answers = listOf(
            "['\"',$deep", "/*\"*/$deep", "#\"\n$deep", "{data:[{id:1,title:a,x:NaN}]}",
            "{\"data\":[{\"id\":1,\"title\":\"a\",\"x\":NaN}]}", "{\"data\":[{\"id\":1,\"title\":\"a\",\"x\":1e999}]}",
        )
        for (answer in answers) {
            try {
                PluginAnswers.page(answer, PluginAnswers::song)
                fail(answer.take(50))
            } catch (e: PluginException) {
                assertEquals(PluginException.Kind.BadAnswer, e.kind)
            }
        }
    }

    @Test
    fun whateverGoesWrongWhileReadingIsABadAnswer() {
        val failures = listOf(NullPointerException(), ClassCastException(), NumberFormatException(), StackOverflowError(), OutOfMemoryError())
        for (failure in failures) {
            try {
                PluginAnswers.reading { throw failure }
            } catch (e: PluginException) {
                assertEquals(PluginException.Kind.BadAnswer, e.kind)
                assertEquals(failure, e.cause)
            }
        }
        val said = PluginException(PluginException.Kind.Failed)
        assertTrue(runCatching { PluginAnswers.reading { throw said } }.exceptionOrNull() === said)
    }

    @Test
    fun itemsAreReadWithThisParserToo() {
        val song = PluginAnswers.page("""{"data":[{"id":12345678901,"title":"T","duration":61.5,"own":{"a":[1,2.5,"/"]}}]}""", PluginAnswers::song)
            .items.single()
        assertEquals("12345678901", song.id)
        assertEquals(61_500L, song.durationMs)
        assertEquals("/", JSONObject(song.raw).getJSONObject("own").getJSONArray("a").getString(2))
        assertEquals(0, PluginAnswers.page("null", PluginAnswers::song).items.size)
    }
}
