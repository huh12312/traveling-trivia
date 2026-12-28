package io.github.huh12312.travelingtrivia.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.huh12312.travelingtrivia.llm.LlmProvider
import io.github.huh12312.travelingtrivia.update.Release
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What is remembered about app updates between launches. */
class UpdateMemoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store by lazy { FullSettings(PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") }, scope) }
    private val release = Release("0.4.0", "Faster.", "https://github.com/a", "https://github.com/a.apk", 5, null)

    @AfterTest
    fun tearDown() = scope.cancel()

    private suspend fun await(predicate: (FullPreferences) -> Boolean) = withTimeout(5_000) { store.settings.filterNotNull().first(predicate) }

    @Test
    fun `automatic checks are on until turned off`() = runBlocking {
        assertTrue(store.load().automatic)
        store.setAutomaticUpdateCheck(false)
        assertTrue(!await { !it.automaticUpdateCheck }.automaticUpdateCheck)
    }

    /** Version 0.x kept everything in one class; whoever updates keeps their choices. */
    @Test
    fun `settings from before the split are still read, next to the common ones`() = runBlocking {
        val file = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "old.preferences_pb") }
        file.edit {
            it[stringPreferencesKey("player_name")] = "Ann"
            it[stringPreferencesKey("ai_provider")] = "OPENAI"
            it[stringPreferencesKey("ai_model_openai")] = "some-model"
            it[booleanPreferencesKey("update_auto_check")] = false
        }
        val full = FullSettings(file, scope).settings.filterNotNull().first()
        assertEquals(LlmProvider.OPENAI, full.provider)
        assertEquals("some-model", full.modelFor(LlmProvider.OPENAI))
        assertEquals(false, full.automaticUpdateCheck)
        val common = SettingsStore(file, scope)
        assertEquals("Ann", common.current().playerName)
    }

    @Test
    fun `a found update is kept until a check finds none`() = runBlocking {
        store.saveCheck(at = 7, release = release)
        assertEquals(release, await { it.lastUpdateCheck == 7L }.knownUpdate)
        store.saveCheck(at = 8, release = null)
        assertNull(await { it.lastUpdateCheck == 8L }.knownUpdate)
    }

    @Test
    fun `the voice pack's update is remembered apart from the app's`() = runBlocking {
        val voice = release.copy(version = "1.0.0")
        store.voicePackMemory.saveCheck(at = 7, release = voice)
        assertEquals(voice, store.voicePackMemory.load().release)
        assertEquals(false, store.voicePackMemory.load().automatic)
        assertNull(store.load().release)
        store.voicePackMemory.saveCheck(at = 8, release = null)
        assertNull(store.voicePackMemory.load().release)
    }
}
