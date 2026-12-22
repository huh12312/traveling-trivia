package io.github.huh12312.travelingtrivia.net.nearby

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class NearbyGuestTest {
    private val radio = ScriptedRadio()

    private fun TestScope.guest(clear: suspend () -> Unit = {}) = NearbyGuest(radio, backgroundScope, clear).also { runCurrent() }

    private fun TestScope.find(id: String, code: String = "BCDF", name: String = "Sam") {
        radio.discovery!!.onFound(id, NearbyAdvert(code, name).encode())
        runCurrent()
    }

    private fun TestScope.connected(id: String, outcome: ConnectOutcome = ConnectOutcome.CONNECTED) {
        radio.connecting!!.onInitiated(id)
        radio.connecting!!.onResult(id, outcome)
        runCurrent()
    }

    @Test
    fun `lists rooms while browsing only`() = runTest {
        val guest = guest()
        assertNull(radio.discovery)
        guest.startBrowsing()
        guest.startBrowsing()
        runCurrent()
        assertTrue(guest.searching.value)
        find("e1")
        find("e2", "GHJK", "Alex")
        radio.discovery!!.onFound("e3", byteArrayOf(9, 9))
        find("e4")
        assertEquals(listOf("BCDF", "GHJK"), guest.games.value.map { it.roomCode })
        radio.discovery!!.onLost("e2")
        runCurrent()
        assertEquals(listOf("BCDF"), guest.games.value.map { it.roomCode })
        guest.stopBrowsing()
        runCurrent()
        assertNotNull(radio.discovery)
        guest.stopBrowsing()
        runCurrent()
        assertNull(radio.discovery)
        assertTrue(guest.games.value.isEmpty())
    }

    @Test
    fun `connects to a listed room, and does not search while connected`() = runTest {
        val guest = guest()
        guest.startBrowsing()
        runCurrent()
        find("e1")
        val connecting = async { guest.connect("BCDF") }
        runCurrent()
        assertEquals(listOf("e1"), radio.requested)
        assertNull(radio.discovery, "searching gets in the way of connecting")
        connected("e1")
        val link = connecting.await()
        advanceTimeBy(10_000)
        assertNull(radio.discovery)
        radio.connecting!!.onDisconnected("e1")
        assertNull(link.receive())
        runCurrent()
        assertNotNull(radio.discovery, "still browsing, so the search goes on")
    }

    @Test
    fun `reconnecting looks for the same room again, under whatever id it now has`() = runTest {
        val guest = guest()
        val first = async { guest.connect("BCDF") }
        runCurrent()
        find("other", "GHJK")
        find("e1")
        connected("e1")
        first.await()
        radio.connecting!!.onDisconnected("e1")

        val second = async { guest.connect("BCDF") }
        runCurrent()
        assertEquals(2, radio.discoveryStarts)
        find("e9")
        connected("e9")
        second.await().send("back")
        assertEquals(listOf("e1", "e9"), radio.requested)
        assertEquals("e9", radio.sent.single().endpointId)
    }

    @Test
    fun `a stale find is given up on and looked for again`() = runTest {
        val guest = guest()
        val connecting = async { guest.connect("BCDF") }
        runCurrent()
        find("stale")
        connected("stale", ConnectOutcome.FAILED)
        advanceTimeBy(1_100)
        find("silent")
        advanceTimeBy(13_100)
        assertEquals(listOf("stale", "silent"), radio.disconnected)
        find("fresh")
        connected("fresh")
        connecting.await()
        assertEquals(listOf("stale", "silent", "fresh"), radio.requested)
    }

    @Test
    fun `being turned down is final`() = runTest {
        val guest = guest()
        val connecting = async { assertFailsWith<IOException> { guest.connect("BCDF") } }
        runCurrent()
        find("e1")
        connected("e1", ConnectOutcome.REFUSED)
        connecting.await()
        runCurrent()
        assertNull(radio.discovery)
    }

    @Test
    fun `running out of time while searching or connecting leaves nothing behind`() = runTest {
        val guest = guest()
        assertNull(withTimeoutOrNull(5_000) { guest.connect("BCDF") })
        runCurrent()
        assertNull(radio.discovery)

        val connecting = launch { guest.connect("BCDF") }
        runCurrent()
        find("e1")
        radio.connecting!!.onInitiated("e1")
        connecting.cancel()
        runCurrent()
        assertEquals(listOf("e1"), radio.disconnected)
        assertNull(radio.discovery)
        // Too late: nobody is waiting for it, and it must not come back to life.
        radio.connecting!!.onResult("e1", ConnectOutcome.CONNECTED)
        advanceTimeBy(20_000)
        assertNull(radio.discovery)
        assertEquals(1, radio.requested.size)
    }

    @Test
    fun `never makes two attempts at once`() = runTest {
        val guest = guest()
        val first = launch { guest.connect("BCDF") }
        val second = launch { guest.connect("BCDF") }
        runCurrent()
        find("e1")
        advanceTimeBy(5_000)
        assertEquals(1, radio.requested.size)
        first.cancel()
        runCurrent()
        find("e1")
        assertEquals(2, radio.requested.size)
        second.cancel()
    }

    @Test
    fun `waits until this device has finished hosting`() = runTest {
        val idle = CompletableDeferred<Unit>()
        val guest = guest { idle.await() }
        guest.startBrowsing()
        advanceTimeBy(3_000)
        assertNull(radio.discovery)
        idle.complete(Unit)
        runCurrent()
        assertNotNull(radio.discovery)
    }
}
