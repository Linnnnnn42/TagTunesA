package io.github.linnnnnn42.tagtunesa.data.ai

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** What the app really sent, as it arrived over the network. */
class SentRequest(val raw: String) {
    private val content = JSONObject(raw).getJSONArray("messages").getJSONObject(1).get("content")

    /** The information in the message, without the images. */
    val user: JSONObject = JSONObject(if (content is JSONArray) content.getJSONObject(0).getString("text") else content as String)

    val images: Int
        get() = if (content is JSONArray) (0 until content.length()).count { content.getJSONObject(it).getString("type") == "image_url" } else 0

    val songs: List<JSONObject>
        get() = user.getJSONArray("songs").let { list -> List(list.length()) { list.getJSONObject(it) } }
}

/**
 * A DeepSeek on this computer: keeps every request it gets, and answers with what [answer] makes of
 * it, or with an HTTP error when that is null.
 */
class FakeDeepSeek : Closeable {
    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val requests = CopyOnWriteArrayList<SentRequest>()

    @Volatile
    var answer: (SentRequest) -> JSONObject? = { JSONObject() }

    val client = DeepSeekClient("http://127.0.0.1:${socket.localPort}")

    init {
        thread(isDaemon = true) {
            try {
                while (true) {
                    val connection = socket.accept()
                    thread(isDaemon = true) { connection.use(::serve) }
                }
            } catch (_: SocketException) {
                // Closed.
            }
        }
    }

    private fun serve(connection: Socket) {
        val input = BufferedInputStream(connection.getInputStream())
        var length = 0
        while (true) {
            val line = input.line()
            if (line.isEmpty()) break
            if (line.startsWith("Content-Length:", ignoreCase = true)) length = line.substringAfter(':').trim().toInt()
        }
        val body = ByteArray(length)
        var read = 0
        while (read < length) read += input.read(body, read, length - read).also { check(it > 0) }
        val request = SentRequest(body.toString(Charsets.UTF_8))
        requests += request
        val content = answer(request)
        val response = JSONObject()
            .put(
                "choices",
                JSONArray().put(
                    JSONObject().put("finish_reason", "stop").put("message", JSONObject().put("content", content.toString())),
                ),
            )
            .toString().toByteArray()
        val status = if (content == null) "503 Busy" else "200 OK"
        connection.getOutputStream().run {
            write("HTTP/1.1 $status\r\nContent-Length: ${response.size}\r\nConnection: close\r\n\r\n".toByteArray())
            write(response)
            flush()
        }
    }

    private fun InputStream.line(): String {
        val line = StringBuilder()
        while (true) {
            val c = read()
            if (c < 0 || c == '\n'.code) return line.toString().trimEnd('\r')
            line.append(c.toChar())
        }
    }

    override fun close() = socket.close()
}
