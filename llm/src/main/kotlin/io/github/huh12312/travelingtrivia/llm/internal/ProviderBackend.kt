package io.github.huh12312.travelingtrivia.llm.internal

import io.github.huh12312.travelingtrivia.llm.LlmException
import io.github.huh12312.travelingtrivia.llm.LlmSettings
import kotlinx.serialization.json.JsonObject

/**
 * One provider's wire protocol. Implementations report every failure as an [LlmException] and
 * honour coroutine cancellation by cancelling the HTTP call in flight.
 */
internal interface ProviderBackend {
    /** A cheap authenticated call; returns normally when the key works. */
    suspend fun testKey(settings: LlmSettings)

    suspend fun listModels(settings: LlmSettings): List<String>

    /** Starts one generation run. May make a cheap call to confirm the key and model up front. */
    suspend fun open(settings: LlmSettings): ProviderSession
}

/** The model calls one generation needs. Closed when the run ends, however it ends. */
internal interface ProviderSession : AutoCloseable {
    /**
     * Researches with the provider's web search and returns the model's plain-text answer.
     * Throws [LlmException] with kind NO_WEB_SEARCH when the model cannot search.
     */
    suspend fun research(system: String, user: String): String

    /**
     * Returns the model's reply as JSON text. [schema] is enforced by the provider where the model
     * supports structured output; the prompt describes the same shape for models that do not.
     */
    suspend fun write(system: String, user: String, schema: JsonObject): String
}
