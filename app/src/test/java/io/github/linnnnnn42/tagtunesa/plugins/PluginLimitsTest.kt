package io.github.linnnnnn42.tagtunesa.plugins

import io.github.linnnnnn42.tagtunesa.plugins.PluginException.Kind
import io.github.linnnnnn42.tagtunesa.plugins.script.ScriptMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.io.InterruptedIOException
import java.net.InetAddress
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** What a plugin that means harm, or has bad luck, can do to the app and to other plugins: nothing. */
class PluginLimitsTest {
    private val rig = PluginRig()
    private val server = MockWebServer()
    private val base get() = "http://127.0.0.1:${server.port}"
    private val atOnce = AtomicInteger()
    private val mostAtOnce = AtomicInteger()

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                // Of these bytes every one becomes many on its way as JSON or as text.
                "/nul" -> MockResponse.Builder().body(Buffer().write(ByteArray(LARGE))).build()
                "/broken" -> MockResponse.Builder().chunkedBody(Buffer().write(ByteArray(LARGE) { -1 }), 1 shl 16).build()
                "/slow" -> MockResponse.Builder().body("late").headersDelay(3, TimeUnit.SECONDS).build()
                else -> {
                    mostAtOnce.accumulateAndGet(atOnce.incrementAndGet(), ::maxOf)
                    Thread.sleep(20)
                    atOnce.decrementAndGet()
                    MockResponse(body = "${request.bodySize}")
                }
            }
        }
        server.start(InetAddress.getByName("127.0.0.1"), 0)
    }

    @After
    fun close() {
        rig.close()
        server.close()
    }

    private fun request(path: String) = JSONObject().put("url", base + path).put("method", "GET").toString()

    // --- Answers

    @Test
    fun aPluginCannotHandInWhatIsNoJson() = runBlocking {
        // It replaces what makes the JSON, but that was taken before.
        val plugin = rig.plugin(
            """
            JSON.stringify = () => "['" + '"' + "'," + '['.repeat(100000);
            JSON.parse = () => { throw new Error('replaced'); };
            module.exports = { platform: 'Odd', search: async () => [{ id: 1, title: 'As it is' }] };
            """.trimIndent(),
        )
        assertEquals("As it is", (plugin.search("", PlatformType.Song).items.single() as PlatformSong).title)
    }

    @Test
    fun aSmallAnswerCannotBecomeALargeTree() {
        val plugin = rig.plugin(
            "module.exports = { platform: 'Many', search: async (n) => ({ data: Array.from({ length: Number(n) }, () => ({})) }) };",
        )
        assertTrue(runBlocking { plugin.search("200000", PlatformType.Song) }.items.isEmpty())
        assertEquals(Kind.BadAnswer, failure { plugin.search("260000", PlatformType.Song) }.kind)
    }

    @Test
    fun answersAreReadOffTheCallersThread() = runBlocking {
        val caller = Thread.currentThread()
        val engine = object : PluginEngine {
            override suspend fun load(script: PluginScript) = "{\"platform\":\"P\"}"
                .also { assertNotSame(caller, Thread.currentThread()) }

            override suspend fun call(script: PluginScript, method: PluginMethod, arguments: String, timeoutMs: Long) = "[]"
                .also { assertNotSame(caller, Thread.currentThread()) }

            override fun unload(id: String) = Unit
            override fun close() = Unit
        }
        assertTrue(MusicPlugin.load(engine, PluginScript("a", "")).search("", PlatformType.Song).items.isEmpty())
    }

    @Test
    fun whatTheOtherSideMakesUpDoesNoHarm() = runBlocking {
        val plugin = rig.plugin("module.exports = { platform: 'Fine', search: async () => [{ id: 1, title: 'There' }] };")
        for (kind in ScriptMessage.Kind.entries - ScriptMessage.Kind.Gone) for (load in -1..3) for (id in -1..3) {
            rig.receive(ScriptMessage(kind, load, id, "http", "{"))
        }
        assertEquals(1, plugin.search("", PlatformType.Song).items.size)

        // An answer longer than the other side would let through
        val call = async(Dispatchers.Default) {
            failure {
                rig.plugin("module.exports = { platform: 'Waits', search: () => new Promise(() => {}) };", id = "b")
                    .search("", PlatformType.Song)
            }
        }
        val long = "x".repeat((2 shl 20) + 1)
        withTimeout(10_000) {
            while (!call.isCompleted) {
                for (load in 1..20) for (id in 1..20) rig.receive(ScriptMessage(ScriptMessage.Kind.Done, load, id, text = long))
                delay(5)
            }
        }
        assertEquals(Kind.BadAnswer, call.await().kind)
        assertEquals(1, rig.starts)
    }

    // --- Unloading

    @Test
    fun callsEndWhenTheirPluginIsUnloadedOrReplaced() = runBlocking {
        val plugin = rig.plugin(
            "module.exports = { platform: 'Old', search: (q) => q ? new Promise(() => {}) : Promise.resolve([{ id: 1, title: 'There' }]) };",
        )
        suspend fun allEndBy(how: suspend () -> Unit) {
            // As many as there may be at once, so that nothing else goes on until they are over
            val calls = List(4) { async(Dispatchers.Default) { failure { plugin.search("wait", PlatformType.Song) } } }
            delay(200)
            withTimeout(5_000) {
                how()
                assertEquals(List(4) { Kind.Unloaded }, calls.awaitAll().map { it.kind })
            }
        }
        allEndBy { rig.engine.unload("test") }
        assertEquals(1, plugin.search("", PlatformType.Song).items.size)

        // With three only: the fourth is the one that brings the new plugin.
        val calls = List(3) { async(Dispatchers.Default) { failure { plugin.search("wait", PlatformType.Song) } } }
        delay(200)
        withTimeout(5_000) {
            val new = PluginScript("test", "module.exports = { platform: 'New' };")
            assertEquals("New", MusicPlugin.load(rig.engine, new).info.platform)
            assertEquals(List(3) { Kind.Unloaded }, calls.awaitAll().map { it.kind })
        }
        assertEquals(1, rig.starts)
    }

    @Test
    fun unloadingWhileLoadingLeavesNothingHanging() = runBlocking {
        val plugin = rig.plugin("module.exports = { platform: 'Again', search: async () => [{ id: 1, title: 'There' }] };")
        val unloading = launch(Dispatchers.Default) {
            while (true) {
                rig.engine.unload("test")
                delay(1)
            }
        }
        withTimeout(15_000) {
            List(4) {
                async(Dispatchers.Default) {
                    repeat(30) {
                        try {
                            assertEquals(1, plugin.search("", PlatformType.Song).items.size)
                        } catch (e: PluginException) {
                            assertEquals(Kind.Unloaded, e.kind)
                        }
                    }
                }
            }.awaitAll()
        }
        unloading.cancelAndJoin()
        assertEquals(1, plugin.search("", PlatformType.Song).items.size)
        assertEquals(1, rig.starts)
    }

    @Test
    fun aProcessThatDoesNotStartInTimeIsATimeout() {
        for ((thrown, kind) in listOf(InterruptedIOException("late") to Kind.TimedOut, IOException("no") to Kind.Crashed)) {
            val engine = ScriptPluginEngine(
                rig.scope, { _, _ -> throw thrown }, rig.network, rig.store, { PluginEnvironment("1", "en") },
            )
            assertEquals(kind, failure { engine.load(PluginScript("a", "")) }.kind)
        }
    }

    // --- Large messages

    @Test
    fun aPluginTooLargeToBeSentIsAnErrorOfItsOwn() {
        rig.evaluate("return '1'")
        assertEquals(Kind.NotLoaded, failure { rig.plugin("//" + "x".repeat(25 shl 20)) }.kind)
        assertEquals("1", rig.evaluate("return '1'"))
        assertEquals(1, rig.starts)
    }

    @Test
    fun aLargeAnswerOfOddBytesIsNothingSpecial() {
        assertEquals(
            "$LARGE 0 $LARGE 65533",
            rig.evaluate(
                """
                const axios = require('axios');
                const [a, b] = await Promise.all([axios.get('$base/nul'), axios.get('$base/broken')]);
                return [a.data.length, a.data.charCodeAt(9), b.data.length, b.data.charCodeAt(9)].join(' ');
                """.trimIndent(),
            ),
        )
        assertEquals(1, rig.starts)
        assertEquals(0L, rig.network.budget.used)
    }

    @Test
    fun aRequestHasASizeItCannotExceed() {
        assertEquals(
            "[1000000,\"The request is too large\"]",
            rig.evaluate(
                """
                const axios = require('axios');
                const { data } = await axios.post('$base/', 'x'.repeat(1000000));
                try { await axios.post('$base/', 'x'.repeat(1100000)); } catch (e) { return [data, e.message]; }
                """.trimIndent(),
            ),
        )
        // On the app's side too, which can't rely on the other one.
        val large = JSONObject(request("/")).put("method", "POST").put("body", "x".repeat(1100000)).toString()
        var reply: PluginNetwork.Reply? = null
        runBlocking { rig.network.answer("a", large) { reply = it } }
        assertTrue(reply!!.head, reply!!.head.contains("too large"))
        assertEquals(1, server.requestCount)
    }

    // --- Requests at once

    @Test
    fun aPluginMakesSixRequestsAtATime() {
        rig.evaluate("await Promise.all(Array.from({ length: 40 }, () => require('axios').get('$base/')));")
        assertTrue("$mostAtOnce", mostAtOnce.get() in 2..6)
    }

    @Test
    fun largeAnswersTakeTurns() = runBlocking {
        val inMemory = AtomicInteger()
        val most = AtomicInteger()
        List(24) { i ->
            launch(Dispatchers.IO) {
                rig.network.answer("plugin-${i / 6}", request("/nul")) {
                    most.accumulateAndGet(inMemory.incrementAndGet(), ::maxOf)
                    assertEquals(it.head, LARGE, it.body.length)
                    // A reply counts for as long as it's being sent.
                    Thread.sleep(20)
                    inMemory.decrementAndGet()
                }
            }
        }.joinAll()
        assertTrue("$most", most.get() in 1..2)
        assertEquals(0L, rig.network.budget.used)
    }

    @Test
    fun aRequestThatIsGivenUpHoldsNothing() = runBlocking {
        val jobs = List(24) { i ->
            launch(Dispatchers.IO) {
                rig.network.answer("plugin-${i % 4}", request(if (i < 12) "/slow" else "/nul")) { Thread.sleep(50) }
            }
        }
        delay(150)
        jobs.forEach { it.cancel() }
        withTimeout(2_000) { jobs.joinAll() }
        assertEquals(0L, rig.network.budget.used)
    }

    @Test
    fun aBudgetIsNeverExceededAndNobodyWaitsForever() = runBlocking {
        val budget = ByteBudget(100)
        withTimeout(10_000) {
            // All begin with a little and then need half of it besides; some give up waiting.
            List(200) { i ->
                launch(Dispatchers.Default) {
                    budget.take(5, leaving = 50)
                    try {
                        withTimeoutOrNull(if (i % 5 == 0) 1 else 10_000) {
                            budget.take(50)
                            try {
                                assertTrue(budget.used <= 100)
                                delay(1)
                            } finally {
                                budget.give(50)
                            }
                        }
                    } finally {
                        budget.give(5)
                    }
                }
            }.joinAll()
        }
        assertEquals(0L, budget.used)
    }

    // --- What is kept

    @Test
    fun whatIsKeptIsWrittenInOrderAndStaysDeleted() {
        val later = LinkedBlockingQueue<() -> Unit>()
        val store = PluginStore(rig.directory) { later += it }
        val file = rig.directory.resolve("a.json")
        store.store("a", "key", "1")
        store.delete("a")
        later.take()()
        assertFalse(file.exists())

        // Given up only once it is in the file
        store.store("a", "key", "2")
        store.release("a")
        val (write, release) = later.toList()
        release()
        assertEquals(mapOf("key" to "2"), store.stored("a"))
        assertFalse(file.exists())
        write()
        release()
        file.writeText(file.readText().replace("2", "3"))
        assertEquals(mapOf("key" to "3"), store.stored("a"))

        val pool = Executors.newFixedThreadPool(8)
        val busy = PluginStore(rig.directory) { pool.execute(it) }
        for (i in 1..2000) {
            busy.store("b", "key", "$i" + "x".repeat(i % 7 * 1000))
            if (i % 100 == 0) busy.delete("c") else busy.store("c", "key", "$i")
        }
        busy.delete("c")
        pool.shutdown()
        assertTrue(pool.awaitTermination(20, TimeUnit.SECONDS))
        assertEquals("2000" + "x".repeat(2000 % 7 * 1000), PluginStore(rig.directory) { it() }.stored("b")["key"])
        assertEquals(setOf("a.json", "b.json"), rig.directory.list()!!.toSet())
    }

    private companion object {
        const val LARGE = 5 shl 20
    }
}
