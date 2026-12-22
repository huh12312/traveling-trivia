package io.github.huh12312.travelingtrivia.llm.internal

import io.github.huh12312.travelingtrivia.llm.LlmErrorKind
import io.github.huh12312.travelingtrivia.llm.LlmException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSource
import java.io.IOException
import java.time.Duration
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlin.coroutines.resumeWithException

/** Plain HTTPS for the providers that are not reached through an SDK (OpenAI, OpenRouter). */
internal class HttpTransport(
    private val maxRetries: Int,
    private val retryBaseMillis: Long = 1_500,
) {
    /**
     * Sends the request and hands the successful response to [onSuccess] while its body is still
     * open, so a streamed reply can be read as it arrives. A non-2xx reply is turned into an
     * [LlmException] by [mapError]; rate limits, timeouts and server errors are retried a few times
     * first. Cancelling the coroutine cancels the call, including a body read in progress.
     */
    suspend fun <T> send(
        request: Request,
        mapError: (status: Int, body: String) -> LlmException,
        onSuccess: (Response) -> T,
    ): T {
        var attempt = 0
        while (true) {
            val reply = once(request) { response ->
                if (response.isSuccessful) {
                    Reply.Ok(onSuccess(response))
                } else {
                    val body = runCatching { response.body.source().readUtf8Bounded(ERROR_BODY_LIMIT) }.getOrDefault("")
                    Reply.Failed(mapError(response.code, body), response.header("Retry-After")?.trim()?.toLongOrNull())
                }
            }
            when (reply) {
                is Reply.Ok -> return reply.value
                is Reply.Failed -> {
                    if (attempt >= maxRetries || reply.error.kind !in RETRYABLE) throw reply.error
                    val wait = reply.retryAfterSeconds?.coerceIn(1, MAX_RETRY_AFTER_SECONDS)?.times(1_000)
                        ?: (retryBaseMillis shl attempt)
                    delay(wait)
                    attempt++
                }
            }
        }
    }

    private sealed interface Reply<out T> {
        data class Ok<T>(val value: T) : Reply<T>
        data class Failed(val error: LlmException, val retryAfterSeconds: Long?) : Reply<Nothing>
    }

    private suspend fun <T> once(request: Request, handle: (Response) -> T): T =
        suspendCancellableCoroutine { continuation: CancellableContinuation<T> ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(e)
                }

                // Runs on an OkHttp worker thread, so the blocking body read never touches the caller's thread.
                override fun onResponse(call: Call, response: Response) {
                    val result = try {
                        response.use(handle)
                    } catch (t: Throwable) {
                        continuation.resumeWithException(t)
                        return
                    }
                    continuation.resume(result)
                }
            })
        }

    companion object {
        private const val ERROR_BODY_LIMIT = 64 * 1024L
        private const val MAX_RETRY_AFTER_SECONDS = 30L
        private val RETRYABLE = setOf(LlmErrorKind.RATE_LIMIT, LlmErrorKind.SERVER, LlmErrorKind.TIMEOUT)

        /**
         * One connection pool for the app. A streamed reply may pause for a while (web searches,
         * model reasoning), so the idle read timeout is generous, and there is an overall ceiling so
         * a stuck call cannot spin forever.
         */
        private val client: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(Duration.ofSeconds(30))
                .writeTimeout(Duration.ofMinutes(1))
                .readTimeout(Duration.ofMinutes(5))
                .callTimeout(Duration.ofMinutes(30))
                // Notices a connection that died when the phone changed networks (HTTP/2 only).
                .pingInterval(Duration.ofMinutes(1))
                .build()
        }

        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        fun get(url: String, bearer: String): Request =
            Request.Builder().url(url).header("Authorization", "Bearer ${bearer.trim()}").get().build()

        /** A JSON POST that accepts either a server-sent event stream or a single JSON document back. */
        fun post(url: String, bearer: String, body: JsonObject): Request =
            Request.Builder().url(url)
                .header("Authorization", "Bearer ${bearer.trim()}")
                .header("Accept", "text/event-stream, application/json")
                .post(body.toString().toRequestBody(JSON_MEDIA))
                .build()
    }
}

private fun BufferedSource.readUtf8Bounded(limit: Long): String {
    request(limit)
    return buffer.readUtf8(minOf(buffer.size, limit))
}

internal val Response.isEventStream: Boolean
    get() = header("Content-Type")?.startsWith("text/event-stream", ignoreCase = true) == true

/**
 * Reads a server-sent event stream to its end, calling [onData] with each event's data payload.
 * Comment lines (used by providers as keep-alives) and other fields are skipped.
 */
internal fun BufferedSource.forEachSseData(onData: (String) -> Unit) {
    val data = StringBuilder()
    fun flush() {
        if (data.isNotEmpty()) {
            onData(data.toString())
            data.setLength(0)
        }
    }
    while (true) {
        val line = readUtf8Line() ?: break
        when {
            line.isEmpty() -> flush()
            line.startsWith("data:") -> {
                if (data.isNotEmpty()) data.append('\n')
                data.append(line.removePrefix("data:").removePrefix(" "))
            }
        }
    }
    flush()
}

/** Tolerant JSON reading for provider replies, which grow new fields over time. */
internal object Wire {
    val json = Json { ignoreUnknownKeys = true }

    fun parseObject(text: String): JsonObject? = try {
        json.parseToJsonElement(text) as? JsonObject
    } catch (e: SerializationException) {
        null
    }
}

internal fun JsonElement?.obj(key: String): JsonObject? = (this as? JsonObject)?.get(key) as? JsonObject

internal fun JsonElement?.arr(key: String): JsonArray? = (this as? JsonObject)?.get(key) as? JsonArray

internal fun JsonElement?.str(key: String): String? =
    ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
