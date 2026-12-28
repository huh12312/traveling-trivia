package io.github.huh12312.travelingtrivia.voice

import android.content.ContextWrapper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.huh12312.travelingtrivia.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The voice app from Google Play is known by its name. */
class StoreVoiceAppTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val settings by lazy { SettingsStore(PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") }, scope) }

    @AfterTest
    fun tearDown() = scope.cancel()

    private fun app(vararg installed: Pair<String, String>) =
        StoreVoiceApp(ContextWrapper(null), scope, settings, voice = { error("not needed") }, versionOf = { mapOf(*installed)[it] })

    @Test
    fun `it is found under the store's package name, not the other edition's`() {
        assertEquals("1.0.0", app("org.thebrutus.travelingtrivia.voice" to "1.0.0").version.value)
        assertNull(app("io.github.huh12312.travelingtrivia.voice" to "1.0.0").version.value)
        assertNull(app().version.value)
    }

    @Test
    fun `the store is asked for that same app`() {
        assertEquals("market://details?id=org.thebrutus.travelingtrivia.voice", StoreVoiceApp.STORE)
        assertEquals("https://play.google.com/store/apps/details?id=org.thebrutus.travelingtrivia.voice", StoreVoiceApp.STORE_PAGE)
    }

    @Test
    fun `once it is gone its voices are forgotten, and no others`() = runBlocking {
        settings.setVoice(VoiceApp.FIRST_VOICE)
        VoiceApp.forgetVoice(settings)
        assertEquals("", settings.current().voice)
        settings.setVoice("android/en-us-a")
        VoiceApp.forgetVoice(settings)
        assertEquals("android/en-us-a", settings.current().voice)
    }
}
