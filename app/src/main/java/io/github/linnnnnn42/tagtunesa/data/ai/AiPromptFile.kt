package io.github.linnnnnn42.tagtunesa.data.ai

import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

/** Why a prompts file can't be imported. */
sealed interface PromptFileProblem {
    /** Not JSON, or not a JSON object. */
    data object NotJson : PromptFileProblem

    /** JSON, but not a TagTunes prompts file. */
    data object NotPromptFile : PromptFileProblem

    /** Written by a later version of the app, in a format this one doesn't know. */
    data class NewerVersion(val version: Int) : PromptFileProblem

    /** It holds no prompts. */
    data object Empty : PromptFileProblem

    /** A prompt this app doesn't have. */
    data class UnknownPrompt(val key: String) : PromptFileProblem

    /** [prompt] isn't written as an object of its parts. */
    data class BadPrompt(val prompt: AiPromptId) : PromptFileProblem

    /** A part [prompt] doesn't have, or one that isn't text. */
    data class BadPart(val prompt: AiPromptId, val key: String) : PromptFileProblem

    /** A part longer than [AiPromptSet.MAX_PART_LENGTH]. */
    data class TooLong(val prompt: AiPromptId, val key: String) : PromptFileProblem
}

/** What reading a prompts file gave: the prompts in it, in the app's order, or what's wrong. */
sealed interface PromptFileResult {
    data class Read(val prompts: Map<AiPromptId, Map<String, String>>) : PromptFileResult

    data class Rejected(val problem: PromptFileProblem) : PromptFileResult
}

/**
 * The file the customised prompts are exported to and imported from:
 * `{"format": "tagtunes-ai-prompts", "version": 1, "prompts": {"song_tags": {"role": "...", "rules": "..."}}}`.
 * A prompt in it carries only the parts the user changed; a part left out means the factory text,
 * so a file imported into a later version takes that version's factory text for it.
 */
object AiPromptFile {
    const val FORMAT = "tagtunes-ai-prompts"
    const val VERSION = 1

    /**
     * Files larger than this are refused before they are read: every part at its longest, three
     * bytes a character in UTF-8, with room to spare.
     */
    const val MAX_BYTES = 512L * 1024

    /** Every customised prompt of [set], with the parts the user changed. */
    fun export(set: AiPromptSet): String {
        val prompts = JSONObject()
        AiPromptId.entries.forEach { id ->
            val custom = set.custom[id] ?: return@forEach
            val parts = JSONObject()
            AiPromptTemplates.of(id).editable.forEach { part -> custom[part.key]?.let { parts.put(part.key, it) } }
            prompts.put(id.key, parts)
        }
        return JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("prompts", prompts)
            .toString(2) + "\n"
    }

    fun read(text: String): PromptFileResult {
        val root = try {
            val tokener = JSONTokener(text.removePrefix("\uFEFF"))
            // One object and nothing after it.
            (tokener.nextValue() as? JSONObject)?.takeIf { tokener.nextClean() == 0.toChar() }
        } catch (_: JSONException) {
            null
        } catch (_: StackOverflowError) {
            // Nested too deeply to parse.
            null
        } ?: return PromptFileResult.Rejected(PromptFileProblem.NotJson)
        if (root.opt("format") != FORMAT) return PromptFileResult.Rejected(PromptFileProblem.NotPromptFile)
        val version = root.opt("version") as? Int ?: return PromptFileResult.Rejected(PromptFileProblem.NotPromptFile)
        if (version > VERSION) return PromptFileResult.Rejected(PromptFileProblem.NewerVersion(version))
        if (version < 1) return PromptFileResult.Rejected(PromptFileProblem.NotPromptFile)
        val prompts = root.opt("prompts") as? JSONObject ?: return PromptFileResult.Rejected(PromptFileProblem.NotPromptFile)

        val read = HashMap<AiPromptId, Map<String, String>>()
        for (key in prompts.keys()) {
            val id = AiPromptId.fromKey(key) ?: return PromptFileResult.Rejected(PromptFileProblem.UnknownPrompt(key))
            val parts = prompts.opt(key) as? JSONObject
                ?: return PromptFileResult.Rejected(PromptFileProblem.BadPrompt(id))
            val known = AiPromptTemplates.of(id).editable.map { it.key }.toSet()
            val texts = HashMap<String, String>()
            for (part in parts.keys()) {
                val value = parts.opt(part) as? String
                if (part !in known || value == null) return PromptFileResult.Rejected(PromptFileProblem.BadPart(id, part))
                if (value.length > AiPromptSet.MAX_PART_LENGTH) return PromptFileResult.Rejected(PromptFileProblem.TooLong(id, part))
                texts[part] = value
            }
            read[id] = texts
        }
        if (read.isEmpty()) return PromptFileResult.Rejected(PromptFileProblem.Empty)
        return PromptFileResult.Read(AiPromptId.entries.filter { it in read }.associateWith { read.getValue(it) })
    }
}
