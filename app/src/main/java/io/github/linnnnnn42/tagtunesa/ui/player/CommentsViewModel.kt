package io.github.linnnnnn42.tagtunesa.ui.player

import android.os.Bundle
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.os.bundleOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.data.CommentRepository
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongComment
import io.github.linnnnnn42.tagtunesa.data.match.PlatformCommentSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The song whose comments are open. */
data class CommentedSong(val id: Long, val title: String)

/** The user's own comments on the open song. */
sealed interface CommentList {
    data object Loading : CommentList

    /** The newest first. */
    data class Loaded(val comments: List<SongComment>) : CommentList
    data object Unreadable : CommentList
}

/** The comments on the open song, the user's own and a platform's. */
data class ShownComments(
    val own: CommentList = CommentList.Loading,
    val platform: PlatformComments = PlatformComments(),
    /** The platform's part is left out of [items], and isn't to be shown otherwise. */
    val isOnlyMine: Boolean = false,
    /** Both, as they are listed. */
    val items: List<CommentItem> = emptyList(),
)

/** What the page has to say about deleted comments. */
sealed interface CommentNotice {
    /**
     * [comments] can be brought back; after [undoFailed] still. Not a data class: when undoing fails
     * again, that is a new notice.
     */
    class Deleted(val comments: List<SongComment>, val undoFailed: Boolean = false) : CommentNotice

    /** They can't be, as their song has left the library. */
    data object SongGone : CommentNotice
}

/**
 * What the user is writing on one song: a new comment, and next to it the changed text of one that is
 * being edited, so that editing doesn't cost them the new one.
 */
@Stable
class CommentDraft(newText: String = "") {
    private val new = TextFieldState(newText)
    private var edited by mutableStateOf<TextFieldState?>(null)

    /** The comment being edited, null while a new one is written. */
    var editing by mutableStateOf<Long?>(null)
        private set

    /** The last try to save it failed. */
    var failed by mutableStateOf(false)
        internal set

    internal var saving = false

    /** The text in the input. */
    val field: TextFieldState get() = edited ?: new

    internal val newText: String get() = new.text.toString()
    internal val editedText: String? get() = edited?.text?.toString()
    internal val isEmpty: Boolean get() = editing == null && new.text.isBlank()

    fun edit(comment: SongComment) = edit(comment.id, comment.text)

    internal fun edit(id: Long, text: String) {
        edited = TextFieldState(text)
        editing = id
        failed = false
    }

    fun stopEditing() {
        edited = null
        editing = null
        failed = false
    }
}

/**
 * The comments of one song at a time, the one the page was opened for, whatever plays by now: the user's
 * own, and those of a platform, which are read when the page is there and never stored. What is
 * being written is kept for each song until the app ends, so leaving the page or turning the phone
 * loses nothing, and nothing ends up on another song. Should the system end the app in the background,
 * the open page and what is being written in it come back; the texts of other songs don't.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CommentsViewModel(
    private val repository: CommentRepository,
    platforms: PlatformCommentSource,
    /** See `LibraryRepository.renumbered`. */
    renumbered: Flow<Map<Long, Long>>,
    savedState: SavedStateHandle,
) : ViewModel() {
    private val drafts = HashMap<Long, CommentDraft>()
    private val _song = MutableStateFlow(savedState.get<Bundle>(SAVED)?.let(::restore))

    /** Null while the page is closed. */
    val song: StateFlow<CommentedSong?> = _song.asStateFlow()

    /** Not a data class: opening the page for the same song again is another opening. */
    private class Opening(val songId: Long, val mixer: CommentMixer = CommentMixer())

    private val opening = MutableStateFlow(_song.value?.let { Opening(it.id) })
    private val loader = PlatformCommentsLoader(viewModelScope, platforms)
    private val isOnlyMine = MutableStateFlow(false)

    /** Nothing is read while the page is closed. */
    val comments: StateFlow<ShownComments> = opening
        .flatMapLatest { opening ->
            if (opening == null) flowOf(ShownComments())
            else combine(commentsOf(opening.songId), loader.state, isOnlyMine) { own, platform, isOnlyMine ->
                shown(opening.mixer, own, platform, isOnlyMine)
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ShownComments())

    private val _notice = MutableStateFlow<CommentNotice?>(null)
    val notice: StateFlow<CommentNotice?> = _notice.asStateFlow()

    init {
        savedState.setSavedStateProvider(SAVED, ::save)
        viewModelScope.launch { renumbered.collect(::renumber) }
        _song.value?.let { loader.open(it.id) }
    }

    private fun shown(mixer: CommentMixer, own: CommentList, platform: PlatformComments, isOnlyMine: Boolean): ShownComments {
        val items = when (own) {
            // The page waits for them.
            CommentList.Loading -> emptyList()
            CommentList.Unreadable -> platform.comments.map { CommentItem.OfPlatform(it.key, it.comment) }
            is CommentList.Loaded -> mixer.mix(own.comments, platform)
        }
        return ShownComments(own, platform, isOnlyMine, if (isOnlyMine) items.filterIsInstance<CommentItem.Own>() else items)
    }

    private fun commentsOf(songId: Long): Flow<CommentList> = repository.ofSong(songId)
        .map<List<SongComment>, CommentList> { CommentList.Loaded(it) }
        .onStart { emit(CommentList.Loading) }
        .catch { emit(CommentList.Unreadable) }

    fun draftOf(songId: Long): CommentDraft = drafts.getOrPut(songId) { CommentDraft() }

    fun open(song: Song) {
        _notice.value = null
        _song.value = CommentedSong(song.id, song.title)
        isOnlyMine.value = false
        loader.open(song.id)
        opening.value = Opening(song.id)
    }

    /** The page has come to rest, rather than being pulled in and maybe let go again: now a platform may be asked. */
    fun arrive() {
        if (_song.value != null) loader.allow()
    }

    fun close() {
        _song.value = null
        opening.value = null
        loader.close()
        _notice.value = null
        drafts.values.removeAll { it.isEmpty && !it.saving }
    }

    /** Hides the platform's comments, until the page is opened again. */
    fun showOnlyMine(isOnlyMine: Boolean) {
        this.isOnlyMine.value = isOnlyMine
    }

    /** Shows the comments of another platform, by its [CommentPlatform.id]. */
    fun choosePlatform(id: String) = loader.choose(id)

    /** The next page of the platform's comments, unless there is none, it is coming, or it couldn't be read. */
    fun loadMore() = loader.loadMore()

    /** Asks the platform again after that. */
    fun retry() = loader.retry()

    /**
     * Saves what is in the input: as the comment [editing], or as a new one when that is null. Does
     * nothing when the input is for something else by now. The text stays there until it is saved, and
     * if that fails.
     */
    fun submit(editing: Long?) {
        val songId = _song.value?.id ?: return
        val draft = draftOf(songId)
        val field = draft.field
        val written = field.text.toString()
        val text = written.trim()
        if (draft.saving || draft.editing != editing || text.isEmpty() || lengthOf(text) > MAX_LENGTH) return
        draft.saving = true
        draft.failed = false
        viewModelScope.launch {
            val saved = attempt { if (editing == null) repository.add(songId, text) else repository.edit(editing, text) }
            draft.saving = false
            when {
                saved != true -> draft.failed = true
                editing == null -> field.edit {
                    // All but what was typed meanwhile.
                    if (asCharSequence().startsWith(written)) delete(0, written.length)
                }

                draft.editing == editing -> draft.stopEditing()
            }
        }
    }

    fun delete(comment: SongComment) {
        val draft = draftOf(comment.songId)
        if (draft.editing == comment.id) draft.stopEditing()
        viewModelScope.launch {
            if (attempt { repository.delete(comment.id) } != null) offerUndo(listOf(comment))
        }
    }

    fun undoDelete() {
        val comments = (_notice.value as? CommentNotice.Deleted)?.comments ?: return
        _notice.value = null
        viewModelScope.launch {
            when (attempt { repository.restore(comments) }) {
                true -> Unit
                false -> if (isOpenFor(comments)) _notice.value = CommentNotice.SongGone
                null -> offerUndo(comments, undoFailed = true)
            }
        }
    }

    /** [notice] has been shown, and with it the chance to undo has passed. */
    fun forget(notice: CommentNotice) {
        _notice.compareAndSet(notice, null)
    }

    /** Next to the [comments] that can be brought back already. */
    private fun offerUndo(comments: List<SongComment>, undoFailed: Boolean = false) {
        if (!isOpenFor(comments)) return
        _notice.update { CommentNotice.Deleted((it as? CommentNotice.Deleted)?.comments.orEmpty() + comments, undoFailed) }
    }

    /** Not when the page was closed meanwhile, or is open for another song. */
    private fun isOpenFor(comments: List<SongComment>) = comments.all { it.songId == _song.value?.id }

    private fun renumber(newIds: Map<Long, Long>) {
        val moved = drafts.filterKeys { it in newIds }
        drafts -= moved.keys
        moved.forEach { (id, draft) -> drafts[newIds.getValue(id)] = draft }
        _notice.update { notice ->
            if (notice is CommentNotice.Deleted && notice.comments.any { it.songId in newIds }) {
                CommentNotice.Deleted(notice.comments.map { it.copy(songId = newIds[it.songId] ?: it.songId) }, notice.undoFailed)
            } else {
                notice
            }
        }
        _song.update { song -> song?.copy(id = newIds[song.id] ?: song.id) }
        opening.value?.let { old ->
            val id = newIds[old.songId] ?: return@let
            loader.follow(id)
            opening.value = Opening(id, old.mixer)
        }
    }

    /** Null when it failed, as with a full disk. Once begun it is finished, even if the activity ends. */
    private suspend fun <T : Any> attempt(action: suspend () -> T): T? = withContext(NonCancellable) {
        runCatching { action() }.getOrNull()
    }

    private fun save(): Bundle {
        val song = _song.value ?: return Bundle()
        val draft = draftOf(song.id)
        // What the system keeps for an app is small, and one that wants more is ended.
        fun fits(text: String?) = text?.takeIf { it.length <= MAX_SAVED }
        return bundleOf(
            SAVED_SONG to song.id,
            SAVED_TITLE to song.title,
            SAVED_NEW to fits(draft.newText),
            SAVED_EDITING to draft.editing,
            SAVED_EDITED to fits(draft.editedText),
        )
    }

    private fun restore(saved: Bundle): CommentedSong? {
        if (!saved.containsKey(SAVED_SONG)) return null
        val song = CommentedSong(saved.getLong(SAVED_SONG), saved.getString(SAVED_TITLE).orEmpty())
        val draft = CommentDraft(saved.getString(SAVED_NEW).orEmpty())
        saved.getString(SAVED_EDITED)?.let { draft.edit(saved.getLong(SAVED_EDITING), it) }
        drafts[song.id] = draft
        return song
    }

    companion object {
        /** Of a comment that is written here. Longer ones from a backup are shown all the same. */
        const val MAX_LENGTH = 1000

        private const val MAX_SAVED = 20_000
        private const val SAVED = "comments"
        private const val SAVED_SONG = "song"
        private const val SAVED_TITLE = "title"
        private const val SAVED_NEW = "new"
        private const val SAVED_EDITING = "editing"
        private const val SAVED_EDITED = "edited"

        /** In characters as the user counts them: most emoji are one, not two. */
        fun lengthOf(text: CharSequence): Int = text.trim().let { Character.codePointCount(it, 0, it.length) }
    }
}
