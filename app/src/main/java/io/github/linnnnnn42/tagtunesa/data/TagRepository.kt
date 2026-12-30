package io.github.linnnnnn42.tagtunesa.data

import androidx.room.withTransaction
import io.github.linnnnnn42.tagtunesa.data.db.ARTIST_KEY
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.ImportedSong
import io.github.linnnnnn42.tagtunesa.data.db.PresetTag
import io.github.linnnnnn42.tagtunesa.data.db.SongTag
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.data.db.TagParent
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.data.library.mayBeWaiting
import io.github.linnnnnn42.tagtunesa.data.library.tagAllThatMayBeHidden
import io.github.linnnnnn42.tagtunesa.domain.AiTagRef
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.ArtistIds
import io.github.linnnnnn42.tagtunesa.domain.ImportedCode
import io.github.linnnnnn42.tagtunesa.domain.LibraryStep
import io.github.linnnnnn42.tagtunesa.domain.PresetRules
import io.github.linnnnnn42.tagtunesa.domain.SongTraits
import io.github.linnnnnn42.tagtunesa.domain.TagDelta
import io.github.linnnnnn42.tagtunesa.domain.TagEdge
import io.github.linnnnnn42.tagtunesa.domain.TagFinding
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.domain.TagNameError
import io.github.linnnnnn42.tagtunesa.domain.TagNameValidator
import io.github.linnnnnn42.tagtunesa.domain.TitleText
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import java.util.concurrent.ConcurrentHashMap

/** The whole tag library (tags, their songs and their tree), to undo a change to all of it. */
class TagLibrarySnapshot internal constructor(
    internal val tags: List<Tag>,
    internal val links: List<SongTag>,
    internal val edges: List<TagParent>,
    internal val presetTags: List<PresetTag>,
) {
    /** The imported playlists whose tags were merged: the playlist, its tag before, and the one it has now. */
    internal val playlistTags = ArrayList<Triple<Long, Long, Long>>()

    /** The songs in them whose tag counts as the user's own since. */
    internal val playlistSongs = ArrayList<ImportedSong>()
}

/** Snapshot of a deleted tag, used to undo the deletion. */
data class DeletedTag(
    val tag: Tag,
    val songIds: List<Long>,
    val parentIds: List<Long> = emptyList(),
    val childIds: List<Long> = emptyList(),
    /** The tag's states in the presets' rules. */
    val presetTags: List<PresetTag> = emptyList(),
)

/** Tags put on songs ([added], tag -> songs) and taken off them ([removed]), each only where it wasn't so before. */
class SongTagChange internal constructor(
    internal val added: Map<Long, Set<Long>>,
    internal val removed: Map<Long, Set<Long>>,
) {
    /** How many songs changed. */
    val songCount: Int = (added.values + removed.values).flatMapTo(HashSet()) { it }.size
}

sealed interface TagResult {
    data object Ok : TagResult
    data class Invalid(val error: TagNameError) : TagResult
    data class Failed(val cause: Throwable) : TagResult
}

enum class LinkResult { Ok, WouldCycle, Failed }

/** The user's [tags], and the filter states of the app's own and of artists, by their ids, as read together. */
data class TagTable(
    val tags: List<TagWithCount>,
    val appStates: Map<AppTag, TagFilterState>,
    val artistStates: Map<Long, TagFilterState>,
)

class TagRepository(private val db: AppDatabase) {
    private val dao = db.tagDao()
    private val presetDao = db.presetDao()
    private val backupDao = db.backupDao()
    private val playlistDao = db.playlistDao()

    /** The names of artists in filters that [setFilter] replaced, by their ids, which no other artist gets while the app runs. */
    private val replacedArtists = ConcurrentHashMap<Long, String>()

    /**
     * The user's tags and the filter state of each of the app's own, from one read of the tags
     * table: a change to both (setting or resetting the whole filter) arrives at once.
     */
    val tagTable: Flow<TagTable> = dao.observeTagRows().map { rows ->
        val (app, user) = rows.partition { it.appKey != null }
        TagTable(
            tags = user,
            appStates = app.mapNotNull { row -> AppTag.of(row.id)?.let { it to TagFilterState.fromCode(row.filterState) } }
                .toMap(),
            artistStates = app.filter { it.appKey == ARTIST_KEY }.associate { it.id to TagFilterState.fromCode(it.filterState) },
        )
    }

    /** The user's tags; the app's own ([AppTag]) are never among them, nor are artists. */
    val tags: Flow<List<TagWithCount>> = tagTable.map { it.tags }

    /** The filter state of each of the app's own tags. */
    val appTagStates: Flow<Map<AppTag, TagFilterState>> = tagTable.map { it.appStates }

    /** The tag hierarchy, in the same order as [tags]. */
    val graph: Flow<TagGraph> = combine(tags, dao.observeTagEdges()) { tags, edges ->
        TagGraph(tags.map { it.id }, edges.map { TagEdge(it.parentId, it.childId) })
    }

    /**
     * tagId -> ids of the songs carrying the tag directly, for every tag songs can carry: the user's
     * and [AppTag.HiddenFromTagi]. For filters, and for what is done with the songs of one tag.
     */
    val songIdsByAnyTag: Flow<Map<Long, Set<Long>>> = dao.observeLinks().map(::byTag)

    /** The same for the user's tags alone: what a song is tagged with, and what the AI gets to see. */
    val songIdsByTag: Flow<Map<Long, Set<Long>>> = songIdsByAnyTag.map { it - AppTag.HiddenFromTagi.id }

    /** The songs of the library that are hidden from Tagi: see [hiddenBySong]. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val hiddenSongIds: Flow<Set<Long>> = combine(
        songIdsByAnyTag.map { it[AppTag.HiddenFromTagi.id].orEmpty() },
        dao.observeWaitingLinks()
            .map { links -> links.filter { it.tagId == AppTag.HiddenFromTagi.id }.mapTo(HashSet()) { it.songId } }
            .distinctUntilChanged()
            .flatMapLatest { waiting ->
                if (waiting.isEmpty()) flowOf(emptySet()) else backupDao.observeTraits().map { maybeHidden(waiting, it) }
            },
    ) { tagged, maybe -> tagged + maybe }.distinctUntilChanged()

    /**
     * Whether each song there is at this moment is hidden from Tagi, for the check right before
     * something is sent. One is when [AppTag.HiddenFromTagi] is on it, and when it may be a song of a
     * restored backup that waits for its file with that tag: a scan hands the tag over only at its
     * end, and may be cut short before. After that no song is hidden without carrying the tag, see
     * [tagAllThatMayBeHidden]. A song that is gone, or has got another id, isn't in the map.
     */
    suspend fun hiddenBySong(): Map<Long, Boolean> = db.withTransaction {
        val (waiting, tagged) = dao.getSongIdsOfTag(AppTag.HiddenFromTagi.id).partition { it < 0 }
        val traits = backupDao.getTraits()
        val hidden = tagged + maybeHidden(waiting.toSet(), traits)
        traits.associate { it.id to (it.id in hidden) }
    }

    /** Which songs of the library may be one of the [waiting] ones. */
    private suspend fun maybeHidden(waiting: Set<Long>, traits: List<SongTraits>): Set<Long> =
        db.mayBeWaiting(waiting, traits).values.flatMapTo(HashSet()) { it }

    /**
     * [songIdsByTag] for the songs of a restored backup that aren't in the library yet. Only for
     * telling what a change would take the tag off; they are shown nowhere.
     */
    val waitingIdsByTag: Flow<Map<Long, Set<Long>>> =
        dao.observeWaitingLinks().map { byTag(it) - AppTag.HiddenFromTagi.id }

    private fun byTag(links: List<SongTag>): Map<Long, Set<Long>> =
        links.groupBy({ it.tagId }, { it.songId }).mapValues { it.value.toSet() }

    /** The tags on a song, [AppTag.HiddenFromTagi] included. */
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
        playlistDao.noticeTakenOff()
        // Snapshot everything first, so links between the deleted tags are kept for undo too.
        val deleted = ids.distinct().mapNotNull { id ->
            val tag = dao.getTag(id) ?: return@mapNotNull null
            DeletedTag(
                tag = tag,
                songIds = dao.getSongIdsOfTag(id),
                parentIds = dao.getParentIds(id),
                childIds = dao.getChildIds(id),
                presetTags = presetDao.getPresetTagsOfTags(listOf(id)),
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
            deleted.presetTags.forEach { presetDao.restorePresetTag(it.presetId, it.tagId, it.state) }
        }
    }

    suspend fun setFilterState(tagId: Long, state: TagFilterState) = dao.setFilterState(tagId, state.code)

    suspend fun resetFilterStates() = dao.resetFilterStates()

    /**
     * Sets the filter to exactly [states] (tagId -> state), every other tag neutral. Returns the
     * states that weren't neutral before, for [restoreFilterStates]. Gone tags are skipped.
     */
    suspend fun setFilter(states: Map<Long, TagFilterState>): Map<Long, TagFilterState> = db.withTransaction {
        val previous = dao.getActiveFilterStates().associate { it.id to TagFilterState.fromCode(it.filterState) }
        if (previous.keys.any(ArtistIds::isArtist)) {
            db.artistDao().getAll().forEach { if (it.id in previous) replacedArtists[it.id] = it.name }
        }
        dao.resetFilterStates()
        states.forEach { (tagId, state) -> dao.setFilterState(tagId, state.code) }
        previous
    }

    /**
     * Puts the filter back to [states] (tagId -> state), every other tag neutral. Gone tags are skipped. An artist
     * put under another meanwhile hands its state to that one, unless it has one itself.
     */
    suspend fun restoreFilterStates(states: Map<Long, TagFilterState>) = db.withTransaction {
        val artists = if (states.keys.any(ArtistIds::isArtist)) db.artistDao().getAll().toArtists() else emptyList()
        val ids = artists.mapTo(HashSet()) { it.id }
        dao.resetFilterStates()
        val (gone, there) = states.entries.partition { (id, _) -> ArtistIds.isArtist(id) && id !in ids }
        gone.forEach { (id, state) ->
            val key = replacedArtists[id]?.let(TitleText::key)
            artists.firstOrNull { key in it.keys }?.let { dao.setFilterState(it.id, state.code) }
        }
        there.forEach { (id, state) -> dao.setFilterState(id, state.code) }
    }

    /** Attaches a tag to a song or detaches it. Only a tag that songs can carry is ever attached. */
    suspend fun setTagOnSong(songId: Long, tagId: Long, attached: Boolean) {
        if (!attached) {
            dao.deleteLink(songId, tagId)
            return
        }
        db.withTransaction {
            if (!dao.takesSongs(tagId)) return@withTransaction
            playlistDao.noticeTakenOff(tagId, listOf(songId))
            dao.insertLink(SongTag(songId, tagId))
        }
    }

    /**
     * To be called before the user's tags are put on songs (tagId -> songs), in the same transaction: a tag the
     * user took off and puts on again is their own from then on, and no playlist's.
     */
    private suspend fun noticeTakenOff(songsByTag: Map<Long, Collection<Long>>) = songsByTag.forEach { (tagId, songIds) ->
        songIds.chunked(500).forEach { playlistDao.noticeTakenOff(tagId, it) }
    }

    /** For each tag the songs that have it in this map of songs to tags. */
    private fun songsByTag(tagsBySong: Map<Long, Set<Long>>): Map<Long, List<Long>> {
        val songs = HashMap<Long, MutableList<Long>>()
        tagsBySong.forEach { (songId, tags) -> tags.forEach { songs.getOrPut(it, ::ArrayList) += songId } }
        return songs
    }

    /**
     * Attaches [tagId] directly to every song of [songIds] ([attached]) or takes it off them, in
     * one transaction. A tag that songs can't carry (a group) is never attached, and songs that no
     * longer exist are skipped.
     * Returns the songs that changed; the same call with the opposite [attached] undoes it.
     */
    suspend fun setTagOnSongs(tagId: Long, songIds: Collection<Long>, attached: Boolean): Set<Long> =
        db.withTransaction {
            val before = dao.getSongIdsOfTag(tagId).toSet()
            if (attached) {
                if (!dao.takesSongs(tagId)) return@withTransaction emptySet()
                val adding = songIds.filter { it !in before }
                noticeTakenOff(mapOf(tagId to adding))
                adding.chunked(500).forEach { dao.linkExistingSongs(tagId, it) }
                dao.getSongIdsOfTag(tagId).toSet() - before
            } else {
                val removing = songIds.filterTo(HashSet()) { it in before }
                removing.chunked(500).forEach { dao.deleteLinks(tagId, it) }
                removing
            }
        }

    /** How many of [songIds] carry each tag directly, [AppTag.HiddenFromTagi] included; none is left out. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun tagCountsOf(songIds: Collection<Long>): Flow<Map<Long, Int>> {
        val parts = songIds.chunked(500)
        return db.invalidationTracker.createFlow("song_tag").mapLatest {
            db.withTransaction {
                val counts = HashMap<Long, Int>()
                parts.forEach { part -> dao.countTagsOf(part).forEach { counts.merge(it.tagId, it.songCount, Int::plus) } }
                counts
            }
        }.distinctUntilChanged()
    }

    /** The id of the user's tag called [name], if there is one. */
    suspend fun tagIdOf(name: String): Long? = dao.getIdByName(name.trim())

    /**
     * Puts tags on every song of [songIds] (tag -> true) or takes them off (tag -> false), as [setTagOnSongs]
     * does, all in one transaction. Gives what changed, for [undoTagChange].
     */
    suspend fun changeTagsOnSongs(songIds: Set<Long>, changes: Map<Long, Boolean>): SongTagChange = db.withTransaction {
        val changed = changes.mapValues { (tagId, attached) -> setTagOnSongs(tagId, songIds, attached) }.filterValues { it.isNotEmpty() }
        SongTagChange(added = changed.filterKeys(changes::getValue), removed = changed.filterKeys { !changes.getValue(it) })
    }

    /**
     * Undoes [changeTagsOnSongs] for each song it changed. A tag that was taken off comes back as whose it was, the
     * user's or an imported playlist's: so nothing is noticed as taken off here, unlike when the user puts it on.
     */
    suspend fun undoTagChange(change: SongTagChange) = db.withTransaction {
        change.added.forEach { (tagId, songIds) -> songIds.chunked(500).forEach { dao.deleteLinks(tagId, it) } }
        change.removed.filterKeys { dao.takesSongs(it) }.forEach { (tagId, songIds) ->
            songIds.chunked(500).forEach { dao.linkExistingSongs(tagId, it) }
        }
    }

    /**
     * Sets the user's tags carried directly by each song (songId -> tagIds), skipping group tags and
     * songs that no longer exist. Returns the songs' previous tags, to undo it. The app's own tags
     * are neither put on nor taken off: this is how the AI's suggestions are applied.
     */
    suspend fun replaceSongTags(tagsBySong: Map<Long, Set<Long>>): Map<Long, Set<Long>> = db.withTransaction {
        val groups = dao.getGroupIds().toSet()
        val tagIds = dao.getAllTagIds().toSet()
        noticeTakenOff(songsByTag(tagsBySong).filterKeys { it in tagIds && it !in groups })
        tagsBySong.mapValues { (songId, ids) ->
            val previous = dao.getTagIdsOfSong(songId).toSet()
            dao.deleteLinksOfSong(songId)
            ids.filter { it in tagIds && it !in groups }.forEach { dao.linkExistingSongs(it, listOf(songId)) }
            previous
        }
    }

    /**
     * Adds tags to songs (songId -> tagIds), each replacing the tags the song carries directly
     * that are above it (see [TagFinding.withAdded]), worked out from the database in the same
     * transaction. Group tags and tags that are gone are skipped. Returns what changed for each
     * song that changed, for [undoAddedTags].
     */
    suspend fun addTagsReplacingAncestors(added: Map<Long, Set<Long>>): Map<Long, TagDelta> = db.withTransaction {
        val graph = loadGraph()
        val groups = dao.getGroupIds().toSet()
        val result = LinkedHashMap<Long, TagDelta>()
        added.forEach { (songId, tags) ->
            val valid = tags.filterTo(LinkedHashSet()) { it in graph && it !in groups }
            val delta = TagFinding.delta(dao.getTagIdsOfSong(songId).toSet(), valid, graph)
            if (!delta.isEmpty) result[songId] = delta
        }
        noticeTakenOff(songsByTag(result.mapValues { it.value.added }))
        result.forEach { (songId, delta) ->
            delta.removed.forEach { dao.deleteLink(songId, it) }
            delta.added.forEach { dao.linkExistingSongs(it, listOf(songId)) }
        }
        result
    }

    /**
     * Undoes [addTagsReplacingAncestors]: takes off only the tags it added and puts back only the
     * ones it replaced, so several such changes can be undone in any order.
     */
    suspend fun undoAddedTags(deltas: Map<Long, TagDelta>) = db.withTransaction {
        val tagIds = dao.getAllTagIds().toSet()
        val groups = dao.getGroupIds().toSet()
        noticeTakenOff(songsByTag(deltas.mapValues { it.value.removed }).filterKeys { it in tagIds && it !in groups })
        deltas.forEach { (songId, delta) ->
            delta.added.forEach { dao.deleteLink(songId, it) }
            delta.removed.filter { it in tagIds && it !in groups }.forEach { dao.linkExistingSongs(it, listOf(songId)) }
        }
    }

    /**
     * Applies checked library edits in order, in one transaction, and returns the library as it
     * was before, for [restoreLibrary]. Steps that no longer fit (a name taken meanwhile, a tag
     * gone) are skipped, and so are links that would close a cycle.
     */
    suspend fun applyLibraryEdits(steps: List<LibraryStep>): TagLibrarySnapshot = db.withTransaction {
        val snapshot = TagLibrarySnapshot(dao.getAllTags(), dao.getAllLinks(), dao.getTagEdges(), presetDao.getAllPresetTags())
        playlistDao.noticeTakenOff()
        val created = HashMap<String, Long>()
        fun idOf(ref: AiTagRef): Long? = when (ref) {
            is AiTagRef.Existing -> ref.id
            is AiTagRef.New -> created[ref.name.lowercase()]
        }
        suspend fun link(parent: Long?, child: Long?) {
            if (parent == null || child == null) return
            if (loadGraph().canLink(parent, child)) dao.insertTagEdge(TagParent(parent, child))
        }
        suspend fun create(name: String, isGroup: Boolean): Long? {
            if (TagNameValidator.validate(name, dao.getAllNames()) != null) return null
            return dao.insertTag(Tag(name = name.trim(), isGroup = isGroup)).also { created[name.lowercase()] = it }
        }

        for (step in steps) {
            when (step) {
                is LibraryStep.Create -> {
                    val id = create(step.tag.name, step.isGroup) ?: continue
                    step.parents.forEach { link(idOf(it), id) }
                    step.children.forEach { link(id, idOf(it)) }
                }

                is LibraryStep.Rename -> {
                    val id = idOf(step.tag) ?: continue
                    val current = dao.getTag(id) ?: continue
                    if (TagNameValidator.validate(step.to, dao.getAllNames(), renamingFrom = current.name) == null) {
                        dao.renameTag(id, step.to.trim())
                    }
                }

                is LibraryStep.Delete -> idOf(step.tag)?.let { dao.deleteTag(it) }

                is LibraryStep.Merge -> {
                    val into = if (step.createsInto) {
                        create(step.intoName, step.newIsGroup)?.also { id -> step.newParents.forEach { link(idOf(it), id) } }
                    } else {
                        idOf(step.into)
                    } ?: continue
                    val intoIsGroup = dao.getTag(into)?.isGroup ?: continue
                    for (source in step.sources) {
                        val sourceId = idOf(source) ?: continue
                        if (sourceId == into || dao.getTag(sourceId) == null) continue
                        if (!intoIsGroup) {
                            mergePlaylists(sourceId, into, snapshot)
                            dao.getSongIdsOfTag(sourceId).chunked(500).forEach { dao.linkExistingSongs(into, it) }
                        }
                        val children = dao.getChildIds(sourceId)
                        // Presets that used the merged tag use the one it went into instead.
                        presetDao.copyPresetTags(sourceId, into)
                        dao.deleteTag(sourceId)
                        children.filter { it != into }.forEach { link(into, it) }
                    }
                }

                is LibraryStep.Move -> {
                    val id = idOf(step.tag) ?: continue
                    step.remove.forEach { parent -> idOf(parent)?.let { dao.deleteTagEdge(it, id) } }
                    step.add.forEach { link(idOf(it), id) }
                }

                is LibraryStep.Split -> {
                    val id = idOf(step.tag) ?: continue
                    if (dao.getTag(id)?.isGroup != false) continue
                    val carrying = dao.getSongIdsOfTag(id).toSet()
                    val home = if (step.keepAsGroup) listOf(id) else loadGraph().parents(id)
                    val presetTags = if (step.keepAsGroup) emptyList() else presetDao.getPresetTagsOfTags(listOf(id))
                    val partIds = ArrayList<Long>()
                    // Make it a group first, so the new parts can go under it.
                    if (step.keepAsGroup) {
                        dao.deleteLinksOfTag(id)
                        dao.setGroup(id, true)
                    }
                    for (part in step.parts) {
                        val partId = if (part.creates) {
                            create(part.name, isGroup = false)?.also { new -> home.forEach { link(it, new) } }
                        } else {
                            idOf(part.tag)
                        } ?: continue
                        if (dao.getTag(partId)?.isGroup != false) continue
                        part.songs.filter { it in carrying }.chunked(500).forEach { dao.linkExistingSongs(partId, it) }
                        partIds += partId
                    }
                    // A tag kept as a group still stands for its parts' songs; a removed one hands
                    // its place in the presets to the parts (see PresetRules.splitInto).
                    PresetRules.splitInto(presetTags, partIds).forEach {
                        presetDao.restorePresetTag(it.presetId, it.tagId, it.state)
                    }
                    if (!step.keepAsGroup) dao.deleteTag(id)
                }
            }
        }
        snapshot
    }

    /** Playlists whose tag is merged [into] another go by that one, before its songs get that. */
    private suspend fun mergePlaylists(tagId: Long, into: Long, snapshot: TagLibrarySnapshot) {
        val own = playlistDao.getOwnOnOther(tagId, into) + playlistDao.getOwnOnOther(into, tagId)
        own.forEach { playlistDao.setState(it.playlistId, it.itemId, ImportedCode.PLACED, ImportedCode.OWN) }
        snapshot.playlistSongs += own
        playlistDao.getIdsWithTag(tagId).forEach {
            playlistDao.setTag(it, tagId, into)
            snapshot.playlistTags += Triple(it, tagId, into)
        }
    }

    /** Puts the whole tag library back as it was in [snapshot]. */
    suspend fun restoreLibrary(snapshot: TagLibrarySnapshot) = db.withTransaction {
        playlistDao.noticeTakenOff()
        dao.deleteAllTags()
        dao.insertTags(snapshot.tags)
        snapshot.edges.forEach { dao.insertTagEdge(it) }
        // Songs removed from the device meanwhile are skipped.
        snapshot.links.groupBy({ it.tagId }, { it.songId }).forEach { (tagId, songIds) ->
            songIds.chunked(500).forEach { dao.linkExistingSongs(tagId, it) }
        }
        // Deleting the tags emptied the presets' rules; presets deleted meanwhile are skipped.
        snapshot.presetTags.forEach { presetDao.restorePresetTag(it.presetId, it.tagId, it.state) }
        snapshot.playlistTags.asReversed().forEach { (id, before, after) -> playlistDao.setTag(id, after, before) }
        snapshot.playlistSongs.asReversed().forEach { playlistDao.setState(it.playlistId, it.itemId, ImportedCode.OWN, ImportedCode.PLACED) }
        // Songs imported since the snapshot are without their tag now, which the user didn't take off them.
        playlistDao.reopenUntagged()
    }

    /**
     * Turns a tag into a group or back. Making it a group removes it from the songs carrying it
     * directly; songs of its sub-tags are unaffected. The app's own tags stay what they are.
     */
    suspend fun setGroup(tagId: Long, isGroup: Boolean): Boolean = try {
        db.withTransaction {
            val tag = dao.getTag(tagId) ?: return@withTransaction
            if (isGroup) {
                playlistDao.noticeTakenOff()
                dao.deleteLinksOfTag(tagId)
            } else if (tag.isGroup) {
                // As a group it was on no song, and that was nobody's wish for any of them.
                playlistDao.reopen(tagId)
            }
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
