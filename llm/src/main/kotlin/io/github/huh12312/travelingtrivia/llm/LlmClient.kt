package io.github.huh12312.travelingtrivia.llm

import io.github.huh12312.travelingtrivia.llm.internal.AnthropicBackend
import io.github.huh12312.travelingtrivia.llm.internal.OpenAiBackend
import io.github.huh12312.travelingtrivia.llm.internal.OpenRouterBackend
import io.github.huh12312.travelingtrivia.llm.internal.PipelineQuestionGenerator
import io.github.huh12312.travelingtrivia.llm.internal.ProviderBackend
import io.github.huh12312.travelingtrivia.llm.internal.keyProblem
import io.github.huh12312.travelingtrivia.llm.internal.toLlmException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Per-provider defaults shown in the settings screen. */
object LlmDefaults {
    /** The model used when [LlmSettings.model] is blank. */
    fun defaultModel(provider: LlmProvider): String = when (provider) {
        LlmProvider.ANTHROPIC -> "claude-opus-5-6"
        LlmProvider.OPENAI -> "gpt-6.3-astra"
        LlmProvider.OPENROUTER -> "anthropic/claude-opus-5.6"
    }

    /** A short pointer to where a player creates a key for [provider]. */
    fun keyHint(provider: LlmProvider): String = when (provider) {
        LlmProvider.ANTHROPIC -> "platform.claude.com → API keys"
        LlmProvider.OPENAI -> "platform.openai.com → API keys"
        LlmProvider.OPENROUTER -> "openrouter.ai → Keys"
    }

    /** [LlmSettings.model] with the provider default filled in when it is blank. */
    fun resolvedModel(settings: LlmSettings): String =
        settings.model.trim().ifEmpty { defaultModel(settings.provider) }
}

/** Why a provider call failed, for UIs that want to react (for example, jump to the key field on [AUTH]). */
enum class LlmErrorKind {
    /** The key was rejected (HTTP 401/403). */
    AUTH,

    /** Out of credit, over a spending limit, or no payment method. */
    BILLING,

    RATE_LIMIT,

    /** The model id is unknown to the provider or not available to this key. */
    MODEL_NOT_FOUND,

    /** The provider or model declined the request on content grounds. */
    REFUSAL,

    /** No connection, DNS failure, connection reset. */
    NETWORK,

    TIMEOUT,

    /** The provider is overloaded or returned a 5xx. */
    SERVER,

    /** The provider rejected the request as malformed or unsupported for this model. */
    BAD_REQUEST,

    /** The reply was cut off or was not the JSON that was asked for. */
    BAD_OUTPUT,

    /** This model cannot search the web. */
    NO_WEB_SEARCH,

    UNKNOWN,
}

/**
 * A provider failure with a message that is safe to show to the player: plain language, and never
 * containing the API key.
 */
class LlmException(val kind: LlmErrorKind, message: String) : Exception(message)

/** Key checks and model discovery for the settings screen. Obtain one from [QuestionGenerators.client]. */
interface LlmClient {
    /**
     * Makes one cheap authenticated call to check that the key works. Fails with an [LlmException]
     * whose message can be shown as-is. Does not spend model tokens.
     */
    suspend fun testKey(settings: LlmSettings): Result<Unit>

    /**
     * Model ids the key can use, sorted, for a model picker. OpenRouter returns several hundred, so
     * the picker should filter as the player types.
     */
    suspend fun listModels(settings: LlmSettings): Result<List<String>>
}

/**
 * Where each provider is reached. The defaults are the real services; tests point these at a local
 * fake server.
 */
data class LlmEndpoints(
    val anthropicBaseUrl: String = "https://api.anthropic.com",
    val openAiBaseUrl: String = "https://api.openai.com/v1",
    val openRouterBaseUrl: String = "https://openrouter.ai/api/v1",
    /** Automatic retries for rate limits and server errors, per call. */
    val maxRetries: Int = 2,
)

/** Entry point for the app: creates the generator and the settings-screen client. */
object QuestionGenerators {
    /**
     * A [QuestionGenerator] that picks the provider from [LlmSettings.provider] on each call. It
     * holds no key and no connection between calls, so one instance can live for the whole app.
     */
    fun create(endpoints: LlmEndpoints = LlmEndpoints()): QuestionGenerator =
        PipelineQuestionGenerator(retryDelayMillis = if (endpoints.maxRetries > 0) 3_000 else null) { backendFor(it, endpoints) }

    /** An [LlmClient] that picks the provider from [LlmSettings.provider] on each call. */
    fun client(endpoints: LlmEndpoints = LlmEndpoints()): LlmClient = DispatchingClient { backendFor(it, endpoints) }

    internal fun backendFor(provider: LlmProvider, endpoints: LlmEndpoints): ProviderBackend = when (provider) {
        LlmProvider.ANTHROPIC -> AnthropicBackend(endpoints.anthropicBaseUrl, endpoints.maxRetries)
        LlmProvider.OPENAI -> OpenAiBackend(endpoints.openAiBaseUrl, endpoints.maxRetries)
        LlmProvider.OPENROUTER -> OpenRouterBackend(endpoints.openRouterBaseUrl, endpoints.maxRetries)
    }

    internal class DispatchingClient(private val backendFor: (LlmProvider) -> ProviderBackend) : LlmClient {
        override suspend fun testKey(settings: LlmSettings): Result<Unit> =
            guarded(settings) { backendFor(settings.provider).testKey(settings) }

        override suspend fun listModels(settings: LlmSettings): Result<List<String>> =
            guarded(settings) { backendFor(settings.provider).listModels(settings).distinct().sorted() }

        // Callers are usually on Android's main thread. Building an HTTP client is slow, and closing one
        // closes TLS sockets, which Android forbids there (NetworkOnMainThreadException).
        private suspend fun <T> guarded(settings: LlmSettings, block: suspend () -> T): Result<T> = try {
            keyProblem(settings)?.let { throw LlmException(LlmErrorKind.AUTH, it) }
            Result.success(withContext(Dispatchers.IO) { block() })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e.toLlmException(settings))
        }
    }
}
