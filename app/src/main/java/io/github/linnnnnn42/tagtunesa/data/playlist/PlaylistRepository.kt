package io.github.linnnnnn42.tagtunesa.data.playlist

import androidx.room.withTransaction
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.ImportedPlaylist
import io.github.linnnnnn42.tagtunesa.data.db.ImportedPlaylistLine
import io.github.linnnnnn42.tagtunesa.data.db.ImportedSong
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.Finding
import io.github.linnnnnn42.tagtunesa.domain.ImportedState
import io.github.linnnnnn42.tagtunesa.domain.KnownItem
import io.github.linnnnnn42.tagtunesa.domain.LibrarySong
import io.github.linnnnnn42.tagtunesa.domain.PlaylistMatching
import io.github.linnnnnn42.tagtunesa.domain.PlaylistPlan
import io.github.linnnnnn42.tagtunesa.domain.PlaylistSong
import io.github.linnnnnn42.tagtunesa.domain.SongCandidates
import io.github.linnnnnn42.tagtunesa.domain.TagNameValidator
import io.github.linnnnnn42.tagtunesa.plugins.PluginsState
import io.github.linnnnnn42.tagtunesa.plugins.pluginFor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** A playlist as it was just read, compared with the library. Nothing is changed by that. */
data class PlaylistPreview(
    val link: String,
    val platform: String,
    /** The import this is an update of, null for a new one. */
    val importId: Long?,
    /** Its tag, unless that can't be used any more. */
    val tag: TagChoice.Existing?,
    /** How many songs it had the last time. */
    val songCountBefore: Int,
    /** In the order of the playlist. */
    val items: List<PreviewItem>,
    /** The playlist is longer than what is read of it. */
    val isTooLong: Boolean = false,
) {
    fun renumbered(newIds: Map<Long, Long>): PlaylistPreview = copy(
        items = items.map { item ->
            when (val finding = item.finding) {
                is Finding.Found -> item.copy(finding = Finding.Found(finding.song.renumbered(newIds)))
                is Finding.Unsure -> item.copy(finding = finding.copy(candidates = finding.candidates.map { it.renumbered(newIds) }))
                else -> item
            }
        },
    )

    private fun LibrarySong.renumbered(newIds: Map<Long, Long>) = newIds[id]?.let { copy(id = it) } ?: this
}

data class PreviewItem(val song: PlaylistSong, val finding: Finding)

/** The tag for the songs of a playlist. */
sealed interface TagChoice {
    data class Existing(val id: Long, val name: String) : TagChoice

    /** To be created when the user confirms. */
    data class New(val name: String) : TagChoice
}

/** What the user has said about a [PlaylistPreview]. */
data class PlaylistDecisions(
    val tag: TagChoice?,
    /** The library's songs for unsure ones, by the plugin's ids. */
    val picks: Map<String, Long> = emptyMap(),
    /** The unsure ones that are none of the songs offered. */
    val rejected: Set<String> = emptySet(),
    /** Whether songs that left the playlist lose the tag; null as long as the user hasn't said. */
    val removes: Boolean? = null,
    /** The library's songs that the user took the tag off, and wants it on again. */
    val restored: Set<Long> = emptySet(),
) {
    fun renumbered(newIds: Map<Long, Long>) =
        copy(picks = picks.mapValues { newIds[it.value] ?: it.value }, restored = restored.mapTo(HashSet()) { newIds[it] ?: it })
}

/** What comes of a preview and the user's decisions, as far as the user is shown it. */
class PlaylistOutcome(
    val plan: PlaylistPlan,
    /** The songs of [PlaylistPlan.remove] that are here. */
    val removed: List<LibrarySong>,
    /** The songs of [PlaylistPlan.takenOff] that are here, in the order of the playlist. */
    val takenOff: List<LibrarySong>,
    /** It may be that only a part of the playlist was read. */
    val looksCutShort: Boolean,
    /** See [PlaylistDecisions.removes]; unless they said so, not when it looks cut short. */
    val removes: Boolean,
) {
    /** The songs that change. Those that wait for their files aren't counted. */
    val addCount: Int = plan.add.count { it > 0 }
    val removeCount: Int = if (removes) removed.size else 0
}

sealed interface PlaylistApplied {
    data class Done(val tagName: String, val added: Int, val removed: Int) : PlaylistApplied

    /** The tag was deleted meanwhile, or made a group ([isGroup]), so nothing was changed. */
    data class TagGone(val isGroup: Boolean) : PlaylistApplied

    /** The playlist was taken off the list meanwhile, so nothing was changed. */
    data object PlaylistGone : PlaylistApplied
}

/** The playlists that were imported, and what importing and updating one does to the library. */
class PlaylistRepository(
    private val db: AppDatabase,
    /** The library as the user sees it, which is shared with others. */
    private val songs: Flow<List<Song>>,
    private val plugins: suspend () -> PluginsState,
    private val artistNames: suspend () -> ArtistNames,
    private val compareOn: CoroutineDispatcher = Dispatchers.Default,
) {
    private val dao = db.playlistDao()
    private val tagDao = db.tagDao()

    /** The latest first. */
    val playlists: Flow<List<ImportedPlaylistLine>> = dao.observe()

    suspend fun get(id: Long): ImportedPlaylist? = dao.get(id)

    /** The imports of [link], of which a mere number may have one per platform. */
    suspend fun getByLink(link: String): List<ImportedPlaylist> = dao.getAll().filter { it.plainLink == link }

    /** The import of [link] that the plugin of [platform] reads, whatever it was called then. */
    suspend fun getByLink(link: String, platform: String): ImportedPlaylist? = getByLink(link).find(isOf(platform))

    private suspend fun isOf(platform: String): (ImportedPlaylist) -> Boolean {
        val state = plugins()
        val plugin = state.pluginFor(platform)
        return { it.platform == platform || (plugin != null && state.pluginFor(it.platform)?.id == plugin.id) }
    }

    suspend fun getAll(): List<ImportedPlaylist> = dao.getAll()

    /** Takes a playlist off the list. The tag stays, on all its songs. */
    suspend fun remove(id: Long) = dao.delete(id)

    /**
     * Compares the [read] songs of the playlist at [link] with the library; [imported] is the import if it isn't new.
     * [isTooLong]: they aren't all of them.
     */
    suspend fun compare(
        link: String,
        platform: String,
        read: List<PlaylistSong>,
        imported: ImportedPlaylist?,
        isTooLong: Boolean = false,
    ): PlaylistPreview {
        val state = plugins()
        val plugin = state.pluginFor(platform)
        // Whatever the platform is called in a file or by another plugin's author
        val names = dao.getMatchedPlatforms().filter { it == platform || (plugin != null && state.pluginFor(it)?.id == plugin.id) }
        val ids = read.mapTo(HashSet()) { it.id }
        val matched = names.chunked(MAX_VALUES).flatMap { dao.getMatched(it) }.filter { it.itemId in ids }
            .groupBy({ it.itemId }, { it.songId })
        val known = imported?.let { knownOf(it.id) }.orEmpty().associateBy { it.itemId }
        val knownSongs = librarySongs(known.values.mapNotNull { it.songId }).associateBy { it.id }
        val library = songs.first()
        val artists = artistNames()
        val found = withContext(compareOn) {
            PlaylistMatching(library.map { it.slim() }, matched, artists).find(read, known, knownSongs)
        }
        return PlaylistPreview(
            link = link,
            platform = platform,
            importId = imported?.id,
            tag = imported?.tagId?.let { usableTag(it) }?.let { TagChoice.Existing(it.id, it.name) },
            songCountBefore = imported?.songCount ?: 0,
            items = read.map { PreviewItem(it, found.getValue(it.id)) },
            isTooLong = isTooLong,
        )
    }

    /** What would be changed now. */
    suspend fun outcome(preview: PlaylistPreview, decisions: PlaylistDecisions): PlaylistOutcome = db.withTransaction {
        val imported = preview.importId?.let { dao.get(it) }
        val tagId = when (val tag = decisions.tag) {
            is TagChoice.Existing -> tag.id
            is TagChoice.New -> findTag(tag.name)?.id
            null -> null
        }
        val plan = plan(preview, decisions, tagId, imported)
        val removed = librarySongs(plan.remove).sortedBy { it.title }
        val takenOff = librarySongs(plan.takenOff).associateBy { it.id }.let { songs -> plan.takenOff.mapNotNull(songs::get) }
        val isCutShort = preview.isTooLong || (
            imported != null &&
                PlaylistPlan.looksCutShort(preview.songCountBefore, preview.items.size, plan.remove.size, plan.remove.size + plan.kept.size)
            )
        PlaylistOutcome(plan, removed, takenOff, isCutShort, removes = decisions.removes ?: !isCutShort)
    }

    /**
     * Does what the user was [shown], as far as it still holds: the library may have changed since. What has
     * become necessary since is left for the next update, as they haven't seen it.
     */
    suspend fun apply(preview: PlaylistPreview, decisions: PlaylistDecisions, shown: PlaylistOutcome): PlaylistApplied = db.withTransaction {
        dao.noticeTakenOff()
        val imported = preview.importId?.let { dao.get(it) ?: return@withTransaction PlaylistApplied.PlaylistGone }
            // It may have been imported from a backup meanwhile.
            ?: getByLink(preview.link, preview.platform)
        val tag = when (val choice = decisions.tag) {
            is TagChoice.Existing -> usableTag(choice.id)
            is TagChoice.New -> tagNamed(choice.name)
            null -> null
        } ?: return@withTransaction PlaylistApplied.TagGone(isGroup = isGroup(decisions.tag))

        val plan = plan(preview, decisions, tag.id, imported)
        val add = plan.add intersect shown.plan.add
        val remove = if (shown.removes) plan.remove intersect shown.plan.remove else emptySet()
        add.chunked(MAX_VALUES).forEach { tagDao.linkExistingSongs(tag.id, it) }
        (add intersect plan.takenOff).chunked(MAX_VALUES).forEach { dao.putOnAgain(tag.id, it) }
        remove.forEach { tagDao.deleteLink(it, tag.id) }

        val playlist = (imported ?: ImportedPlaylist(
            link = PlaylistLinks.toStore(dao, preview.link, preview.platform), platform = preview.platform, tagId = null, tagName = "",
            songCount = 0, createdAt = System.currentTimeMillis(),
        )).copy(tagId = tag.id, tagName = tag.name, songCount = preview.items.size)
        val id = if (imported == null) dao.insert(playlist) else playlist.id.also { dao.update(playlist) }
        dao.deleteSongs(id)
        dao.insertSongs(plan.known(add, remove).map { ImportedSong(id, it.itemId, it.songId, it.state.code) })
        PlaylistApplied.Done(tag.name, add.count { it > 0 }, remove.count { it > 0 })
    }

    private suspend fun plan(preview: PlaylistPreview, decisions: PlaylistDecisions, tagId: Long?, imported: ImportedPlaylist?): PlaylistPlan {
        val known = imported?.let { knownOf(it.id) }.orEmpty()
        val byItem = known.associateBy { it.itemId }
        val chosen = preview.items.mapNotNull { (song, finding) ->
            when (finding) {
                is Finding.Found -> finding.song
                is Finding.Unsure -> decisions.picks[song.id]?.let { id -> finding.candidates.find { it.id == id } }
                else -> null
            }?.let { song.id to it }
        }.toMap()
        // An id may belong to another file by now.
        val here = librarySongs(chosen.values.mapTo(HashSet()) { it.id }).associateBy { it.id }
        val songs = HashMap<String, Long>()
        val rejected = HashSet(decisions.rejected)
        val undecided = HashSet<Long>()
        for ((song, finding) in preview.items) {
            val sought = chosen[song.id]
            val found = sought?.takeIf { here[it.id]?.isSameAs(it) == true }?.id
            val waiting = if (sought != null || (finding as? Finding.Missing)?.waitingId != null) byItem[song.id]?.songId else null
            (found ?: waiting)?.let { songs[song.id] = it }
            if (finding is Finding.Unsure) {
                if (song.id !in decisions.picks && song.id !in rejected) finding.candidates.mapTo(undecided) { it.id }
            } else if (byItem[song.id]?.state == ImportedState.Rejected) {
                // There was nothing to choose from this time, so it holds.
                rejected += song.id
            }
        }
        return PlaylistPlan.of(
            present = preview.items.map { it.song.id },
            songs = songs,
            rejected = rejected,
            known = known,
            tagged = tagId?.let { tagDao.getSongIdsOfTag(it) }.orEmpty().toHashSet(),
            placedElsewhere = tagId?.let { dao.getPlacedElsewhere(it, imported?.id ?: 0) }.orEmpty().toHashSet(),
            takenOffElsewhere = tagId?.let { dao.getTakenOffElsewhere(it, imported?.id ?: 0) }.orEmpty().toHashSet(),
            undecided = undecided,
            restored = decisions.restored,
            isOtherTag = tagId == null || tagId != imported?.tagId,
        )
    }

    private suspend fun knownOf(id: Long): List<KnownItem> =
        dao.getSongs(id).map { KnownItem(it.itemId, it.songId, ImportedState.of(it.state)) }

    /** Only those whose files are here. */
    private suspend fun librarySongs(ids: Collection<Long>): List<LibrarySong> =
        ids.filter { it > 0 }.distinct().chunked(MAX_VALUES).flatMap { dao.getLibrarySongs(it) }

    private fun LibrarySong.isSameAs(other: LibrarySong): Boolean =
        (path.isNotEmpty() && path == other.path) ||
            (SongCandidates.haveSameTitle(title, other.title) && !SongCandidates.areLengthsApart(durationMs, other.durationMs))

    private suspend fun usableTag(id: Long): Tag? = tagDao.getTag(id)?.takeIf { !it.isGroup }

    private suspend fun isGroup(tag: TagChoice?): Boolean = when (tag) {
        is TagChoice.Existing -> tagDao.getTag(tag.id)
        is TagChoice.New -> findTag(tag.name)
        null -> null
    }?.isGroup == true

    private suspend fun findTag(name: String): Tag? = tagDao.getAllTags().find { it.name.equals(name.trim(), ignoreCase = true) }

    /** The tag called [name], created if there is none; null for a group, or if nothing can be called that. */
    private suspend fun tagNamed(name: String): Tag? {
        findTag(name)?.let { return it.takeIf { !it.isGroup } }
        if (TagNameValidator.validate(name, emptyList()) != null) return null
        return usableTag(tagDao.insertTag(Tag(name = name.trim())))
    }

    private fun Song.slim() = LibrarySong(id, path, title, artists ?: artist, album, durationMs)

    companion object {
        /** For one query. */
        private const val MAX_VALUES = 500
    }
}
