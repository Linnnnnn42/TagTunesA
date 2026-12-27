package io.github.linnnnnn42.tagtunesa.data.library

import android.app.PendingIntent
import android.content.Intent
import android.content.IntentSender
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SongMovesTest {
    private val jobs = FileJobs()
    private val moves = SongMoves(CoroutineScope(Dispatchers.Unconfined), jobs)
    private val screen = Any()
    private val outcome = MoveOutcome(1, listOf("b"), "/x", undo = false)
    private var ran = 0

    private val sender: IntentSender = PendingIntent.getActivity(
        InstrumentationRegistry.getInstrumentation().targetContext, 0, Intent("x"), PendingIntent.FLAG_IMMUTABLE,
    ).intentSender

    private fun plan(questions: Int, action: suspend () -> MoveOutcome? = { outcome.also { ran++ } }) =
        MovePlan.Go(List(questions) { suspend { sender } }, action)

    private suspend fun request() = withTimeoutOrNull(50) { moves.requests.first() }

    @Test
    fun `nothing moves before every question got a yes`() = runBlocking {
        moves.start(screen) { plan(2) }
        assertNotNull(request())
        moves.onAnswer(true)
        assertNotNull(request())
        assertEquals(0, ran)
        moves.onAnswer(true)
        assertEquals(1, ran)
        assertEquals(MoveResult.Done(outcome), moves.result.value)
        assertNull(jobs.current.value)

        moves.start(screen) { plan(1) }
        moves.onAnswer(false)
        assertEquals(1, ran)
        assertNull(jobs.current.value)
    }

    @Test
    fun `moving and deleting keep each other out`() {
        assertTrue(jobs.begin(FileJob.Trash))
        moves.start(screen) { plan(0) }
        assertEquals(0, ran)
        jobs.end(FileJob.Move)
        assertEquals(FileJob.Trash, jobs.current.value)
        jobs.end(FileJob.Trash)
        moves.start(screen) { plan(1) }
        assertFalse(jobs.begin(FileJob.Trash))
    }

    @Test
    fun `a move goes on without its screen, and its result waits for the next`() {
        val moving = CompletableDeferred<MoveOutcome>()
        moves.start(screen) { plan(0) { moving.await() } }
        moves.drop(screen)
        assertEquals(FileJob.Move, jobs.current.value)
        moving.complete(outcome)
        assertEquals(MoveResult.Done(outcome), moves.result.value)
        assertNull(jobs.current.value)
    }

    @Test
    fun `a question goes with its screen`() = runBlocking {
        moves.start(screen) { plan(1) }
        moves.drop(Any())
        assertEquals(FileJob.Move, jobs.current.value)
        moves.drop(screen)
        assertNull(jobs.current.value)
        assertNull(request())
        moves.onAnswer(true)
        assertEquals(0, ran)

        // Also one that was only being prepared.
        val prepared = CompletableDeferred<MovePlan>()
        moves.start(screen) { prepared.await() }
        moves.drop(screen)
        prepared.complete(plan(0))
        assertEquals(0, ran)
        assertNull(moves.result.value)
    }

    @Test
    fun `an error ends the move and is told`() {
        moves.start(screen) { error("no answer") }
        assertEquals(MoveResult.Failed, moves.result.value)
        assertNull(jobs.current.value)
        moves.start(screen) { MovePlan.Refused(MoveResult.TargetHidden) }
        assertEquals(MoveResult.TargetHidden, moves.result.value)
        assertNull(jobs.current.value)
    }
}
