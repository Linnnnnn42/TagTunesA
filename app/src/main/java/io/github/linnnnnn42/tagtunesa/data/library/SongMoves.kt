package io.github.linnnnnn42.tagtunesa.data.library

import android.content.IntentSender
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

sealed interface MoveResult {
    data class Done(val outcome: MoveOutcome) : MoveResult

    /** The target is hidden from music apps. */
    data object TargetHidden : MoveResult
    data object Failed : MoveResult
}

sealed interface MovePlan {
    /** Every one of [questions] needs a yes, then [action] moves the songs. */
    class Go(val questions: List<suspend () -> IntentSender>, val action: suspend () -> MoveOutcome?) : MovePlan
    data class Refused(val result: MoveResult) : MovePlan
}

/**
 * The move or undo under way, from the system's questions to its result. One per process, so that
 * files go on being moved when the app's screen is gone, and the next screen can tell how it went.
 * To be used on the main thread, which [scope] runs on too.
 */
class SongMoves(private val scope: CoroutineScope, private val jobs: FileJobs) {
    /** One move, asked for by [owner]. */
    private class Task(val owner: Any) {
        val questions = ArrayDeque<suspend () -> IntentSender>()
        var action: suspend () -> MoveOutcome? = { null }
        var isAsked = false
        var isMoving = false
    }

    private var task: Task? = null
    private val _result = MutableStateFlow<MoveResult?>(null)

    /** How the last move or undo went, until the user has seen it ([onResultSeen]). */
    val result: StateFlow<MoveResult?> = _result.asStateFlow()

    private val _requests = Channel<IntentSender>(Channel.BUFFERED)

    /** The system's dialogs to show, one at a time, each answered with [onAnswer]. */
    val requests: Flow<IntentSender> = _requests.receiveAsFlow()

    fun onResultSeen() {
        _result.value = null
    }

    /** Does what [prepare] plans for [owner], the one to show the questions. Not while another [FileJob] runs. */
    fun start(owner: Any, prepare: suspend () -> MovePlan) {
        if (!jobs.begin(FileJob.Move)) return
        val task = Task(owner).also { task = it }
        // What went well stays in sight while the system asks.
        if (_result.value !is MoveResult.Done) _result.value = null
        launch(task) {
            when (val plan = prepare()) {
                is MovePlan.Go -> {
                    task.questions += plan.questions
                    task.action = plan.action
                    proceed(task)
                }

                is MovePlan.Refused -> finish(task, plan.result)
            }
        }
    }

    /** The user answered the system's dialog. */
    fun onAnswer(agreed: Boolean) {
        // None when the app was closed behind the dialog: nothing has moved then.
        val current = task?.takeIf { it.isAsked } ?: return
        current.isAsked = false
        if (agreed) launch(current) { proceed(current) } else end(current)
    }

    /** [owner] is gone, and no answer to its question will come. Files that are being moved go on. */
    fun drop(owner: Any) {
        val current = task?.takeIf { it.owner === owner && !it.isMoving } ?: return
        while (_requests.tryReceive().isSuccess) Unit
        end(current)
    }

    private suspend fun proceed(current: Task) {
        if (task !== current) return
        val question = current.questions.removeFirstOrNull()
        if (question != null) {
            val request = question()
            if (task !== current) return
            current.isAsked = true
            _requests.send(request)
            return
        }
        current.isMoving = true
        _result.value = null
        finish(current, current.action()?.let { MoveResult.Done(it) })
    }

    private fun finish(current: Task, result: MoveResult?) {
        if (task !== current) return
        _result.value = result
        end(current)
    }

    private fun end(current: Task) {
        if (task !== current) return
        task = null
        jobs.end(FileJob.Move)
    }

    private fun launch(current: Task, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                end(current)
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Moving songs failed", e)
                finish(current, MoveResult.Failed)
            }
        }
    }

    private companion object {
        const val TAG = "SongMoves"
    }
}
