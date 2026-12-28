package io.github.linnnnnn42.tagtunesa.plugins.script

import io.github.linnnnnn42.tagtunesa.plugins.script.ScriptMessage.Kind
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The plugins' process's side: runs the plugins the app sends, each in an engine and a thread of its
 * own, so that one can't hold up or look into another through the script. [assets] gives the files
 * the environment is made of (assets/plugins). [stuck] is called when an engine doesn't stop at its
 * time limit, which only the end of the process helps against. [send] may throw a
 * [MessageTooLongException], which is an error of what the message was about and no more.
 */
class ScriptHost(
    private val engines: ScriptEngine.Factory,
    private val assets: (String) -> String?,
    private val limits: ScriptLimits = ScriptLimits(),
    private val stuck: () -> Unit = {},
    private val send: (ScriptMessage) -> Unit,
) : AutoCloseable {
    /** By the number of their load. */
    private val runners = ConcurrentHashMap<Int, ScriptRunner>()
    private val watchdog = Executors.newSingleThreadScheduledExecutor { run ->
        Thread(run, "plugin-watchdog").apply { isDaemon = true }
    }

    init {
        watchdog.scheduleWithFixedDelay(
            { if (runners.values.any { it.isStuck(GRACE_MS) }) stuck() },
            1, 1, TimeUnit.SECONDS,
        )
    }

    /** Takes a message from the app; returns at once. Called in the order they were sent. */
    fun receive(message: ScriptMessage) {
        val load = message.load
        when (message.kind) {
            Kind.Load -> {
                val runner = ScriptRunner(
                    load, engines, assets, limits, ::say,
                    gone = { if (runners.remove(load, it)) say(ScriptMessage(Kind.Gone, load)) },
                )
                runners.put(load, runner)?.close()
                runner.load(message.id, environment = message.name, source = message.text)
            }

            Kind.Call -> runners[load]?.call(message.id, message.name, message.text)
                ?: say(ScriptMessage(Kind.Failed, load, message.id, ScriptFailure.NotLoaded.name))

            Kind.Cancel -> runners[load]?.cancel(message.id)
            Kind.Reply -> runners[load]?.reply(message.id, message.name, message.text)
            Kind.Unload -> runners.remove(load)?.close()
            else -> Unit
        }
    }

    private fun say(message: ScriptMessage) {
        try {
            send(message)
        } catch (_: MessageTooLongException) {
            // The limits are such that it doesn't come to this, but it mustn't end all plugins if it does.
            when (message.kind) {
                Kind.Done -> send(ScriptMessage(Kind.Failed, message.load, message.id, ScriptFailure.AnswerTooLarge.name))
                Kind.Request -> runners[message.load]?.reply(message.id, REFUSED, "")
                else -> Unit
            }
        }
    }

    override fun close() {
        watchdog.shutdownNow()
        runners.values.toList().forEach { it.close() }
        runners.clear()
    }

    private companion object {
        /** How long after its limit an engine may still take to stop. */
        const val GRACE_MS = 3_000L

        /** As PluginNetwork says it. */
        const val REFUSED = """{"code":"ERR_BAD_OPTION","message":"The request is too large"}"""
    }
}
