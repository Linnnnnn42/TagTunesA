package io.github.linnnnnn42.tagtunesa.data.library

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What changes the songs' files on the user's request, the system's question to them included, or
 * puts a backup's tags on them.
 */
enum class FileJob { Move, Trash, Restore }

/** Lets only one [FileJob] run at a time, as none expects files to move or vanish meanwhile. */
class FileJobs {
    private val _current = MutableStateFlow<FileJob?>(null)
    val current: StateFlow<FileJob?> = _current.asStateFlow()

    /** False when there is one already: [job] must not begin then. */
    fun begin(job: FileJob): Boolean = _current.compareAndSet(null, job)

    /** Does nothing when it isn't [job] that runs. */
    fun end(job: FileJob) {
        _current.compareAndSet(job, null)
    }
}
