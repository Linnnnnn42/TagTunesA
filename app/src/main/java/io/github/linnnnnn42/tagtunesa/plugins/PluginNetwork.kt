package io.github.linnnnnn42.tagtunesa.plugins

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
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
import kotlin.coroutines.resumeWithException

/**
 * Makes the plugins' requests, which they can't make themselves. Only http and https, and only
 * addresses on the internet ([isAllowed]), looked at again after every redirect; answers of a limited
 * size; and a client of its own, so nothing of the app's own requests (the AI's key) is in reach.
 * Each plugin has its own cookies, for as long as the app runs.
 *
 * [onHost] is told of every host a plugin contacts. [allowsCleartext] says whether Android lets the
 * app ask a host by http; if not, the same address is asked by https, which most servers offer too.
 */
class PluginNetwork(
    private val userAgent: String,
    private val onHost: (plugin: String, host: String) -> Unit = { _, _ -> },
    private val allowsCleartext: (host: String) -> Boolean = { true },
    private val isAllowed: (InetAddress) -> Boolean = ::isPublicAddress,
    private val maxBytes: Long = 5L shl 20,
    private val lookup: (String) -> List<InetAddress> = Dns.SYSTEM::lookup,
) {
    private val plugins = ConcurrentHashMap<String, Limits>()

    private class Limits {
        val slots = Semaphore(MAX_AT_ONCE)
        val cookies = PluginCookies()
    }

    /** Hosts of the proxies in use, which may well be on the phone itself or in its network. */
    private val proxies: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val client = OkHttpClient.Builder()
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

    /** Where a redirect leads, or else the answer. */
    private class Answer(val code: Int, val target: String?, val json: JSONObject?)

    private class RequestException(val code: String, message: String) : IOException(message)

    /**
     * Makes the request that [text] describes, as assets/plugins/http.js sends it, and gives what to
     * reply: `ok` or `error`, and JSON.
     */
    suspend fun answer(plugin: String, text: String): Pair<String, String> {
        val limits = plugins.getOrPut(plugin) { Limits() }
        return try {
            if (isTooDeep(text)) throw RequestException("ERR_BAD_OPTION", "The request is nested too deep")
            limits.slots.withPermit { "ok" to fetch(plugin, JSONObject(text), limits.cookies).toString() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val code = when (e) {
                is RequestException -> e.code
                is InterruptedIOException -> "ECONNABORTED"
                is UnknownHostException -> "ENOTFOUND"
                is JSONException, is IllegalArgumentException -> "ERR_BAD_OPTION"
                // A bug here mustn't take the app down for a plugin's odd request.
                else -> "ERR_NETWORK"
            }
            "error" to JSONObject().put("code", code).put("message", e.message ?: e.javaClass.simpleName).toString()
        }
    }

    /** Forgets a removed plugin's cookies. */
    fun forget(plugin: String) {
        plugins.remove(plugin)
    }

    private suspend fun fetch(plugin: String, wanted: JSONObject, cookies: PluginCookies): JSONObject {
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
            val asked = url
            val answer = call.await { response ->
                if (useCookies) cookies.keep(asked, response.headers)
                val target = response.header("Location")?.takeIf { response.code in REDIRECTS && maxRedirects > 0 }
                if (target != null) {
                    Answer(response.code, target, null)
                } else {
                    Answer(response.code, null, read(response, asked, binary = wanted.optBoolean("binary")))
                }
            }
            if (answer.json != null) return answer.json
            if (++redirects > maxRedirects) {
                throw RequestException("ERR_FR_TOO_MANY_REDIRECTS", "Maximum number of redirects exceeded")
            }
            val next = url.resolve(answer.target.orEmpty())?.let(::secured)
                ?: throw RequestException("ERR_NETWORK", "A redirect to an address that is no http or https")
            if (next.host != url.host || (url.isHttps && !next.isHttps)) {
                headers.removeAll("Authorization").removeAll("Cookie")
            }
            // As browsers do: a form isn't sent twice.
            if (answer.code == 303 || (answer.code in 301..302 && method == "POST")) {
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
        if (url.isHttps || allowsCleartext(url.host)) return url
        return url.newBuilder().scheme("https").build()
    }

    /**
     * Refuses addresses in the phone's own network, and notes the host. OkHttp asks its Dns neither
     * for addresses written as numbers nor for names that a proxy looks up, so both are looked up here.
     */
    private fun check(plugin: String, url: HttpUrl) {
        try {
            allowedAddresses(url.host)
        } catch (e: UnknownHostException) {
            // Behind a proxy, the phone itself may know no names.
            if (proxiesFor(url.toUri()).all { it.type() == Proxy.Type.DIRECT }) throw e
        }
        onHost(plugin, url.host)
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

    private fun read(response: Response, url: HttpUrl, binary: Boolean): JSONObject {
        val source = response.body.source()
        val bytes = Buffer()
        while (bytes.size <= maxBytes) {
            if (source.read(bytes, 64L * 1024) < 0) break
        }
        if (bytes.size > maxBytes) {
            throw RequestException("ERR_BAD_RESPONSE", "The answer is larger than ${maxBytes / 1024} KB")
        }
        val headers = JSONObject()
        for ((name, values) in response.headers.toMultimap()) headers.put(name, JSONArray(values))
        val content = bytes.readByteArray()
        return JSONObject()
            .put("status", response.code)
            .put("statusText", response.message)
            .put("url", url.toString())
            .put("headers", headers)
            .put(
                "body",
                if (binary) {
                    Base64.getEncoder().encodeToString(content)
                } else {
                    String(content, response.body.contentType()?.charset() ?: Charsets.UTF_8).removePrefix("\uFEFF")
                },
            )
    }

    /** Makes the call and reads its answer with [read]; cancelling ends either. */
    private suspend fun <T> Call.await(read: (Response) -> T): T = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) =
                continuation.resumeWith(runCatching { response.use(read) })

            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
        })
    }

    private companion object {
        /** Of one plugin; more wait for their turn. */
        const val MAX_AT_ONCE = 6
        const val DEFAULT_TIMEOUT_MS = 15_000L
        const val MAX_TIMEOUT_MS = 60_000L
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
    }
}
