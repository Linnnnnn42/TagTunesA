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

    /** A part [prompt] doesn't have, or one that isn't text. */
    data class BadPart(val prompt: AiPromptId, val key: String) : PromptFileProblem
}

/** What reading a prompts file gave: the prompts in it, in the app's order, or what's wrong. */
sealed interface PromptFileResult {
    data class Read(val prompts: Map<AiPromptId, Map<String, String>>) : PromptFileResult

    data class Rejected(val problem: PromptFileProblem) : PromptFileResult
}

/**
 * The file the customised prompts are exported to and imported from:
 * `{"format": "tagtunes-ai-prompts", "version": 1, "prompts": {"song_tags": {"role": "...", "rules": "..."}}}`.
 * A prompt in it carries every editable part; a part left out of a hand-written file means the
 * factory text.
 */
object AiPromptFile {
    const val FORMAT = "tagtunes-ai-prompts"
    const val VERSION = 1

    /** Files larger than this are refused before they are read. */
    const val MAX_BYTES = 1L shl 20

    /** Every customised prompt of [set], with all its editable parts. */
    fun export(set: AiPromptSet): String {
        val prompts = JSONObject()
        AiPromptId.entries.filter(set::isCustom).forEach { id ->
            val parts = JSONObject()
            AiPromptTemplates.of(id).editable.forEach { parts.put(it.key, set.text(id, it.key)) }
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
            JSONTokener(text.removePrefix("\uFEFF")).nextValue() as? JSONObject
        } catch (_: JSONException) {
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
                ?: return PromptFileResult.Rejected(PromptFileProblem.BadPart(id, ""))
            val known = AiPromptTemplates.of(id).editable.map { it.key }.toSet()
            val texts = HashMap<String, String>()
            for (part in parts.keys()) {
                val value = parts.opt(part) as? String
                if (part !in known || value == null) return PromptFileResult.Rejected(PromptFileProblem.BadPart(id, part))
                texts[part] = value
            }
            read[id] = texts
        }
        if (read.isEmpty()) return PromptFileResult.Rejected(PromptFileProblem.Empty)
        return PromptFileResult.Read(AiPromptId.entries.filter { it in read }.associateWith { read.getValue(it) })
    }
}
