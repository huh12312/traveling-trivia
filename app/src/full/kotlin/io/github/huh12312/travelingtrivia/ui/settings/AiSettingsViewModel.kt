package io.github.huh12312.travelingtrivia.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.huh12312.travelingtrivia.appContainer
import io.github.huh12312.travelingtrivia.data.ApiKeyStore
import io.github.huh12312.travelingtrivia.full
import io.github.huh12312.travelingtrivia.llm.LlmProvider
import io.github.huh12312.travelingtrivia.llm.LlmSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface KeyTest {
    data object Idle : KeyTest
    data object Testing : KeyTest
    data object Ok : KeyTest
    data class Failed(val message: String) : KeyTest
}

sealed interface ModelList {
    data object Hidden : ModelList
    data object Loading : ModelList
    data class Loaded(val models: List<String>) : ModelList
    data class Failed(val message: String) : ModelList
}

data class AiSettingsState(
    /** Masked form of each stored key; a provider without an entry has no key. Null while the key store is opening. */
    val maskedKeys: Map<LlmProvider, String>? = null,
    val test: KeyTest = KeyTest.Idle,
    val models: ModelList = ModelList.Hidden,
)

/**
 * Key storage, key testing and the model picker for the AI settings. Holds its state across rotation.
 * The raw key leaves this class only on its way to the provider being tested.
 */
class AiSettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val edition = app.appContainer.full
    private val _state = MutableStateFlow(AiSettingsState())
    val state: StateFlow<AiSettingsState> = _state.asStateFlow()

    private var testJob: Job? = null
    private var modelsJob: Job? = null

    init {
        viewModelScope.launch { refreshKeys() }
    }

    private suspend fun store(): ApiKeyStore = withContext(Dispatchers.IO) { edition.apiKeys }

    private suspend fun refreshKeys() {
        val store = store()
        val masked = withContext(Dispatchers.IO) {
            LlmProvider.entries.mapNotNull { p -> store.get(p)?.let { p to ApiKeyStore.mask(it) } }.toMap()
        }
        _state.update { it.copy(maskedKeys = masked) }
    }

    fun saveKey(provider: LlmProvider, key: String) {
        if (key.isBlank()) return
        resetChecks()
        viewModelScope.launch {
            val store = store()
            withContext(Dispatchers.IO) { store.set(provider, key) }
            refreshKeys()
        }
    }

    fun removeKey(provider: LlmProvider) {
        resetChecks()
        viewModelScope.launch {
            val store = store()
            withContext(Dispatchers.IO) { store.remove(provider) }
            refreshKeys()
        }
    }

    /** Clears the test result and closes the model picker, e.g. when the provider changes. */
    fun resetChecks() {
        testJob?.cancel()
        modelsJob?.cancel()
        _state.update { it.copy(test = KeyTest.Idle, models = ModelList.Hidden) }
    }

    private suspend fun llmSettings(provider: LlmProvider): LlmSettings? {
        val store = store()
        val key = withContext(Dispatchers.IO) { store.get(provider) } ?: return null
        val model = edition.settings.settings.value?.modelFor(provider).orEmpty()
        return LlmSettings(provider, key, model)
    }

    fun testKey(provider: LlmProvider) {
        testJob?.cancel()
        _state.update { it.copy(test = KeyTest.Testing) }
        testJob = viewModelScope.launch {
            val settings = llmSettings(provider)
            val result = if (settings == null) {
                KeyTest.Failed(NO_KEY)
            } else {
                edition.llmClient.testKey(settings).fold(
                    onSuccess = { KeyTest.Ok },
                    onFailure = { KeyTest.Failed(it.message ?: GENERIC_FAILURE) },
                )
            }
            _state.update { it.copy(test = result) }
        }
    }

    fun loadModels(provider: LlmProvider) {
        modelsJob?.cancel()
        _state.update { it.copy(models = ModelList.Loading) }
        modelsJob = viewModelScope.launch {
            val settings = llmSettings(provider)
            val result = if (settings == null) {
                ModelList.Failed(NO_KEY)
            } else {
                edition.llmClient.listModels(settings).fold(
                    onSuccess = { ModelList.Loaded(it) },
                    onFailure = { ModelList.Failed(it.message ?: GENERIC_FAILURE) },
                )
            }
            _state.update { it.copy(models = result) }
        }
    }

    fun closeModels() {
        modelsJob?.cancel()
        _state.update { it.copy(models = ModelList.Hidden) }
    }

    fun setProvider(provider: LlmProvider) {
        resetChecks()
        viewModelScope.launch { edition.settings.setProvider(provider) }
    }

    fun setModel(provider: LlmProvider, model: String) {
        viewModelScope.launch { edition.settings.setModel(provider, model) }
    }

    private companion object {
        const val NO_KEY = "Save an API key first."
        const val GENERIC_FAILURE = "That did not work. Check your connection and try again."
    }
}
