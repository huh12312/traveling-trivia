package io.github.huh12312.travelingtrivia.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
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

class AppearanceSettingTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val data by lazy { PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") } }
    private val store by lazy { SettingsStore(data, scope) }

    @AfterTest
    fun tearDown() = scope.cancel()

    private suspend fun await(predicate: (AppSettings) -> Boolean) = withTimeout(5_000) { store.settings.filterNotNull().first(predicate) }

    @Test
    fun `the app is neon until told otherwise, and remembers what it was told`() = runBlocking {
        assertEquals(Appearance.NEON, await { true }.appearance)
        for (choice in listOf(Appearance.LIGHT, Appearance.SYSTEM, Appearance.NEON)) {
            store.setAppearance(choice)
            await { it.appearance == choice }
        }
    }

    @Test
    fun `a value this version does not know means neon`() = runBlocking {
        data.edit { it[stringPreferencesKey("appearance")] = "SEPIA" }
        assertEquals(Appearance.NEON, await { true }.appearance)
    }
}
