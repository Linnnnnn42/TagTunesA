package io.github.linnnnnn42.tagtunesa.plugins.script

import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.QuickJsException
import com.dokar.quickjs.QuickJsInterruptedException
import com.dokar.quickjs.binding.function
import com.dokar.quickjs.evaluate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * [ScriptEngine] on QuickJS, through quickjs-kt. Only its plain evaluation and functions that answer
 * at once are used, so an evaluation never waits, and blocking the engine's thread for it is fine.
 */
class QuickJsEngine(limits: ScriptLimits, private val bridge: ScriptBridge) : ScriptEngine {
    private val quickJs = QuickJs.create(Dispatchers.Unconfined)
    private var arguments: List<String> = emptyList()

    init {
        quickJs.memoryLimit = limits.memoryBytes
        quickJs.maxStackSize = limits.stackBytes
        quickJs.function("__host") { args ->
            bridge.host(args.firstOrNull().toString(), args.drop(1).map { it?.toString().orEmpty() })
        }
        quickJs.function("__arguments") { arguments }
    }

    override fun run(name: String, source: String, timeoutMs: Long) = evaluate(source, name, timeoutMs)

    override fun call(function: String, arguments: List<String>, timeoutMs: Long) {
        this.arguments = arguments
        var code = "$function(...__arguments());"
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        // An error nobody handles ends an evaluation before the jobs it left: go on with those.
        repeat(MAX_STRAYS) {
            val left = (deadline - System.nanoTime()) / 1_000_000
            if (left <= 0) throw ScriptException(ScriptException.Kind.Interrupted, null)
            try {
                evaluate(code, "call", left)
                return
            } catch (e: ScriptException) {
                if (e.kind == ScriptException.Kind.Interrupted) throw e
                bridge.stray(e.message.orEmpty())
            }
            code = ""
        }
    }

    private fun evaluate(source: String, name: String, timeoutMs: Long) {
        quickJs.evaluationTimeoutMillis = timeoutMs
        try {
            runBlocking { quickJs.evaluate<Any?>("$source\n;undefined", name) }
        } catch (e: QuickJsInterruptedException) {
            throw ScriptException(ScriptException.Kind.Interrupted, e.message)
        } catch (e: QuickJsException) {
            // With no memory left for an error, QuickJS throws null (as fail() in plugin.js knows too).
            val message = if (e.message == "null") "out of memory" else e.message
            throw ScriptException(ScriptException.Kind.Failed, message)
        }
    }

    override fun interrupt() {
        // Closed in the meantime: nothing is running.
        try {
            quickJs.interruptEvaluation()
        } catch (_: QuickJsException) {
        }
    }

    override fun close() = quickJs.close()

    private companion object {
        const val MAX_STRAYS = 20
    }
}
