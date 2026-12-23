package io.github.huh12312.travelingtrivia.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VoiceSettingsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store by lazy { SettingsStore(PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") }, scope) }

    @AfterTest
    fun tearDown() = scope.cancel()

    private suspend fun await(predicate: (AppSettings) -> Boolean) = withTimeout(5_000) { store.settings.filterNotNull().first(predicate) }

    @Test
    fun `reading aloud is off at first and the clock waits for it`() = runBlocking {
        val settings = await { true }
        assertFalse(settings.readAloud)
        assertFalse(settings.readExplanations)
        assertTrue(settings.clockWaitsForVoice)
        assertEquals("" to 1f, settings.voice to settings.voiceSpeed)
    }

    @Test
    fun `the host's choices are remembered`() = runBlocking {
        store.setReadAloud(true)
        store.setReadExplanations(true)
        store.setClockWaitsForVoice(false)
        store.setVoice("android/en-gb-x")
        store.setVoiceSpeed(1.2f)
        val settings = await { it.voiceSpeed == 1.2f }
        assertTrue(settings.readAloud && settings.readExplanations)
        assertFalse(settings.clockWaitsForVoice)
        assertEquals("android/en-gb-x", settings.voice)
    }
}
