package io.github.huh12312.travelingtrivia.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.huh12312.travelingtrivia.llm.LlmProvider
import io.github.huh12312.travelingtrivia.update.Release
import io.github.huh12312.travelingtrivia.update.UpdateMemory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.Json
import java.io.IOException

/** The settings that only this edition has. */
data class FullPreferences(
    val provider: LlmProvider = LlmProvider.ANTHROPIC,
    /** Model id per provider; a missing entry means the provider's default. */
    val models: Map<LlmProvider, String> = emptyMap(),
    /** Look for a new version of the app once a day. */
    val automaticUpdateCheck: Boolean = true,
    /** Wall-clock time of the last update check; 0 before the first. */
    val lastUpdateCheck: Long = 0,
    /** The newer version found by the last check, if there was one. */
    val knownUpdate: Release? = null,
) {
    fun modelFor(provider: LlmProvider): String = models[provider].orEmpty()
}

/** Keeps [FullPreferences] in the same file as [SettingsStore], where they were before there was more than one edition. */
class FullSettings(private val store: DataStore<Preferences>, scope: CoroutineScope) : UpdateMemory {
    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val provider = stringPreferencesKey("ai_provider")
        val updateAuto = booleanPreferencesKey("update_auto_check")
        val updateLastCheck = longPreferencesKey("update_last_check")
        val updateKnown = stringPreferencesKey("update_known")
        val voicePackKnown = stringPreferencesKey("voice_pack_known")
        fun model(p: LlmProvider) = stringPreferencesKey("ai_model_${p.name.lowercase()}")
    }

    private val data = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }

    /** Null until the first read finishes (a few milliseconds after launch). */
    val settings: StateFlow<FullPreferences?> = data.map(::read).stateIn(scope, SharingStarted.Eagerly, null)

    private fun read(p: Preferences) = FullPreferences(
        provider = p[Keys.provider]?.let { runCatching { LlmProvider.valueOf(it) }.getOrNull() } ?: LlmProvider.ANTHROPIC,
        models = LlmProvider.entries.mapNotNull { prov -> p[Keys.model(prov)]?.takeIf { it.isNotBlank() }?.let { prov to it } }.toMap(),
        automaticUpdateCheck = p[Keys.updateAuto] ?: true,
        lastUpdateCheck = p[Keys.updateLastCheck] ?: 0,
        knownUpdate = release(p[Keys.updateKnown]),
    )

    private fun release(stored: String?): Release? = stored?.let { runCatching { json.decodeFromString(Release.serializer(), it) }.getOrNull() }

    suspend fun setProvider(provider: LlmProvider) = store.edit { it[Keys.provider] = provider.name }.let { }

    suspend fun setModel(provider: LlmProvider, model: String) {
        store.edit { p ->
            if (model.isBlank()) p.remove(Keys.model(provider)) else p[Keys.model(provider)] = model.trim()
        }
    }

    suspend fun setAutomaticUpdateCheck(on: Boolean) = store.edit { it[Keys.updateAuto] = on }.let { }

    override suspend fun load(): UpdateMemory.Saved =
        settings.filterNotNull().first().let { UpdateMemory.Saved(it.automaticUpdateCheck, it.lastUpdateCheck, it.knownUpdate) }

    override suspend fun saveCheck(at: Long, release: Release?) {
        store.edit { p ->
            p[Keys.updateLastCheck] = at
            if (release == null) p.remove(Keys.updateKnown) else p[Keys.updateKnown] = json.encodeToString(Release.serializer(), release)
        }
    }

    /** The same for the voice pack, which is only looked for when the player asks. */
    val voicePackMemory = object : UpdateMemory {
        override suspend fun load() = UpdateMemory.Saved(automatic = false, lastCheck = 0, release(data.first()[Keys.voicePackKnown]))

        override suspend fun saveCheck(at: Long, release: Release?) {
            store.edit { p ->
                if (release == null) p.remove(Keys.voicePackKnown) else p[Keys.voicePackKnown] = json.encodeToString(Release.serializer(), release)
            }
        }
    }
}
