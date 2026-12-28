package io.github.linnnnnn42.tagtunesa.plugins.script

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * How a plugin's engine ends, with an engine made for this test. Android's executors drop at their
 * shutdown what the JDK's still run, so everything is tried with one that does.
 */
class ScriptRunnerTest {
    private class DroppingExecutor : ScheduledThreadPoolExecutor(1) {
        override fun shutdown() {
            queue.clear()
            super.shutdown()
        }
    }

    /** Runs [onCall] for each call but the environment's files. */
    private class FakeEngine(private val onCall: FakeEngine.(List<String>) -> Unit) : ScriptEngine {
        val interrupted = CountDownLatch(1)
        val closed = CountDownLatch(1)
        override fun run(name: String, source: String, timeoutMs: Long) = Unit
        override fun call(function: String, arguments: List<String>, timeoutMs: Long) = onCall(arguments)
        override fun interrupt() = interrupted.countDown()
        override fun close() = closed.countDown()
    }

    private val threads = listOf(ScheduledThreadPoolExecutor(1), DroppingExecutor())
    private val sent = CopyOnWriteArrayList<ScriptMessage>()
    private val gone = CopyOnWriteArrayList<ScriptRunner>()

    @After
    fun close() = threads.forEach { it.shutdownNow() }

    private fun runner(thread: ScheduledThreadPoolExecutor, engine: ScriptEngine): ScriptRunner {
        sent.clear()
        gone.clear()
        return ScriptRunner(1, { _, _ -> engine }, { "" }, ScriptLimits(), sent::add, gone::add, thread)
    }

    private fun CountDownLatch.comes() = assertTrue(await(5, TimeUnit.SECONDS))

    /** What each call was told, once the thread has ended. */
    private fun failures(thread: ScheduledThreadPoolExecutor): Map<Int, String> {
        assertTrue(thread.awaitTermination(5, TimeUnit.SECONDS))
        assertEquals(sent.size, sent.map { it.id }.distinct().size)
        return sent.filter { it.kind == ScriptMessage.Kind.Failed }.associate { it.id to it.name }
    }

    @Test
    fun closingClosesTheEngineAndAnswersTheCallsThatNeverBegan() {
        for (thread in threads) {
            val busy = CountDownLatch(1)
            val engine = FakeEngine {
                busy.countDown()
                interrupted.comes()
                throw ScriptException(ScriptException.Kind.Interrupted, null)
            }
            val runner = runner(thread, engine)
            runner.load(1, "", "")
            for (id in 2..5) runner.call(id, "", "")
            busy.comes()
            runner.close()
            runner.call(6, "", "")
            runner.close()
            // The first was under way: told that it isn't loaded, it would be made a second time.
            assertEquals((2..6).associateWith { "NotLoaded" }, failures(thread))
            runner.call(7, "", "")
            assertEquals("NotLoaded", sent.last { it.id == 7 }.name)
            engine.closed.comes()
            assertTrue(gone.isEmpty())
        }
    }

    @Test
    fun anEngineThatEndsAnswersTheCallsBehindIt() {
        for (thread in threads) {
            val queued = CountDownLatch(1)
            val engine = FakeEngine {
                queued.comes()
                throw ScriptException(ScriptException.Kind.Interrupted, null)
            }
            val runner = runner(thread, engine)
            runner.load(1, "", "")
            for (id in 2..5) runner.call(id, "", "")
            queued.countDown()
            // The others never began, so they can be tried again.
            assertEquals(mapOf(1 to "TooLong") + (2..5).associateWith { "NotLoaded" }, failures(thread))
            engine.closed.comes()
            assertEquals(listOf(runner), gone)
        }
    }

    @Test
    fun noCallComesToAnEngineOutOfMemory() {
        for (thread in threads) {
            sent.clear()
            lateinit var runner: ScriptRunner
            val began = CopyOnWriteArrayList<String>()
            runner = ScriptRunner(
                1,
                { _, bridge ->
                    FakeEngine { arguments ->
                        began += arguments[1]
                        bridge.host("failed", listOf(arguments[1], "Threw", "out of memory"))
                    }
                },
                { "" }, ScriptLimits(),
                send = {
                    sent += it
                    // The next one comes as soon as it can.
                    if (it.id == 1) runner.call(2, "", "")
                },
                gone::add, thread,
            )
            runner.load(1, "", "")
            assertEquals(mapOf(1 to "OutOfMemory", 2 to "NotLoaded"), failures(thread))
            assertEquals(listOf("1"), began)
        }
    }

    @Test
    fun anEngineStoppedForItsTimeIsTooLongWhateverItCallsThat() {
        val limits = ScriptLimits(loadMs = 60)
        for (isThrown in listOf(true, false)) {
            sent.clear()
            val runner = ScriptRunner(
                1,
                { _, bridge ->
                    FakeEngine { arguments ->
                        Thread.sleep(80)
                        if (isThrown) throw ScriptException(ScriptException.Kind.Failed, "InternalError: stack overflow")
                        bridge.host("failed", listOf(arguments[1], "NotLoaded", "InternalError: stack overflow"))
                    }
                },
                { "" }, limits, send = sent::add, gone = gone::add,
            )
            runner.load(1, "", "")
            val end = System.nanoTime() + 5_000_000_000
            while (sent.isEmpty() && System.nanoTime() < end) Thread.sleep(5)
            assertEquals("thrown: $isThrown", ScriptFailure.TooLong.name, sent.single().name)
            runner.close()
        }
    }

    @Test
    fun anythingThatGoesWrongEndsTheEngineAndItsCalls() {
        for ((error, failure) in listOf(
            IllegalStateException("a bug") to "Threw",
            OutOfMemoryError() to "OutOfMemory",
            StackOverflowError() to "Threw",
        )) {
            val thread = DroppingExecutor()
            val engine = FakeEngine { throw error }
            val runner = runner(thread, engine)
            runner.load(1, "", "")
            assertEquals(mapOf(1 to failure), failures(thread))
            engine.closed.comes()
            assertEquals(listOf(runner), gone)
        }
    }
}
