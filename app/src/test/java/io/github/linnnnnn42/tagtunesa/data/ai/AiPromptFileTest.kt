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
        // Every editable part is written, so the file stands for the whole prompt.
        assertEquals(custom.texts(AiPromptId.SongTags), read.prompts[AiPromptId.SongTags])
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
            PromptFileProblem.BadPart(AiPromptId.Mix, ""),
            rejected("""{"format": "tagtunes-ai-prompts", "version": 1, "prompts": {"mix": "x"}}"""),
        )
    }

    @Test
    fun `a byte order mark is allowed`() {
        assertTrue(AiPromptFile.read("\uFEFF" + AiPromptFile.export(custom)) is PromptFileResult.Read)
    }
}
