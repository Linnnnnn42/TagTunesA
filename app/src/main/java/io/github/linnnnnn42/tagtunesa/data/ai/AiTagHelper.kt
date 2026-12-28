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
import io.github.linnnnnn42.tagtunesa.domain.keepUnsentSongs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** The names of the tags chosen for each song of a request, by the song's id within it. */
data class AiSongAnswer(
    val tags: Map<Int, List<String>>,
    /**
     * The songs left out of the request because nothing may be sent about them. One that is gone from
     * the library is left out as well, but not among these: it just gets no answer.
     */
    val hidden: Set<Int>,
)

/**
 * Asks DeepSeek for tag suggestions. Each call is one request; batching is up to the caller.
 *
 * Everything the app sends goes through here, and nothing about a song leaves without
 * [disclosure]: it is asked right before each attempt to send, and what is sent is made from its
 * answer.
 */
class AiTagHelper(
    private val disclosure: suspend () -> SongDisclosure,
    private val client: DeepSeekClient = DeepSeekClient(),
) {
    /** Fields sent when choosing tags for songs: covers only when the model can see images. */
    fun songFields(settings: AiSettings): Set<AiField> =
        if (settings.model.vision) settings.songFields else settings.songFields - AiField.Cover

    /** Fields sent when looking for songs for tags. Never covers: there are too many songs. */
    fun sweepFields(settings: AiSettings): Set<AiField> = settings.songFields - AiField.Cover

    /** Fields sent when tidying up the tags; never covers either. */
    fun libraryFields(settings: AiSettings): Set<AiField> = settings.libraryFields - AiField.Cover

    /** The tags chosen for one batch of songs, at the speed of [task]. */
    suspend fun suggestSongTags(
        settings: AiSettings,
        tags: List<AiTagDescription>,
        songs: List<AiSongDescription>,
        task: AiTask = AiTask.Songs,
    ): AiSongAnswer {
        val fields = songFields(settings)
        val covers = covers(songs, fields)
        return askAboutSongs(
            settings,
            task,
            AiPromptId.SongTags,
            songs,
            fields,
            fastTokens = 1_000 + 120 * songs.size,
        ) { _, outgoing ->
            val withCover = outgoing.filter { AiField.Cover in it.fields }.mapTo(HashSet()) { it.description.id }
            AiPrompts.songTagsUser(tags, outgoing, covers.filterKeys { it in withCover })
        }
    }

    /** Which of the tags described by [targets] fit each of [songs]; songs that fit none may be missing. */
    suspend fun findSongsForTags(
        settings: AiSettings,
        targets: (SongDisclosure) -> List<AiSweepTag>,
        songs: List<AiSongDescription>,
    ): AiSongAnswer = askAboutSongs(
        settings,
        AiTask.TagSweep,
        AiPromptId.TagSweep,
        songs,
        sweepFields(settings),
        fastTokens = 300 + 30 * songs.size,
    ) { disclosure, outgoing -> AiPrompts.tagSweepUser(targets(disclosure), outgoing) }

    /**
     * One request about [songs], of which [fields] are sent, with the message that [user] makes of
     * those that may be sent. When none may, nothing is.
     */
    private suspend fun askAboutSongs(
        settings: AiSettings,
        task: AiTask,
        prompt: AiPromptId,
        songs: List<AiSongDescription>,
        fields: Set<AiField>,
        fastTokens: Int,
        user: (SongDisclosure, List<AiOutgoingSong>) -> Any,
    ): AiSongAnswer {
        val effort = settings.speed(task).reasoningEffort
        var hidden = emptySet<Int>()
        val answer = try {
            client.chatJson(
                apiKey = settings.apiKey,
                model = settings.model.id,
                reasoningEffort = effort,
                system = settings.prompts.system(prompt),
                // Thinking tokens count towards the limit too.
                maxTokens = if (effort != null) 16_000 else fastTokens,
            ) {
                val now = disclosure()
                val outgoing = now.outgoing(songs, fields)
                hidden = songs.filter { now.skips(it.song.id, fields) }.mapTo(HashSet()) { it.id }
                if (outgoing.isEmpty()) throw NothingToSend()
                user(now, outgoing)
            }
        } catch (_: NothingToSend) {
            return AiSongAnswer(emptyMap(), hidden)
        }
        return AiSongAnswer(AiPrompts.parseSongTags(answer), hidden)
    }

    /** Ends a request about songs that are all hidden or gone before anything is sent. */
    private class NothingToSend : Exception()

    private suspend fun covers(songs: List<AiSongDescription>, fields: Set<AiField>): Map<Int, String> =
        if (AiField.Cover in fields) {
            songs.mapNotNull { s -> s.song.coverPath?.let { path -> coverDataUrl(path)?.let { s.id to it } } }.toMap()
        } else {
            emptyMap()
        }

    /**
     * Changes to the tag library for the user's [request]. [language] is the name of the app
     * language, in English. [previous] and [feedback] revise an earlier answer. Songs nothing may
     * be sent about are left out of [songs].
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
    ): List<LibraryOp> = askLibrary(settings, language, previous) { disclosure, shown ->
        AiPrompts.libraryEditUser(tags, disclosure.outgoing(songs, libraryFields(settings)), request, shown, feedback, previousPlan)
    }

    /** Lets the AI fix its own proposal [ops], seeing the library after it ([plan]) and its problems. */
    suspend fun checkLibraryEdits(
        settings: AiSettings,
        language: String,
        tags: List<AiTagDescription>,
        request: String,
        ops: List<LibraryOp>,
        plan: LibraryPlan,
    ): List<LibraryOp> = askLibrary(settings, language, ops) { _, shown ->
        AiPrompts.libraryCheckUser(tags, request, shown.orEmpty(), plan)
    }

    /**
     * One request about the tag library, with the message that [user] makes of what may be sent of
     * the [previous] operations. The songs left out of those keep their places in the answer.
     */
    private suspend fun askLibrary(
        settings: AiSettings,
        language: String,
        previous: List<LibraryOp>?,
        user: (SongDisclosure, List<LibraryOp>?) -> String,
    ): List<LibraryOp> {
        var shown = previous
        val answer = client.chatJson(
            apiKey = settings.apiKey,
            model = settings.model.id,
            reasoningEffort = settings.speed(AiTask.Library).reasoningEffort,
            system = settings.prompts.system(AiPromptId.LibraryEdit, language),
            maxTokens = if (settings.speed(AiTask.Library).reasoningEffort != null) 32_000 else 8_000,
        ) {
            val now = disclosure()
            shown = previous?.let { now.operations(it, libraryFields(settings)) }
            user(now, shown)
        }
        return keepUnsentSongs(AiPrompts.parseLibraryOps(answer), previous.orEmpty(), shown.orEmpty())
    }

    /**
     * Combinations of the tags that [tags] describes, for the user's [request] (may be blank), different
     * from those already suggested ([seen]). [language] is the name of the app language, in
     * English. It asks for `settings.mixCount` of them. The answer is unchecked: see
     * `MixSuggestions.validate`.
     */
    suspend fun suggestMixes(
        settings: AiSettings,
        language: String,
        tags: (SongDisclosure) -> List<AiMixTag>,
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
            maxTokens = (if (effort != null) 16_000 else 2_000) + extra,
        ) {
            val described = tags(disclosure())
            AiMixPrompts.user(described, librarySongs, request, seen)
        }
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
