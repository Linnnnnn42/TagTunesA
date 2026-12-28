package io.github.linnnnnn42.tagtunesa.plugins

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.Buffer
import okio.ByteString.Companion.encodeUtf8
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.net.UnknownHostException
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Makes the plugins' requests, which they can't make themselves. Only http and https, and only
 * addresses on the internet ([isAllowed]), looked at again after every redirect; answers of a limited
 * size; and a client of its own, so nothing of the app's own requests (the AI's key) is in reach.
 * Each plugin has its own cookies, for as long as the app runs.
 *
 * [onHost] is told of every host a plugin contacts. With [httpsOnly], which is the user's to choose,
 * an http address is asked by https, which most servers offer too.
 *
 * All plugins share [budget], the memory for what is under way: every request takes a small part of
 * it, enough for most answers, and one with a large answer waits until it can have [largeCost] too.
 */
class PluginNetwork(
    private val userAgent: String,
    private val onHost: (plugin: String, host: String) -> Unit = { _, _ -> },
    private val httpsOnly: () -> Boolean = { true },
    private val isAllowed: (InetAddress) -> Boolean = ::isPublicAddress,
    private val maxBytes: Long = 5L shl 20,
    private val lookup: (String) -> List<InetAddress> = Dns.SYSTEM::lookup,
) {
    private val largeCost = COPIES * maxBytes
    internal val budget = ByteBudget(2 * largeCost)

    /** For waiting for servers, which blocks: not the threads that the app's other work needs. */
    private val threads = Dispatchers.IO.limitedParallelism(MAX_THREADS)

    private val plugins = ConcurrentHashMap<String, Limits>()

    private class Limits {
        val slots = Semaphore(MAX_AT_ONCE)
        val cookies = PluginCookies()
    }

    /** Hosts of the proxies in use, which may well be on the phone itself or in its network. */
    private val proxies: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Made for the first request: opening the settings needs none of it. */
    private val client by lazy {
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .cookieJar(CookieJar.NO_COOKIES)
            .proxySelector(object : ProxySelector() {
                override fun select(uri: URI): List<Proxy> = proxiesFor(uri)
                override fun connectFailed(uri: URI, address: SocketAddress, error: IOException) {
                    getDefault()?.connectFailed(uri, address, error)
                }
            })
            .dns(object : Dns {
                // What is connected to is what was checked, even if a name's address changes in between.
                override fun lookup(hostname: String): List<InetAddress> =
                    if (hostname in proxies) this@PluginNetwork.lookup(hostname) else allowedAddresses(hostname)
            })
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(MAX_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
    }

    /** What became of a request: [head] is JSON, of an error with its `code`, or else of all but the [body]. */
    class Reply(val head: String, val body: String = "")

    private class RequestException(val code: String, message: String) : IOException(message)

    /** The [text] found at [url], which is where the redirects led. */
    class Download(val url: String, val text: String)

    /** [code] is as plugins know it, or `HTTP` for an answer that is an error, with its [status]. */
    class DownloadException(val code: String, val status: Int?, message: String) : IOException(message)

    /**
     * Gets a plugin's file or a list of plugins from [url], for the app and the user: with the same
     * rules as for the plugins' own requests, but without cookies, and noted for no plugin.
     */
    suspend fun download(url: String): Download = withContext(threads) {
        var reply: Reply? = null
        budget.take(SMALL_COST, leaving = largeCost)
        try {
            val request = JSONObject().put("url", url).put("method", "GET").put("cookies", false)
                .put("timeout", DOWNLOAD_TIMEOUT_MS).put("headers", JSONObject().put("Cache-Control", "no-cache"))
            fetch(null, request.toString(), PluginCookies()) { reply = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            reply = errorOf(e)
        } catch (e: OutOfMemoryError) {
            reply = errorOf(e)
        } finally {
            budget.give(SMALL_COST)
        }
        val answer = checkNotNull(reply)
        val head = JSONObject(answer.head)
        if (head.has("code")) throw DownloadException(head.getString("code"), null, head.getString("message"))
        val status = head.getInt("status")
        if (status !in 200..299) throw DownloadException("HTTP", status, "The server answered $status")
        Download(head.getString("url"), answer.body)
    }

    /**
     * Makes the request that [text] describes, as assets/plugins/http.js sends it, and gives [send]
     * what to reply. Until that returns, the reply counts as being in memory.
     */
    suspend fun answer(plugin: String, text: String, send: (Reply) -> Unit) = withContext(threads) {
        if (text.length > MAX_REQUEST) return@withContext send(refusal("The request is too large"))
        val limits = plugins.getOrPut(plugin) { Limits() }
        limits.slots.withPermit {
            // The text as it is, taken apart, and the body as bytes
            val cost = maxOf(SMALL_COST, 8L * text.length)
            budget.take(cost, leaving = largeCost)
            try {
                fetch(plugin, text, limits.cookies, send)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                send(errorOf(e))
            } catch (e: OutOfMemoryError) {
                send(errorOf(e))
            } catch (e: StackOverflowError) {
                send(errorOf(e))
            } finally {
                budget.give(cost)
            }
        }
    }

    /** The answer to a request that isn't even looked at. */
    fun refusal(message: String): Reply = errorOf(RequestException("ERR_BAD_OPTION", message))

    private fun errorOf(e: Throwable): Reply {
        val code = when (e) {
            is RequestException -> e.code
            is InterruptedIOException -> "ECONNABORTED"
            is UnknownHostException -> "ENOTFOUND"
            is JSONException, is IllegalArgumentException -> "ERR_BAD_OPTION"
            // A bug here mustn't take the app down for a plugin's odd request.
            else -> "ERR_NETWORK"
        }
        val message = (e.message ?: e.javaClass.simpleName).take(MAX_MESSAGE)
        return Reply(JSONObject().put("code", code).put("message", message).toString())
    }

    /** Forgets a removed plugin's cookies. */
    fun forget(plugin: String) {
        plugins.remove(plugin)
    }

    private suspend fun fetch(plugin: String?, text: String, cookies: PluginCookies, send: (Reply) -> Unit) {
        jsonProblem(text, MAX_VALUES)?.let { throw RequestException("ERR_BAD_OPTION", "The request $it") }
        val wanted = JSONObject(text)
        var method = wanted.getString("method").uppercase()
        if (method !in METHODS) throw RequestException("ERR_BAD_OPTION", "Unsupported method: ${method.take(20)}")
        var body: ByteArray? = when {
            wanted.has("bodyBase64") -> Base64.getDecoder().decode(wanted.getString("bodyBase64"))
            wanted.has("body") -> wanted.getString("body").toByteArray()
            else -> null
        }
        val headers = headersOf(wanted.optJSONObject("headers"))
        val timeout = wanted.optLong("timeout").takeIf { it > 0 }?.coerceAtMost(MAX_TIMEOUT_MS) ?: DEFAULT_TIMEOUT_MS
        val maxRedirects = wanted.optInt("redirects", -1).let { if (it < 0) MAX_REDIRECTS else it.coerceAtMost(MAX_REDIRECTS) }
        val useCookies = wanted.optBoolean("cookies", true)
        var url = urlOf(wanted.getString("url"))
        val end = System.nanoTime() + timeout * 1_000_000
        var redirects = 0
        while (true) {
            val left = (end - System.nanoTime()) / 1_000_000
            if (left <= 0) throw RequestException("ECONNABORTED", "timeout of ${timeout}ms exceeded")
            check(plugin, url)
            val request = Request.Builder().url(url).headers(headers.build()).apply {
                if (useCookies && headers["Cookie"] == null) cookies.headerFor(url)?.let { header("Cookie", it) }
                val type = headers["Content-Type"]?.toMediaTypeOrNull()
                method(method, (body ?: ByteArray(0).takeIf { method in NEEDS_BODY })?.toRequestBody(type))
            }.build()
            val call = client.newCall(request).apply { timeout().timeout(left, TimeUnit.MILLISECONDS) }
            val (code, target) = call.blocking({ it.close() }) { execute() }.use { response ->
                if (useCookies) cookies.keep(url, response.headers)
                val target = response.header("Location")?.takeIf { response.code in REDIRECTS && maxRedirects > 0 }
                if (target == null) return reply(call, response, url, wanted.optBoolean("binary"), end, send)
                response.code to target
            }
            if (++redirects > maxRedirects) {
                throw RequestException("ERR_FR_TOO_MANY_REDIRECTS", "Maximum number of redirects exceeded")
            }
            val next = url.resolve(target)?.let(::secured)
                ?: throw RequestException("ERR_NETWORK", "A redirect to an address that is no http or https")
            if (next.host != url.host || (url.isHttps && !next.isHttps)) {
                headers.removeAll("Authorization").removeAll("Cookie")
            }
            // As browsers do: a form isn't sent twice.
            if (code == 303 || (code in 301..302 && method == "POST")) {
                if (method != "HEAD") method = "GET"
                body = null
                headers.removeAll("Content-Type")
            }
            url = next
        }
    }

    private fun urlOf(text: String): HttpUrl {
        val url = text.trim().let { if (it.startsWith("//")) "https:$it" else it }.toHttpUrlOrNull()
            ?: throw RequestException("ERR_INVALID_URL", "Only http and https addresses can be asked: ${text.take(200)}")
        return secured(url)
    }

    private fun secured(url: HttpUrl): HttpUrl {
        if (url.isHttps || !httpsOnly()) return url
        return url.newBuilder().scheme("https").build()
    }

    /**
     * Refuses addresses in the phone's own network, and notes the host. OkHttp asks its Dns neither
     * for addresses written as numbers nor for names that a proxy looks up, so both are looked up here.
     */
    private suspend fun check(plugin: String?, url: HttpUrl) {
        try {
            allowedAddresses(url.host)
        } catch (e: UnknownHostException) {
            // Behind a proxy, the phone itself may know no names.
            if (proxiesFor(url.toUri()).all { it.type() == Proxy.Type.DIRECT }) throw e
        }
        // Looking the name up may have taken so long that nobody waits for the request any more.
        currentCoroutineContext().ensureActive()
        if (plugin != null) onHost(plugin, url.host)
    }

    private fun allowedAddresses(host: String): List<InetAddress> {
        val allowed = lookup(host).filter(isAllowed)
        if (allowed.isEmpty()) throw RequestException("ERR_FORBIDDEN_ADDRESS", "Plugins can't reach $host: it's in the local network")
        return allowed
    }

    private fun proxiesFor(uri: URI): List<Proxy> {
        val found = ProxySelector.getDefault()?.select(uri).orEmpty().ifEmpty { listOf(Proxy.NO_PROXY) }
        for (proxy in found) (proxy.address() as? InetSocketAddress)?.let { proxies += it.hostString }
        return found
    }

    private fun headersOf(json: JSONObject?): Headers.Builder {
        val headers = Headers.Builder()
        for (name in json?.keys()?.asSequence().orEmpty().take(MAX_HEADERS)) {
            if (name.lowercase() in OWN_HEADERS) continue
            // Names and values a request can't have are an error, which says which.
            headers.addUnsafeNonAscii(name, json!!.get(name).toString().replace(LINE_BREAKS, " "))
        }
        if (headers["User-Agent"] == null) headers.add("User-Agent", userAgent)
        return headers
    }

    /** Reads the answer and gives it to [send]; a large one waits for its turn in between. */
    private suspend fun reply(
        call: Call,
        response: Response,
        url: HttpUrl,
        binary: Boolean,
        end: Long,
        send: (Reply) -> Unit,
    ) {
        val length = response.body.contentLength()
        if (length > maxBytes) throw tooLarge()
        val source = response.body.source()
        val bytes = Buffer()

        /** Whether that's all of it. */
        fun readUpTo(size: Long): Boolean {
            while (bytes.size <= size) if (source.read(bytes, minOf(size + 1 - bytes.size, 64L * 1024)) < 0) return true
            return false
        }
        if (call.blocking { readUpTo(SMALL_BYTES) }) return send(replyOf(response, url, bytes, binary))

        val cost = if (length >= 0) COPIES * length else largeCost
        // The time may be up just when it's taken, so what the waiting gives doesn't tell.
        var isTaken = false
        try {
            withTimeoutOrNull((end - System.nanoTime()) / 1_000_000) {
                budget.take(cost)
                isTaken = true
            }
            if (!isTaken) throw RequestException("ECONNABORTED", "Waited too long for other large answers")
            if (!call.blocking { readUpTo(maxBytes) }) throw tooLarge()
            send(replyOf(response, url, bytes, binary))
        } finally {
            if (isTaken) budget.give(cost)
        }
    }

    private fun tooLarge() = RequestException("ERR_BAD_RESPONSE", "The answer is larger than ${maxBytes / 1024} KB")

    /** Empties [bytes] as it goes, so that there are never more than [COPIES] times the answer. */
    private fun replyOf(response: Response, url: HttpUrl, bytes: Buffer, binary: Boolean): Reply {
        val headers = JSONObject()
        for ((name, values) in response.headers.toMultimap()) headers.put(name, JSONArray(values))
        val head = JSONObject()
            .put("status", response.code)
            .put("statusText", response.message)
            .put("url", url.toString())
            .put("headers", headers)
            .toString()
        if (!binary && bytes.rangeEquals(0, UTF8_MARK)) bytes.skip(UTF8_MARK.size.toLong())
        val content = bytes.readByteArray()
        val body = if (binary) {
            Base64.getEncoder().encodeToString(content)
        } else {
            String(content, response.body.contentType()?.charset() ?: Charsets.UTF_8).removePrefix("\uFEFF")
        }
        return Reply(head, body)
    }

    /**
     * Does [block], which waits for the network, on this thread. Cancelling ends the call, and so the
     * block; what it gives all the same goes to [lost].
     */
    private suspend fun <T> Call.blocking(lost: (T) -> Unit = {}, block: Call.() -> T): T =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { cancel() }
            val result = runCatching { block() }
            result.fold(
                { value -> continuation.resume(value) { _, late, _ -> lost(late) } },
                { continuation.resumeWith(Result.failure(it)) },
            )
        }

    private companion object {
        /** Of one plugin; more wait for their turn. */
        const val MAX_AT_ONCE = 6
        const val MAX_THREADS = 24

        /** Of a request, as ScriptLimits has it; but the plugins' process may not keep to that. */
        const val MAX_REQUEST = 1 shl 20
        const val MAX_VALUES = 10_000
        const val MAX_MESSAGE = 1_000

        /**
         * How many times its size an answer takes at most: as bytes, and as text with two bytes for a
         * character, which is there twice while it's made.
         */
        const val COPIES = 5L
        const val SMALL_BYTES = 256L * 1024
        const val SMALL_COST = COPIES * SMALL_BYTES
        val UTF8_MARK = "\uFEFF".encodeUtf8()
        const val DEFAULT_TIMEOUT_MS = 15_000L
        const val MAX_TIMEOUT_MS = 60_000L
        const val DOWNLOAD_TIMEOUT_MS = 30_000L
        const val MAX_REDIRECTS = 20
        const val MAX_HEADERS = 100
        val METHODS = setOf("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
        val NEEDS_BODY = setOf("POST", "PUT", "PATCH")
        val REDIRECTS = setOf(301, 302, 303, 307, 308)

        /** What the client says itself: it unpacks what it asked to be packed, and knows the lengths. */
        val OWN_HEADERS = setOf("accept-encoding", "content-length", "transfer-encoding", "connection", "host")
        val LINE_BREAKS = Regex("[\\r\\n]+\\s*")
    }
}

/** A plugin's cookies, kept in memory and never with those of another plugin or the app. */
internal class PluginCookies {
    private val cookies = LinkedHashMap<String, Cookie>()

    @Synchronized
    fun keep(url: HttpUrl, headers: Headers) {
        for (cookie in Cookie.parseAll(url, headers)) {
            if (cookie.name.length + cookie.value.length + cookie.path.length > MAX_COOKIE) continue
            val key = "${cookie.name}\n${cookie.domain}\n${cookie.path}"
            cookies.remove(key)
            if (cookie.expiresAt > System.currentTimeMillis()) cookies[key] = cookie
        }
        while (cookies.size > MAX_COOKIES) cookies.remove(cookies.keys.first())
    }

    @Synchronized
    fun headerFor(url: HttpUrl): String? {
        val now = System.currentTimeMillis()
        return cookies.values.filter { it.expiresAt > now && it.matches(url) }
            .joinToString("; ") { "${it.name}=${it.value}" }
            .ifEmpty { null }
    }

    private companion object {
        const val MAX_COOKIES = 200

        /** In characters, about as browsers have it. */
        const val MAX_COOKIE = 4096
    }
}
