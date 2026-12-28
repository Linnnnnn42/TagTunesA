package io.github.linnnnnn42.tagtunesa.plugins.script

import io.github.linnnnnn42.tagtunesa.plugins.script.ScriptMessage.Kind
import java.nio.charset.Charset
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * One plugin in its engine, on its own thread. The plugin only runs while a call of it is under way:
 * answers and timers that come later wait for the next call, so an idle plugin costs nothing.
 *
 * Every step (a call, an answer, a timer) counts against the computing time of all calls under way,
 * since a script doesn't tell which of them it works for. A step that goes over the time left, or an
 * engine out of memory, ends the engine: all its calls fail, and [gone] is told.
 */
internal class ScriptRunner(
    private val plugin: String,
    private val engines: ScriptEngine.Factory,
    private val assets: (String) -> String?,
    private val limits: ScriptLimits,
    private val send: (ScriptMessage) -> Unit,
    private val gone: (ScriptRunner) -> Unit,
) : ScriptBridge {
    // The engine's thread needs more stack than the script may use of it.
    private val thread = ScheduledThreadPoolExecutor(1) { run ->
        Thread(null, run, "plugin", limits.stackBytes + EXTRA_STACK_BYTES).apply { isDaemon = true }
    }.apply {
        executeExistingDelayedTasksAfterShutdownPolicy = false
        removeOnCancelPolicy = true
    }

    /** The calls under way, with the computing time each has left. Changed on the thread only. */
    private val calls = ConcurrentHashMap<Int, Long>()

    /** What came while no call was under way. */
    private val waiting = ArrayDeque<() -> Unit>()
    private val requests = HashSet<Int>()
    private var timers = 0
    private var memoryRanOut = false

    @Volatile
    private var engine: ScriptEngine? = null

    @Volatile
    private var closed = false

    /** When the running step has to be over, by [System.nanoTime]; 0 while none is running. */
    @Volatile
    private var deadline = 0L

    fun isStuck(graceMs: Long): Boolean {
        val end = deadline
        return end != 0L && System.nanoTime() - end > graceMs * 1_000_000
    }

    fun load(id: Int, environment: String, source: String) = post {
        calls[id] = limits.loadMs
        val engine = try {
            engines.create(limits, this).also { this.engine = it }
        } catch (e: Exception) {
            return@post end(ScriptFailure.NotLoaded, e.toString())
        } catch (e: LinkageError) {
            // No native library for this phone
            return@post end(ScriptFailure.NotLoaded, e.toString())
        }
        step {
            for (file in ENVIRONMENT) {
                engine.run(file, checkNotNull(assets(file)) { "No $file" }, limits.loadMs)
            }
        }
        script("load", id.toString(), environment, source)
    }

    fun call(id: Int, method: String, arguments: String) = post(
        orElse = { fail(id, ScriptFailure.NotLoaded, "") },
    ) {
        calls[id] = limits.computeMs
        while (calls.isNotEmpty()) waiting.removeFirstOrNull()?.invoke() ?: break
        script("call", id.toString(), method, arguments)
    }

    fun cancel(id: Int) {
        // A script busy with nothing else is stopped, since it may never end by itself.
        if (deadline != 0L && calls.keys.all { it == id }) engine?.interrupt()
        post { finish(id) }
    }

    /** [outcome] is `ok` or `error`. */
    fun reply(id: Int, outcome: String, text: String) = post {
        if (requests.remove(id)) whenCalled { script("reply", id.toString(), outcome, text) }
    }

    /** Stops the plugin without a word. */
    fun close() {
        if (closed) return
        closed = true
        engine?.interrupt()
        try {
            thread.execute { closeEngine() }
        } catch (_: RejectedExecutionException) {
        }
        thread.shutdown()
    }

    private fun closeEngine() {
        val old = engine ?: return
        engine = null
        old.close()
    }

    private fun post(orElse: () -> Unit = {}, block: () -> Unit) {
        try {
            thread.execute { if (closed) orElse() else block() }
        } catch (_: RejectedExecutionException) {
            orElse()
        }
    }

    private fun whenCalled(block: () -> Unit) {
        if (calls.isEmpty()) waiting += block else block()
    }

    private fun script(vararg arguments: String) = step {
        engine?.call("__plugin", arguments.asList(), calls.values.maxOrNull() ?: 0)
    }

    private fun step(run: () -> Unit) {
        val time = calls.values.maxOrNull() ?: return
        val start = System.nanoTime()
        deadline = (start + time * 1_000_000).let { if (it == 0L) 1 else it }
        try {
            run()
        } catch (e: ScriptException) {
            if (closed) return
            end(
                when {
                    e.kind == ScriptException.Kind.Interrupted -> ScriptFailure.TooLong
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

    /** Gives up the engine and with it all calls under way. */
    private fun end(failure: ScriptFailure, message: String) {
        if (closed) return
        closed = true
        gone(this)
        for (id in calls.keys) fail(id, failure, message)
        calls.clear()
        closeEngine()
        thread.shutdown()
    }

    /** Ends the call [id], maybe from within the script. */
    private fun finish(id: Int) {
        calls.remove(id)
        // An engine that ran out of memory may still hold most of it: start afresh next time.
        if (memoryRanOut) post { if (calls.isEmpty()) end(ScriptFailure.OutOfMemory, "") }
    }

    private fun fail(id: Int, failure: ScriptFailure, message: String) =
        send(ScriptMessage(Kind.Failed, plugin, id, failure.name, message.take(MAX_ERROR)))

    /** The script's `__host(name, ...)`, on the thread. */
    override fun host(name: String, arguments: List<String>): String? {
        fun argument(index: Int) = arguments.getOrElse(index) { "" }
        fun number(index: Int) = argument(index).toDoubleOrNull()?.toInt() ?: 0
        when (name) {
            "done" -> number(0).let { id ->
                if (!calls.containsKey(id)) return null
                val answer = argument(1)
                if (answer.length > limits.answerChars) {
                    fail(id, ScriptFailure.AnswerTooLarge, "")
                } else {
                    send(ScriptMessage(Kind.Done, plugin, id, text = answer))
                }
                finish(id)
            }

            "failed" -> number(0).let { id ->
                if (!calls.containsKey(id)) return null
                val outOfMemory = isOutOfMemory(argument(2))
                if (outOfMemory) memoryRanOut = true
                val failure = if (outOfMemory) {
                    ScriptFailure.OutOfMemory
                } else {
                    ScriptFailure.entries.find { it.name == argument(1) } ?: ScriptFailure.Threw
                }
                fail(id, failure, argument(2))
                finish(id)
            }

            "timer" -> {
                if (timers >= limits.timers) return "Too many timers"
                timers++
                val id = argument(0)
                thread.schedule(
                    {
                        timers--
                        if (!closed) whenCalled { script("timer", id) }
                    },
                    number(1).coerceIn(0, MAX_TIMER_MS).toLong(),
                    TimeUnit.MILLISECONDS,
                )
            }

            "request" -> {
                if (requests.size >= limits.requests) return "Too many requests at once"
                val id = number(0)
                requests += id
                send(ScriptMessage(Kind.Request, plugin, id, argument(1), argument(2)))
            }

            "abort" -> if (requests.remove(number(0))) {
                send(ScriptMessage(Kind.Abort, plugin, number(0)))
            }

            "store" -> {
                val kept = if (arguments.size > 1) 1 else 0
                send(ScriptMessage(Kind.Store, plugin, kept, name = argument(0), text = argument(1)))
            }

            "log" -> send(ScriptMessage(Kind.Log, plugin, name = argument(0), text = argument(1).take(MAX_LOG)))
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
        send(ScriptMessage(Kind.Log, plugin, name = "error", text = message.take(MAX_LOG)))
    }

    private fun isOutOfMemory(message: String?) = message?.contains("out of memory") == true

    private companion object {
        val ENVIRONMENT = listOf("globals.js", "url.js", "http.js", "plugin.js")
        const val EXTRA_STACK_BYTES = 2L shl 20
        const val MAX_ERROR = 1_000
        const val MAX_LOG = 2_000
        const val MAX_TIMER_MS = 60_000
        const val MAX_RANDOM = 65_536
    }
}
