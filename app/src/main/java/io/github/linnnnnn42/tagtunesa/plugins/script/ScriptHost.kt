package io.github.linnnnnn42.tagtunesa.plugins.script

import io.github.linnnnnn42.tagtunesa.plugins.script.ScriptMessage.Kind
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The plugins' process's side: runs the plugins the app sends, each in an engine and a thread of its
 * own, so that one can't hold up or look into another through the script. [assets] gives the files
 * the environment is made of (assets/plugins). [stuck] is called when an engine doesn't stop at its
 * time limit, which only the end of the process helps against.
 */
class ScriptHost(
    private val engines: ScriptEngine.Factory,
    private val assets: (String) -> String?,
    private val limits: ScriptLimits = ScriptLimits(),
    private val stuck: () -> Unit = {},
    private val send: (ScriptMessage) -> Unit,
) : AutoCloseable {
    private val runners = ConcurrentHashMap<String, ScriptRunner>()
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
        val plugin = message.plugin
        when (message.kind) {
            Kind.Load -> {
                runners.remove(plugin)?.close()
                val runner = ScriptRunner(plugin, engines, assets, limits, send) { gone ->
                    if (runners.remove(plugin, gone)) send(ScriptMessage(Kind.Gone, plugin))
                }
                runners[plugin] = runner
                runner.load(message.id, environment = message.name, source = message.text)
            }

            Kind.Call -> runners[plugin]?.call(message.id, message.name, message.text)
                ?: send(ScriptMessage(Kind.Failed, plugin, message.id, ScriptFailure.NotLoaded.name))

            Kind.Cancel -> runners[plugin]?.cancel(message.id)
            Kind.Reply -> runners[plugin]?.reply(message.id, message.name, message.text)
            Kind.Unload -> runners.remove(plugin)?.close()
            else -> Unit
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
    }
}
