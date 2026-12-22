package io.github.huh12312.travelingtrivia.llm

import io.github.huh12312.travelingtrivia.core.model.Pack
import kotlinx.coroutines.flow.Flow

enum class LlmProvider(val displayName: String) {
    ANTHROPIC("Claude (Anthropic)"),
    OPENAI("OpenAI"),
    OPENROUTER("OpenRouter"),
}

/** The player's own provider choice and key. The key is only ever sent to that provider. */
data class LlmSettings(
    val provider: LlmProvider,
    val apiKey: String,
    /** Provider model id; blank means [LlmDefaults.defaultModel] for the provider. */
    val model: String = "",
) {
    /** Leaves the key out, so settings that end up in a log or crash report do not leak it. */
    override fun toString(): String = "LlmSettings(provider=$provider, apiKey=[key hidden], model=$model)"
}

data class GenerationRequest(
    /** The theme to research, e.g. "Studio Ghibli films". */
    val themeName: String,
    /** Optional guidance from the player ("books only", "focus on seasons 1-3"). */
    val notes: String = "",
    /** Questions to write per difficulty level (easy, medium, hard, expert). */
    val perDifficulty: Int = 10,
    /** When adding to an existing theme: the current pack, so new questions do not repeat it. */
    val existing: Pack? = null,
    /** Let the model search the web for facts before writing. */
    val webResearch: Boolean = true,
    /**
     * Have the model read each new question back without being told the answer, and drop the ones
     * it answers differently or finds unfair. Costs one more model call per difficulty level.
     */
    val verify: Boolean = true,
)

sealed interface GenerationProgress {
    /** A human-readable status line, e.g. "Researching the theme…", "Writing hard questions…". */
    data class Working(val stage: Stage, val message: String) : GenerationProgress

    /**
     * Finished. [pack] holds only the newly written, validated questions (with ids that do not clash
     * with [GenerationRequest.existing]); the caller merges and saves. [dropped] counts questions
     * rejected by the validator or the second reader.
     */
    data class Done(val pack: Pack, val dropped: Int) : GenerationProgress

    data class Failed(val message: String) : GenerationProgress

    enum class Stage { RESEARCHING, WRITING, CHECKING }
}

interface QuestionGenerator {
    /**
     * Cold flow: collecting it runs one generation and ends with [GenerationProgress.Done] or
     * [GenerationProgress.Failed]. Cancelling the collector cancels the network calls.
     * Never throws for provider or network errors; those arrive as [GenerationProgress.Failed].
     */
    fun generate(settings: LlmSettings, request: GenerationRequest): Flow<GenerationProgress>
}
