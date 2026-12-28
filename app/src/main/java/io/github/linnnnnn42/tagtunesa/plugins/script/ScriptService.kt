package io.github.linnnnnn42.tagtunesa.plugins.script

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.Process
import android.os.RemoteException
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * The process plugins run in, an isolated one (AndroidManifest.xml): Android gives it a user id of
 * its own without any permission, so that whatever a plugin does in there, even through a hole in
 * the JavaScript engine, it can neither reach the network nor the app's files, database or keys. All
 * it has is the line to the app.
 *
 * It lives as long as the app is bound to it (ScriptProcess), and ends itself if a plugin can't be
 * stopped or the app is gone.
 */
class ScriptService : Service() {
    private var host: ScriptHost? = null

    private val link = object : IScriptLink.Stub() {
        private val parts = MessageParts(ScriptMessage.MAX_TO_PLUGINS) { host?.receive(it) }

        override fun connect(app: IScriptLink) {
            val out = MessageSender(app, ScriptMessage.MAX_FROM_PLUGINS)
            host?.close()
            host = ScriptHost(
                engines = ::QuickJsEngine,
                assets = ::readAsset,
                stuck = ::endProcess,
                send = {
                    try {
                        out.send(it)
                    } catch (e: MessageTooLongException) {
                        throw e
                    } catch (_: IOException) {
                        // Without the app there is nobody to work for.
                        endProcess()
                    }
                },
            )
        }

        override fun send(part: ByteArray, last: Boolean) = parts.add(part, last)
    }

    override fun onBind(intent: Intent): IBinder = link

    override fun onDestroy() {
        host?.close()
        super.onDestroy()
        // Android would keep the empty process around, with what the engines left.
        endProcess()
    }

    private fun readAsset(name: String): String? = try {
        assets.open("plugins/$name").use { it.readBytes().decodeToString() }
    } catch (_: IOException) {
        null
    }

    private fun endProcess() = Process.killProcess(Process.myPid())
}

/** The other side wouldn't take a message this long. Nothing of it was sent, and the line is fine. */
class MessageTooLongException : IOException("The message is too long")

/**
 * Sends messages to the other side in parts, as binder takes about 1 MB at a time for a whole
 * process. One message at a time, from any thread.
 */
class MessageSender(private val to: IScriptLink, private val maxBytes: Int) {
    @Synchronized
    fun send(message: ScriptMessage) {
        if (message.size() > maxBytes) throw MessageTooLongException()
        try {
            message.encode(PART_BYTES, to::send)
        } catch (e: RemoteException) {
            throw IOException(e)
        } catch (e: RuntimeException) {
            // What the other side threw comes as one of a few of these.
            throw IOException(e)
        }
    }

    private companion object {
        const val PART_BYTES = 128 * 1024
    }
}

/** Puts the parts of messages together again. What isn't a message is an error for the sender. */
class MessageParts(private val maxBytes: Int, private val receive: (ScriptMessage) -> Unit) {
    private class Bytes : ByteArrayOutputStream() {
        // Without a copy of all of it
        fun message() = ScriptMessage.decode(buf, count)
    }

    private var bytes = Bytes()

    @Synchronized
    fun add(part: ByteArray, last: Boolean) {
        if (bytes.size() + part.size > maxBytes) {
            bytes = Bytes()
            throw IllegalStateException("The message is too long")
        }
        bytes.write(part)
        if (last) receive(message())
    }

    private fun message(): ScriptMessage {
        val all = bytes
        bytes = Bytes()
        return try {
            all.message()
        } catch (e: IOException) {
            throw IllegalStateException(e)
        }
    }
}
