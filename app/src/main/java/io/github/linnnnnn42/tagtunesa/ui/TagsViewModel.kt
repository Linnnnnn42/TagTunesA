package io.github.linnnnnn42.tagtunesa.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.DeletedTag
import io.github.linnnnnn42.tagtunesa.data.LinkResult
import io.github.linnnnnn42.tagtunesa.data.TagResult
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.AppTags
import io.github.linnnnnn42.tagtunesa.domain.FolderNode
import io.github.linnnnnn42.tagtunesa.domain.FolderTagCount
import io.github.linnnnnn42.tagtunesa.domain.FolderTagging
import io.github.linnnnnn42.tagtunesa.domain.SongLocation
import io.github.linnnnnn42.tagtunesa.domain.TagGraph
import io.github.linnnnnn42.tagtunesa.domain.TagCovers
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import io.github.linnnnnn42.tagtunesa.domain.TagNameError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface TagEvent {
    /** Renaming only; adding reports its result to the caller. */
    data class InvalidName(val error: TagNameError) : TagEvent
    data object RenameFailed : TagEvent
    data object DeleteFailed : TagEvent
    data object WouldCycle : TagEvent
    data object HierarchyFailed : TagEvent
    data object GroupFailed : TagEvent
    data class Deleted(val deleted: List<DeletedTag>) : TagEvent
    data object BulkTagFailed : TagEvent
}

/** [tagName] was put on [songIds] ([attached]) or taken off them, by folder. */
data class SongsTagged(val tagId: Long, val tagName: String, val songIds: Set<Long>, val attached: Boolean)

/** What the folder picker of a tag shows: every folder, and how many of its songs carry the tag. */
data class FolderTagData(
    val tree: List<FolderNode>,
    val songs: List<SongLocation>,
    /** Songs carrying the tag directly. */
    val direct: Set<Long>,
    /** Songs carrying one of the tag's sub-tags (some may carry the tag directly too). */
    val viaSubTags: Set<Long>,
    val counts: Map<String, FolderTagCount>,
)

/** One of the app's own tags as the Tags tab shows it. */
data class AppTagSummary(val tag: AppTag, val songCount: Int, val covers: List<String>)

class TagsViewModel(container: AppContainer, private val songs: Flow<List<Song>>) : ViewModel() {
    private val repo = container.tags

    /**
     * The folders of the library's songs (those in the library scope, which the app shows), with
     * how many of their songs carry [tagId]. Songs outside the scope are neither counted nor
     * changed. Only collected while the picker is open.
     */
    fun folderTagData(tagId: Long): Flow<FolderTagData> =
        combine(songs, repo.songIdsByAnyTag, repo.graph) { library, byTag, graph ->
            val locations = library.map { SongLocation(it.id, it.path) }
            val direct = byTag[tagId].orEmpty()
            val viaSubTags = graph.descendants(tagId).flatMapTo(HashSet()) { byTag[it].orEmpty() }
            val picker = FolderTagging.picker(locations, direct + viaSubTags)
            FolderTagData(picker.tree, locations, direct, viaSubTags, picker.counts)
        }.flowOn(Dispatchers.Default)

    /** Puts the tag on [songIds] or takes it off them; the event that follows can undo it. */
    fun setTagOnSongs(tagId: Long, tagName: String, songIds: Set<Long>, attached: Boolean) {
        viewModelScope.launch {
            val changed = runCatching { repo.setTagOnSongs(tagId, songIds, attached) }.getOrElse {
                if (it is kotlinx.coroutines.CancellationException) throw it
                _events.emit(TagEvent.BulkTagFailed)
                return@launch
            }
            if (changed.isNotEmpty()) _songsTagged.emit(SongsTagged(tagId, tagName, changed, attached))
        }
    }

    private val _songsTagged = MutableSharedFlow<SongsTagged>(extraBufferCapacity = 4)

    /**
     * Bulk changes done by [setTagOnSongs], apart from [events]: their undo is offered by the app
     * rather than the Tags tab, so that it outlasts a switch to another tab.
     */
    val songsTagged: SharedFlow<SongsTagged> = _songsTagged.asSharedFlow()

    fun undoSongsTagged(event: SongsTagged) {
        viewModelScope.launch { runCatching { repo.setTagOnSongs(event.tagId, event.songIds, !event.attached) } }
    }

    val tags: StateFlow<List<TagWithCount>> =
        repo.tags.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** tagId -> how many songs of a backup carry the tag but aren't in the library yet. */
    val waitingCounts: StateFlow<Map<Long, Int>> =
        repo.waitingIdsByTag.map { byTag -> byTag.mapValues { it.value.size } }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val graph: StateFlow<TagGraph> =
        repo.graph.stateIn(viewModelScope, SharingStarted.Eagerly, TagGraph(emptyList()))

    /** Tags in tree order, so sub-tags follow their parent. */
    val orderedTags: StateFlow<List<TagWithCount>> =
        combine(repo.tags, graph) { tags, graph ->
            val byId = tags.associateBy { it.id }
            // The graph may lag one emission behind the tag list; never drop a tag meanwhile.
            graph.preorder().mapNotNull(byId::get) + tags.filter { it.id !in graph }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Drawn once per run of the app, so the covers change between runs but not meanwhile. */
    private val coverSeed = Random.nextLong()

    /**
     * tagId -> covers of random songs under the tag (sub-tags included), at most three. Only
     * songs in the current library scope are considered.
     */
    val covers: StateFlow<Map<Long, List<String>>> =
        combine(graph, repo.songIdsByTag, songs) { graph, direct, songs ->
            val byId = songs.associateBy { it.id }
            graph.songIdsByTag(direct).mapValues { (tagId, ids) -> TagCovers.pick(ids, byId, coverSeed, tagId) }
        }.flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /**
     * tagId -> number of songs under the tag, sub-tags included. Only songs in the current
     * library scope count, like the covers: tags stay on songs outside it, but those aren't shown.
     */
    val totalSongCounts: StateFlow<Map<Long, Int>> =
        combine(graph, repo.songIdsByTag, songs) { graph, direct, songs ->
            val visible = songs.mapTo(HashSet()) { it.id }
            graph.songIdsByTag(direct).mapValues { (_, ids) -> ids.count { it in visible } }
        }.flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /**
     * The app's own tags, shown above the user's: how many songs of the library scope each one
     * has, and covers of a few of them.
     */
    val appTags: StateFlow<List<AppTagSummary>> =
        combine(repo.songIdsByAnyTag, songs) { direct, songs ->
            val byId = songs.associateBy { it.id }
            AppTag.shown.map { tag ->
                val ids = AppTags.songIds(tag, byId.keys, direct)
                AppTagSummary(tag, ids.size, TagCovers.pick(ids, byId, coverSeed, tag.id))
            }
        }.flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, AppTag.shown.map { AppTagSummary(it, 0, emptyList()) })

    private val _events = MutableSharedFlow<TagEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<TagEvent> = _events.asSharedFlow()

    /**
     * Adds a tag, under [parentId] when given, attached to [songId] when given. [onResult] gets the
     * outcome, so the dialog or input that asked can show the error or close.
     */
    fun addTag(
        name: String,
        parentId: Long? = null,
        isGroup: Boolean = false,
        songId: Long? = null,
        onResult: (TagResult) -> Unit,
    ) {
        viewModelScope.launch { onResult(repo.addTag(name, parentId, isGroup, songId)) }
    }

    fun renameTag(id: Long, name: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            when (val result = repo.renameTag(id, name)) {
                TagResult.Ok -> onSuccess()
                is TagResult.Invalid -> _events.emit(TagEvent.InvalidName(result.error))
                is TagResult.Failed -> _events.emit(TagEvent.RenameFailed)
            }
        }
    }

    fun deleteTags(ids: Collection<Long>) {
        viewModelScope.launch {
            val deleted = runCatching { repo.deleteTags(ids) }.getOrElse {
                if (it is kotlinx.coroutines.CancellationException) throw it
                _events.emit(TagEvent.DeleteFailed)
                return@launch
            }
            if (deleted.isNotEmpty()) _events.emit(TagEvent.Deleted(deleted))
        }
    }

    fun setTagParent(parentId: Long, childId: Long, linked: Boolean) {
        viewModelScope.launch {
            when (repo.setTagParent(parentId, childId, linked)) {
                LinkResult.Ok -> Unit
                LinkResult.WouldCycle -> _events.emit(TagEvent.WouldCycle)
                LinkResult.Failed -> _events.emit(TagEvent.HierarchyFailed)
            }
        }
    }

    fun setGroup(tagId: Long, isGroup: Boolean) {
        viewModelScope.launch {
            if (!repo.setGroup(tagId, isGroup)) _events.emit(TagEvent.GroupFailed)
        }
    }

    fun undoDelete(deleted: List<DeletedTag>) {
        viewModelScope.launch { runCatching { repo.restoreTags(deleted) } }
    }

    fun tagIdsOfSong(songId: Long): Flow<Set<Long>> = repo.tagIdsOfSong(songId)

    fun setTagOnSong(songId: Long, tagId: Long, attached: Boolean) {
        viewModelScope.launch { repo.setTagOnSong(songId, tagId, attached) }
    }
}
