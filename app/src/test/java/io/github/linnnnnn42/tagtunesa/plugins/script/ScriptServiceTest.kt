package io.github.linnnnnn42.tagtunesa.plugins.script

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.test.core.app.ApplicationProvider
import io.github.linnnnnn42.tagtunesa.plugins.MusicPlugin
import io.github.linnnnnn42.tagtunesa.plugins.PlatformSong
import io.github.linnnnnn42.tagtunesa.plugins.PlatformType
import io.github.linnnnnn42.tagtunesa.plugins.PluginEnvironment
import io.github.linnnnnn42.tagtunesa.plugins.PluginNetwork
import io.github.linnnnnn42.tagtunesa.plugins.PluginScript
import io.github.linnnnnn42.tagtunesa.plugins.PluginStore
import io.github.linnnnnn42.tagtunesa.plugins.ScriptPluginEngine
import io.github.linnnnnn42.tagtunesa.plugins.ScriptProcess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The line between the app and the plugins' process, as far as it goes without a second process. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ScriptServiceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val message = ScriptMessage(ScriptMessage.Kind.Call, "plugin", -7, "search", "[\"你好 😀\\u0000\"]")

    @Test
    fun messagesComeOutAsTheyWentIn() {
        assertEquals(message, ScriptMessage.decode(message.encode()))
        val empty = ScriptMessage(ScriptMessage.Kind.Log, "")
        assertEquals(empty, ScriptMessage.decode(empty.encode()))
    }

    @Test
    fun whatIsNoMessageIsRefused() {
        val bytes = message.encode()
        for (broken in listOf(ByteArray(0), byteArrayOf(99, 0, 0, 0, 0), bytes.copyOf(bytes.size - 3), bytes.copyOf(7))) {
            assertThrows(IOException::class.java) { ScriptMessage.decode(broken) }
        }
        // A length that isn't there must not be believed.
        val long = bytes.copyOf().also { it[5] = 0x7f }
        assertThrows(IOException::class.java) { ScriptMessage.decode(long) }
    }

    /** A link in this process, which counts the parts. */
    private class LocalLink(private val parts: MessageParts) : IScriptLink {
        val sizes = mutableListOf<Int>()
        override fun connect(app: IScriptLink) = Unit
        override fun send(part: ByteArray, last: Boolean) {
            sizes += part.size
            parts.add(part, last)
        }

        override fun asBinder(): IBinder? = null
    }

    @Test
    fun longMessagesGoInParts() {
        val received = mutableListOf<ScriptMessage>()
        val link = LocalLink(MessageParts { received += it })
        val long = message.copy(text = "长".repeat(500_000))
        MessageSender(link).run {
            send(long)
            send(message)
        }
        assertEquals(listOf(long, message), received)
        // Well below what binder takes
        assertEquals(128 * 1024, link.sizes.max())
        assertThrows(IOException::class.java) {
            MessageSender(link).send(message.copy(text = "x".repeat(ScriptMessage.MAX_BYTES)))
        }
    }

    @Test
    fun aSenderWhoseMessageNeverEndsIsStopped() {
        val parts = MessageParts { }
        val part = ByteArray(1 shl 20)
        repeat(ScriptMessage.MAX_BYTES / part.size) { parts.add(part, last = false) }
        assertThrows(IllegalStateException::class.java) { parts.add(part, last = false) }
    }

    /** The whole way: binding to the service, its assets, a plugin in it and the answer. */
    @Test
    fun aPluginRunsInTheService() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val service = Robolectric.buildService(ScriptService::class.java).create().get()
        val name = ComponentName(app, ScriptService::class.java)
        shadowOf(app as Application).setComponentNameAndServiceForBindService(name, service.onBind(Intent()))
        val scope = CoroutineScope(Dispatchers.Default)
        val engine = ScriptPluginEngine(
            scope,
            ScriptProcess(app),
            PluginNetwork("test"),
            PluginStore(folder.root) { it() },
            environment = { PluginEnvironment("1", "en") },
        )
        val source = "module.exports = { platform: 'Service', search: async (q) => ({ data: [{ id: 1, title: q.repeat(1000) }] }) };"
        val found = scope.async {
            val plugin = MusicPlugin.load(engine, PluginScript("a", source))
            plugin.info.platform to (plugin.search("ab", PlatformType.Song).items.single() as PlatformSong).title
        }
        // The service's connection is told of on the main thread, which is this one.
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        while (!found.isCompleted && System.nanoTime() < end) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        assertEquals("Service" to "ab".repeat(250), found.getCompleted())
        assertArrayEquals(arrayOf(name), shadowOf(app).boundServiceConnections.map { name }.toTypedArray())
        engine.close()
    }
}
