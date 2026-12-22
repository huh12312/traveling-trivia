package io.github.huh12312.travelingtrivia.llm.internal

import io.github.huh12312.travelingtrivia.llm.LlmErrorKind
import io.github.huh12312.travelingtrivia.llm.LlmException
import io.github.huh12312.travelingtrivia.llm.LlmSettings
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Response

/**
 * OpenAI through the Responses API (`POST /v1/responses`): the built-in `web_search` tool for
 * research and `text.format` JSON-schema structured output for writing.
 *
 * Replies are requested as a stream so the connection carries traffic during a long search or
 * reasoning pause (idle connections get dropped on mobile networks); only the final event, which
 * holds the whole response object, is used.
 *
 * No output-token cap and no reasoning effort are sent: the model's own maximum and default apply,
 * which keeps the request valid for whatever model id the player has typed in.
 */
internal class OpenAiBackend(
    baseUrl: String,
    maxRetries: Int,
    retryBaseMillis: Long = 1_500,
) : ProviderBackend {
    private val base = baseUrl.trimEnd('/')
    private val http = HttpTransport(maxRetries, retryBaseMillis)

    override suspend fun testKey(settings: LlmSettings) {
        listModels(settings)
    }

    override suspend fun listModels(settings: LlmSettings): List<String> {
        val context = CallContext(settings)
        val ids = http.send(HttpTransport.get("$base/models", settings.apiKey), context::httpError) { response ->
            Wire.parseObject(response.body.string()).arr("data").orEmpty().mapNotNull { it.str("id") }
        }
        // The list mixes in speech, image and embedding models that cannot write questions.
        return ids.filterNot { id -> NOT_TEXT.any { it in id } }.ifEmpty { ids }
    }

    override suspend fun open(settings: LlmSettings): ProviderSession = Session(CallContext(settings))

    private inner class Session(private val context: CallContext) : ProviderSession {
        override suspend fun research(system: String, user: String): String =
            create(buildJsonObject {
                common(system, user)
                putJsonArray("tools") { addJsonObject { put("type", "web_search") } }
                // Each search is billed; opening a result page also counts towards this.
                put("max_tool_calls", MAX_TOOL_CALLS)
            })

        override suspend fun write(system: String, user: String, schema: JsonObject): String =
            create(buildJsonObject {
                common(system, user)
                putJsonObject("text") {
                    putJsonObject("format") {
                        put("type", "json_schema")
                        put("name", Prompts.SCHEMA_NAME)
                        put("strict", true)
                        put("schema", schema)
                    }
                }
            })

        private fun JsonObjectBuilder.common(system: String, user: String) {
            put("model", context.model)
            put("instructions", system)
            put("input", user)
            // Nothing here needs to be retrievable later, so do not keep it on OpenAI's side.
            put("store", false)
            put("stream", true)
        }

        private suspend fun create(body: JsonObject): String =
            http.send(HttpTransport.post("$base/responses", context.apiKey, body), context::httpError) { response ->
                text(finalResponse(response))
            }

        /** The complete response object, from the stream's closing event or from a plain JSON body. */
        private fun finalResponse(response: Response): JsonObject {
            if (!response.isEventStream) {
                return Wire.parseObject(response.body.string()) ?: throw context.failure(LlmErrorKind.BAD_OUTPUT)
            }
            var final: JsonObject? = null
            response.body.source().forEachSseData { data ->
                val event = Wire.parseObject(data) ?: return@forEachSseData
                when (event.str("type")) {
                    "response.completed", "response.incomplete", "response.failed" -> final = event.obj("response")
                    "error" -> throw context.codeError(event.str("code"), event.str("message"))
                }
            }
            // A stream that ends without a closing event was cut off in transit.
            return final ?: throw context.failure(LlmErrorKind.NETWORK)
        }

        private fun text(response: JsonObject): String {
            when (response.str("status")) {
                "failed" -> response.obj("error").let { throw context.codeError(it.str("code"), it.str("message")) }
                "incomplete" -> throw when (response.obj("incomplete_details").str("reason")) {
                    "content_filter" -> context.failure(LlmErrorKind.REFUSAL)
                    else -> context.failure(LlmErrorKind.BAD_OUTPUT)
                }
            }
            // The answer is the last assistant message; earlier items are reasoning and search calls.
            val message = response.arr("output").orEmpty().lastOrNull { it.str("type") == "message" }
            val parts = message.arr("content").orEmpty()
            parts.firstOrNull { it.str("type") == "refusal" }?.let {
                throw context.failure(LlmErrorKind.REFUSAL, it.str("refusal"))
            }
            val text = parts.filter { it.str("type") == "output_text" }.joinToString("") { it.str("text").orEmpty() }
            if (text.isBlank()) throw context.failure(LlmErrorKind.BAD_OUTPUT)
            return text
        }

        override fun close() = Unit
    }

    private companion object {
        const val MAX_TOOL_CALLS = 20

        val NOT_TEXT = listOf(
            "embedding", "whisper", "tts", "dall-e", "image", "audio", "realtime", "transcribe",
            "moderation", "sora", "babbage", "davinci",
        )
    }
}

/** Maps an OpenAI error reply (`{"error": {"message", "type", "param", "code"}}`) by status and code. */
private fun CallContext.httpError(status: Int, body: String): LlmException {
    val error = Wire.parseObject(body).obj("error")
    val code = error.str("code")
    val type = error.str("type")
    val message = error.str("message")
    return when {
        status == 401 -> failure(LlmErrorKind.AUTH)
        status == 402 || code in BILLING_CODES || type == "insufficient_quota" -> failure(LlmErrorKind.BILLING)
        status == 403 -> failure(LlmErrorKind.AUTH)
        status == 404 || code == "model_not_found" -> failure(LlmErrorKind.MODEL_NOT_FOUND)
        status == 429 -> failure(LlmErrorKind.RATE_LIMIT)
        status == 408 || status == 504 -> failure(LlmErrorKind.TIMEOUT)
        status >= 500 -> failure(LlmErrorKind.SERVER)
        else -> failure(LlmErrorKind.BAD_REQUEST, message)
    }
}

/** Maps an error reported inside a 200 reply (a failed response, or an `error` stream event). */
private fun CallContext.codeError(code: String?, message: String?): LlmException = when (code) {
    "rate_limit_exceeded", "slow_down" -> failure(LlmErrorKind.RATE_LIMIT)
    in BILLING_CODES -> failure(LlmErrorKind.BILLING)
    "model_not_found" -> failure(LlmErrorKind.MODEL_NOT_FOUND)
    "server_error", "server_is_overloaded" -> failure(LlmErrorKind.SERVER)
    else -> failure(LlmErrorKind.UNKNOWN, message)
}

// Billing problems share HTTP 429 with rate limits; only the code tells them apart.
private val BILLING_CODES = setOf(
    "insufficient_quota",
    "credit_balance_exhausted",
    "organization_spend_limit_exceeded",
    "project_spend_limit_exceeded",
    "api_key_spend_limit_exceeded",
    "organization_usage_limit_exceeded",
)
