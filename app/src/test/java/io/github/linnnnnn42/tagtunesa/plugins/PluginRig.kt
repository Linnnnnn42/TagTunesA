package io.github.linnnnnn42.tagtunesa.plugins

import android.os.IBinder
import io.github.linnnnnn42.tagtunesa.plugins.script.IScriptLink
import io.github.linnnnnn42.tagtunesa.plugins.script.MessageParts
import io.github.linnnnnn42.tagtunesa.plugins.script.MessageSender
import io.github.linnnnnn42.tagtunesa.plugins.script.QuickJsEngine
import io.github.linnnnnn42.tagtunesa.plugins.script.ScriptHost
import io.github.linnnnnn42.tagtunesa.plugins.script.ScriptLimits
import io.github.linnnnnn42.tagtunesa.plugins.script.ScriptMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.fail
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The plugins' engine as the app has it, with the real QuickJS (its build for the computer), but
 * with both sides in this process. Messages go in parts and have their limits, as between processes.
 *
 * Tests go through [engine] and [MusicPlugin] only, so that they hold for another engine too.
 */
class PluginRig(
    limits: ScriptLimits = ScriptLimits(),
    isAllowed: (InetAddress) -> Boolean = { it.isLoopbackAddress || isPublicAddress(it) },
    lookup: (String) -> List<InetAddress> = { InetAddress.getAllByName(it).toList() },
    httpsOnly: () -> Boolean = { false },
    idleMs: Long = 60_000,
    assets: (String) -> String? = ::asset,
) : AutoCloseable {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val directory: File = Files.createTempDirectory("plugins").toFile()
    val store = PluginStore(directory) { it() }
    val network = PluginNetwork("TagTunes/test", store::contacted, httpsOnly, isAllowed, lookup = lookup)
    val log = CopyOnWriteArrayList<String>()

    /** How often the plugins' side was started. */
    @Volatile
    var starts = 0
        private set

    /** Whether an engine didn't stop when it had to. */
    val stuck = AtomicBoolean()

    /** Ends the plugins' side as if its process had died. */
    @Volatile
    var kill: () -> Unit = {}
        private set

    /** Gives the app a message as if it came from the plugins' side. */
    @Volatile
    var receive: (ScriptMessage) -> Unit = {}
        private set

    @Volatile
    var isRunning = false
        private set

    private class LocalLink(private val parts: MessageParts) : IScriptLink {
        override fun connect(app: IScriptLink) = Unit
        override fun send(part: ByteArray, last: Boolean) = parts.add(part, last)
        override fun asBinder(): IBinder? = null
    }

    private fun line(maxBytes: Int, receive: (ScriptMessage) -> Unit) =
        MessageSender(LocalLink(MessageParts(maxBytes, receive)), maxBytes)

    private val connector = ScriptConnector { receive, lost ->
        starts++
        this.receive = receive
        val host = ScriptHost(
            engines = ::QuickJsEngine,
            assets = assets,
            limits = limits,
            stuck = { stuck.set(true) },
            send = line(ScriptMessage.MAX_FROM_PLUGINS, receive)::send,
        )
        val toPlugins = line(ScriptMessage.MAX_TO_PLUGINS, host::receive)
        isRunning = true
        fun stop() {
            isRunning = false
            host.close()
        }
        kill = {
            stop()
            lost()
        }
        object : ScriptLink {
            override fun send(message: ScriptMessage) {
                if (!isRunning) throw IOException("Dead")
                toPlugins.send(message)
            }

            override fun close() = stop()
        }
    }

    val engine: PluginEngine = ScriptPluginEngine(
        scope, connector, network, store,
        environment = { PluginEnvironment("1.2.3", "zh-CN") },
        idleMs = idleMs,
        log = { _, level, text -> log += "$level: $text" },
    )

    fun plugin(source: String, id: String = "test", variables: Map<String, String> = emptyMap()): MusicPlugin =
        runBlocking { MusicPlugin.load(engine, PluginScript(id, source, variables)) }

    /** What an expression (or an async function's body) gives inside a plugin, as text. */
    fun evaluate(body: String): String = runBlocking {
        val song = plugin(
            """
            module.exports = {
                platform: 'Evaluate',
                importMusicItem: async () => {
                    const value = await (async () => { $body })();
                    return { id: '1', title: typeof value === 'string' ? value : JSON.stringify(value) };
                },
            };
            """.trimIndent(),
            id = "evaluate-${body.hashCode()}",
        ).importSong("")
        song?.title.orEmpty()
    }

    override fun close() {
        engine.close()
        scope.cancel()
        directory.deleteRecursively()
    }

    companion object {
        /** The files the app's assets have. */
        fun asset(name: String): String? =
            File("src/main/assets/plugins/$name").takeIf { it.isFile }?.readText()
    }
}

/**
 * The error that [block] has to end with. It holds its thread until then: beside other things call it on
 * `Dispatchers.IO`, as what plugins do needs the few threads of `Dispatchers.Default` (one for each core).
 */
internal fun failure(block: suspend () -> Any?): PluginException {
    try {
        val answer = runBlocking { block() }
        fail("It answered $answer")
    } catch (e: PluginException) {
        return e
    }
    throw AssertionError()
}
