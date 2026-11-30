package io.github.linnnnnn42.tagtunesa.data.ai

import io.github.linnnnnn42.tagtunesa.data.AiField
import io.github.linnnnnn42.tagtunesa.data.db.Song
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AiPromptsTest {
    private val song = AiSongDescription(
        id = 3,
        song = Song(id = 42, uri = "content://x", title = "Song", artist = "Singer", album = "Album", lyricsSearchText = "la la la"),
        tags = listOf("Rock"),
    )

    @Test
    fun `songJson only sends the chosen fields`() {
        val json = AiPrompts.songJson(song, setOf(AiField.Title, AiField.Tags), lyricsLimit = 100)
        assertEquals(3, json.getInt("id"))
        assertEquals("Song", json.getString("title"))
        assertEquals("Rock", json.getJSONArray("tags").getString(0))
        assertFalse(json.has("artist"))
        assertFalse(json.has("album"))
        assertFalse(json.has("lyrics"))
    }

    @Test
    fun `songTagsUser adds covers as image parts`() {
        val tags = listOf(AiTagDescription("Rock", isGroup = false, parents = emptyList()))
        val plain = AiPrompts.songTagsUser(tags, listOf(song), AiField.entries.toSet(), emptyMap())
        assertTrue(plain is String)
        val parts = AiPrompts.songTagsUser(tags, listOf(song), AiField.entries.toSet(), mapOf(3 to "data:image/jpeg;base64,AA"))
            as JSONArray
        assertEquals(3, parts.length())
        assertEquals("image_url", parts.getJSONObject(2).getString("type"))
    }

    @Test
    fun `parseSongTags reads ids given as numbers or strings`() {
        val answer = JSONObject("""{"songs":[{"id":1,"tags":["A"," B "]},{"id":"2","tags":[]},{"tags":["C"]}]}""")
        assertEquals(mapOf(1 to listOf("A", "B"), 2 to emptyList()), AiPrompts.parseSongTags(answer))
    }

    @Test
    fun `parseNewTags skips nameless entries`() {
        val answer = JSONObject(
            """{"tags":[{"name":"Calm","group":false,"parents":["By mood"],"children":[],"reason":"quiet songs"},{"group":true}]}""",
        )
        val tags = AiPrompts.parseNewTags(answer)
        assertEquals(1, tags.size)
        assertEquals("Calm", tags[0].name)
        assertEquals(listOf("By mood"), tags[0].parents)
        assertEquals("quiet songs", tags[0].reason)
    }

    @Test
    fun `parseAnswer extracts the JSON content and rejects blank or cut off answers`() {
        fun response(content: String, finish: String = "stop") = JSONObject()
            .put(
                "choices",
                JSONArray().put(
                    JSONObject()
                        .put("finish_reason", finish)
                        .put("message", JSONObject().put("role", "assistant").put("content", content)),
                ),
            ).toString()

        assertEquals(1, DeepSeekClient.parseAnswer(response("```json\n{\"a\":1}\n```")).getInt("a"))
        listOf(response("   "), response("{\"a\":", finish = "length")).forEach {
            try {
                DeepSeekClient.parseAnswer(it)
                fail("Expected a bad response")
            } catch (e: AiException) {
                assertEquals(AiErrorKind.BadResponse, e.kind)
            }
        }
    }

    @Test
    fun `http codes map to error kinds`() {
        assertEquals(AiErrorKind.InvalidApiKey, DeepSeekClient.kindOf(401))
        assertEquals(AiErrorKind.InsufficientBalance, DeepSeekClient.kindOf(402))
        assertEquals(AiErrorKind.RateLimited, DeepSeekClient.kindOf(429))
        assertEquals(AiErrorKind.Server, DeepSeekClient.kindOf(503))
    }
}
