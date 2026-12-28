package io.github.linnnnnn42.tagtunesa.plugins

import io.github.linnnnnn42.tagtunesa.plugins.PluginException.Kind
import io.github.linnnnnn42.tagtunesa.plugins.script.MessageTooLongException
import io.github.linnnnnn42.tagtunesa.plugins.script.ScriptFailure
import io.github.linnnnnn42.tagtunesa.plugins.script.ScriptLimits
import io.github.linnnnnn42.tagtunesa.plugins.script.ScriptMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** The line to where plugins run. */
interface ScriptLink : AutoCloseable {
    /**
     * Sends a message; an [IOException] if the other side is gone, but a [MessageTooLongException] if
     * it's only this message that can't be sent. May block for a moment.
     */
    fun send(message: ScriptMessage)
}

fun interface ScriptConnector {
    /**
     * Starts the other side. [receive] gets its messages in order and [lost] is called once it is
     * gone, both from any thread. Throws an [IOException] if it can't be started, and an
     * [InterruptedIOException] if that takes too long.
     */
    suspend fun connect(receive: (ScriptMessage) -> Unit, lost: () -> Unit): ScriptLink
}

/** What plugins learn about the app (`env`). */
data class PluginEnvironment(val appVersion: String, val language: String)

/**
 * The app's side of the plugins' process (script/): starts it when a plugin is needed and lets go
 * of it after [idleMs] without a call, keeps the plugins in it loaded, and does for them what they
 * can't do there: their requests ([network]) and keeping their data ([store]).
 *
 * What comes from the process is taken as coming from a stranger: only messages about a load, call or
 * request that is under way mean anything.
 */
class ScriptPluginEngine(
    private val scope: CoroutineScope,
    private val connector: ScriptConnector,
    private val network: PluginNetwork,
    private val store: PluginStore,
    private val environment: () -> PluginEnvironment,
    private val idleMs: Long = 60_000,
    private val log: (plugin: String, level: String, text: String) -> Unit = { _, _, _ -> },
) : PluginEngine {
    /** At most this many calls at once, and so at most this many plugins busy. */
    private val slots = Semaphore(MAX_LOADED)
    private val opening = Mutex()

    /** Numbers for loads and calls, never used twice. */
    private val numbers = AtomicInteger()

    /** What the requests under way or waiting hold of their own text. */
    private val requestTexts = ByteBudget(REQUEST_TEXT_BYTES)

    @Volatile
    private var session: Session? = null

    // Guarded by this
    private var busy = 0
    private var idle: Job? = null

    override suspend fun load(script: PluginScript): String =
        use(LOAD_TIMEOUT_MS) { it.loaded(script).facts.await() }

    override suspend fun call(
        script: PluginScript,
        method: PluginMethod,
        arguments: String,
        timeoutMs: Long,
    ): String = use(timeoutMs) { session ->
        session.ask(session.loaded(script), ScriptMessage.Kind.Call, method.jsName, arguments)
    }

    override fun unload(id: String) {
        session?.unload(id)
    }

    override fun close() {
        session?.end()
    }

    private suspend fun <T> use(timeoutMs: Long, block: suspend (Session) -> T): T = slots.withPermit {
        withContext(Dispatchers.IO) {
            startWork()
            try {
                withTimeout(timeoutMs) {
                    try {
                        block(openSession())
                    } catch (_: StaleSession) {
                        // The process or the plugin's engine had ended before this call got there.
                        try {
                            block(openSession())
                        } catch (e: StaleSession) {
                            throw PluginException(Kind.Crashed, e.message)
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                throw PluginException(Kind.TimedOut, "No answer in $timeoutMs ms", e)
            } finally {
                endWork()
            }
        }
    }

    @Synchronized
    private fun startWork() {
        busy++
        idle?.cancel()
    }

    @Synchronized
    private fun endWork() {
        if (--busy > 0) return
        idle = scope.launch(Dispatchers.IO) {
            delay(idleMs)
            endIfIdle()
        }
    }

    @Synchronized
    private fun endIfIdle() {
        if (busy == 0) session?.end()
    }

    private suspend fun openSession(): Session = opening.withLock {
        session?.takeIf { !it.isEnded }?.let { return it }
        val new = Session()
        try {
            new.link = connector.connect(new::receive, new::end)
        } catch (e: InterruptedIOException) {
            throw PluginException(Kind.TimedOut, e.message, e)
        } catch (e: IOException) {
            throw PluginException(Kind.Crashed, e.message, e)
        }
        if (new.isEnded) new.link?.close()
        session = new
        new
    }

    /** The other side had ended before a message got there, so that it can go to a new one. */
    private class StaleSession(message: String) : Exception(message)

    /** One load of a plugin, which messages know by its [number]. */
    private class Loaded(val number: Int, val script: PluginScript) {
        val facts = CompletableDeferred<String>()

        /** Of the calls under way and of the load itself, by their numbers. */
        val answers = ConcurrentHashMap<Int, CompletableDeferred<String>>()
        val requests = ConcurrentHashMap<Int, Job>()

        @Volatile
        var lastUsed = System.nanoTime()

        @Volatile
        var ended: Exception? = null
            private set

        /** Tells everybody who waits for something of it. */
        fun end(reason: Exception) {
            // Before the others, for those who begin to wait just now
            if (ended == null) ended = reason
            facts.completeExceptionally(reason)
            for (answer in answers.values) answer.completeExceptionally(reason)
            for (request in requests.values) request.cancel()
        }
    }

    /** One life of the process. */
    private inner class Session {
        @Volatile
        var link: ScriptLink? = null
        private val ended = AtomicBoolean()
        val isEnded get() = ended.get()

        /** The plugins as they are loaded now, by their ids. */
        private val plugins = ConcurrentHashMap<String, Loaded>()

        /** All loads the other side may still say something about, by their numbers. */
        private val loads = ConcurrentHashMap<Int, Loaded>()

        /** Loads [script] unless it is. */
        suspend fun loaded(script: PluginScript): Loaded {
            val new = Loaded(numbers.incrementAndGet(), script)
            var old: Loaded? = null
            val there = synchronized(plugins) {
                plugins[script.id]?.takeIf { it.script == script } ?: run {
                    loads[new.number] = new
                    old = plugins.put(script.id, new)
                    null
                }
            }
            if (there != null) {
                there.lastUsed = System.nanoTime()
                there.facts.await()
                return there
            }
            old?.let { drop(it, PluginException(Kind.Unloaded)) }
            // They were idle; a call that comes just now goes to a new load.
            spare(new).forEach { drop(it, StaleSession("The plugin was unloaded for another")) }
            try {
                val environment = environment()
                val facts = ask(
                    new,
                    ScriptMessage.Kind.Load,
                    name = JSONObject()
                        .put("variables", JSONObject(script.variables))
                        .put("storage", JSONObject(store.stored(script.id)))
                        .put("os", "android")
                        .put("appVersion", environment.appVersion)
                        .put("lang", environment.language)
                        .toString(),
                    text = script.source,
                )
                // These stay in memory.
                if (facts.length > MAX_FACTS) throw PluginException(Kind.NotLoaded, "It says too much about itself")
                new.facts.complete(facts)
                return new
            } catch (e: Throwable) {
                // Another call waiting for this load isn't cancelled with it: it tries for itself.
                drop(new, if (e is Exception && e !is CancellationException) e else StaleSession("The loading was cancelled"))
                throw e
            }
        }

        /** The plugins to unload to make room for [new]: the ones idle for the longest. */
        private fun spare(new: Loaded): List<Loaded> = plugins.values
            .filter { it !== new && it.answers.isEmpty() && it.facts.isCompleted }
            .sortedBy { it.lastUsed }
            .take((plugins.size - MAX_LOADED).coerceAtLeast(0))

        suspend fun ask(loaded: Loaded, kind: ScriptMessage.Kind, name: String, text: String): String {
            val id = numbers.incrementAndGet()
            val answer = CompletableDeferred<String>()
            loaded.answers[id] = answer
            try {
                // Ended before the answer was in the list. If all of the session has, send() says so.
                if (!isEnded) loaded.ended?.let { throw it }
                send(ScriptMessage(kind, loaded.number, id, name, text))
                return answer.await()
            } catch (e: MessageTooLongException) {
                throw PluginException(if (kind == ScriptMessage.Kind.Load) Kind.NotLoaded else Kind.Failed, e.message, e)
            } catch (e: CancellationException) {
                scope.launch(Dispatchers.IO) { sendQuietly(ScriptMessage(ScriptMessage.Kind.Cancel, loaded.number, id)) }
                throw e
            } finally {
                loaded.answers.remove(id)
                loaded.lastUsed = System.nanoTime()
            }
        }

        fun unload(id: String) {
            plugins[id]?.let { drop(it, PluginException(Kind.Unloaded)) }
        }

        /** Forgets [loaded] and has the other side do so too. */
        private fun drop(loaded: Loaded, reason: Exception) {
            forget(loaded, reason)
            scope.launch(Dispatchers.IO) { sendQuietly(ScriptMessage(ScriptMessage.Kind.Unload, loaded.number)) }
        }

        private fun forget(loaded: Loaded, reason: Exception) {
            loads.remove(loaded.number)
            val wasCurrent = plugins.remove(loaded.script.id, loaded)
            loaded.end(reason)
            if (wasCurrent) store.release(loaded.script.id)
        }

        private fun send(message: ScriptMessage) {
            try {
                if (isEnded) throw IOException("The plugins' process ended")
                (link ?: throw IOException("Not connected")).send(message)
            } catch (e: MessageTooLongException) {
                throw e
            } catch (e: IOException) {
                end()
                throw StaleSession(e.message.orEmpty())
            }
        }

        private fun sendQuietly(message: ScriptMessage) {
            try {
                if (!isEnded) send(message)
            } catch (_: StaleSession) {
            }
        }

        fun receive(message: ScriptMessage) {
            // Not there: a message about a load that has been given up in the meantime
            val loaded = loads[message.load] ?: return
            val plugin = loaded.script.id
            when (message.kind) {
                ScriptMessage.Kind.Done -> loaded.answers[message.id]?.run {
                    if (message.text.length <= MAX_ANSWER) complete(message.text) else completeExceptionally(tooLarge())
                }

                ScriptMessage.Kind.Failed -> loaded.answers[message.id]?.let {
                    val failure = failure(message)
                    // The engine is gone. The other calls are told why by messages of their own.
                    if (failure is StaleSession) plugins.remove(plugin, loaded)
                    it.completeExceptionally(failure)
                }

                ScriptMessage.Kind.Gone -> forget(loaded, StaleSession("The plugin's engine ended"))
                ScriptMessage.Kind.Request -> request(loaded, message)
                ScriptMessage.Kind.Abort -> loaded.requests.remove(message.id)?.cancel()
                ScriptMessage.Kind.Store -> store.store(plugin, message.name, message.text.takeIf { message.id != 0 })
                ScriptMessage.Kind.Log -> log(plugin, message.name, message.text)
                else -> Unit
            }
        }

        private fun failure(message: ScriptMessage): Exception {
            val said = message.text.ifEmpty { null }
            return when (ScriptFailure.entries.find { it.name == message.name }) {
                // Without a word: the engine that was to answer had ended.
                ScriptFailure.NotLoaded ->
                    if (said == null) StaleSession("The plugin wasn't loaded") else PluginException(Kind.NotLoaded, said)

                ScriptFailure.NoSuchMethod -> PluginException(Kind.Unsupported, said)
                ScriptFailure.TooLong -> PluginException(Kind.TimedOut, "Too much computing")
                ScriptFailure.OutOfMemory -> PluginException(Kind.OutOfMemory, said)
                ScriptFailure.AnswerTooLarge -> tooLarge()
                ScriptFailure.Threw, null -> PluginException(Kind.Failed, said)
            }
        }

        private fun tooLarge() = PluginException(Kind.BadAnswer, "The answer is too large")

        private fun request(loaded: Loaded, message: ScriptMessage) {
            if (message.name != "http" || loaded.requests.size >= MAX_REQUESTS) return
            val number = message.id
            val bytes = 2L * message.text.length
            // Refused and not kept waiting, since the waiting ones are what piles up.
            val text = message.text.takeIf { requestTexts.tryTake(bytes) }
            fun reply(reply: PluginNetwork.Reply) =
                sendQuietly(ScriptMessage(ScriptMessage.Kind.Reply, loaded.number, number, reply.head, reply.body))
            // Started only once it's in the list, for it to be there when it ends.
            val job = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                if (text == null) reply(network.refusal("Too many large requests at once"))
                else network.answer(loaded.script.id, text, ::reply)
            }
            loaded.requests[number] = job
            job.invokeOnCompletion {
                loaded.requests.remove(number, job)
                if (text != null) requestTexts.give(bytes)
            }
            if (loaded.ended != null) job.cancel() else job.start()
        }

        /** The process is gone, or isn't needed any more. */
        fun end() {
            if (!ended.compareAndSet(false, true)) return
            for (loaded in loads.values) forget(loaded, PluginException(Kind.Crashed, "The plugins' process ended"))
            link?.close()
        }
    }

    private companion object {
        const val MAX_LOADED = 4

        /** As many as a plugin's engine lets through itself (ScriptLimits). */
        const val MAX_REQUESTS = 64
        const val REQUEST_TEXT_BYTES = 4L shl 20
        const val LOAD_TIMEOUT_MS = 20_000L

        /** In characters, and also what the other side keeps to, unless it isn't what it was. */
        val MAX_ANSWER = ScriptLimits().answerChars
        const val MAX_FACTS = 200_000
    }
}
