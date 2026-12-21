package io.github.linnnnnn42.tagtunesa.data.ai

import io.github.linnnnnn42.tagtunesa.domain.TagNameValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The prompts as they were written before they could be edited, kept verbatim to compare with. */
private object Legacy {
    private val tagListRules = """
        The user's tags come as a list. A tag may have parents (several are allowed), and a song
        carrying a tag also counts under all of the tag's ancestors. Tags marked "group": true
        only organize their sub-tags and can never be put on a song directly.
    """.trimIndent()

    fun songTagsSystem(): String = """
        You help someone organize their personal music library with their own tags.
        $tagListRules

        For every song, choose the user's tags that fit it, judging from the information given
        (title, artist, album, lyrics, cover, its current tags; some may be missing). Rules:
        - Only use tag names from the list, written exactly as listed. Never invent tags.
        - Never choose group tags.
        - Prefer the most specific fitting tag; don't also choose its ancestors.
        - Choose every tag that clearly fits, and none that is only a guess. An empty list is fine.
        - When current tags are given, include those that still fit: your list is the song's
          complete set of tags.

        Reply with json only, one entry per song id, like:
        {"songs": [{"id": 1, "tags": ["Tag A", "Tag B"]}, {"id": 2, "tags": []}]}
    """.trimIndent()

    fun tagSweepSystem(): String = """
        You help someone organize their personal music library with their own tags.
        You get some of the user's tags, the "targets", each with the tags above it ("parents"),
        beside it ("siblings": other tags under the same parents) and below it ("children"), and
        some songs the user has already given it ("examples"), which show what it means to them.
        Siblings and children that are targets themselves are not repeated there: a target's
        "parents" show where it sits among the others. Then a list of songs.

        Sort the songs into the targets, judging from the information given (title, artist,
        album, lyrics, their current tags; some may be missing). Rules:
        - Only use target names, written exactly as listed. Never other tags.
        - Go by what each target means to this user: its examples and its place among the other
          tags.
        - Choose the most specific target that fits: when a target and one of its descendants
          both fit, choose only the descendant. Choose a broader target only when the song fits
          it but none of the targets below it.
        - A song may get several targets when each clearly fits (a song in two languages, say).
        - Choose only clear fits. Leave out a song that only fits a tag that is not a target, and
          any song you are unsure about.
        - Never choose a target the song already has, or one below which its current tags are.

        Reply with json only, only the songs that get a target, like:
        {"songs": [{"id": 3, "tags": ["Target A"]}, {"id": 17, "tags": ["Target B", "Target C"]}]}
    """.trimIndent()

    fun libraryEditSystem(language: String): String = """
        You help someone organize their personal music library with their own tags.
        $tagListRules
        Each tag's "songs" is how many songs carry it directly.

        The user says how they want their tag library changed, or leaves it to you. Propose
        operations on the library. They are applied in order, and each one sees the result of
        the ones before it (a tag created or renamed earlier is referred to by its new name):
        - {"op": "create", "name": "...", "group": false, "parents": [...], "children": [...]}
          A new tag under "parents" (existing or earlier new tags; may be empty). "children":
          existing tags to put under it. "group": true for a tag that only organizes sub-tags.
        - {"op": "rename", "tag": "...", "to": "..."}
        - {"op": "delete", "tag": "..."} Songs lose the tag; its sub-tags stay.
        - {"op": "merge", "tags": [...], "into": "..."} The tags become one: their songs and
          sub-tags go to "into", an existing tag (it may be one of "tags") or a new name. Only
          for tags that mean the same or nearly the same.
        - {"op": "move", "tag": "...", "add_parents": [...], "remove_parents": [...]} Puts the
          tag under other tags or takes it out from under them.
        - {"op": "split", "tag": "...", "into": [{"name": "...", "songs": [song ids]}, ...], "keep_as_group": true}
          For a plain tag that lumps different things together: its songs are shared out among
          the "into" tags (existing plain tags or new names), each listing the ids of the songs
          (from "songs") that go to it; a song may go to several. Songs given to none lose the
          tag. With "keep_as_group": true the tag becomes a group holding the new tags;
          otherwise it is deleted and the new tags take its place. Only possible when the songs'
          tags are given; give every song carrying the tag somewhere to go unless it really
          fits none.
        Every operation has "reason": one short sentence in $language saying why.

        Rules:
        - Do what the user asks, and only that. Without a request, suggest the changes that help
          most: missing tags, duplicates, a clearer tree, tags hardly anyone uses. Keep what works.
        - With few or no tags, build a complete tag system: about 10 to 30 tags, groups such as
          by language, genre, mood or occasion with concrete tags under them.
        - Refer to tags by their exact names. New names are short (under
          ${TagNameValidator.LENGTH_LIMIT} characters, no emoji) and in the language the existing
          tags use; if there are none, in $language.
        - To move a tag into a new group, create the group without "children", then move the
          tag with "add_parents" and "remove_parents" in one operation. Use "children" of create
          only when the tags should also stay where they are.
        - Change each tag's place at most once, and never propose operations that undo or
          contradict each other. To give a tag a better name, rename it; don't create a new tag
          to replace it.
        - At most 30 operations. An empty list is fine when nothing should change.
        - When "previousProposal" and "feedback" are given, revise the proposal as the feedback
          says and reply with the complete new list. "resultOfPreviousProposal" shows the tags as
          they would be after it, and "problems" what went wrong; fix those too.
        - When "yourProposal", "result" and "problems" are given, you are checking your own
          proposal: "result" is the library after applying it, "problems" lists operations that
          could not be applied and odd outcomes. Reply with the complete corrected list, keeping
          what was right; leave a problem as it is only when it is really what the user wants.

        Reply with json only, like:
        {"operations": [{"op": "create", "name": "By mood", "group": true, "parents": [], "children": [], "reason": "..."},
                        {"op": "merge", "tags": ["Rock", "Rock music"], "into": "Rock", "reason": "..."}]}
    """.trimIndent()

    fun mixSystem(language: String): String = """
        You help someone choose what to listen to from their personal music library, which they
        organize with their own tags.

        The tags come as a list. Each has a "name"; "parents" (a tag may have several), and a
        song under a tag also counts under all of the tag's ancestors; "group": true for a tag
        that only organizes its sub-tags; "songs": how many songs count under it, its sub-tags'
        songs included; "examples": songs carrying the tag itself (not through a sub-tag), as
        "Title — Artist" (for a larger tag, only some of them). "librarySongs" is how many songs
        the library has.

        A combination picks songs by tags:
        - "include": the songs under any of these tags make up the list ("or");
        - "require": a song must be under every one of these ("and"); with nothing in
          "include", the whole library is where they come from;
        - "exclude": songs under any of these are left out.
        Each tag at most once, and at least one in "include" or "require".

        Suggest 3 combinations worth listening to: for the user's request
        ("userRequest") when there is one, otherwise from what the library holds. Rules:
        - Only the user's tags, written exactly as listed. Never invent tags.
        - Go by what each tag means to this user: its examples and its place in the tree.
        - Each combination should give a fair number of songs, and they should differ clearly
          from each other and from those in "alreadySuggested" (when given): don't repeat those
          or make small variations of them.
        - "name": a short name in $language, like a playlist title (under 20 characters).
        - "reason": one short sentence in $language saying why it is worth listening to.

        Reply with json only, like:
        {"mixes": [{"name": "...", "include": ["Tag A"], "require": [], "exclude": ["Tag B"], "reason": "..."}]}
    """.trimIndent()

    /** The words, with every run of whitespace as one space. */
    fun words(text: String): String = text.trim().split(Regex("\\s+")).joinToString(" ")
}

class AiPromptTemplatesTest {
    private val factory = AiPromptSet.Factory

    /**
     * [new] says what [old] said, only no longer wrapped: the same words and the same blank lines
     * and list items, with each paragraph and list item on a line of its own and nothing indented.
     * (The song tagging and library edit prompts were also sent indented by mistake.)
     */
    private fun assertUnwrapped(old: String, new: String) {
        assertEquals(Legacy.words(old), Legacy.words(new))
        assertEquals(old.lines().count { it.isBlank() }, new.lines().count { it.isEmpty() })
        assertEquals(old.lines().count { it.trimStart().startsWith("- ") }, new.lines().count { it.startsWith("- ") })
        assertTrue(new.lines().none { it.startsWith(" ") || it != it.trimEnd() })
        // Every line but the blank ones, the list items and the JSON examples starts a paragraph.
        new.lines().zipWithNext().forEach { (a, b) ->
            if (a.isNotEmpty() && b.isNotEmpty() && !b.startsWith("- ") && !b.startsWith("{")) {
                assertTrue("\"$b\" goes on from \"$a\"", a.startsWith("- ") || a.startsWith("{") || a.endsWith(":") || a.endsWith("."))
            }
            // The example answer stays on a line of its own.
            if (a.startsWith("Reply with json")) assertTrue(a.endsWith("like:") && b.startsWith("{"))
        }
    }

    @Test
    fun `the factory prompts are the prompts the app sent before they could be edited, unwrapped`() {
        assertUnwrapped(Legacy.tagSweepSystem(), factory.system(AiPromptId.TagSweep))
        assertUnwrapped(Legacy.mixSystem("Chinese"), factory.system(AiPromptId.Mix, "Chinese"))
        assertUnwrapped(Legacy.mixSystem("English"), factory.system(AiPromptId.Mix, "English"))
        assertUnwrapped(Legacy.songTagsSystem(), factory.system(AiPromptId.SongTags))
        assertUnwrapped(Legacy.libraryEditSystem("Chinese"), factory.system(AiPromptId.LibraryEdit, "Chinese"))
    }

    @Test
    fun `the factory song tagging prompt keeps the cached suggestions' key`() {
        assertEquals("", factory.fingerprint(AiPromptId.SongTags))
    }

    @Test
    fun `the reply formats are fixed parts of every prompt`() {
        AiPromptId.entries.forEach { id ->
            val template = AiPromptTemplates.of(id)
            val last = template.parts.last()
            assertTrue(last is PromptPart.Fixed && last.kind == FixedPromptKind.ReplyFormat)
            assertTrue(template.editable.isNotEmpty())
            template.editable.forEach { assertFalse(it.factory.contains("Reply with json")) }
        }
    }

    @Test
    fun `the user's text replaces the editable part only, and placeholders are filled in`() {
        val set = factory.with(AiPromptId.Mix, mapOf(AiPromptTemplates.RULES to "推荐 {mix_count} 个组合，名字用 {language}。"))
        val system = set.system(AiPromptId.Mix, "Chinese")
        assertTrue(system.contains("推荐 3 个组合，名字用 Chinese。"))
        assertTrue(set.system(AiPromptId.Mix, "Chinese", mixCount = 8).contains("推荐 8 个组合"))
        assertTrue(factory.system(AiPromptId.Mix, "Chinese", mixCount = 5).contains("Suggest 5 combinations"))
        assertTrue(system.startsWith(factory.text(AiPromptId.Mix, AiPromptTemplates.ROLE)))
        assertTrue(system.endsWith(AiPromptTemplates.of(AiPromptId.Mix).parts.last().let { (it as PromptPart.Fixed).text }))
        assertFalse(system.contains("Only the user's tags"))
        // A prompt without placeholders leaves braces as written.
        val songs = factory.with(AiPromptId.SongTags, mapOf(AiPromptTemplates.RULES to "用 {language}"))
        assertTrue(songs.system(AiPromptId.SongTags, "Chinese").contains("用 {language}"))
    }

    @Test
    fun `an emptied part is left out with its separator`() {
        val set = factory.with(AiPromptId.SongTags, mapOf(AiPromptTemplates.ROLE to "  \n "))
        assertTrue(set.isCustom(AiPromptId.SongTags))
        assertTrue(set.system(AiPromptId.SongTags).startsWith("The user's tags come as a list."))
    }

    @Test
    fun `text equal to the factory text is not customised`() {
        val factoryRules = factory.text(AiPromptId.TagSweep, AiPromptTemplates.RULES)
        val same = factory.with(AiPromptId.TagSweep, mapOf(AiPromptTemplates.RULES to "\r\n" + factoryRules.replace("\n", "  \r\n") + "\n\n"))
        assertFalse(same.isCustom(AiPromptId.TagSweep))
        assertEquals(factory, same)

        val changed = factory.with(AiPromptId.TagSweep, mapOf(AiPromptTemplates.RULES to "Only clear fits."))
        assertTrue(changed.isCustom(AiPromptId.TagSweep))
        assertEquals(setOf(AiPromptTemplates.RULES), changed.custom.getValue(AiPromptId.TagSweep).keys)
        assertEquals(factory, changed.with(AiPromptId.TagSweep, mapOf(AiPromptTemplates.RULES to factoryRules)))
        assertEquals(factory, changed.without(AiPromptId.TagSweep))
    }

    @Test
    fun `a part is cut at the length limit`() {
        val set = factory.with(AiPromptId.Mix, mapOf(AiPromptTemplates.RULES to "x".repeat(AiPromptSet.MAX_PART_LENGTH + 5)))
        assertEquals(AiPromptSet.MAX_PART_LENGTH, set.text(AiPromptId.Mix, AiPromptTemplates.RULES).length)
    }

    @Test
    fun `unknown parts are dropped`() {
        val set = AiPromptSet.of(mapOf(AiPromptId.Mix to mapOf("reply" to "anything")))
        assertFalse(set.anyCustom)
    }

    @Test
    fun `the fingerprint is empty for the factory prompt and follows the user's text`() {
        assertEquals("", factory.fingerprint(AiPromptId.SongTags))
        val a = factory.with(AiPromptId.SongTags, mapOf(AiPromptTemplates.RULES to "A"))
        val b = factory.with(AiPromptId.SongTags, mapOf(AiPromptTemplates.RULES to "B"))
        assertNotEquals("", a.fingerprint(AiPromptId.SongTags))
        assertNotEquals(a.fingerprint(AiPromptId.SongTags), b.fingerprint(AiPromptId.SongTags))
        assertEquals(a.fingerprint(AiPromptId.SongTags), factory.with(AiPromptId.SongTags, mapOf(AiPromptTemplates.RULES to "A\n")).fingerprint(AiPromptId.SongTags))
        // Other prompts don't change it.
        assertEquals(a.fingerprint(AiPromptId.SongTags), a.with(AiPromptId.Mix, mapOf(AiPromptTemplates.ROLE to "X")).fingerprint(AiPromptId.SongTags))
    }
}
