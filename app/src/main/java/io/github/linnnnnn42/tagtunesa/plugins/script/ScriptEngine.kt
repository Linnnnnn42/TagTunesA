package io.github.linnnnnn42.tagtunesa.plugins.script

/**
 * A JavaScript engine with one global scope, as little of it as the plugins need, so that another
 * engine could take its place. It knows nothing of promises that wait for something outside: the
 * script asks for things through [ScriptBridge] and is told of the answer by another [call], and
 * every run or call ends as soon as the script has nothing left to do by itself.
 *
 * All but [interrupt] is called from one thread.
 */
interface ScriptEngine : AutoCloseable {
    /** Runs [source] in the global scope. What it throws comes as a [ScriptException]. */
    fun run(name: String, source: String, timeoutMs: Long)

    /**
     * Calls the global function [function] and then everything it left to be done (the reactions of
     * settled promises). What goes wrong inside, such as a rejection nobody handles, goes to
     * [ScriptBridge.stray] and stops nothing; only [ScriptException.Kind.Interrupted] is thrown.
     */
    fun call(function: String, arguments: List<String>, timeoutMs: Long)

    /** Ends what is running now, from any thread. The engine is only good for closing afterwards. */
    fun interrupt()

    fun interface Factory {
        fun create(limits: ScriptLimits, bridge: ScriptBridge): ScriptEngine
    }
}

/** What a script can reach outside its engine: the global function `__host(name, ...strings)`. */
interface ScriptBridge {
    fun host(name: String, arguments: List<String>): String?

    /** An error that belongs to no call. */
    fun stray(message: String)
}

class ScriptException(val kind: Kind, message: String?) : Exception(message) {
    enum class Kind { Failed, Interrupted }
}

/** What one plugin may use. A second is long for a script that only takes answers apart. */
data class ScriptLimits(
    val memoryBytes: Long = 64L shl 20,
    val stackBytes: Long = 1L shl 20,

    /** Reading the plugin and running its outermost code. */
    val loadMs: Long = 10_000,

    /** Computing during one call; waiting for the network doesn't count. */
    val computeMs: Long = 10_000,

    /** The length of an answer, as JSON. */
    val answerChars: Int = 2 shl 20,

    /** The length of a request with its body, as JSON. */
    val requestChars: Int = 1 shl 20,

    /** The length of a value the plugin has the app keep. */
    val storedChars: Int = 1 shl 20,

    /** Requests under way or waiting, and timers set. */
    val requests: Int = 64,
    val timers: Int = 1_000,
)
