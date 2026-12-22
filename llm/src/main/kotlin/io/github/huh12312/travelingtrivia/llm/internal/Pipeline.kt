package io.github.huh12312.travelingtrivia.llm.internal

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.llm.GenerationProgress
import io.github.huh12312.travelingtrivia.llm.GenerationProgress.Stage
import io.github.huh12312.travelingtrivia.llm.GenerationRequest
import io.github.huh12312.travelingtrivia.llm.LlmErrorKind
import io.github.huh12312.travelingtrivia.llm.LlmException
import io.github.huh12312.travelingtrivia.llm.LlmProvider
import io.github.huh12312.travelingtrivia.llm.LlmSettings
import io.github.huh12312.travelingtrivia.llm.QuestionGenerator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlin.math.ceil

/** Research, write, check: the provider-independent part of generating a pack. */
internal class PipelineQuestionGenerator(
    /** Wait before repeating a step whose connection or stream broke; null never repeats one. */
    private val retryDelayMillis: Long? = null,
    private val backendFor: (LlmProvider) -> ProviderBackend,
) : QuestionGenerator {

    override fun generate(settings: LlmSettings, request: GenerationRequest): Flow<GenerationProgress> = flow {
        val context = CallContext(settings)
        val problem = invalidInput(settings, request)
        if (problem != null) {
            emit(GenerationProgress.Failed(problem))
            return@flow
        }
        emit(GenerationProgress.Working(Stage.RESEARCHING, "Connecting to ${context.name}…"))
        val session = when (val opened = attempt(context) { backendFor(settings.provider).open(settings) }) {
            is Outcome.Ok -> opened.value
            is Outcome.Err -> {
                emit(GenerationProgress.Failed(opened.error.message.orEmpty()))
                return@flow
            }
        }
        try {
            run(session, context, request)
        } finally {
            withContext(NonCancellable) { runCatching { session.close() } }
        }
    }.flowOn(Dispatchers.IO)

    private fun invalidInput(settings: LlmSettings, request: GenerationRequest): String? = when {
        keyProblem(settings) != null -> keyProblem(settings)
        request.themeName.isBlank() -> "Enter a theme to write questions about."
        request.perDifficulty !in 1..MAX_PER_DIFFICULTY ->
            "Ask for between 1 and $MAX_PER_DIFFICULTY questions per difficulty."
        else -> null
    }

    private suspend fun FlowCollector<GenerationProgress>.run(
        session: ProviderSession,
        context: CallContext,
        request: GenerationRequest,
    ) {
        val theme = request.themeName.trim()
        val existing = request.existing

        // 1. Research.
        var factSheet: String? = null
        if (request.webResearch) {
            emit(GenerationProgress.Working(Stage.RESEARCHING, "Researching \"$theme\" on the web. This can take a few minutes…"))
            val factTarget = (request.perDifficulty * Difficulty.entries.size * 2).coerceIn(60, 160)
            val user = Prompts.researchUser(theme, request.notes, existing?.questions.orEmpty().map { Prompts.Covered(it.prompt, it.answer) })
            val research: suspend () -> String = { session.research(Prompts.researchSystem(factTarget), user) }
            var researched = attempt(context, research)
            if (researched is Outcome.Err && isBrokenConnection(researched.error)) {
                emit(GenerationProgress.Working(Stage.RESEARCHING, "The connection broke. Trying the research again…"))
                delay(retryDelayMillis ?: 0)
                researched = attempt(context, research)
            }
            when (researched) {
                is Outcome.Ok -> factSheet = researched.value.trim().take(MAX_FACT_SHEET_CHARS).ifEmpty { null }
                is Outcome.Err -> if (researched.error.kind in FATAL) {
                    emit(GenerationProgress.Failed(researched.error.message.orEmpty()))
                    return
                }
            }
            if (factSheet == null) {
                val why = when ((researched as? Outcome.Err)?.error?.kind) {
                    LlmErrorKind.NO_WEB_SEARCH -> "This model cannot search the web"
                    null -> "The web search came back empty"
                    else -> "The web search did not work"
                }
                emit(GenerationProgress.Working(Stage.RESEARCHING, "$why, so the questions will come from the model's own knowledge."))
            }
        }

        // 2. Write, one difficulty at a time, each batch told what is already covered.
        val covered = existing?.questions.orEmpty().map { Prompts.Covered(it.prompt, it.answer) }.toMutableList()
        val drafts = mutableListOf<Question>()
        var description: String? = null
        var malformed = 0
        var lastError: LlmException? = null
        val askFor = ceil(request.perDifficulty * EXTRA).toInt().coerceAtLeast(request.perDifficulty + 1)

        for ((index, level) in Difficulty.entries.withIndex()) {
            val label = Prompts.label(level)
            emit(GenerationProgress.Working(Stage.WRITING, "Writing $label questions (${index + 1} of ${Difficulty.entries.size})…"))
            val user = Prompts.writeUser(theme, request.notes, level, askFor, factSheet, covered)
            val write: suspend () -> PackAssembly.Batch = {
                PackAssembly.parseBatch(session.write(Prompts.writeSystem, user, Prompts.questionsSchema), level, context)
            }
            var batch = attempt(context, write)
            if (batch is Outcome.Err && batch.error.kind == LlmErrorKind.BAD_OUTPUT) {
                // A cut-off or schema-violating reply is usually a one-off; asking again tends to work.
                emit(GenerationProgress.Working(Stage.WRITING, "The $label batch came back garbled. Asking again…"))
                batch = attempt(context, write)
            }
            if (batch is Outcome.Err && isBrokenConnection(batch.error)) {
                // Errors inside an open stream are not retried below this level, and giving up here
                // would throw away research that is already paid for.
                emit(GenerationProgress.Working(Stage.WRITING, "The connection broke. Trying the $label questions again…"))
                delay(retryDelayMillis ?: 0)
                batch = attempt(context, write)
            }
            when (batch) {
                is Outcome.Ok -> {
                    drafts += batch.value.questions
                    malformed += batch.value.malformed
                    covered += batch.value.questions.map { Prompts.Covered(it.prompt, it.answer) }
                    if (description == null) description = batch.value.description
                }
                is Outcome.Err -> {
                    lastError = batch.error
                    // Nothing written yet means the setup is wrong (key, model, credit): say so now.
                    // Later on, keep what was already paid for and let the final count decide.
                    if (drafts.isEmpty() || batch.error.kind in FATAL) break
                    emit(GenerationProgress.Working(Stage.WRITING, "Could not write the $label questions, carrying on without them."))
                }
            }
        }

        // 3. Check.
        val failure = lastError
        if (drafts.isEmpty() && failure != null) {
            emit(GenerationProgress.Failed(failure.message.orEmpty()))
            return
        }
        emit(GenerationProgress.Working(Stage.CHECKING, "Checking ${drafts.size} questions…"))
        val shell = Pack(
            id = existing?.id ?: PackAssembly.slug(theme),
            name = existing?.name ?: theme,
            description = existing?.description?.takeIf { it.isNotBlank() }
                ?: description?.take(MAX_DESCRIPTION)
                ?: "Trivia questions about $theme.",
            version = existing?.version ?: 1,
            questions = emptyList(),
        )
        val assembled = PackAssembly.assemble(shell, drafts, existing, request.perDifficulty)
        val wanted = request.perDifficulty * Difficulty.entries.size
        val got = assembled.pack.questions.size
        if (got * 2 < wanted) {
            val reason = failure?.message
                ?: "Too few of the model's questions passed the quality checks. Try again, or adjust the theme or notes."
            emit(GenerationProgress.Failed("$reason (Only $got of $wanted questions were usable, so nothing was saved.)"))
        } else {
            emit(GenerationProgress.Done(assembled.pack, assembled.dropped + malformed))
        }
    }

    private fun isBrokenConnection(error: LlmException): Boolean =
        retryDelayMillis != null && (error.kind == LlmErrorKind.NETWORK || error.kind == LlmErrorKind.SERVER)

    private sealed interface Outcome<out T> {
        data class Ok<T>(val value: T) : Outcome<T>
        data class Err(val error: LlmException) : Outcome<Nothing>
    }

    /**
     * Runs one provider step, turning any failure into a scrubbed [LlmException]. Kept separate from
     * `emit` so a collector's own exception is never mistaken for a provider error.
     */
    private suspend fun <T> attempt(context: CallContext, block: suspend () -> T): Outcome<T> = try {
        Outcome.Ok(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Outcome.Err(e.toLlmException(context))
    }

    private companion object {
        const val MAX_PER_DIFFICULTY = 50

        /** Ask for a quarter more than needed so validation losses do not leave a level short. */
        const val EXTRA = 1.25

        const val MAX_DESCRIPTION = 160

        /** Roughly four times the size asked for; a guard against a runaway reply being resent four times. */
        const val MAX_FACT_SHEET_CHARS = 60_000

        /** Failures that will repeat on every call, so there is no point continuing. */
        val FATAL = setOf(LlmErrorKind.AUTH, LlmErrorKind.BILLING, LlmErrorKind.MODEL_NOT_FOUND)
    }
}
