package io.github.linnnnnn42.tagtunesa.data

import androidx.room.withTransaction
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.SongTag
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.TagEdge
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.domain.TagNameError
import io.github.linnnnnn42.tagtunesa.domain.TagNameValidator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/** Snapshot of a deleted tag, used to undo the deletion. */
data class DeletedTag(val tag: Tag, val songIds: List<Long>)

sealed interface TagResult {
    data object Ok : TagResult
    data class Invalid(val error: TagNameError) : TagResult
    data class Failed(val cause: Throwable) : TagResult
}

class TagRepository(private val db: AppDatabase) {
    private val dao = db.tagDao()

    val tags: Flow<List<TagWithCount>> = dao.observeTagsWithCount()

    /** The tag hierarchy, in the same order as [tags]. */
    val graph: Flow<TagGraph> = combine(tags, dao.observeTagEdges()) { tags, edges ->
        TagGraph(tags.map { it.id }, edges.map { TagEdge(it.parentId, it.childId) })
    }

    /** tagId -> ids of the songs carrying the tag directly. */
    val songIdsByTag: Flow<Map<Long, Set<Long>>> = dao.observeLinks().map { links ->
        links.groupBy({ it.tagId }, { it.songId }).mapValues { it.value.toSet() }
    }

    fun tagIdsOfSong(songId: Long): Flow<Set<Long>> = dao.observeTagIdsOfSong(songId).map { it.toSet() }

    suspend fun addTag(name: String): TagResult = runCatchingTag {
        db.withTransaction {
            TagNameValidator.validate(name, dao.getAllNames())?.let { return@withTransaction TagResult.Invalid(it) }
            dao.insertTag(Tag(name = name.trim()))
            TagResult.Ok
        }
    }

    suspend fun renameTag(id: Long, newName: String): TagResult = runCatchingTag {
        db.withTransaction {
            val tag = dao.getTag(id) ?: return@withTransaction TagResult.Ok
            TagNameValidator.validate(newName, dao.getAllNames(), renamingFrom = tag.name)
                ?.let { return@withTransaction TagResult.Invalid(it) }
            dao.renameTag(id, newName.trim())
            TagResult.Ok
        }
    }

    /** Deletes a tag (and its song links) and returns what is needed to undo it. */
    suspend fun deleteTag(id: Long): DeletedTag? = db.withTransaction {
        val tag = dao.getTag(id) ?: return@withTransaction null
        val songIds = dao.getSongIdsOfTag(id)
        dao.deleteTag(id)
        DeletedTag(tag, songIds)
    }

    suspend fun restoreTag(deleted: DeletedTag) {
        db.withTransaction {
            dao.insertTag(deleted.tag)
            deleted.songIds.chunked(500).forEach { dao.linkExistingSongs(deleted.tag.id, it) }
        }
    }

    suspend fun setFilterState(tagId: Long, state: TagFilterState) = dao.setFilterState(tagId, state.code)

    suspend fun resetFilterStates() = dao.resetFilterStates()

    suspend fun setTagOnSong(songId: Long, tagId: Long, attached: Boolean) {
        if (attached) dao.insertLink(SongTag(songId, tagId)) else dao.deleteLink(songId, tagId)
    }

    private inline fun runCatchingTag(block: () -> TagResult): TagResult =
        try {
            block()
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            TagResult.Failed(t)
        }
}
