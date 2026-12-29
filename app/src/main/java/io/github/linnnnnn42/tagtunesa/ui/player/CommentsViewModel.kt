package io.github.linnnnnn42.tagtunesa.ui.player

import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.match.PlatformCommentSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The song whose comments are open. */
data class CommentedSong(val id: Long, val title: String)

/**
 * The comments of one song at a time, the one the page was opened for, whatever plays by now. They are a
 * platform's, read when the page is there and never stored. Should the system end the app in the background, the
 * page comes back for that song and loads anew.
 */
class CommentsViewModel(
    platforms: PlatformCommentSource,
    /** See `LibraryRepository.renumbered`. */
    renumbered: Flow<Map<Long, Long>>,
    savedState: SavedStateHandle,
) : ViewModel() {
    private val _song = MutableStateFlow(savedState.get<Bundle>(SAVED)?.let(::restore))

    /** Null while the page is closed. */
    val song: StateFlow<CommentedSong?> = _song.asStateFlow()

    private val loader = PlatformCommentsLoader(viewModelScope, platforms)

    /** Nothing is read while the page is closed. */
    val comments: StateFlow<PlatformComments> = loader.state

    init {
        savedState.setSavedStateProvider(SAVED, ::save)
        viewModelScope.launch { renumbered.collect(::renumber) }
        _song.value?.let { loader.open(it.id) }
    }

    fun open(song: Song) {
        _song.value = CommentedSong(song.id, song.title)
        loader.open(song.id)
    }

    /** The page has come to rest, rather than being pulled in and maybe let go again: now a platform may be asked. */
    fun arrive() {
        if (_song.value != null) loader.allow()
    }

    fun close() {
        _song.value = null
        loader.close()
    }

    /** Shows the comments of another platform, by its [CommentPlatform.id]. */
    fun choosePlatform(id: String) = loader.choose(id)

    /** The next page of the comments, unless there is none, it is coming, or it couldn't be read. */
    fun loadMore() = loader.loadMore()

    /** Asks the platform again after that. */
    fun retry() = loader.retry()

    private fun renumber(newIds: Map<Long, Long>) {
        val open = _song.value ?: return
        val id = newIds[open.id] ?: return
        _song.value = open.copy(id = id)
        loader.follow(id)
    }

    private fun save(): Bundle {
        val song = _song.value ?: return Bundle()
        return bundleOf(SAVED_SONG to song.id, SAVED_TITLE to song.title)
    }

    private fun restore(saved: Bundle): CommentedSong? {
        if (!saved.containsKey(SAVED_SONG)) return null
        return CommentedSong(saved.getLong(SAVED_SONG), saved.getString(SAVED_TITLE).orEmpty())
    }

    private companion object {
        const val SAVED = "comments"
        const val SAVED_SONG = "song"
        const val SAVED_TITLE = "title"
    }
}
