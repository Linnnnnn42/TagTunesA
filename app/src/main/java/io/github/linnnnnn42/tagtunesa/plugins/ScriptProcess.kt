package io.github.linnnnnn42.tagtunesa.plugins

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.RemoteException
import io.github.linnnnnn42.tagtunesa.plugins.script.IScriptLink
import io.github.linnnnnn42.tagtunesa.plugins.script.MessageParts
import io.github.linnnnnn42.tagtunesa.plugins.script.MessageSender
import io.github.linnnnnn42.tagtunesa.plugins.script.ScriptMessage
import io.github.linnnnnn42.tagtunesa.plugins.script.ScriptService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import java.io.IOException

/** Starts the plugins' process by binding to its service, [ScriptService]. */
class ScriptProcess(private val context: Context) : ScriptConnector {
    override suspend fun connect(receive: (ScriptMessage) -> Unit, lost: () -> Unit): ScriptLink {
        val service = CompletableDeferred<IBinder>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                service.complete(binder)
            }

            override fun onServiceDisconnected(name: ComponentName) = gone()
            override fun onBindingDied(name: ComponentName) = gone()
            override fun onNullBinding(name: ComponentName) = gone()

            private fun gone() {
                service.completeExceptionally(IOException("The plugins' process ended at its start"))
                lost()
            }
        }

        fun unbind() {
            try {
                context.unbindService(connection)
            } catch (_: IllegalArgumentException) {
                // Unbound already
            }
        }
        try {
            // Called back on the main thread, which must not be the one to wait for it.
            if (!context.bindService(Intent(context, ScriptService::class.java), connection, Context.BIND_AUTO_CREATE)) {
                throw IOException("The plugins' process can't be started")
            }
            val binder = withTimeout(START_TIMEOUT_MS) { service.await() }
            // Told at once, where onServiceDisconnected waits for the main thread.
            binder.linkToDeath(lost, 0)
            val process = IScriptLink.Stub.asInterface(binder)
            val parts = MessageParts(receive)
            process.connect(object : IScriptLink.Stub() {
                override fun connect(app: IScriptLink) = Unit
                override fun send(part: ByteArray, last: Boolean) = parts.add(part, last)
            })
            val sender = MessageSender(process)
            return object : ScriptLink {
                override fun send(message: ScriptMessage) = sender.send(message)
                override fun close() = unbind()
            }
        } catch (e: TimeoutCancellationException) {
            unbind()
            throw IOException("The plugins' process didn't start in time", e)
        } catch (e: RemoteException) {
            unbind()
            throw IOException(e)
        } catch (e: Throwable) {
            unbind()
            throw e
        }
    }

    private companion object {
        const val START_TIMEOUT_MS = 10_000L
    }
}
