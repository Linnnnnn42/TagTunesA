package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.data.CommentRepository
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongComment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The song whose comments are open. */
data class CommentedSong(val id: Long, val title: String)

/**
 * What the user is writing on one song: a new comment, and next to it the changed text of one that is
 * being edited, so that editing doesn't cost them the new one.
 */
@Stable
class CommentDraft {
    private val new = TextFieldState()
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

    internal val isEmpty: Boolean get() = editing == null && new.text.isBlank()

    fun edit(comment: SongComment) {
        edited = TextFieldState(comment.text)
        editing = comment.id
        failed = false
    }

    fun stopEditing() {
        edited = null
        editing = null
        failed = false
    }
}

/**
 * The comments of one song at a time, the one the sheet was opened for, whatever plays by now. What is
 * being written is kept for each song until the app ends, so closing the sheet or turning the phone
 * loses nothing, and nothing ends up on another song.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CommentsViewModel(
    private val repository: CommentRepository,
    /** See `LibraryRepository.renumbered`. */
    renumbered: Flow<Map<Long, Long>>,
) : ViewModel() {
    private val _song = MutableStateFlow<CommentedSong?>(null)

    /** Null while the sheet is closed. */
    val song: StateFlow<CommentedSong?> = _song.asStateFlow()

    /** The newest first; null until they are read. Nothing is read while the sheet is closed. */
    val comments: StateFlow<List<SongComment>?> = _song
        .map { it?.id }
        .distinctUntilChanged()
        .flatMapLatest { id ->
            if (id == null) {
                flowOf(null)
            } else {
                flow<List<SongComment>?> {
                    emit(null)
                    emitAll(repository.ofSong(id))
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _deleted = MutableStateFlow(emptyList<SongComment>())

    /** Those that [undoDelete] brings back. */
    val deleted: StateFlow<List<SongComment>> = _deleted.asStateFlow()

    private val drafts = HashMap<Long, CommentDraft>()

    init {
        viewModelScope.launch { renumbered.collect(::renumber) }
    }

    fun draftOf(songId: Long): CommentDraft = drafts.getOrPut(songId) { CommentDraft() }

    fun open(song: Song) {
        _deleted.value = emptyList()
        _song.value = CommentedSong(song.id, song.title)
    }

    fun close() {
        _song.value = null
        _deleted.value = emptyList()
        drafts.values.removeAll { it.isEmpty && !it.saving }
    }

    /** Saves what is in the input. The text stays there until it is saved, and if that fails. */
    fun submit() {
        val songId = _song.value?.id ?: return
        val draft = draftOf(songId)
        val field = draft.field
        val written = field.text.toString()
        val text = written.trim()
        if (draft.saving || text.isEmpty() || lengthOf(text) > MAX_LENGTH) return
        val editing = draft.editing
        draft.saving = true
        draft.failed = false
        viewModelScope.launch {
            val saved = attempt { if (editing == null) repository.add(songId, text) else repository.edit(editing, text) }
            draft.saving = false
            when {
                !saved -> draft.failed = true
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
            val done = attempt {
                repository.delete(comment.id)
                true
            }
            // Not when the sheet was closed meanwhile, or is open for another song.
            if (done && _song.value?.id == comment.songId) _deleted.update { it + comment }
        }
    }

    fun undoDelete() {
        val comments = _deleted.value
        _deleted.value = emptyList()
        viewModelScope.launch { attempt { repository.restore(comments) } }
    }

    /** The chance to undo has passed. */
    fun forgetDeleted() {
        _deleted.value = emptyList()
    }

    private fun renumber(newIds: Map<Long, Long>) {
        val moved = drafts.filterKeys { it in newIds }
        drafts -= moved.keys
        moved.forEach { (id, draft) -> drafts[newIds.getValue(id)] = draft }
        _deleted.update { list -> list.map { it.copy(songId = newIds[it.songId] ?: it.songId) } }
        _song.update { song -> song?.copy(id = newIds[song.id] ?: song.id) }
    }

    /** False when it failed, as with a full disk. */
    private suspend fun attempt(action: suspend () -> Boolean): Boolean = try {
        action()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    companion object {
        /** Of a comment that is written here. Longer ones from a backup are shown all the same. */
        const val MAX_LENGTH = 1000

        /** In characters as the user counts them: most emoji are one, not two. */
        fun lengthOf(text: CharSequence): Int = text.trim().let { Character.codePointCount(it, 0, it.length) }
    }
}
