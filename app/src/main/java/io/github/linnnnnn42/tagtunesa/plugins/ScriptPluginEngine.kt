package io.github.linnnnnn42.tagtunesa.plugins

import io.github.linnnnnn42.tagtunesa.plugins.PluginException.Kind
import io.github.linnnnnn42.tagtunesa.plugins.script.ScriptFailure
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** The line to where plugins run. */
interface ScriptLink : AutoCloseable {
    /** Sends a message; an [IOException] if the other side is gone. May block for a moment. */
    fun send(message: ScriptMessage)
}

fun interface ScriptConnector {
    /**
     * Starts the other side. [receive] gets its messages in order and [lost] is called once it is
     * gone, both from any thread. Throws an [IOException] if it can't be started.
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
 * What comes from the process is taken as coming from a stranger: only messages about a call or a
 * plugin the app itself started mean anything.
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
    private val numbers = AtomicInteger()

    @Volatile
    private var session: Session? = null

    // Guarded by this
    private var busy = 0
    private var idle: Job? = null

    override suspend fun load(script: PluginScript): String = use(LOAD_TIMEOUT_MS) { it.loaded(script) }

    override suspend fun call(
        script: PluginScript,
        method: PluginMethod,
        arguments: String,
        timeoutMs: Long,
    ): String = use(timeoutMs) { session ->
        session.loaded(script)
        session.ask(ScriptMessage.Kind.Call, script.id, method.jsName, arguments)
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
        } catch (e: IOException) {
            throw PluginException(Kind.Crashed, e.message, e)
        }
        if (new.isEnded) new.link?.close()
        session = new
        new
    }

    /** The other side had ended before a message got there, so that it can go to a new one. */
    private class StaleSession(message: String) : Exception(message)

    private class Loaded(val script: PluginScript) {
        val facts = CompletableDeferred<String>()
        val calls = AtomicInteger()
        val requests = ConcurrentHashMap<Int, Job>()

        @Volatile
        var lastUsed = System.nanoTime()
    }

    private class Answer(val plugin: String) {
        val text = CompletableDeferred<String>()
    }

    /** One life of the process. */
    private inner class Session {
        @Volatile
        var link: ScriptLink? = null
        private val ended = AtomicBoolean()
        val isEnded get() = ended.get()

        private val answers = ConcurrentHashMap<Int, Answer>()
        private val plugins = ConcurrentHashMap<String, Loaded>()

        /** Loads [script] unless it is, and gives what it says about itself. */
        suspend fun loaded(script: PluginScript): String {
            val new = Loaded(script)
            val there = synchronized(plugins) {
                plugins[script.id]?.takeIf { it.script == script } ?: run {
                    forget(script.id)
                    plugins[script.id] = new
                    null
                }
            }
            if (there != null) {
                there.lastUsed = System.nanoTime()
                return there.facts.await()
            }
            spare(new).forEach(::unload)
            try {
                val environment = environment()
                val facts = ask(
                    ScriptMessage.Kind.Load,
                    script.id,
                    name = JSONObject()
                        .put("variables", JSONObject(script.variables))
                        .put("storage", JSONObject(store.stored(script.id)))
                        .put("os", "android")
                        .put("appVersion", environment.appVersion)
                        .put("lang", environment.language)
                        .toString(),
                    text = script.source,
                )
                new.facts.complete(facts)
                return facts
            } catch (e: Throwable) {
                plugins.remove(script.id, new)
                // Another call waiting for this load isn't cancelled with it: it tries for itself.
                new.facts.completeExceptionally(
                    if (e is CancellationException) StaleSession("The loading was cancelled") else e,
                )
                throw e
            }
        }

        /** The plugins to unload to make room for [new]: the ones idle for the longest. */
        private fun spare(new: Loaded): List<String> = plugins.entries
            .filter { it.value !== new && it.value.calls.get() == 0 && it.value.facts.isCompleted }
            .sortedBy { it.value.lastUsed }
            .take((plugins.size - MAX_LOADED).coerceAtLeast(0))
            .map { it.key }

        suspend fun ask(kind: ScriptMessage.Kind, plugin: String, name: String, text: String): String {
            val id = numbers.incrementAndGet()
            val answer = Answer(plugin)
            val loaded = plugins[plugin]
            loaded?.calls?.incrementAndGet()
            answers[id] = answer
            try {
                send(ScriptMessage(kind, plugin, id, name, text))
                // Ended just now, maybe before the answer was in the list.
                if (isEnded) answer.text.completeExceptionally(crashed())
                return answer.text.await()
            } catch (e: CancellationException) {
                scope.launch(Dispatchers.IO) { sendQuietly(ScriptMessage(ScriptMessage.Kind.Cancel, plugin, id)) }
                throw e
            } finally {
                answers.remove(id)
                loaded?.lastUsed = System.nanoTime()
                loaded?.calls?.decrementAndGet()
            }
        }

        fun unload(id: String) {
            forget(id)
            scope.launch(Dispatchers.IO) {
                // Loaded again in the meantime: that took the old one's place.
                if (!plugins.containsKey(id)) sendQuietly(ScriptMessage(ScriptMessage.Kind.Unload, id))
            }
        }

        private fun forget(plugin: String) {
            plugins.remove(plugin)?.requests?.values?.forEach { it.cancel() }
        }

        private fun send(message: ScriptMessage) {
            try {
                if (isEnded) throw IOException("The plugins' process ended")
                (link ?: throw IOException("Not connected")).send(message)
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
            val plugin = message.plugin
            when (message.kind) {
                ScriptMessage.Kind.Done -> answerTo(message)?.complete(message.text)
                ScriptMessage.Kind.Failed -> failure(message).let {
                    if (it is StaleSession) forget(plugin)
                    answerTo(message)?.completeExceptionally(it)
                }

                ScriptMessage.Kind.Gone -> forget(plugin)
                ScriptMessage.Kind.Request -> request(message)
                ScriptMessage.Kind.Abort -> plugins[plugin]?.requests?.remove(message.id)?.cancel()
                ScriptMessage.Kind.Store -> if (plugins.containsKey(plugin)) {
                    store.store(plugin, message.name, message.text.takeIf { message.id != 0 })
                }

                ScriptMessage.Kind.Log -> if (plugins.containsKey(plugin)) log(plugin, message.name, message.text)
                else -> Unit
            }
        }

        private fun answerTo(message: ScriptMessage): CompletableDeferred<String>? =
            answers[message.id]?.takeIf { it.plugin == message.plugin }?.text

        private fun failure(message: ScriptMessage): Exception {
            val said = message.text.ifEmpty { null }
            return when (ScriptFailure.entries.find { it.name == message.name }) {
                // Without a word: the engine that was to answer had ended.
                ScriptFailure.NotLoaded ->
                    if (said == null) StaleSession("The plugin wasn't loaded") else PluginException(Kind.NotLoaded, said)

                ScriptFailure.NoSuchMethod -> PluginException(Kind.Unsupported, said)
                ScriptFailure.TooLong -> PluginException(Kind.TimedOut, said)
                ScriptFailure.OutOfMemory -> PluginException(Kind.OutOfMemory, said)
                ScriptFailure.AnswerTooLarge -> PluginException(Kind.BadAnswer, "The answer is too large")
                ScriptFailure.Threw, null -> PluginException(Kind.Failed, said)
            }
        }

        private fun request(message: ScriptMessage) {
            val plugin = plugins[message.plugin] ?: return
            if (message.name != "http" || plugin.requests.size >= MAX_REQUESTS) return
            // Started only once it's in the list, for it to be there when it ends.
            val job = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                val (outcome, text) = network.answer(message.plugin, message.text)
                sendQuietly(ScriptMessage(ScriptMessage.Kind.Reply, message.plugin, message.id, outcome, text))
            }
            plugin.requests[message.id] = job
            job.invokeOnCompletion { plugin.requests.remove(message.id, job) }
            job.start()
        }

        /** The process is gone, or isn't needed any more. */
        fun end() {
            if (!ended.compareAndSet(false, true)) return
            plugins.keys.toList().forEach(::forget)
            for (answer in answers.values) answer.text.completeExceptionally(crashed())
            link?.close()
        }

        private fun crashed() = PluginException(Kind.Crashed, "The plugins' process ended")
    }

    private companion object {
        const val MAX_LOADED = 4

        /** As many as a plugin's engine lets through itself (ScriptLimits). */
        const val MAX_REQUESTS = 64
        const val LOAD_TIMEOUT_MS = 20_000L
    }
}
