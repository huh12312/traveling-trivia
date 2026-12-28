package io.github.huh12312.travelingtrivia.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InstallSecretTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val stored = file("settings")
    private val identity = file("identity")

    private fun file(name: String) = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "$name.preferences_pb") }

    @AfterTest
    fun tearDown() = scope.cancel()

    @Test
    fun `an install makes up a secret once and keeps it out of the settings`() = runBlocking {
        val secret = SettingsStore(stored, scope, identity).installSecret()
        assertEquals(64, secret.length)
        val restarted = SettingsStore(stored, scope, identity)
        assertEquals(secret, restarted.installSecret())
        assertFalse(secret in restarted.current().toString())
        assertFalse(stored.data.first().asMap().values.any { it == secret })
    }

    @Test
    fun `the id that older versions sent to every room is given up, as others know it`() = runBlocking {
        val oldId = stringPreferencesKey("player_id")
        stored.edit { it[oldId] = "0b0e7c3a-2f57-4d0a-9d0e-3b8f5b1f2a22" }
        val store = SettingsStore(stored, scope, identity)
        assertNotEquals("0b0e7c3a-2f57-4d0a-9d0e-3b8f5b1f2a22", store.installSecret())
        assertTrue(store.current().playerName.isNotBlank())
        withTimeout(5_000) { stored.data.first { oldId !in it } }
        Unit
    }

    @Test
    fun `without storage there still is a secret to play with`() = runBlocking {
        val broken = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { throw IOException("no") }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = throw IOException("no")
        }
        val store = SettingsStore(stored, scope, broken)
        assertEquals(64, store.installSecret().length)
        assertEquals(store.installSecret(), store.installSecret())
        store.rememberHostedSeat(HostedSeat("wss://a", "BCDF", "key"))
        assertNull(store.hostedSeatKey("wss://a", "BCDF"))
    }

    @Test
    fun `the key to a hosted room is only for that room on that server`() = runBlocking {
        val store = SettingsStore(stored, scope, identity)
        assertNull(store.hostedSeatKey("wss://a.example:443/ws", "BCDF"))
        store.rememberHostedSeat(HostedSeat("wss://a.example:443/ws", "BCDF", "key"))
        assertEquals("key", store.hostedSeatKey("wss://a.example:443/ws", " bcdf "))
        assertNull(store.hostedSeatKey("wss://b.example:443/ws", "BCDF"))
        assertNull(store.hostedSeatKey("wss://a.example:443/ws", "BCDG"))
    }

    @Test
    fun `the secret is left out of backups`() {
        for (edition in listOf("full", "play")) for (rules in listOf("backup_rules", "data_extraction_rules")) {
            val text = File("src/$edition/res/xml/$rules.xml").readText()
            val times = Regex("""<exclude domain="file" path="datastore/identity\.preferences_pb" />""").findAll(text).count()
            assertEquals(if (rules == "backup_rules") 1 else 2, times, "$edition, $rules")
        }
    }
}
