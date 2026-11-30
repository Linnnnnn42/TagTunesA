package io.github.linnnnnn42.tagtunesa.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.DeletedTag
import io.github.linnnnnn42.tagtunesa.data.TagResult
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.TagNameError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface TagEvent {
    data class InvalidName(val error: TagNameError) : TagEvent
    data object AddFailed : TagEvent
    data object RenameFailed : TagEvent
    data object DeleteFailed : TagEvent
    data class Deleted(val deleted: DeletedTag) : TagEvent
}

class TagsViewModel(container: AppContainer) : ViewModel() {
    private val repo = container.tags

    val tags: StateFlow<List<TagWithCount>> =
        repo.tags.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _events = MutableSharedFlow<TagEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<TagEvent> = _events.asSharedFlow()

    /** Adds a tag; [onSuccess] runs only when it was created (e.g. to clear the input). */
    fun addTag(name: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            when (val result = repo.addTag(name)) {
                TagResult.Ok -> onSuccess()
                is TagResult.Invalid -> _events.emit(TagEvent.InvalidName(result.error))
                is TagResult.Failed -> _events.emit(TagEvent.AddFailed)
            }
        }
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

    fun deleteTag(id: Long) {
        viewModelScope.launch {
            val deleted = runCatching { repo.deleteTag(id) }.getOrElse {
                _events.emit(TagEvent.DeleteFailed)
                return@launch
            }
            deleted?.let { _events.emit(TagEvent.Deleted(it)) }
        }
    }

    fun undoDelete(deleted: DeletedTag) {
        viewModelScope.launch { runCatching { repo.restoreTag(deleted) } }
    }

    fun tagIdsOfSong(songId: Long): Flow<Set<Long>> = repo.tagIdsOfSong(songId)

    fun setTagOnSong(songId: Long, tagId: Long, attached: Boolean) {
        viewModelScope.launch { repo.setTagOnSong(songId, tagId, attached) }
    }
}
