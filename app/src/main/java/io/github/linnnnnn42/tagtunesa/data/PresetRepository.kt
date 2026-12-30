package io.github.linnnnnn42.tagtunesa.data

import androidx.room.withTransaction
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Preset
import io.github.linnnnnn42.tagtunesa.data.db.PresetTag
import io.github.linnnnnn42.tagtunesa.domain.ArtistIds
import io.github.linnnnnn42.tagtunesa.domain.PresetRules
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.domain.TagNameError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** A preset with its rule: tag id -> state, never neutral. */
data class PresetWithRule(
    val id: Long,
    val name: String,
    val createdAt: Long,
    val rule: Map<Long, TagFilterState>,
    /** The song whose cover goes on top of its stack, see `Preset.coverSongId`. */
    val coverSongId: Long?,
    val pinned: Boolean,
)

/** A deleted preset, to undo the deletion. */
class DeletedPreset internal constructor(
    internal val preset: Preset,
    internal val rule: List<PresetTag>,
    /** The artists in the [rule] by their ids: one may be put under another before the preset is back. */
    internal val artists: Map<Long, String>,
) {
    val id: Long get() = preset.id
    val name: String get() = preset.name
}

/** Result of creating a preset: its id, or why the name was refused. */
sealed interface PresetResult {
    data class Created(val id: Long) : PresetResult
    data class Invalid(val error: TagNameError) : PresetResult
    data class Failed(val cause: Throwable) : PresetResult
}

class PresetRepository(private val db: AppDatabase) {
    private val dao = db.presetDao()

    val presets: Flow<List<PresetWithRule>> =
        combine(dao.observePresets(), dao.observePresetTags()) { presets, rules ->
            val byPreset = rules.groupBy { it.presetId }
            presets.map { preset ->
                PresetWithRule(
                    id = preset.id,
                    name = preset.name,
                    createdAt = preset.createdAt,
                    coverSongId = preset.coverSongId,
                    pinned = preset.pinned,
                    rule = byPreset[preset.id].orEmpty()
                        .associate { it.tagId to TagFilterState.fromCode(it.state) }
                        .filterValues { it != TagFilterState.Neutral },
                )
            }
        }

    /** Creates a preset with [rule] (neutral states are left out). */
    suspend fun create(name: String, rule: Map<Long, TagFilterState>): PresetResult = guard {
        db.withTransaction {
            PresetRules.validateName(name, dao.getAllNames())?.let { return@withTransaction PresetResult.Invalid(it) }
            val id = dao.insertPreset(Preset(name = name.trim()))
            PresetRules.ruleOf(rule).forEach { (tagId, state) -> dao.restorePresetTag(id, tagId, state.code) }
            PresetResult.Created(id)
        }
    }

    suspend fun rename(id: Long, name: String): PresetResult = guard {
        db.withTransaction {
            val preset = dao.getPreset(id) ?: return@withTransaction PresetResult.Created(id)
            PresetRules.validateName(name, dao.getAllNames(), renamingFrom = preset.name)
                ?.let { return@withTransaction PresetResult.Invalid(it) }
            dao.renamePreset(id, name.trim())
            PresetResult.Created(id)
        }
    }

    /** Sets the state of one tag in a preset's rule; neutral takes it out. */
    suspend fun setTagState(presetId: Long, tagId: Long, state: TagFilterState) {
        if (state == TagFilterState.Neutral) dao.deletePresetTag(presetId, tagId)
        else dao.upsertPresetTag(PresetTag(presetId, tagId, state.code))
    }

    suspend fun setCover(presetId: Long, songId: Long?) = dao.setCover(presetId, songId)

    suspend fun setPinned(presetId: Long, pinned: Boolean) = dao.setPinned(presetId, pinned)

    /** Clears a preset's rule. */
    suspend fun clearRule(presetId: Long) = db.withTransaction {
        dao.getTagsOfPreset(presetId).forEach { dao.deletePresetTag(presetId, it.tagId) }
    }

    suspend fun delete(id: Long): DeletedPreset? = db.withTransaction {
        val preset = dao.getPreset(id) ?: return@withTransaction null
        val rule = dao.getTagsOfPreset(id)
        dao.deletePreset(id)
        val inRule = rule.mapTo(HashSet()) { it.tagId }
        val artists = if (inRule.any(ArtistIds::isArtist)) db.artistDao().getAll().filter { it.id in inRule } else emptyList()
        DeletedPreset(preset, rule, artists.associate { it.id to it.name })
    }

    /**
     * Undoes [delete]; tags deleted meanwhile are left out of the rule, and so is the cover of a
     * backup's song that doesn't wait for its file any more (negative id, see `Song`), as another
     * one may get its id. An artist put under another meanwhile hands its state to that one, unless
     * it has one itself. Returns false when the name was taken by a new preset meanwhile.
     */
    suspend fun restore(deleted: DeletedPreset): Boolean = db.withTransaction {
        if (PresetRules.validateName(deleted.preset.name, dao.getAllNames()) != null) return@withTransaction false
        val cover = deleted.preset.coverSongId?.takeIf { it > 0 || db.songDao().exists(it) }
        dao.insertPreset(deleted.preset.copy(coverSongId = cover))
        val ids = deleted.artists.mapValues { (_, name) -> db.artistDao().idOf(name) }
        // What was put under another artist comes last: where that one is in the rule too, its own state stays.
        val (own, moved) = deleted.rule.partition { (ids[it.tagId] ?: it.tagId) == it.tagId }
        (own + moved).forEach { dao.restorePresetTag(it.presetId, ids[it.tagId] ?: it.tagId, it.state) }
        true
    }

    private inline fun guard(block: () -> PresetResult): PresetResult =
        try {
            block()
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            PresetResult.Failed(t)
        }
}
