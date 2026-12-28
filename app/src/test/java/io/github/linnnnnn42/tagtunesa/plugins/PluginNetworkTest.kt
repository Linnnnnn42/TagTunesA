package io.github.linnnnnn42.tagtunesa.plugins

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Headers.Companion.headersOf
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** What plugins can ask of the network, against a server in this test. */
class PluginNetworkTest {
    private val server = MockWebServer()
    private val rig = PluginRig()

    /** Requests the server understood; [MockWebServer.requestCount] has the others too. */
    private val answered = AtomicInteger()

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                answered.incrementAndGet()
                val url = request.url
                return when (url.encodedPath) {
                    "/echo" -> MockResponse(
                        headers = headersOf("Content-Type", "application/json", "X-Mine", "yes"),
                        body = JSONObject()
                            .put("method", request.method)
                            .put("query", url.encodedQuery.orEmpty())
                            .put("type", request.headers["Content-Type"].orEmpty())
                            .put("agent", request.headers["User-Agent"].orEmpty())
                            .put("cookie", request.headers["Cookie"].orEmpty())
                            .put("auth", request.headers["Authorization"].orEmpty())
                            .put("mine", request.headers["X-Mine"].orEmpty())
                            .put("body", request.body?.utf8().orEmpty())
                            .toString(),
                    )

                    "/cookie" -> MockResponse(
                        headers = headersOf(
                            "Set-Cookie", "a=1; Path=/", "Set-Cookie", "b=2; Path=/echo",
                            "Set-Cookie", "large=${"x".repeat(5000)}; Path=/",
                        ),
                    )
                    "/error" -> MockResponse(code = 503, body = "{\"why\":\"busy\"}")
                    "/to" -> MockResponse(code = 302, headers = headersOf("Location", url.queryParameter("url")!!))
                    "/round" -> MockResponse(code = 302, headers = headersOf("Location", "/round"))
                    "/slow" -> MockResponse.Builder().body("late").headersDelay(3, TimeUnit.SECONDS).build()
                    "/large" -> MockResponse.Builder().body(Buffer().write(ByteArray(6 shl 20))).build()
                    "/bytes" -> MockResponse.Builder().body(Buffer().write(byteArrayOf(0, 1, -1, -128))).build()
                    "/gbk" -> MockResponse.Builder().setHeader("Content-Type", "text/plain; charset=gbk")
                        .body(Buffer().write("你好".toByteArray(charset("GBK")))).build()

                    "/lyrics" -> MockResponse(body = "[00:01.00]From a file")
                    else -> MockResponse(code = 404)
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

    private val base get() = "http://127.0.0.1:${server.port}"
    private fun PluginRig.axios(body: String) = evaluate("const axios = require('axios'); const base = '$base'; $body")

    @Test
    fun getWithParameters() {
        val answer = rig.axios(
            """
            const r = await axios.get(base + '/echo?z=0', { params: { q: 'a b&', list: [1, 2], none: undefined, o: { p: 'é' } }, headers: { 'X-Mine': 'm' } });
            return [r.status, r.data.method, r.data.query, r.data.mine, r.data.agent, r.headers['x-mine'], r.headers.get('X-MINE')].join(' ');
            """.trimIndent(),
        )
        assertEquals("200 GET z=0&q=a+b%26&list[]=1&list[]=2&o[p]=%C3%A9 m TagTunes/test yes yes", answer)
    }

    @Test
    fun postAsJsonAndAsForm() {
        assertEquals(
            """["POST","application/json","{\"a\":1}"]""",
            rig.axios("const { data } = await axios.post(base + '/echo', { a: 1 }); return [data.method, data.type, data.body];"),
        )
        assertEquals(
            """["application/x-www-form-urlencoded","a=1&b=%2B"]""",
            rig.axios("const { data } = await axios({ url: base + '/echo', method: 'POST', data: 'a=1&b=%2B' }); return [data.type, data.body];"),
        )
        assertEquals(
            "application/x-www-form-urlencoded;charset=utf-8 a=1",
            rig.axios("const { data } = await axios.post(base + '/echo', new URLSearchParams({ a: 1 })); return data.type + ' ' + data.body;"),
        )
    }

    @Test
    fun instancesDefaultsAndInterceptors() {
        assertEquals(
            "one two token",
            rig.axios(
                """
                const api = axios.create({ baseURL: base + '/', headers: { 'X-Mine': 'one' } });
                api.defaults.headers.common['Authorization'] = 'token';
                api.interceptors.request.use((config) => { config.headers['X-Mine'] += ' two'; return config; });
                api.interceptors.response.use((response) => response.data);
                const data = await api.get('/echo');
                return data.mine + ' ' + data.auth;
                """.trimIndent(),
            ),
        )
        assertEquals("", rig.axios("return (await axios.default.get(base + '/echo')).data.mine;"))
    }

    @Test
    fun badAnswersAreErrorsThatTellWhy() {
        assertEquals(
            """["AxiosError",true,503,"busy","ERR_BAD_RESPONSE","Request failed with status code 503"]""",
            rig.axios(
                "try { await axios.get(base + '/error'); } catch (e) { return [e.name, axios.isAxiosError(e), e.response.status, e.response.data.why, e.code, e.message]; }",
            ),
        )
        assertEquals("503", rig.axios("return String((await axios.get(base + '/error', { validateStatus: () => true })).status);"))
        assertEquals("ECONNABORTED", rig.axios("try { await axios.get(base + '/slow', { timeout: 200 }); } catch (e) { return e.code; }"))
        assertTrue(rig.axios("try { await axios.get(base + '/large'); } catch (e) { return e.message; }").contains("larger than"))
    }

    @Test
    fun aRequestCanBeGivenUp() {
        assertEquals(
            "ERR_CANCELED true",
            rig.axios(
                """
                const giveUp = new AbortController();
                setTimeout(() => giveUp.abort(), 50);
                try { await axios.get(base + '/slow', { signal: giveUp.signal }); } catch (e) { return e.code + ' ' + axios.isCancel(e); }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun bytesAndEncodings() {
        assertEquals(
            "0,1,255,128",
            rig.axios("return Array.from(new Uint8Array((await axios.get(base + '/bytes', { responseType: 'arraybuffer' })).data)).join();"),
        )
        assertEquals("你好", rig.axios("return (await axios.get(base + '/gbk')).data;"))
        assertEquals("你好", rig.axios("return (await fetch(base + '/gbk')).text();"))
        assertEquals(
            "你好",
            rig.axios("return new TextDecoder('gbk').decode((await axios.get(base + '/gbk', { responseType: 'arraybuffer' })).data);"),
        )
    }

    @Test
    fun fetchWorksToo() {
        assertEquals(
            """[true,200,"POST","{\"a\":1}","application/json"]""",
            rig.axios(
                """
                const r = await fetch(base + '/echo', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: '{"a":1}' });
                const data = await r.json();
                return [r.ok, r.status, data.method, data.body, data.type];
                """.trimIndent(),
            ),
        )
        assertEquals("503 false", rig.axios("const r = await fetch(base + '/error'); return r.status + ' ' + r.ok;"))
    }

    @Test
    fun redirectsAreFollowedAsFarAsWanted() {
        val target = "$base/echo?there"
        assertEquals("$target GET", rig.axios("const r = await axios.post(base + '/to?url=' + encodeURIComponent('$target'), 'x'); return r.request.responseURL + ' ' + r.data.method;"))
        assertEquals("302 /round", rig.axios("const r = await axios.get(base + '/round', { maxRedirects: 0, validateStatus: null }); return r.status + ' ' + r.headers.location;"))
        assertEquals("ERR_FR_TOO_MANY_REDIRECTS", rig.axios("try { await axios.get(base + '/round'); } catch (e) { return e.code; }"))
        assertEquals("ERR_NETWORK", rig.axios("try { await axios.get(base + '/to?url=' + encodeURIComponent('file:///etc/hosts')); } catch (e) { return e.code; }"))
    }

    @Test
    fun cookiesStayWithThePlugin() {
        assertEquals(
            "a=1; b=2|mine=1|",
            rig.axios(
                """
                await axios.get(base + '/cookie');
                const seen = [];
                for (const config of [{}, { headers: { cookie: 'mine=1' } }, { withCredentials: false }]) {
                    seen.push((await axios.get(base + '/echo', config)).data.cookie);
                }
                return seen.join('|');
                """.trimIndent(),
            ),
        )
        assertEquals("", rig.axios("return (await axios.get(base + '/echo')).data.cookie; // another plugin\n"))
    }

    @Test
    fun oldLyricsAreFetchedFromTheirAddress() {
        val plugin = rig.plugin("module.exports = { platform: 'File', getLyric: async () => ({ lrc: '$base/lyrics' }) };")
        val song = PluginAnswers.song(JSONObject().put("id", "1").put("title", "T"))!!
        assertEquals("[00:01.00]From a file", kotlinx.coroutines.runBlocking { plugin.lyrics(song) }?.text)
    }

    @Test
    fun hostsAreNoted() {
        rig.plugin("module.exports = { platform: 'H', importMusicItem: async () => { await require('axios').get('$base/echo'); return null; } };", id = "hosts")
            .let { kotlinx.coroutines.runBlocking { it.importSong("") } }
        assertEquals(listOf("127.0.0.1"), rig.store.hosts("hosts").map { it.first })
        assertEquals(listOf("127.0.0.1"), PluginStore(rig.directory) { it() }.hosts("hosts").map { it.first })
        rig.store.delete("hosts")
        assertTrue(rig.store.hosts("hosts").isEmpty())
    }

    @Test
    fun aHostIsNotNotedForARequestThatWasGivenUpInTheMeantime() = runBlocking {
        val noted = CopyOnWriteArrayList<String>()
        val isAsked = CountDownLatch(1)
        val goOn = CountDownLatch(1)
        val network = PluginNetwork("Test", { _, host -> noted += host }, isAllowed = { true }, lookup = {
            isAsked.countDown()
            goOn.await()
            listOf(InetAddress.getLoopbackAddress())
        })
        val job = launch(Dispatchers.IO) {
            network.answer("a", """{"url":"https://a.example/","method":"GET"}""") {}
        }
        isAsked.await()
        job.cancel()
        goOn.countDown()
        job.join()
        assertEquals(emptyList<String>(), noted)
    }

    @Test
    fun theLocalNetworkIsOutOfReach() {
        // One changes its address between the check and the connection.
        val lookups = AtomicInteger()
        PluginRig(
            isAllowed = ::isPublicAddress,
            lookup = {
                val address = when (it) {
                    "sneaky.example" -> "192.168.1.1"
                    "rebound.example" -> if (lookups.incrementAndGet() == 1) "1.1.1.1" else "127.0.0.1"
                    else -> it
                }
                listOf(InetAddress.getByName(address))
            },
        ).use { guarded ->
            val port = server.port
            for (host in listOf("127.0.0.1", "localhost", "[::1]", "10.0.0.1", "192.168.0.1", "169.254.1.1", "0.0.0.0", "[::ffff:127.0.0.1]", "sneaky.example", "rebound.example")) {
                assertEquals(
                    host, "ERR_FORBIDDEN_ADDRESS",
                    guarded.evaluate("try { await require('axios').get('http://$host:$port/echo'); } catch (e) { return e.code; }"),
                )
            }
            for (url in listOf("file:///etc/hosts", "content://media/external", "ftp://example.org/", "javascript:1", "")) {
                assertEquals(url, "ERR_INVALID_URL", guarded.evaluate("try { await require('axios').get('$url'); } catch (e) { return e.code; }"))
            }
        }
        assertEquals(2, lookups.get())
        assertEquals(0, answered.get())
    }

    @Test
    fun aRedirectIntoTheLocalNetworkIsRefused() {
        // The server itself may be asked here, but not the address it leads to.
        PluginRig(isAllowed = { it.hostAddress == "127.0.0.1" }).use { guarded ->
            assertEquals(
                "ERR_FORBIDDEN_ADDRESS",
                guarded.evaluate("try { await require('axios').get('$base/to?url=http%3A%2F%2F127.0.0.2%3A${server.port}%2Fecho'); } catch (e) { return e.code; }"),
            )
        }
        assertEquals(1, answered.get())
    }

    @Test
    fun withHttpsOnlyTheSameAddressIsAskedByHttps() {
        PluginRig(httpsOnly = { true }).use { secure ->
            // The server speaks no TLS, so what matters is that nothing was asked in the clear.
            assertEquals(
                "false",
                secure.evaluate("try { await require('axios').get('$base/echo', { timeout: 1000 }); } catch (e) { return String('response' in e); }"),
            )
        }
        assertEquals(0, answered.get())
    }

    @Test
    fun anOddRequestIsAnErrorOnly() {
        assertEquals(
            "ERR_BAD_OPTION",
            rig.axios("try { await axios({ url: base, method: 'NONE' }); } catch (e) { return e.code; }"),
        )
        // Nested deeper than the app's parser could follow, and what only that would take for JSON
        for (text in listOf("[".repeat(1_000_000), "{'url':" + "[".repeat(100_000), "", "null", "{}", "[]")) {
            var reply: PluginNetwork.Reply? = null
            kotlinx.coroutines.runBlocking { rig.network.answer("a", text) { reply = it } }
            assertEquals("ERR_BAD_OPTION", JSONObject(reply!!.head).getString("code"))
        }
    }

    @Test
    fun publicAddresses() {
        fun isPublic(address: String) = isPublicAddress(InetAddress.getByName(address))
        val local = listOf(
            "127.0.0.1", "127.9.9.9", "0.0.0.0", "10.1.2.3", "172.16.0.1", "172.31.255.255", "192.168.1.1", "169.254.0.1", "100.64.0.1",
            "224.0.0.1", "255.255.255.255", "::1", "::", "fe80::1", "fc00::1", "fd12::1", "ff02::1", "64:ff9b::a00:1", "2002:c0a8:101::1",
        )
        for (address in local) assertFalse(address, isPublic(address))
        for (address in listOf("1.1.1.1", "172.32.0.1", "100.128.0.1", "198.18.0.5", "2606:4700::1111", "64:ff9b::101:101")) {
            assertTrue(address, isPublic(address))
        }
    }

    @Test
    fun manyRequestsAtOnceTakeTurns() {
        val answer = rig.axios("const all = await Promise.all(Array.from({ length: 60 }, (_, i) => axios.get(base + '/echo?' + i))); return all.map((r) => Number(r.data.query));")
        assertEquals(JSONArray((0 until 60).toList()).toString(), answer)
        assertTrue(
            rig.axios("try { await Promise.all(Array.from({ length: 80 }, () => axios.get(base + '/echo'))); } catch (e) { return e.message; }")
                .contains("Too many requests"),
        )
    }
}
