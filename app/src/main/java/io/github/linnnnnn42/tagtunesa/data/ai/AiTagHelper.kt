package io.github.linnnnnn42.tagtunesa.data.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.core.graphics.scale
import io.github.linnnnnn42.tagtunesa.data.AiField
import io.github.linnnnnn42.tagtunesa.data.AiSettings
import io.github.linnnnnn42.tagtunesa.data.AiTask
import io.github.linnnnnn42.tagtunesa.domain.LibraryOp
import io.github.linnnnnn42.tagtunesa.domain.LibraryPlan
import io.github.linnnnnn42.tagtunesa.domain.MixAnswer
import io.github.linnnnnn42.tagtunesa.domain.MixSuggestions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** Asks DeepSeek for tag suggestions. Each call is one request; batching is up to the caller. */
class AiTagHelper(private val client: DeepSeekClient = DeepSeekClient()) {
    /** Fields actually sent for songs: covers only when the model can see images. */
    fun songFields(settings: AiSettings): Set<AiField> =
        if (settings.model.vision) settings.songFields else settings.songFields - AiField.Cover

    /** Song id -> names of the tags chosen for it, for one batch of songs, at the speed of [task]. */
    suspend fun suggestSongTags(
        settings: AiSettings,
        tags: List<AiTagDescription>,
        songs: List<AiSongDescription>,
        task: AiTask = AiTask.Songs,
    ): Map<Int, List<String>> {
        val fields = songFields(settings)
        val covers = covers(songs, fields)
        val effort = settings.speed(task).reasoningEffort
        val answer = client.chatJson(
            apiKey = settings.apiKey,
            model = settings.model.id,
            reasoningEffort = effort,
            system = settings.prompts.system(AiPromptId.SongTags),
            user = AiPrompts.songTagsUser(tags, songs, fields, covers),
            // Thinking tokens count towards the limit too.
            maxTokens = if (effort != null) 16_000 else 1_000 + 120 * songs.size,
        )
        return AiPrompts.parseSongTags(answer)
    }

    /**
     * Song id (within [songs]) -> names of the [targets] chosen for it, for the songs that got
     * any. Covers are never sent: there are too many songs.
     */
    suspend fun findSongsForTags(
        settings: AiSettings,
        targets: List<AiSweepTag>,
        songs: List<AiSongDescription>,
    ): Map<Int, List<String>> {
        val effort = settings.speed(AiTask.TagSweep).reasoningEffort
        val answer = client.chatJson(
            apiKey = settings.apiKey,
            model = settings.model.id,
            reasoningEffort = effort,
            system = settings.prompts.system(AiPromptId.TagSweep),
            user = AiPrompts.tagSweepUser(targets, songs, settings.songFields),
            maxTokens = if (effort != null) 16_000 else 300 + 30 * songs.size,
        )
        return AiPrompts.parseSongTags(answer)
    }

    private suspend fun covers(songs: List<AiSongDescription>, fields: Set<AiField>): Map<Int, String> =
        if (AiField.Cover in fields) {
            songs.mapNotNull { s -> s.song.coverPath?.let { path -> coverDataUrl(path)?.let { s.id to it } } }.toMap()
        } else {
            emptyMap()
        }

    /**
     * Changes to the tag library for the user's [request]. [language] is the name of the app
     * language, in English. [previous] and [feedback] revise an earlier answer.
     */
    suspend fun suggestLibraryEdits(
        settings: AiSettings,
        language: String,
        tags: List<AiTagDescription>,
        songs: List<AiSongDescription>,
        request: String,
        previous: List<LibraryOp>? = null,
        feedback: String? = null,
        previousPlan: LibraryPlan? = null,
    ): List<LibraryOp> = askLibrary(
        settings,
        language,
        AiPrompts.libraryEditUser(tags, songs, settings.libraryFields - AiField.Cover, request, previous, feedback, previousPlan),
    )

    /** Lets the AI fix its own proposal [ops], seeing the library after it ([plan]) and its problems. */
    suspend fun checkLibraryEdits(
        settings: AiSettings,
        language: String,
        tags: List<AiTagDescription>,
        request: String,
        ops: List<LibraryOp>,
        plan: LibraryPlan,
    ): List<LibraryOp> = askLibrary(settings, language, AiPrompts.libraryCheckUser(tags, request, ops, plan))

    private suspend fun askLibrary(settings: AiSettings, language: String, user: String): List<LibraryOp> {
        val answer = client.chatJson(
            apiKey = settings.apiKey,
            model = settings.model.id,
            reasoningEffort = settings.speed(AiTask.Library).reasoningEffort,
            system = settings.prompts.system(AiPromptId.LibraryEdit, language),
            user = user,
            maxTokens = if (settings.speed(AiTask.Library).reasoningEffort != null) 32_000 else 8_000,
        )
        return AiPrompts.parseLibraryOps(answer)
    }

    /**
     * Combinations of [tags] to listen to, for the user's [request] (may be blank), different
     * from those already suggested ([seen]). [language] is the name of the app language, in
     * English. It asks for `settings.mixCount` of them. The answer is unchecked: see
     * `MixSuggestions.validate`.
     */
    suspend fun suggestMixes(
        settings: AiSettings,
        language: String,
        tags: List<AiMixTag>,
        librarySongs: Int,
        request: String,
        seen: List<AiMixSeen>,
    ): List<MixAnswer> {
        val effort = settings.speed(AiTask.Mix).reasoningEffort
        val count = settings.mixCount
        // About 400 tokens a combination, a Chinese name and reason and a few tags included, with
        // room to spare: 2,000 for the default three, as before.
        val extra = 400 * (count - MixSuggestions.DEFAULT_COUNT)
        val answer = client.chatJson(
            apiKey = settings.apiKey,
            model = settings.model.id,
            reasoningEffort = effort,
            system = settings.prompts.system(AiPromptId.Mix, language, count),
            user = AiMixPrompts.user(tags, librarySongs, request, seen),
            maxTokens = (if (effort != null) 16_000 else 2_000) + extra,
        )
        return AiMixPrompts.parse(answer)
    }

    /** The cover at [path], scaled down and JPEG-encoded as a data URL; null when unreadable. */
    private suspend fun coverDataUrl(path: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= COVER_SIZE) sample *= 2
            val decoded = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return@runCatching null
            val scale = COVER_SIZE.toFloat() / max(decoded.width, decoded.height)
            val bitmap = if (scale < 1f) {
                decoded.scale(
                    (decoded.width * scale).roundToInt().coerceAtLeast(1),
                    (decoded.height * scale).roundToInt().coerceAtLeast(1),
                )
            } else {
                decoded
            }
            val bytes = ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
                out.toByteArray()
            }
            "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        }.getOrNull()
    }

    private companion object {
        const val COVER_SIZE = 384
    }
}
