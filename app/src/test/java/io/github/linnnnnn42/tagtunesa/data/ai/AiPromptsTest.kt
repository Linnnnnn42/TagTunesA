package io.github.linnnnnn42.tagtunesa.data.ai

import io.github.linnnnnn42.tagtunesa.data.AiField
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.AiTagInfo
import io.github.linnnnnn42.tagtunesa.domain.LibraryOp
import io.github.linnnnnn42.tagtunesa.domain.LibraryPlanner
import io.github.linnnnnn42.tagtunesa.domain.SplitPart
import io.github.linnnnnn42.tagtunesa.domain.TagEdge
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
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
        val json = AiPrompts.songJson(AiOutgoingSong(song, setOf(AiField.Title, AiField.Tags)), lyricsLimit = 100)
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
        val outgoing = listOf(AiOutgoingSong(song, AiField.entries.toSet()))
        val plain = AiPrompts.songTagsUser(tags, outgoing, emptyMap())
        assertTrue(plain is String)
        val parts = AiPrompts.songTagsUser(tags, outgoing, mapOf(3 to "data:image/jpeg;base64,AA")) as JSONArray
        assertEquals(3, parts.length())
        assertEquals("image_url", parts.getJSONObject(2).getString("type"))
    }

    @Test
    fun `parseSongTags reads ids given as numbers or strings`() {
        val answer = JSONObject("""{"songs":[{"id":1,"tags":["A"," B "]},{"id":"2","tags":[]},{"tags":["C"]}]}""")
        assertEquals(mapOf(1 to listOf("A", "B"), 2 to emptyList()), AiPrompts.parseSongTags(answer))
    }

    @Test
    fun `parseLibraryOps reads every kind and skips broken entries`() {
        val answer = JSONObject(
            """{"operations":[
                {"op":"create","name":"Calm","group":false,"parents":["By mood"],"reason":"quiet songs"},
                {"op":"RENAME","tag":"Rock music","to":"Rock"},
                {"op":"delete","tag":"Unused"},
                {"op":"merge","tags":["A","B"],"into":"A"},
                {"op":"move","tag":"Calm","add_parents":["X"],"remove_parents":[]},
                {"op":"rename","tag":"No target"},
                {"op":"merge","tags":[],"into":"A"},
                {"op":"split","tag":"A"},
                {"op":"split","tag":"Rock","into":[{"name":"Hard","songs":[3,"4",3]},{"songs":[5]},{"name":"Soft"}],"keep_as_group":false}
            ]}""",
        )
        val ops = AiPrompts.parseLibraryOps(answer)
        assertEquals(6, ops.size)
        assertEquals(
            LibraryOp.Split("Rock", listOf(SplitPart("Hard", listOf(3L, 4L)), SplitPart("Soft", emptyList())), false, ""),
            ops[5],
        )
        assertEquals(LibraryOp.Create("Calm", false, listOf("By mood"), emptyList(), "quiet songs"), ops[0])
        assertEquals(LibraryOp.Rename("Rock music", "Rock", ""), ops[1])
        assertEquals(LibraryOp.Merge(listOf("A", "B"), "A", ""), ops[3])
        // What is sent back for a revision reads the same.
        val again = AiPrompts.parseLibraryOps(JSONObject().put("operations", AiPrompts.opsJson(ops)))
        assertEquals(ops, again)
    }

    @Test
    fun `the check request shows the result and the problems`() {
        val tags = listOf(AiTagInfo(1, "By genre", true), AiTagInfo(2, "Rock", false))
        val graph = TagGraph(listOf(1L, 2L), listOf(TagEdge(1, 2)))
        val ops = listOf(
            LibraryOp.Delete("Nope", "gone"),
            LibraryOp.Move("Rock", emptyList(), listOf("By genre"), ""),
        )
        val plan = LibraryPlanner.simulate(ops, tags, graph, emptyMap())
        val problems = AiPrompts.problems(ops, plan)
        assertEquals(3, problems.size) // dropped delete, stranded Rock, empty group
        assertTrue(problems[0].startsWith("Operation 1 "))
        assertTrue(problems[0].contains("Nope"))
        val user = JSONObject(AiPrompts.libraryCheckUser(emptyList(), "", ops, plan))
        assertEquals(2, user.getJSONArray("result").length())
        assertFalse(user.getJSONArray("result").getJSONObject(1).has("parents"))
        assertFalse(user.has("songs"))
    }

    @Test
    fun `a tag sweep sends the targets with their neighbours, never covers, and reads the tags per song`() {
        val calm = AiSweepTag("Calm", listOf("By mood"), listOf("Energetic"), emptyList(), listOf("Song — Singer"))
        val chinese = AiSweepTag("Chinese", listOf("Language"), emptyList(), listOf("Cantonese"), emptyList())
        val user = JSONObject(AiPrompts.tagSweepUser(listOf(calm, chinese), listOf(AiOutgoingSong(song, AiField.entries.toSet()))))
        val targets = user.getJSONArray("targets")
        assertEquals(2, targets.length())
        val sent = targets.getJSONObject(0)
        assertEquals("Calm", sent.getString("name"))
        assertEquals("Energetic", sent.getJSONArray("siblings").getString(0))
        assertFalse(sent.has("children"))
        assertEquals("Cantonese", targets.getJSONObject(1).getJSONArray("children").getString(0))
        assertFalse(targets.getJSONObject(1).has("examples"))
        assertEquals(1, user.getJSONArray("songs").length())
        assertFalse(user.getJSONArray("songs").getJSONObject(0).has("cover"))
        val answer = AiPrompts.parseSongTags(
            JSONObject("""{"songs":[{"id":3,"tags":["Calm"]},{"id":"7","tags":["Chinese"," English "]},{"id":"x","tags":["Calm"]}]}"""),
        )
        assertEquals(mapOf(3 to listOf("Calm"), 7 to listOf("Chinese", "English")), answer)
    }

    @Test
    fun `targets don't repeat each other as siblings or children, and share the examples`() {
        // 1 Language (group) ── 2 Chinese ── 3 Cantonese
        //                    └─ 4 English
        val tags = listOf(
            TagWithCount(1, "Language", 0, 0, isGroup = true, songCount = 0),
            TagWithCount(2, "Chinese", 0, 0, isGroup = false, songCount = 0),
            TagWithCount(3, "Cantonese", 0, 0, isGroup = false, songCount = 0),
            TagWithCount(4, "English", 0, 0, isGroup = false, songCount = 0),
        )
        val graph = TagGraph(listOf(1L, 2L, 3L, 4L), listOf(TagEdge(1, 2), TagEdge(2, 3), TagEdge(1, 4)))
        val songs = (1L..40L).map { Song(id = it, uri = "content://$it", title = "song $it") }
        val direct = mapOf(2L to (1L..20L).toSet(), 3L to (21L..30L).toSet(), 4L to (31L..40L).toSet())

        val open = SongDisclosure(emptySet()) { false }

        val all = describeTargets(listOf(2L, 3L, 4L, 99L), tags, graph, direct, songs, open, exampleBudget = 6)
        assertEquals(listOf("Chinese", "Cantonese", "English"), all.map { it.name })
        val chinese = all[0]
        assertEquals(listOf("Language"), chinese.parents)
        assertTrue(chinese.siblings.isEmpty())
        assertTrue(chinese.children.isEmpty())
        assertEquals(listOf("Chinese"), all[1].parents)
        assertEquals(2, chinese.examples.size)

        // Alone, a target lists its neighbours, and many targets still get one example each.
        val alone = describeTargets(listOf(2L), tags, graph, direct, songs, open)
        assertEquals(listOf("English"), alone.single().siblings)
        assertEquals(listOf("Cantonese"), alone.single().children)
        assertEquals(10, alone.single().examples.size)
        val crowded = describeTargets(listOf(2L, 3L, 4L), tags, graph, direct, songs, open, exampleBudget = 2)
        assertTrue(crowded.all { it.examples.size == 1 })

        // Hidden songs give up their place to others.
        val hidden = SongDisclosure(emptySet()) { it <= 5 }
        val others = describeTargets(listOf(2L), tags, graph, direct, songs, hidden).single().examples
        assertEquals((6L..15L).map { "song $it" }, others)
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
