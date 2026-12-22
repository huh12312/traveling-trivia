package io.github.huh12312.travelingtrivia.llm.internal

import io.github.huh12312.travelingtrivia.llm.LlmErrorKind
import io.github.huh12312.travelingtrivia.llm.LlmException
import io.github.huh12312.travelingtrivia.llm.LlmSettings
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Response

/**
 * OpenRouter through its chat completions API (`POST /api/v1/chat/completions`): the
 * `openrouter:web_search` server tool for research (the older `web` plugin and `:online` suffix are
 * deprecated) and `response_format` JSON-schema structured output for writing.
 *
 * OpenRouter fronts hundreds of models with uneven feature support, so the write prompt also
 * describes the JSON shape in words and the reply is parsed leniently: a model whose provider
 * ignores `response_format` still produces a usable batch.
 */
internal class OpenRouterBackend(
    baseUrl: String,
    maxRetries: Int,
    retryBaseMillis: Long = 1_500,
) : ProviderBackend {
    private val base = baseUrl.trimEnd('/')
    private val http = HttpTransport(maxRetries, retryBaseMillis)

    /** `GET /models` answers without a key, so the key check uses the endpoint that describes the key itself. */
    override suspend fun testKey(settings: LlmSettings) {
        val context = CallContext(settings)
        http.send(HttpTransport.get("$base/key", settings.apiKey), context::httpError) { }
    }

    override suspend fun listModels(settings: LlmSettings): List<String> {
        val context = CallContext(settings)
        return http.send(HttpTransport.get("$base/models", settings.apiKey), context::httpError) { response ->
            Wire.parseObject(response.body.string()).arr("data").orEmpty().mapNotNull { it.str("id") }
        }
    }

    override suspend fun open(settings: LlmSettings): ProviderSession = Session(CallContext(settings))

    private inner class Session(private val context: CallContext) : ProviderSession {
        override suspend fun research(system: String, user: String): String = try {
            complete(system, user) {
                putJsonArray("tools") {
                    addJsonObject {
                        put("type", "openrouter:web_search")
                        // Ceilings on searches (and so on search fees) for one fact sheet. Claude's
                        // own search, used for Claude models, is only documented to honour max_uses.
                        putJsonObject("parameters") {
                            put("max_uses", MAX_SEARCHES)
                            put("max_total_results", MAX_SEARCH_RESULTS)
                        }
                    }
                }
            }
        } catch (e: LlmException) {
            // 404 also means "no endpoint of this model takes tools". Writing needs no tools, and if
            // the model really does not exist the first write says so.
            throw if (e.kind == LlmErrorKind.MODEL_NOT_FOUND) context.failure(LlmErrorKind.NO_WEB_SEARCH) else e
        }

        override suspend fun write(system: String, user: String, schema: JsonObject): String = complete(system, user) {
            putJsonObject("response_format") {
                put("type", "json_schema")
                putJsonObject("json_schema") {
                    put("name", Prompts.SCHEMA_NAME)
                    put("strict", true)
                    put("schema", schema)
                }
            }
        }

        private suspend fun complete(system: String, user: String, extras: JsonObjectBuilder.() -> Unit): String {
            fun body(capTokens: Boolean) = buildJsonObject {
                put("model", context.model)
                putJsonArray("messages") {
                    addJsonObject { put("role", "system"); put("content", system) }
                    addJsonObject { put("role", "user"); put("content", user) }
                }
                if (capTokens) put("max_completion_tokens", MAX_COMPLETION_TOKENS)
                put("stream", true)
                extras()
            }
            return try {
                post(body(capTokens = true))
            } catch (e: LlmException) {
                // The cap suits current models. One with a smaller output limit may reject it, or
                // OpenRouter may find no endpoint allowing that length (404), so try once more
                // with the provider's own default.
                if (e.kind != LlmErrorKind.BAD_REQUEST && e.kind != LlmErrorKind.MODEL_NOT_FOUND) throw e
                post(body(capTokens = false))
            }
        }

        private suspend fun post(body: JsonObject): String =
            http.send(HttpTransport.post("$base/chat/completions", context.apiKey, body), context::httpError) { response ->
                if (response.isEventStream) streamed(response) else whole(response)
            }

        private fun streamed(response: Response): String {
            val text = StringBuilder()
            var finish: String? = null
            var refusal: String? = null
            var done = false
            response.body.source().forEachSseData { data ->
                if (data.trim() == "[DONE]") {
                    done = true
                    return@forEachSseData
                }
                val chunk = Wire.parseObject(data) ?: return@forEachSseData
                // Failures after the stream has opened arrive as an event, with the status already 200.
                chunk.obj("error")?.let { throw context.bodyError(it) }
                val choice = chunk.arr("choices")?.firstOrNull()
                val delta = choice.obj("delta")
                delta.str("content")?.let(text::append)
                delta.str("refusal")?.let { refusal = (refusal.orEmpty()) + it }
                choice.str("finish_reason")?.let { finish = it }
            }
            if (!done && finish == null) throw context.failure(LlmErrorKind.NETWORK)
            return finished(text.toString(), finish, refusal)
        }

        private fun whole(response: Response): String {
            val root = Wire.parseObject(response.body.string()) ?: throw context.failure(LlmErrorKind.BAD_OUTPUT)
            root.obj("error")?.let { throw context.bodyError(it) }
            val choice = root.arr("choices")?.firstOrNull()
            choice.obj("error")?.let { throw context.bodyError(it) }
            val message = choice.obj("message")
            return finished(contentText(message?.get("content")), choice.str("finish_reason"), message.str("refusal"))
        }

        /** `content` is a string, or a list of typed parts on some models. */
        private fun contentText(content: JsonElement?): String = when (content) {
            is JsonPrimitive -> content.takeIf { it.isString }?.content.orEmpty()
            is JsonArray -> content.joinToString("") { it.str("text").orEmpty() }
            else -> ""
        }

        private fun finished(text: String, finish: String?, refusal: String?): String {
            if (!refusal.isNullOrBlank() && text.isBlank()) throw context.failure(LlmErrorKind.REFUSAL, refusal)
            when (finish) {
                "content_filter" -> throw context.failure(LlmErrorKind.REFUSAL)
                "length" -> throw context.failure(LlmErrorKind.BAD_OUTPUT)
                "error" -> throw context.failure(LlmErrorKind.SERVER)
            }
            if (text.isBlank()) throw context.failure(LlmErrorKind.BAD_OUTPUT)
            return text
        }

        override fun close() = Unit
    }

    private companion object {
        /** Room for a full batch plus the model's reasoning; current models allow well over this. */
        const val MAX_COMPLETION_TOKENS = 32_000
        const val MAX_SEARCHES = 10
        const val MAX_SEARCH_RESULTS = 40
    }
}

/** Maps an OpenRouter error reply (`{"error": {"code", "message", "metadata"}}`). */
private fun CallContext.httpError(status: Int, body: String): LlmException {
    val error = Wire.parseObject(body).obj("error")
    return classify(status, error)
}

/** Maps an error object delivered inside a 200 reply, where `code` carries the status. */
private fun CallContext.bodyError(error: JsonObject): LlmException =
    classify(error.str("code")?.toIntOrNull() ?: 0, error)

private fun CallContext.classify(status: Int, error: JsonObject?): LlmException {
    val message = error.str("message")
    return when (status) {
        401 -> failure(LlmErrorKind.AUTH)
        402 -> failure(LlmErrorKind.BILLING)
        // 403 covers a key without permission, input flagged by moderation, and a model's refusal.
        403 -> {
            val metadata = error.obj("metadata")
            val declined = metadata?.containsKey("reasons") == true || metadata.str("error_type") in DECLINED
            failure(if (declined) LlmErrorKind.REFUSAL else LlmErrorKind.AUTH)
        }
        404 -> failure(LlmErrorKind.MODEL_NOT_FOUND, message)
        408, 504 -> failure(LlmErrorKind.TIMEOUT)
        429 -> failure(LlmErrorKind.RATE_LIMIT)
        in 500..599 -> failure(LlmErrorKind.SERVER, message)
        400 -> failure(LlmErrorKind.BAD_REQUEST, message)
        else -> failure(LlmErrorKind.UNKNOWN, message)
    }
}

private val DECLINED = setOf("refusal", "content_policy_violation")
