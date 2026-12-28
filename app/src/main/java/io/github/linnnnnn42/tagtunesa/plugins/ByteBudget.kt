package io.github.linnnnnn42.tagtunesa.plugins

import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine

/** Memory that several share: [total] bytes, of which one takes some, waiting for others if need be. */
internal class ByteBudget(private val total: Long) {
    private class Waiting(val bytes: Long, val leaving: Long, val go: CancellableContinuation<Unit>)

    private val waiting = ArrayDeque<Waiting>()

    /** For tests. */
    @get:Synchronized
    var used = 0L
        private set

    @Synchronized
    fun tryTake(bytes: Long): Boolean = fits(bytes, 0).also { if (it) used += bytes }

    /**
     * Takes [bytes], once [leaving] stay free beside them. Whoever holds some and then waits for more
     * can count on getting it only if everybody left that much with what they took first.
     */
    suspend fun take(bytes: Long, leaving: Long = 0) {
        require(bytes + leaving <= total) { "More than there ever is" }
        suspendCancellableCoroutine { go ->
            synchronized(this) {
                if (!fits(bytes, leaving)) {
                    val entry = Waiting(bytes, leaving, go)
                    waiting += entry
                    go.invokeOnCancellation { synchronized(this) { waiting.remove(entry) } }
                    return@suspendCancellableCoroutine
                }
                used += bytes
            }
            hand(bytes, go)
        }
    }

    fun give(bytes: Long) {
        val next = synchronized(this) {
            used -= bytes
            // In their order, but one that has to wait on doesn't hold up those that needn't.
            waiting.filter { entry -> fits(entry.bytes, entry.leaving).also { if (it) used += entry.bytes } }
                .also(waiting::removeAll)
        }
        next.forEach { hand(it.bytes, it.go) }
    }

    private fun hand(bytes: Long, to: CancellableContinuation<Unit>) =
        to.resume(Unit) { _, _, _ -> give(bytes) }

    private fun fits(bytes: Long, leaving: Long) = used + bytes <= total - leaving
}
