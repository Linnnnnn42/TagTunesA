package io.github.linnnnnn42.tagtunesa.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.data.SongTagChange
import io.github.linnnnnn42.tagtunesa.data.TagRepository
import io.github.linnnnnn42.tagtunesa.data.TagResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

sealed interface SelectedSongsEvent {
    /** Tags were changed, for [SelectedSongsViewModel.undo]. */
    data class Tagged(val change: SongTagChange) : SelectedSongsEvent
    data object Failed : SelectedSongsEvent
}

/** Changes the tags of songs picked in a list, whichever page that is on. */
class SelectedSongsViewModel(private val tags: TagRepository) : ViewModel() {
    private val _events = Channel<SelectedSongsEvent>(Channel.BUFFERED)

    /** Told by the app rather than the page, so that the undo outlasts a switch to another tab. */
    val events: Flow<SelectedSongsEvent> = _events.receiveAsFlow()

    /** Tag id -> how many of the songs carry it; none is left out. */
    fun tagCounts(songIds: Set<Long>): Flow<Map<Long, Int>> = tags.tagCountsOf(songIds)

    /** Makes a tag without putting it on any song; [onResult] gets its id too when that worked. */
    fun createTag(name: String, onResult: (TagResult, Long?) -> Unit) {
        viewModelScope.launch {
            val result = tags.addTag(name)
            onResult(result, if (result == TagResult.Ok) tags.tagIdOf(name) else null)
        }
    }

    /** Puts tags on all of the songs (tag id -> true) or takes them off (false); [onDone] when that worked. */
    fun changeTags(songIds: Set<Long>, changes: Map<Long, Boolean>, onDone: () -> Unit) = changing {
        val change = tags.changeTagsOnSongs(songIds, changes)
        onDone()
        if (change.songCount > 0) _events.send(SelectedSongsEvent.Tagged(change))
    }

    fun undo(change: SongTagChange) = changing { tags.undoTagChange(change) }

    private fun changing(change: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                change()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e("SelectedSongs", "The tags couldn't be changed", e)
                _events.send(SelectedSongsEvent.Failed)
            }
        }
    }
}
