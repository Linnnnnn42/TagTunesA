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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The line between the app and the plugins' process, as far as it goes without a second process. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ScriptServiceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val message = ScriptMessage(ScriptMessage.Kind.Call, 12, -7, "search", "[\"你好 😀\\u0000\"]")

    private fun ScriptMessage.encoded(partBytes: Int = 1000): ByteArray {
        val all = ByteArrayOutputStream()
        var ended = false
        encode(partBytes) { part, last ->
            assertTrue(!ended && part.size <= partBytes)
            all.write(part)
            ended = last
        }
        assertTrue(ended)
        return all.toByteArray()
    }

    @Test
    fun messagesComeOutAsTheyWentIn() {
        for (text in listOf("", "a", "é", "长", "😀", "a\u0000\u007f\u0080\u07ff\u0800\uffff😀".repeat(9))) {
            // Parts of all sizes, so that they end anywhere, within characters and lengths too
            for (partBytes in 13..40) {
                val message = message.copy(name = text, text = "$text!")
                val bytes = message.encoded(partBytes)
                assertEquals(message, ScriptMessage.decode(bytes))
                assertEquals(message.size(), bytes.size.toLong())
            }
        }
    }

    @Test
    fun halfACharacterDoesNotPutTheRestOutOfPlace() {
        for (broken in listOf("\ud83d", "\ude00", "\ud83d\ud83d\ude00", "\ud83dx")) {
            val read = ScriptMessage.decode(message.copy(name = broken, text = "after").encoded(20))
            assertEquals(String(broken.toByteArray()), read.name)
            assertEquals("after", read.text)
        }
    }

    @Test
    fun whatIsNoMessageIsRefused() {
        val bytes = message.encoded()
        for (broken in listOf(ByteArray(0), byteArrayOf(99, 0, 0, 0, 0), bytes.copyOf(bytes.size - 3), bytes.copyOf(7))) {
            assertThrows(IOException::class.java) { ScriptMessage.decode(broken) }
        }
        // A length that isn't there must not be believed.
        val long = bytes.copyOf().also { it[9] = 0x7f }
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
        val link = LocalLink(MessageParts(MAX) { received += it })
        val long = message.copy(text = "长".repeat(500_000))
        MessageSender(link, MAX).run {
            send(long)
            send(message)
        }
        assertEquals(listOf(long, message), received)
        // Well below what binder takes
        assertEquals(128 * 1024, link.sizes.max())
        // Nothing of one that's too long is sent, so that the line goes on.
        link.sizes.clear()
        assertThrows(MessageTooLongException::class.java) {
            MessageSender(link, MAX).send(message.copy(text = "x".repeat(MAX)))
        }
        assertTrue(link.sizes.isEmpty())
    }

    @Test
    fun aSenderWhoseMessageNeverEndsIsStopped() {
        val parts = MessageParts(MAX) { }
        val part = ByteArray(1 shl 20)
        repeat(MAX / part.size) { parts.add(part, last = false) }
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

    private companion object {
        const val MAX = 4 shl 20
    }
}
