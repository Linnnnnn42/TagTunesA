package io.github.linnnnnn42.tagtunesa.data.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.currentCoroutineContext

enum class AiErrorKind {
    NoApiKey,
    InvalidApiKey,
    InsufficientBalance,
    RateLimited,
    Server,
    Network,

    /** The answer was empty, cut off or not the JSON that was asked for. */
    BadResponse,
}

class AiException(val kind: AiErrorKind, message: String? = null, cause: Throwable? = null) :
    Exception(message ?: kind.name, cause)

/**
 * Minimal client for DeepSeek's OpenAI-compatible chat completions with JSON output
 * (`response_format: json_object`), see https://api-docs.deepseek.com/guides/json_mode.
 */
class DeepSeekClient(private val baseUrl: String = "https://api.deepseek.com") {
    /**
     * Sends one chat and returns the JSON object the model answered with. [user] gives the message:
     * either a string or a [JSONArray] of content parts (text and images). It is asked for before
     * every attempt, so that nothing is sent again that may no longer be; what it throws ends the
     * chat. Blank or broken answers, rate limits and server errors are retried a couple of times.
     * [reasoningEffort] turns thinking on at that effort (`low`, `high`, `max`); null answers
     * without thinking.
     */
    suspend fun chatJson(
        apiKey: String,
        model: String,
        reasoningEffort: String?,
        system: String,
        maxTokens: Int,
        user: suspend () -> Any,
    ): JSONObject {
        if (apiKey.isBlank()) throw AiException(AiErrorKind.NoApiKey)
        fun body(user: Any) = JSONObject()
            .put("model", model)
            .put("thinking", JSONObject().put("type", if (reasoningEffort != null) "enabled" else "disabled"))
            .put("response_format", JSONObject().put("type", "json_object"))
            .put("max_tokens", maxTokens)
            .put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", user)),
            )
            .apply { if (reasoningEffort != null) put("reasoning_effort", reasoningEffort) }
            .toString()

        var lastError: AiException? = null
        repeat(MAX_ATTEMPTS) { attempt ->
            if (attempt > 0) delay(1_500L * attempt)
            currentCoroutineContext().ensureActive()
            // Off the main thread: it may be made from the whole library.
            val message = withContext(Dispatchers.Default) { body(user()) }
            try {
                return parseAnswer(post(apiKey, message))
            } catch (e: AiException) {
                if (e.kind !in RETRIED) throw e
                lastError = e
            }
        }
        throw lastError ?: AiException(AiErrorKind.BadResponse)
    }

    private suspend fun post(apiKey: String, body: String): String = withContext(Dispatchers.IO) {
        val connection = try {
            (URL("$baseUrl/chat/completions").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                // Answers about a whole library, especially with thinking on, can take minutes.
                readTimeout = 300_000
                doOutput = true
                setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
            }
        } catch (e: IOException) {
            throw AiException(AiErrorKind.Network, cause = e)
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                .orEmpty()
            if (code !in 200..299) throw AiException(kindOf(code), errorMessage(text) ?: "HTTP $code")
            text
        } catch (e: IOException) {
            throw AiException(AiErrorKind.Network, cause = e)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val MAX_ATTEMPTS = 3
        private val RETRIED = setOf(AiErrorKind.RateLimited, AiErrorKind.Server, AiErrorKind.BadResponse)

        fun kindOf(httpCode: Int): AiErrorKind = when (httpCode) {
            401 -> AiErrorKind.InvalidApiKey
            402 -> AiErrorKind.InsufficientBalance
            429 -> AiErrorKind.RateLimited
            in 500..599 -> AiErrorKind.Server
            else -> AiErrorKind.BadResponse
        }

        private fun errorMessage(text: String): String? = try {
            JSONObject(text).optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
        } catch (_: JSONException) {
            null
        }

        /**
         * Extracts the JSON object from a chat completion response. In JSON mode the API answers
         * with blank content when the model failed to produce JSON, and cuts the content off when
         * it ran out of tokens; both count as a bad response.
         */
        fun parseAnswer(response: String): JSONObject {
            try {
                val choice = JSONObject(response).getJSONArray("choices").getJSONObject(0)
                if (choice.optString("finish_reason") == "length") {
                    throw AiException(AiErrorKind.BadResponse, "The answer was cut off")
                }
                val content = choice.getJSONObject("message").optString("content").trim()
                // Tolerate a fenced or chatty answer around the object.
                val start = content.indexOf('{')
                val end = content.lastIndexOf('}')
                if (start < 0 || end <= start) throw AiException(AiErrorKind.BadResponse, "Empty answer")
                return JSONObject(content.substring(start, end + 1))
            } catch (e: JSONException) {
                throw AiException(AiErrorKind.BadResponse, cause = e)
            }
        }
    }
}
