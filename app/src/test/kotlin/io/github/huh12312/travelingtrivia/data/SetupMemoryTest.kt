package io.github.huh12312.travelingtrivia.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.game.QuickPlay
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

/** Which games Quick play and the setup screens remember. */
class SetupMemoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store by lazy { SettingsStore(PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") }, scope) }
    private val installed = listOf(LoadedPack(pack("alpha", *(1..9).map { question("q$it") }.toTypedArray()), PackOrigin.BUNDLED))
    private val solo = GameConfig(listOf("alpha"), questionCount = 7, difficulties = setOf(Difficulty.EASY), secondsPerQuestion = 0)
    private val hosted = GameConfig(listOf("alpha"), questionCount = 9, difficulties = setOf(Difficulty.EASY), secondsPerQuestion = 20)

    @AfterTest
    fun tearDown() = scope.cancel()

    private suspend fun await(predicate: (AppSettings) -> Boolean) = withTimeout(5_000) { store.settings.filterNotNull().first(predicate) }

    private fun quick(s: AppSettings) = QuickPlay.from(s.lastSetup, installed, emptySet())?.config

    @Test
    fun `hosting alone does not bring up quick play`() = runBlocking {
        store.rememberSetup(hosted, solo = false)
        assertNull(quick(await { it.lastHostSetup == hosted }))
    }

    @Test
    fun `hosting after a solo game leaves quick play as it was`() = runBlocking {
        store.rememberSetup(solo, solo = true)
        store.rememberSetup(hosted, solo = false)
        assertEquals(solo, quick(await { it.lastHostSetup == hosted }))
    }

    @Test
    fun `the timer in settings applies to both`() = runBlocking {
        store.rememberSetup(solo, solo = true)
        store.rememberSetup(hosted, solo = false)
        store.setSecondsPerQuestion(45)
        val settings = await { it.lastSetup.secondsPerQuestion == 45 }
        assertEquals(hosted.copy(secondsPerQuestion = 45), settings.lastHostSetup)
    }
}
