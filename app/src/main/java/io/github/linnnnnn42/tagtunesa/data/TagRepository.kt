package io.github.linnnnnn42.tagtunesa.data

import androidx.room.withTransaction
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.SongTag
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.data.db.TagParent
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.AiPlannedTag
import io.github.linnnnnn42.tagtunesa.domain.AiTagRef
import io.github.linnnnnn42.tagtunesa.domain.TagEdge
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.domain.TagNameError
import io.github.linnnnnn42.tagtunesa.domain.TagNameValidator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/** Snapshot of a deleted tag, used to undo the deletion. */
data class DeletedTag(
    val tag: Tag,
    val songIds: List<Long>,
    val parentIds: List<Long> = emptyList(),
    val childIds: List<Long> = emptyList(),
)

sealed interface TagResult {
    data object Ok : TagResult
    data class Invalid(val error: TagNameError) : TagResult
    data class Failed(val cause: Throwable) : TagResult
}

enum class LinkResult { Ok, WouldCycle, Failed }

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

    /**
     * Creates a tag, optionally right under [parentId], and attaches it to [songId] when given.
     * A group tag is never attached to a song.
     */
    suspend fun addTag(
        name: String,
        parentId: Long? = null,
        isGroup: Boolean = false,
        songId: Long? = null,
    ): TagResult = runCatchingTag {
        db.withTransaction {
            TagNameValidator.validate(name, dao.getAllNames())?.let { return@withTransaction TagResult.Invalid(it) }
            val id = dao.insertTag(Tag(name = name.trim(), isGroup = isGroup))
            if (parentId != null && dao.getTag(parentId) != null) dao.insertTagEdge(TagParent(parentId, id))
            if (songId != null && !isGroup) dao.linkExistingSongs(id, listOf(songId))
            TagResult.Ok
        }
    }

    /** Puts [childId] under [parentId] ([linked]) or takes it out; refuses links that make a cycle. */
    suspend fun setTagParent(parentId: Long, childId: Long, linked: Boolean): LinkResult =
        try {
            db.withTransaction {
                if (!linked) {
                    dao.deleteTagEdge(parentId, childId)
                    return@withTransaction LinkResult.Ok
                }
                if (!loadGraph().canLink(parentId, childId)) return@withTransaction LinkResult.WouldCycle
                dao.insertTagEdge(TagParent(parentId, childId))
                LinkResult.Ok
            }
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            LinkResult.Failed
        }

    private suspend fun loadGraph() =
        TagGraph(dao.getAllTagIds(), dao.getTagEdges().map { TagEdge(it.parentId, it.childId) })

    suspend fun renameTag(id: Long, newName: String): TagResult = runCatchingTag {
        db.withTransaction {
            val tag = dao.getTag(id) ?: return@withTransaction TagResult.Ok
            TagNameValidator.validate(newName, dao.getAllNames(), renamingFrom = tag.name)
                ?.let { return@withTransaction TagResult.Invalid(it) }
            dao.renameTag(id, newName.trim())
            TagResult.Ok
        }
    }

    /**
     * Deletes tags (with their song and hierarchy links) and returns what is needed to undo it.
     * Their sub-tags stay; those left without a parent move to the top level.
     */
    suspend fun deleteTags(ids: Collection<Long>): List<DeletedTag> = db.withTransaction {
        // Snapshot everything first, so links between the deleted tags are kept for undo too.
        val deleted = ids.distinct().mapNotNull { id ->
            val tag = dao.getTag(id) ?: return@mapNotNull null
            DeletedTag(
                tag = tag,
                songIds = dao.getSongIdsOfTag(id),
                parentIds = dao.getParentIds(id),
                childIds = dao.getChildIds(id),
            )
        }
        deleted.forEach { dao.deleteTag(it.tag.id) }
        deleted
    }

    /** Undoes [deleteTags]. */
    suspend fun restoreTags(deleted: List<DeletedTag>) {
        // Each tag restores its links to both parents and children, so a link between two
        // restored tags comes back once the second one is in, whatever the order.
        db.withTransaction { deleted.forEach { restoreTag(it) } }
    }

    /**
     * Restores one deleted tag. Links to tags that are gone are skipped, and so are links that
     * would now close a cycle.
     */
    private suspend fun restoreTag(deleted: DeletedTag) {
        db.withTransaction {
            val id = deleted.tag.id
            dao.insertTag(deleted.tag)
            deleted.songIds.chunked(500).forEach { dao.linkExistingSongs(id, it) }
            // The restored tag has no children yet, so its parent links can't close a cycle.
            var graph = loadGraph()
            deleted.parentIds.filter { it in graph }.forEach { dao.insertTagEdge(TagParent(it, id)) }
            graph = loadGraph()
            deleted.childIds.forEach { childId ->
                if (graph.canLink(id, childId)) {
                    dao.insertTagEdge(TagParent(id, childId))
                    graph = loadGraph()
                }
            }
        }
    }

    suspend fun setFilterState(tagId: Long, state: TagFilterState) = dao.setFilterState(tagId, state.code)

    suspend fun resetFilterStates() = dao.resetFilterStates()

    /** Attaches a tag to a song or detaches it. Group tags are never attached. */
    suspend fun setTagOnSong(songId: Long, tagId: Long, attached: Boolean) {
        if (!attached) {
            dao.deleteLink(songId, tagId)
            return
        }
        db.withTransaction {
            if (dao.getTag(tagId)?.isGroup == false) dao.insertLink(SongTag(songId, tagId))
        }
    }

    /**
     * Sets the tags carried directly by each song (songId -> tagIds), skipping group tags and
     * songs that no longer exist. Returns the songs' previous tags, to undo it.
     */
    suspend fun replaceSongTags(tagsBySong: Map<Long, Set<Long>>): Map<Long, Set<Long>> = db.withTransaction {
        val groups = dao.getGroupIds().toSet()
        val tagIds = dao.getAllTagIds().toSet()
        tagsBySong.mapValues { (songId, ids) ->
            val previous = dao.getTagIdsOfSong(songId).toSet()
            dao.deleteLinksOfSong(songId)
            ids.filter { it in tagIds && it !in groups }.forEach { dao.linkExistingSongs(it, listOf(songId)) }
            previous
        }
    }

    /**
     * Creates the tags of an AI plan (parents first) with their links. Names taken meanwhile are
     * skipped, and so are links that would close a cycle. Returns the ids of the created tags.
     */
    suspend fun createPlannedTags(plan: List<AiPlannedTag>): List<Long> = db.withTransaction {
        val createdIds = LinkedHashMap<String, Long>()
        for (tag in plan) {
            if (TagNameValidator.validate(tag.name, dao.getAllNames()) != null) continue
            createdIds[tag.name.lowercase()] = dao.insertTag(Tag(name = tag.name, isGroup = tag.isGroup))
        }
        var graph = loadGraph()
        fun idOf(ref: AiTagRef): Long? = when (ref) {
            is AiTagRef.Existing -> ref.id.takeIf { it in graph }
            is AiTagRef.New -> createdIds[ref.name.lowercase()]
        }
        for (tag in plan) {
            val id = createdIds[tag.name.lowercase()] ?: continue
            val links = tag.parents.mapNotNull { idOf(it)?.let { parent -> parent to id } } +
                tag.children.mapNotNull { idOf(it)?.let { child -> id to child } }
            for ((parent, child) in links) {
                if (graph.canLink(parent, child)) {
                    dao.insertTagEdge(TagParent(parent, child))
                    graph = loadGraph()
                }
            }
        }
        createdIds.values.toList()
    }

    /**
     * Turns a tag into a group or back. Making it a group removes it from the songs carrying it
     * directly; songs of its sub-tags are unaffected.
     */
    suspend fun setGroup(tagId: Long, isGroup: Boolean): Boolean = try {
        db.withTransaction {
            if (isGroup) dao.deleteLinksOfTag(tagId)
            dao.setGroup(tagId, isGroup)
        }
        true
    } catch (t: Throwable) {
        if (t is kotlinx.coroutines.CancellationException) throw t
        false
    }

    private inline fun runCatchingTag(block: () -> TagResult): TagResult =
        try {
            block()
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            TagResult.Failed(t)
        }
}
