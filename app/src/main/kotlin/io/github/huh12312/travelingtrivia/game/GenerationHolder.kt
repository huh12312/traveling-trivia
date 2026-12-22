package io.github.huh12312.travelingtrivia.game

import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.data.ApiKeyStore
import io.github.huh12312.travelingtrivia.data.PackRepository
import io.github.huh12312.travelingtrivia.data.SettingsStore
import io.github.huh12312.travelingtrivia.llm.GenerationProgress
import io.github.huh12312.travelingtrivia.llm.GenerationRequest
import io.github.huh12312.travelingtrivia.llm.LlmSettings
import io.github.huh12312.travelingtrivia.llm.QuestionGenerator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where an AI theme request stands. */
sealed interface GenerationUi {
    data object Idle : GenerationUi

    data class Running(
        val request: GenerationRequest,
        val stage: GenerationProgress.Stage?,
        val message: String,
        /** Stages already finished, for the checklist. */
        val done: Set<GenerationProgress.Stage> = emptySet(),
    ) : GenerationUi

    /** Finished: the player looks through the questions (and may delete some) before anything is saved. */
    data class Review(
        val request: GenerationRequest,
        val name: String,
        val description: String,
        val questions: List<Question>,
        val dropped: Int,
        val saving: Boolean = false,
    ) : GenerationUi

    data class Failed(val request: GenerationRequest, val message: String) : GenerationUi
}

/**
 * Runs at most one AI generation at a time in the application scope, so it carries on when the player
 * leaves the screen (or rotates the device) and the result waits for them. Main-thread only.
 */
class GenerationHolder(
    private val scope: CoroutineScope,
    private val generator: () -> QuestionGenerator,
    private val settings: SettingsStore,
    private val keys: () -> ApiKeyStore,
    private val packs: PackRepository,
) {
    private val _ui = MutableStateFlow<GenerationUi>(GenerationUi.Idle)
    val ui: StateFlow<GenerationUi> = _ui.asStateFlow()

    private var job: Job? = null

    /** Returns false when there is no API key for the chosen provider (the caller sends the player to settings). */
    fun start(request: GenerationRequest): Boolean {
        if (_ui.value is GenerationUi.Running) return true
        val current = settings.settings.value ?: return false
        val key = keys().get(current.provider) ?: return false
        val llm = LlmSettings(current.provider, key, current.modelFor(current.provider))
        _ui.value = GenerationUi.Running(request, null, "")
        job = scope.launch {
            try {
                generator().generate(llm, request).collect { progress ->
                    when (progress) {
                        is GenerationProgress.Working -> _ui.update { now ->
                            val running = now as? GenerationUi.Running ?: return@update now
                            val finished = running.stage?.takeIf { it != progress.stage }
                            running.copy(
                                stage = progress.stage,
                                message = progress.message,
                                done = running.done + setOfNotNull(finished),
                            )
                        }
                        is GenerationProgress.Done -> _ui.value = if (progress.pack.questions.isEmpty()) {
                            GenerationUi.Failed(request, "No usable questions came back. Try again, or add a note to narrow the theme.")
                        } else {
                            GenerationUi.Review(
                                request = request,
                                name = request.existing?.name ?: progress.pack.name.ifBlank { request.themeName },
                                description = request.existing?.description ?: progress.pack.description,
                                questions = progress.pack.questions,
                                dropped = progress.dropped,
                            )
                        }
                        is GenerationProgress.Failed -> _ui.value = GenerationUi.Failed(request, progress.message)
                    }
                }
                // A flow that ends without a verdict would otherwise leave the spinner up forever.
                if (_ui.value is GenerationUi.Running) {
                    _ui.value = GenerationUi.Failed(request, "The request ended unexpectedly. Please try again.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.value = GenerationUi.Failed(request, "Something went wrong while creating questions. Please try again.")
            }
        }
        return true
    }

    fun cancel() {
        job?.cancel()
        job = null
        _ui.value = GenerationUi.Idle
    }

    /** Throws away a finished result or an error. */
    fun discard() = cancel()

    fun removeQuestion(id: String) = _ui.update { now ->
        if (now is GenerationUi.Review && !now.saving) now.copy(questions = now.questions.filterNot { it.id == id }) else now
    }

    /** Saves the reviewed questions; [onSaved] gets the theme's pack id and how many questions were stored. */
    fun save(onSaved: (packId: String, count: Int) -> Unit) {
        val review = _ui.value as? GenerationUi.Review ?: return
        if (review.saving || review.questions.isEmpty()) return
        _ui.value = review.copy(saving = true)
        scope.launch {
            try {
                val existing = review.request.existing
                val (id, count) = if (existing != null) {
                    existing.id to packs.addQuestions(existing.id, review.questions)
                } else {
                    packs.saveNewTheme(review.name, review.description, review.questions) to review.questions.size
                }
                _ui.value = GenerationUi.Idle
                onSaved(id, count)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { (it as? GenerationUi.Review)?.copy(saving = false) ?: it }
            }
        }
    }
}
