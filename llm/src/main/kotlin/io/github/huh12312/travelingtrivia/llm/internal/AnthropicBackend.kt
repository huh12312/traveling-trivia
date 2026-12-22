package io.github.huh12312.travelingtrivia.llm.internal

import com.anthropic.client.AnthropicClientAsync
import com.anthropic.client.okhttp.AnthropicOkHttpClientAsync
import com.anthropic.core.JsonValue
import com.anthropic.core.LogLevel
import com.anthropic.core.http.AsyncStreamResponse
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.BadRequestException
import com.anthropic.errors.GatewayTimeoutException
import com.anthropic.errors.InternalServerException
import com.anthropic.errors.NotFoundException
import com.anthropic.errors.PaymentRequiredException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.RequestTimeoutException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.helpers.BetaMessageAccumulator
import com.anthropic.models.EnforcedSpendLimitReachedException
import com.anthropic.models.ErrorType
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaContentBlock
import com.anthropic.models.beta.messages.BetaJsonOutputFormat
import com.anthropic.models.beta.messages.BetaMessage
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaRawMessageStreamEvent
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.BetaThinkingConfigAdaptive
import com.anthropic.models.beta.messages.BetaWebSearchTool20250305
import com.anthropic.models.beta.messages.BetaWebSearchTool20260318
import com.anthropic.models.beta.messages.MessageCreateParams
import com.anthropic.models.models.ModelInfo
import com.anthropic.models.models.ModelListParams
import io.github.huh12312.travelingtrivia.llm.LlmErrorKind
import io.github.huh12312.travelingtrivia.llm.LlmException
import io.github.huh12312.travelingtrivia.llm.LlmSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.future.await
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.util.Optional
import java.util.concurrent.CompletionException
import java.util.concurrent.ExecutionException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.jvm.optionals.getOrNull

/**
 * Claude through the official Anthropic SDK (Messages API, beta surface).
 *
 * - Research uses the server-side web search tool; the API runs the searches and may pause a long
 *   turn (`pause_turn`), which is resumed by sending the conversation back unchanged.
 * - Writing uses structured output (`output_config.format`), so a reply that ends normally is valid
 *   JSON for the schema.
 * - Requests are streamed and the SDK assembles the final message: a batch can take minutes and a
 *   long silent request is what gets dropped on a mobile network.
 * - The async client is used because its calls can be cancelled from outside, which is how
 *   coroutine cancellation reaches the socket.
 * - Thinking is adaptive with an explicit effort, and refusals opt into the server-side fallback
 *   (`fallbacks: "default"`), which re-runs a declined request on the model Anthropic recommends.
 *
 * What a model supports is read from the Models API at the start of a run, so a model id the player
 * typed in gets a request it accepts.
 */
internal class AnthropicBackend(
    private val baseUrl: String,
    private val maxRetries: Int,
) : ProviderBackend {

    private fun client(settings: LlmSettings): AnthropicClientAsync =
        AnthropicOkHttpClientAsync.builder()
            .apiKey(settings.apiKey.trim())
            .baseUrl(baseUrl)
            .maxRetries(maxRetries)
            // Otherwise read from the ANTHROPIC_LOG environment variable; prompts do not belong in logs.
            .logLevel(LogLevel.OFF)
            .build()

    override suspend fun testKey(settings: LlmSettings) {
        listModels(settings)
    }

    override suspend fun listModels(settings: LlmSettings): List<String> {
        val context = CallContext(settings)
        val client = client(settings)
        try {
            val ids = mutableListOf<String>()
            var page = client.models().list(ModelListParams.builder().limit(MODELS_PAGE_SIZE).build()).await()
            while (true) {
                ids += page.items().map { it.id() }
                if (!page.hasNextPage()) break
                page = page.nextPage().await()
            }
            return ids
        } catch (e: Exception) {
            throw context.mapped(e)
        } finally {
            client.close()
        }
    }

    override suspend fun open(settings: LlmSettings): ProviderSession {
        val context = CallContext(settings)
        val client = client(settings)
        try {
            // One cheap call that proves the key and the model id before any tokens are spent, and
            // says what the model can do.
            val info = client.models().retrieve(context.model).await()
            return Session(client, context, Capabilities.of(context.model, info))
        } catch (e: Exception) {
            client.close()
            throw context.mapped(e)
        }
    }

    /** The request features that differ between Claude models. */
    private data class Capabilities(
        val adaptiveThinking: Boolean,
        val effort: Boolean,
        val structuredOutput: Boolean,
        val webSearch: Boolean,
        /** Web search with built-in result filtering; needs Claude 4.6 or later. */
        val filteredWebSearch: Boolean,
        /** Server-side refusal fallback is offered for this model family. */
        val refusalFallback: Boolean,
        val maxTokens: Long,
    ) {
        companion object {
            private val versioned = Regex("""^claude-(opus|sonnet|haiku)-(\d+)(?:-(\d{1,2}))?(?:-.*)?$""")
            private val fallbackFamilies =
                listOf("claude-opus-5", "claude-fable-5", "claude-mythos-5", "claude-sonnet-5-5", "claude-sonnet-5-6")

            fun of(model: String, info: ModelInfo): Capabilities {
                val recent = isClaude46OrLater(model)
                val caps = info.capabilities().getOrNull()
                // A field the API did not send reads as "unknown", and falls back to the model's generation.
                fun known(read: () -> Boolean): Boolean = caps?.let { runCatching(read).getOrNull() } ?: recent
                return Capabilities(
                    adaptiveThinking = known { caps!!.thinking().types().adaptive().supported() },
                    effort = known { caps!!.effort().supported() },
                    structuredOutput = caps?.let { runCatching { it.structuredOutputs().supported() }.getOrNull() } ?: true,
                    webSearch = caps?.let { runCatching { it.serverTools().webSearch().supported() }.getOrNull() } ?: true,
                    filteredWebSearch = recent,
                    refusalFallback = fallbackFamilies.any { model.startsWith(it) },
                    maxTokens = minOf(MAX_TOKENS, info.maxTokens().getOrNull() ?: if (recent) MAX_TOKENS else LEGACY_MAX_TOKENS),
                )
            }

            /** Unrecognised ids are taken to be newer than this code, not older. */
            private fun isClaude46OrLater(model: String): Boolean {
                if (model.startsWith("claude-3") || model.startsWith("claude-2")) return false
                val match = versioned.matchEntire(model) ?: return true
                val major = match.groupValues[2].toInt()
                val minor = match.groupValues[3].toIntOrNull() ?: 0
                return major > 4 || (major == 4 && minor >= 6)
            }
        }
    }

    private class Session(
        private val client: AnthropicClientAsync,
        private val context: CallContext,
        private val caps: Capabilities,
    ) : ProviderSession {

        override suspend fun research(system: String, user: String): String {
            if (!caps.webSearch) throw context.failure(LlmErrorKind.NO_WEB_SEARCH)
            val params = base(system, user, BetaOutputConfig.Effort.MEDIUM, format = null)
            if (caps.filteredWebSearch) {
                params.addTool(BetaWebSearchTool20260318.builder().maxUses(MAX_SEARCHES).build())
            } else {
                params.addTool(BetaWebSearchTool20250305.builder().maxUses(MAX_SEARCHES).build())
            }

            val blocks = mutableListOf<BetaContentBlock>()
            var resumes = 0
            while (true) {
                val message = stream(params.build())
                blocks += message.content()
                val stop = message.stopReason().getOrNull()
                when {
                    stop == BetaStopReason.REFUSAL -> throw refusal(message)
                    stop == BetaStopReason.PAUSE_TURN && resumes < MAX_RESUMES -> {
                        // The server paused a long search loop. Sending the turn back as-is resumes it;
                        // the container holds the search tool's working state between requests.
                        resumes++
                        params.addMessage(message)
                        message.container().ifPresent { params.container(it.id()) }
                    }
                    else -> break
                }
            }
            // A failed search is reported inside a normal 200 reply. When none worked, the "fact
            // sheet" is only the model's memory, and the player should not be told it was researched.
            val searches = blocks.filter { it.isWebSearchToolResult() }.map { it.asWebSearchToolResult().content() }
            if (searches.isNotEmpty() && searches.all { it.isError() }) throw context.failure(LlmErrorKind.UNKNOWN)
            // The fact sheet is what the model wrote after its last search; text before that is
            // narration. A fallback block only marks where another model carried on.
            val lastTool = blocks.indexOfLast {
                !(it.isText() || it.isThinking() || it.isRedactedThinking() || it.isFallback())
            }
            val answer = blocks.drop(lastTool + 1).text().ifBlank { blocks.text() }
            if (answer.isBlank()) throw context.failure(LlmErrorKind.BAD_OUTPUT)
            return answer
        }

        override suspend fun write(system: String, user: String, schema: JsonObject): String {
            val format = if (caps.structuredOutput) {
                val properties = BetaJsonOutputFormat.Schema.builder()
                schema.forEach { (key, value) -> properties.putAdditionalProperty(key, JsonValue.from(value.toPlain())) }
                BetaJsonOutputFormat.builder().schema(properties.build()).build()
            } else {
                null
            }
            val message = stream(base(system, user, BetaOutputConfig.Effort.HIGH, format).build())
            when (message.stopReason().getOrNull()) {
                BetaStopReason.REFUSAL -> throw refusal(message)
                // Cut off, or the output never matched the schema: discard it. Asking again can succeed.
                BetaStopReason.MAX_TOKENS, BetaStopReason.SCHEMA_ENFORCEMENT_FAILED ->
                    throw context.failure(LlmErrorKind.BAD_OUTPUT)
            }
            // The JSON is the last text block.
            val text = message.content().lastOrNull { it.isText() }?.asText()?.text().orEmpty()
            if (text.isBlank()) throw context.failure(LlmErrorKind.BAD_OUTPUT)
            return text
        }

        private fun base(
            system: String,
            user: String,
            effort: BetaOutputConfig.Effort,
            format: BetaJsonOutputFormat?,
        ): MessageCreateParams.Builder {
            val params = MessageCreateParams.builder()
                .model(context.model)
                .maxTokens(caps.maxTokens)
                .system(system)
                .addUserMessage(user)
            if (caps.adaptiveThinking) params.thinking(BetaThinkingConfigAdaptive.builder().build())
            if (caps.effort || format != null) {
                val output = BetaOutputConfig.builder()
                if (caps.effort) output.effort(effort)
                if (format != null) output.format(format)
                params.outputConfig(output.build())
            }
            if (caps.refusalFallback) {
                params.fallbacksDefault().addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
            }
            return params
        }

        /** Streams one request and returns the message the SDK assembled from its events. */
        private suspend fun stream(params: MessageCreateParams): BetaMessage = try {
            // The SDK limits silence on an open stream but not its total length.
            withTimeoutOrNull(MAX_STREAM_MILLIS) { collect(params) } ?: throw context.failure(LlmErrorKind.TIMEOUT)
        } catch (e: Exception) {
            throw context.mapped(e)
        }

        private suspend fun collect(params: MessageCreateParams): BetaMessage =
            suspendCancellableCoroutine { continuation ->
                val accumulator = BetaMessageAccumulator.create()
                val response = client.beta().messages().createStreaming(params)
                // Runs on the cancelling thread, often Android's main thread, where touching a
                // socket throws; so close from a background thread.
                continuation.invokeOnCancellation { Dispatchers.IO.asExecutor().execute { response.close() } }
                response.subscribe(object : AsyncStreamResponse.Handler<BetaRawMessageStreamEvent> {
                    override fun onNext(value: BetaRawMessageStreamEvent) {
                        accumulator.accumulate(value)
                    }

                    override fun onComplete(error: Optional<Throwable>) {
                        val failure = error.getOrNull()
                        if (failure != null) {
                            continuation.resumeWithException(failure)
                            return
                        }
                        val message = try {
                            accumulator.message()
                        } catch (e: IllegalStateException) {
                            // The stream ended before its closing event: the connection was cut.
                            continuation.resumeWithException(IOException("stream ended early", e))
                            return
                        }
                        continuation.resume(message)
                    }
                })
            }

        private fun refusal(message: BetaMessage): LlmException =
            context.failure(LlmErrorKind.REFUSAL, message.stopDetails().flatMap { it.explanation() }.getOrNull())

        override fun close() = client.close()
    }

    private companion object {
        /** Streaming removes the timeout concern, so leave room for thinking plus a full batch. */
        const val MAX_TOKENS = 64_000L
        const val LEGACY_MAX_TOKENS = 8_192L
        const val MAX_SEARCHES = 10L
        const val MAX_RESUMES = 5
        const val MAX_STREAM_MILLIS = 30 * 60_000L
        const val MODELS_PAGE_SIZE = 1_000L
    }
}

private fun List<BetaContentBlock>.text(): String =
    filter { it.isText() }.joinToString("") { it.asText().text() }.trim()

/** kotlinx JSON to the plain maps, lists and scalars the SDK's [JsonValue] is built from. */
private fun JsonElement.toPlain(): Any? = when (this) {
    is JsonNull -> null
    is JsonObject -> mapValues { it.value.toPlain() }
    is JsonArray -> map { it.toPlain() }
    is JsonPrimitive -> if (isString) content else booleanOrNull ?: longOrNull ?: doubleOrNull ?: content
}

/** Maps SDK exceptions, most specific first, to the player-facing error. */
private fun CallContext.mapped(error: Throwable): Throwable {
    var e = error
    while ((e is CompletionException || e is ExecutionException) && e.cause != null) e = e.cause!!
    return when (e) {
        is CancellationException -> e
        is LlmException -> e
        is UnauthorizedException, is PermissionDeniedException -> failure(LlmErrorKind.AUTH)
        is PaymentRequiredException, is EnforcedSpendLimitReachedException -> failure(LlmErrorKind.BILLING)
        is NotFoundException -> failure(LlmErrorKind.MODEL_NOT_FOUND)
        is RateLimitException -> failure(LlmErrorKind.RATE_LIMIT)
        is RequestTimeoutException, is GatewayTimeoutException -> failure(LlmErrorKind.TIMEOUT)
        is InternalServerException -> failure(LlmErrorKind.SERVER)
        is BadRequestException ->
            if (e.type().getOrNull() == ErrorType.BILLING_ERROR) failure(LlmErrorKind.BILLING)
            else failure(LlmErrorKind.BAD_REQUEST, e.apiMessage().getOrNull())
        // Errors delivered inside an open stream carry no HTTP status, only the API's error type.
        is AnthropicServiceException -> when (e.type().getOrNull()) {
            ErrorType.AUTHENTICATION_ERROR, ErrorType.PERMISSION_ERROR -> failure(LlmErrorKind.AUTH)
            ErrorType.BILLING_ERROR -> failure(LlmErrorKind.BILLING)
            ErrorType.NOT_FOUND_ERROR -> failure(LlmErrorKind.MODEL_NOT_FOUND)
            ErrorType.RATE_LIMIT_ERROR ->
                if (e.errorCode().getOrNull() == "enforced_spend_limit_reached") failure(LlmErrorKind.BILLING)
                else failure(LlmErrorKind.RATE_LIMIT)
            ErrorType.TIMEOUT_ERROR -> failure(LlmErrorKind.TIMEOUT)
            ErrorType.OVERLOADED_ERROR, ErrorType.API_ERROR -> failure(LlmErrorKind.SERVER)
            ErrorType.INVALID_REQUEST_ERROR -> failure(LlmErrorKind.BAD_REQUEST, e.apiMessage().getOrNull())
            else -> if (e.statusCode() >= 500) failure(LlmErrorKind.SERVER) else failure(LlmErrorKind.UNKNOWN, e.apiMessage().getOrNull())
        }
        is AnthropicIoException -> failure((e.cause as? IOException)?.ioKind() ?: LlmErrorKind.NETWORK)
        is IOException -> failure(e.ioKind())
        else -> failure(LlmErrorKind.UNKNOWN, "${e::class.java.simpleName}: ${e.message.orEmpty()}")
    }
}
