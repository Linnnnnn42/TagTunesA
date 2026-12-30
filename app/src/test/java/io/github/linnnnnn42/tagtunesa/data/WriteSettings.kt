package io.github.linnnnnn42.tagtunesa.data

import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.robolectric.Shadows.shadowOf

private const val LIMIT_SECONDS = 20

/**
 * Has a test on the main thread write to the settings, instead of `runBlocking`. Writes come one after another, each
 * by the dispatcher that asked for it: one the app asked for on the main thread, in a view model, say, needs the main
 * looper, and those after it wait for that. `runBlocking` stops the looper, so both would wait for ever.
 *
 * The settings are one file for all tests of a sandbox, and the looper forgets what it was to do when a test ends. So a
 * test whose code writes at its end has to call this last, or every later write to the settings fails here.
 */
fun <T> writeSettings(write: suspend () -> T): T {
    val written = CoroutineScope(Dispatchers.IO).async { write() }
    val end = System.nanoTime() + LIMIT_SECONDS * 1_000_000_000L
    while (!written.isCompleted) {
        if (System.nanoTime() > end) {
            written.cancel()
            error("The settings weren't written in $LIMIT_SECONDS s: did an earlier test end with a write from the main thread under way?")
        }
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(2)
    }
    return runBlocking { written.await() }
}
