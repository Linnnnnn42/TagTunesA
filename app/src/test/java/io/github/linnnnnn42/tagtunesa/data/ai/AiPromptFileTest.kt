package io.github.linnnnnn42.tagtunesa.data.ai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiPromptFileTest {
    private val custom = AiPromptSet.Factory
        .with(AiPromptId.Mix, mapOf(AiPromptTemplates.RULES to "推荐 {mix_count} 个组合。\n名字用 {language}。"))
        .with(AiPromptId.SongTags, mapOf(AiPromptTemplates.ROLE to "你是一个懂音乐的助手。"))

    private fun rejected(text: String): PromptFileProblem? = (AiPromptFile.read(text) as? PromptFileResult.Rejected)?.problem

    @Test
    fun `an exported file reads back as the same prompts`() {
        val text = AiPromptFile.export(custom)
        val read = AiPromptFile.read(text) as PromptFileResult.Read
        assertEquals(listOf(AiPromptId.SongTags, AiPromptId.Mix), read.prompts.keys.toList())
        assertEquals(custom, AiPromptSet.of(read.prompts))
        // Only the parts the user changed: the others follow the factory text of the app reading it.
        assertEquals(mapOf(AiPromptTemplates.ROLE to "你是一个懂音乐的助手。"), read.prompts[AiPromptId.SongTags])
    }

    @Test
    fun `the file has a format and a version, and only the customised prompts`() {
        val json = JSONObject(AiPromptFile.export(custom))
        assertEquals(AiPromptFile.FORMAT, json.getString("format"))
        assertEquals(AiPromptFile.VERSION, json.getInt("version"))
        assertEquals(setOf("song_tags", "mix"), json.getJSONObject("prompts").keys().asSequence().toSet())
        assertFalse(JSONObject(AiPromptFile.export(AiPromptSet.Factory)).getJSONObject("prompts").keys().hasNext())
    }

    @Test
    fun `a part left out of a file means the factory text`() {
        val read = AiPromptFile.read(
            """{"format": "tagtunes-ai-prompts", "version": 1, "prompts": {"tag_sweep": {"rules": "Only clear fits."}}}""",
        ) as PromptFileResult.Read
        val set = AiPromptSet.Factory.with(AiPromptId.TagSweep, read.prompts.getValue(AiPromptId.TagSweep))
        assertEquals(AiPromptSet.Factory.text(AiPromptId.TagSweep, AiPromptTemplates.ROLE), set.text(AiPromptId.TagSweep, AiPromptTemplates.ROLE))
        assertEquals("Only clear fits.", set.text(AiPromptId.TagSweep, AiPromptTemplates.RULES))
    }

    @Test
    fun `malformed files are rejected`() {
        assertEquals(PromptFileProblem.NotJson, rejected("not json"))
        assertEquals(PromptFileProblem.NotJson, rejected("[1, 2]"))
        assertEquals(PromptFileProblem.NotJson, rejected(""))
        assertEquals(PromptFileProblem.NotPromptFile, rejected("""{"prompts": {}}"""))
        assertEquals(PromptFileProblem.NotPromptFile, rejected("""{"format": "something-else", "version": 1, "prompts": {}}"""))
        assertEquals(PromptFileProblem.NotPromptFile, rejected("""{"format": "tagtunes-ai-prompts", "version": "1", "prompts": {}}"""))
        assertEquals(PromptFileProblem.NotPromptFile, rejected("""{"format": "tagtunes-ai-prompts", "version": 1, "prompts": []}"""))
        assertEquals(PromptFileProblem.NewerVersion(2), rejected("""{"format": "tagtunes-ai-prompts", "version": 2, "prompts": {}}"""))
        assertEquals(PromptFileProblem.Empty, rejected("""{"format": "tagtunes-ai-prompts", "version": 1, "prompts": {}}"""))
        // Something after the object.
        assertEquals(PromptFileProblem.NotJson, rejected(AiPromptFile.export(custom) + "{}"))
        // Nested too deeply to parse.
        assertEquals(PromptFileProblem.NotJson, rejected("[".repeat(200_000)))
    }

    @Test
    fun `a part longer than the limit is rejected`() {
        val ok = "a".repeat(AiPromptSet.MAX_PART_LENGTH)
        assertTrue(
            AiPromptFile.read("""{"format": "tagtunes-ai-prompts", "version": 1, "prompts": {"mix": {"rules": "$ok"}}}""")
                is PromptFileResult.Read,
        )
        assertEquals(
            PromptFileProblem.TooLong(AiPromptId.Mix, "rules"),
            rejected("""{"format": "tagtunes-ai-prompts", "version": 1, "prompts": {"mix": {"rules": "${ok}a"}}}"""),
        )
        // The longest prompts fit within the size a file may have.
        val longest = AiPromptSet.of(
            AiPromptId.entries.associateWith { id -> AiPromptTemplates.of(id).editable.associate { it.key to "长".repeat(AiPromptSet.MAX_PART_LENGTH) } },
        )
        assertTrue(AiPromptFile.export(longest).toByteArray().size < AiPromptFile.MAX_BYTES)
    }

    @Test
    fun `unknown prompts and parts are rejected, the whole file with them`() {
        assertEquals(
            PromptFileProblem.UnknownPrompt("playlists"),
            rejected("""{"format": "tagtunes-ai-prompts", "version": 1, "prompts": {"mix": {"role": "x"}, "playlists": {"role": "x"}}}"""),
        )
        assertEquals(
            PromptFileProblem.BadPart(AiPromptId.Mix, "reply"),
            rejected("""{"format": "tagtunes-ai-prompts", "version": 1, "prompts": {"mix": {"reply": "x"}}}"""),
        )
        assertEquals(
            PromptFileProblem.BadPart(AiPromptId.Mix, "role"),
            rejected("""{"format": "tagtunes-ai-prompts", "version": 1, "prompts": {"mix": {"role": 3}}}"""),
        )
        assertEquals(
            PromptFileProblem.BadPrompt(AiPromptId.Mix),
            rejected("""{"format": "tagtunes-ai-prompts", "version": 1, "prompts": {"mix": "x"}}"""),
        )
    }

    @Test
    fun `a byte order mark is allowed`() {
        assertTrue(AiPromptFile.read("\uFEFF" + AiPromptFile.export(custom)) is PromptFileResult.Read)
    }
}
