package io.github.linnnnnn42.tagtunesa.data.ai

import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.MixAnswer
import io.github.linnnnnn42.tagtunesa.domain.TagEdge
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AiMixPromptsTest {
    private fun song(id: Long, artist: String? = "Singer $id") =
        Song(id = id, uri = "content://$id", title = "Song $id", artist = artist, album = "Album", lyricsSearchText = "secret lyrics")

    private fun tag(id: Long, name: String, isGroup: Boolean = false) =
        TagWithCount(id = id, name = name, filterState = 0, createdAt = id, isGroup = isGroup, songCount = 99)

    @Test
    fun `tags carry their tree, scoped counts with sub-tags, and their own songs`() {
        // Mood (group) > Night > Rain; song 4 is outside the library scope.
        val tags = listOf(tag(3, "Rain"), tag(1, "Mood", isGroup = true), tag(2, "Night"))
        val graph = TagGraph(listOf(3L, 1L, 2L), listOf(TagEdge(1, 2), TagEdge(2, 3)))
        val direct = mapOf(2L to setOf(1L, 4L), 3L to setOf(2L, 3L))
        val library = listOf(song(1), song(2), song(3, artist = null))

        // Songs come in a random order: compared as sets.
        val described = AiMixPrompts.describe(tags, graph, direct, library, SongDisclosure(emptySet()) { false }, Random(0))
            .map { it.copy(songs = it.songs.sorted()) }

        assertEquals(
            listOf(
                AiMixTag("Mood", isGroup = true, parents = emptyList(), songCount = 3, songs = emptyList()),
                AiMixTag("Night", isGroup = false, parents = listOf("Mood"), songCount = 3, songs = listOf("Song 1 — Singer 1")),
                AiMixTag("Rain", isGroup = false, parents = listOf("Night"), songCount = 2, songs = listOf("Song 2 — Singer 2", "Song 3")),
            ),
            described,
        )
    }

    @Test
    fun `the request sends the tags, the library size, the request and what was suggested, nothing more`() {
        val user = JSONObject(
            AiMixPrompts.user(
                tags = listOf(AiMixTag("Rain", false, listOf("Weather"), 12, listOf("Song — Singer"))),
                librarySongs = 340,
                request = "  rainy day ",
                seen = listOf(AiMixSeen("Wet", listOf("Rain"), emptyList(), listOf("Rock"))),
            ),
        )
        assertEquals(setOf("librarySongs", "tags", "userRequest", "alreadySuggested"), user.keys().asSequence().toSet())
        assertEquals(340, user.getInt("librarySongs"))
        assertEquals("rainy day", user.getString("userRequest"))
        val tag = user.getJSONArray("tags").getJSONObject(0)
        assertEquals(setOf("name", "parents", "songs", "examples"), tag.keys().asSequence().toSet())
        assertEquals(12, tag.getInt("songs"))
        assertEquals("Song — Singer", tag.getJSONArray("examples").getString(0))
        val seen = user.getJSONArray("alreadySuggested").getJSONObject(0)
        assertEquals("Rock", seen.getJSONArray("exclude").getString(0))
    }

    @Test
    fun `an empty request asks from the library alone`() {
        val user = JSONObject(AiMixPrompts.user(emptyList(), 0, " ", emptyList()))
        assertFalse(user.has("userRequest"))
        assertFalse(user.has("alreadySuggested"))
    }

    @Test
    fun `the system prompt is in the app language`() {
        val system = AiPromptSet.Factory.system(AiPromptId.Mix, "Chinese")
        assertTrue(system.contains("in Chinese"))
    }

    @Test
    fun `answers are parsed loosely, broken entries skipped`() {
        val answer = JSONObject(
            """
            {"mixes": [
              {"name": " Rainy ", "include": ["Rain", 3, " "], "exclude": "Rock", "reason": " Wet. "},
              "nonsense",
              {"name": "No lists"}
            ]}
            """.trimIndent(),
        )
        assertEquals(
            listOf(
                MixAnswer("Rainy", "Wet.", listOf("Rain"), emptyList(), listOf("Rock")),
                MixAnswer("No lists", "", emptyList(), emptyList(), emptyList()),
            ),
            AiMixPrompts.parse(answer),
        )
        assertEquals(emptyList<MixAnswer>(), AiMixPrompts.parse(JSONObject("{}")))
    }
}
