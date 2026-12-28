package io.github.linnnnnn42.tagtunesa.plugins.script

import io.github.linnnnnn42.tagtunesa.plugins.script.ScriptMessage.Kind
import java.nio.charset.Charset
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One plugin in its engine, on its own thread. The plugin only runs while a call of it is under way:
 * answers and timers that come later wait for the next call, so an idle plugin costs nothing.
 *
 * Every step (a call, an answer, a timer) counts against the computing time of all calls under way,
 * since a script doesn't tell which of them it works for. A step that goes over the time left, or an
 * engine out of memory, ends the engine: all its calls fail, and then [gone] is told.
 *
 * Whether tasks still waiting in an executor run after its shutdown differs between Android and the
 * JDK, so nothing here relies on it: the executor is shut down by the last task there is to be, and
 * the calls that waited behind it are in [queued].
 */
internal class ScriptRunner(
    private val load: Int,
    private val engines: ScriptEngine.Factory,
    private val assets: (String) -> String?,
    private val limits: ScriptLimits,
    private val send: (ScriptMessage) -> Unit,
    private val gone: (ScriptRunner) -> Unit,
    // For tests of what an executor may do
    private val thread: ScheduledThreadPoolExecutor = engineThread(limits),
) : ScriptBridge {
    /** The calls under way, with the computing time each has left. Changed on the thread only. */
    private val calls = ConcurrentHashMap<Int, Long>()

    /** The calls the thread hasn't come to yet. */
    private val queued = ConcurrentHashMap.newKeySet<Int>()

    /** What came while no call was under way. */
    private val waiting = ArrayDeque<() -> Unit>()
    private val requests = HashSet<Int>()
    private var timers = 0
    private var memoryRanOut = false

    @Volatile
    private var engine: ScriptEngine? = null

    /** Set once, by whoever ends this; the thread then has one task left to run. */
    private val closed = AtomicBoolean()

    /** When the running step has to be over, by [System.nanoTime]; 0 while none is running. */
    @Volatile
    private var deadline = 0L

    fun isStuck(graceMs: Long): Boolean {
        val end = deadline
        return end != 0L && System.nanoTime() - end > graceMs * 1_000_000
    }

    fun load(id: Int, environment: String, source: String) = start(id) {
        calls[id] = limits.loadMs
        try {
            engine = engines.create(limits, this)
        } catch (e: LinkageError) {
            // No native library for this phone
            return@start end(ScriptFailure.NotLoaded, e.toString())
        }
        for (file in ENVIRONMENT) {
            step { it.run(file, checkNotNull(assets(file)) { "No $file" }, limits.loadMs) }
        }
        script("load", id.toString(), environment, source)
    }

    fun call(id: Int, method: String, arguments: String) = start(id) {
        calls[id] = limits.computeMs
        while (calls.isNotEmpty()) waiting.removeFirstOrNull()?.invoke() ?: break
        script("call", id.toString(), method, arguments)
    }

    fun cancel(id: Int) {
        // A script busy with nothing else is stopped, since it may never end by itself.
        if (deadline != 0L && calls.keys.all { it == id }) engine?.interrupt()
        post { finish(id) }
    }

    /** What became of a request, as JSON, and the body of its answer. */
    fun reply(id: Int, head: String, body: String) = post {
        if (requests.remove(id)) whenCalled { script("reply", id.toString(), head, body) }
    }

    /**
     * Stops the plugin. Calls that never began are told that it isn't loaded, so that they are tried
     * again; what becomes of those under way is known to whoever closes this.
     */
    fun close() {
        if (!closed.compareAndSet(false, true)) return
        engine?.interrupt()
        try {
            thread.execute { shutDown() }
        } catch (_: RejectedExecutionException) {
        }
    }

    /** Gives up the engine and with it all calls under way. On the thread. */
    private fun end(failure: ScriptFailure, message: String) {
        if (!closed.compareAndSet(false, true)) return
        for (id in calls.keys) fail(id, failure, message)
        shutDown()
        gone(this)
    }

    /** The last thing the thread does, with [closed] set. */
    private fun shutDown() {
        try {
            calls.clear()
            val old = engine
            engine = null
            old?.close()
        } finally {
            thread.shutdownNow()
            // That interrupts this thread too, which still has something to say.
            Thread.interrupted()
            for (id in queued) failQueued(id)
        }
    }

    private fun failQueued(id: Int) {
        if (queued.remove(id)) fail(id, ScriptFailure.NotLoaded, "")
    }

    /** Has the thread begin the call [id], which gets an answer even if the thread never comes to it. */
    private fun start(id: Int, block: () -> Unit) {
        queued += id
        post { if (queued.remove(id)) block() }
        // Ended before it was in the list.
        if (closed.get()) failQueued(id)
    }

    private fun post(block: () -> Unit) {
        try {
            thread.execute { guarded(block) }
        } catch (_: RejectedExecutionException) {
        }
    }

    /** Runs a task of the thread; whatever goes wrong in it ends the engine, and not just the task. */
    private fun guarded(block: () -> Unit) {
        if (closed.get()) return
        try {
            block()
        } catch (e: OutOfMemoryError) {
            end(ScriptFailure.OutOfMemory, e.toString())
        } catch (e: Throwable) {
            end(ScriptFailure.Threw, e.toString())
        }
    }

    private fun whenCalled(block: () -> Unit) {
        if (calls.isEmpty()) waiting += block else block()
    }

    private fun script(vararg arguments: String) = step {
        it.call("__plugin", arguments.asList(), calls.values.maxOrNull() ?: 0)
    }

    private fun step(run: (ScriptEngine) -> Unit) {
        if (closed.get()) return
        val engine = engine ?: return
        val time = calls.values.maxOrNull() ?: return
        val start = System.nanoTime()
        deadline = (start + time * 1_000_000).let { if (it == 0L) 1 else it }
        try {
            run(engine)
        } catch (e: ScriptException) {
            end(
                when {
                    e.kind == ScriptException.Kind.Interrupted || isTimeUp() -> ScriptFailure.TooLong
                    isOutOfMemory(e.message) -> ScriptFailure.OutOfMemory
                    else -> ScriptFailure.NotLoaded
                },
                e.message.orEmpty(),
            )
        } finally {
            deadline = 0
            val used = (System.nanoTime() - start) / 1_000_000
            for ((id, left) in calls) calls.replace(id, left, (left - used).coerceAtLeast(0))
        }
    }

    /**
     * Whether the running step has used up its time. An engine that is stopped for that may call it
     * something else: on Android, QuickJS was seen to say "stack overflow".
     */
    private fun isTimeUp(): Boolean = deadline.let { it != 0L && System.nanoTime() - it > -CLOCK_SLACK_NS }

    /**
     * Ends the call [id], maybe from within the script. Before its answer is sent: the next call may
     * come at once, and has to be behind whatever this has the thread do.
     */
    private fun finish(id: Int) {
        calls.remove(id)
        // An engine that ran out of memory may still hold most of it: start afresh next time.
        if (memoryRanOut) post { if (calls.isEmpty()) end(ScriptFailure.OutOfMemory, "") }
    }

    private fun fail(id: Int, failure: ScriptFailure, message: String) =
        send(ScriptMessage(Kind.Failed, load, id, failure.name, message.take(MAX_ERROR)))

    /** The script's `__host(name, ...)`, on the thread. */
    override fun host(name: String, arguments: List<String>): String? {
        if (closed.get()) return null
        fun argument(index: Int) = arguments.getOrElse(index) { "" }
        fun number(index: Int) = argument(index).toDoubleOrNull()?.toInt() ?: 0
        when (name) {
            "done" -> number(0).let { id ->
                if (!calls.containsKey(id)) return null
                finish(id)
                val answer = argument(1)
                if (answer.length > limits.answerChars) {
                    fail(id, ScriptFailure.AnswerTooLarge, "")
                } else {
                    send(ScriptMessage(Kind.Done, load, id, text = answer))
                }
            }

            "failed" -> number(0).let { id ->
                if (!calls.containsKey(id)) return null
                val outOfMemory = isOutOfMemory(argument(2))
                if (outOfMemory) memoryRanOut = true
                val failure = when {
                    outOfMemory -> ScriptFailure.OutOfMemory
                    isTimeUp() -> ScriptFailure.TooLong
                    else -> ScriptFailure.entries.find { it.name == argument(1) } ?: ScriptFailure.Threw
                }
                finish(id)
                fail(id, failure, argument(2))
            }

            "timer" -> {
                if (timers >= limits.timers) return "Too many timers"
                timers++
                val id = argument(0)
                thread.schedule(
                    {
                        guarded {
                            timers--
                            whenCalled { script("timer", id) }
                        }
                    },
                    number(1).coerceIn(0, MAX_TIMER_MS).toLong(),
                    TimeUnit.MILLISECONDS,
                )
            }

            "request" -> {
                if (requests.size >= limits.requests) return "Too many requests at once"
                if (argument(2).length > limits.requestChars) return "The request is too large"
                val id = number(0)
                requests += id
                send(ScriptMessage(Kind.Request, load, id, argument(1).take(MAX_WORD), argument(2)))
            }

            "abort" -> if (requests.remove(number(0))) {
                send(ScriptMessage(Kind.Abort, load, number(0)))
            }

            "store" -> {
                val kept = if (arguments.size > 1) 1 else 0
                if (argument(0).length + argument(1).length > limits.storedChars) return null
                send(ScriptMessage(Kind.Store, load, kept, name = argument(0), text = argument(1)))
            }

            "log" -> send(ScriptMessage(Kind.Log, load, name = argument(0).take(MAX_WORD), text = argument(1).take(MAX_LOG)))
            "asset" -> return assets(argument(0))
            "random" -> return ByteArray(number(0).coerceIn(0, MAX_RANDOM))
                .also(SecureRandom()::nextBytes)
                .let(Base64.getEncoder()::encodeToString)

            "decode" -> return try {
                String(Base64.getDecoder().decode(argument(1)), Charset.forName(argument(0)))
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        return null
    }

    override fun stray(message: String) {
        if (isOutOfMemory(message)) memoryRanOut = true
        send(ScriptMessage(Kind.Log, load, name = "error", text = message.take(MAX_LOG)))
    }

    private fun isOutOfMemory(message: String?) = message?.contains("out of memory") == true

    companion object {
        private val ENVIRONMENT = listOf("globals.js", "url.js", "http.js", "plugin.js")
        private const val EXTRA_STACK_BYTES = 2L shl 20
        private const val MAX_ERROR = 1_000
        private const val MAX_LOG = 2_000
        private const val MAX_WORD = 100
        private const val MAX_TIMER_MS = 60_000
        private const val MAX_RANDOM = 65_536

        /** The engine counts its time by itself, in whole milliseconds. */
        private const val CLOCK_SLACK_NS = 5_000_000L

        // An engine's thread needs more stack than the script may use of it.
        fun engineThread(limits: ScriptLimits) = ScheduledThreadPoolExecutor(1) { run ->
            Thread(null, run, "plugin", limits.stackBytes + EXTRA_STACK_BYTES).apply { isDaemon = true }
        }.apply { removeOnCancelPolicy = true }
    }
}
