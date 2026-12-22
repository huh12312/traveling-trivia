package io.github.huh12312.travelingtrivia.net.nearby

import io.github.huh12312.travelingtrivia.core.net.MessageLink
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class NearbyHostTest {
    private val radio = ScriptedRadio()
    private val attached = mutableListOf<MessageLink>()
    private val room = HostRoom(NearbyAdvert("BCDF", "Sam")) { attached += it }

    private fun TestScope.host(max: Int = 7) = NearbyHost(radio, backgroundScope, max, lingerMs = 6_000).also {
        it.open(room)
        runCurrent()
    }

    private fun arrive(id: String, outcome: ConnectOutcome = ConnectOutcome.CONNECTED) {
        radio.advertising!!.onInitiated(id)
        radio.advertising!!.onResult(id, outcome)
    }

    @Test
    fun `advertises the room and attaches each guest once`() = runTest {
        val host = host()
        assertEquals(NearbyHost.Status.ON, host.status.value)
        assertEquals(room.advert, NearbyAdvert.decode(radio.advertised!!))
        arrive("a")
        arrive("b")
        radio.advertising!!.onResult("a", ConnectOutcome.CONNECTED)
        host.open(room)
        assertEquals(2, attached.size)
        assertEquals(2, host.guests.value)
        assertEquals(setOf("a", "b"), radio.accepted.keys)
    }

    @Test
    fun `turns down guests beyond the limit until a place is free`() = runTest {
        val host = host(max = 2)
        arrive("a")
        arrive("b")
        radio.advertising!!.onInitiated("c")
        assertEquals(listOf("c"), radio.rejected)
        radio.advertising!!.onDisconnected("a")
        assertNull(attached[0].receive())
        assertEquals(1, host.guests.value)
        arrive("d")
        assertEquals(3, attached.size)
    }

    @Test
    fun `a connection that fails or never comes about frees its place`() = runTest {
        host(max = 1)
        arrive("a", ConnectOutcome.FAILED)
        radio.advertising!!.onInitiated("b")
        advanceTimeBy(31_000)
        assertEquals(listOf("b"), radio.disconnected)
        arrive("c")
        assertEquals(1, attached.size)
        assertTrue(radio.rejected.isEmpty())
    }

    @Test
    fun `a device that comes back replaces its dead connection`() = runTest {
        val host = host(max = 1)
        arrive("a")
        arrive("a")
        assertEquals(2, attached.size)
        assertNull(attached[0].receive())
        attached[0].close()
        assertTrue(radio.disconnected.isEmpty(), "closing the old link must not cut the new one")
        attached[1].send("hi")
        assertEquals(1, host.guests.value)
    }

    @Test
    fun `lingers after the game, still letting guests in, then stops`() = runTest {
        val host = host()
        arrive("a")
        host.finish()
        host.finish()
        advanceTimeBy(5_900)
        assertNotNull(radio.advertised)
        arrive("late")
        assertEquals(2, attached.size)
        advanceTimeBy(200)
        assertNull(radio.advertised)
        assertEquals(NearbyHost.Status.OFF, host.status.value)
        assertEquals(setOf("a", "late"), radio.disconnected.toSet())
        radio.advertising!!.onInitiated("too late")
        assertEquals(listOf("too late"), radio.rejected)
    }

    @Test
    fun `a new game does not wait for the last one's linger, nor is stopped by it`() = runTest {
        val host = host()
        host.finish()
        advanceTimeBy(1_000)
        host.open(HostRoom(NearbyAdvert("GHJK", "Sam")) { attached += it })
        advanceTimeBy(10_000)
        assertEquals("GHJK", NearbyAdvert.decode(radio.advertised!!)?.roomCode)
        assertEquals(NearbyHost.Status.ON, host.status.value)
    }

    @Test
    fun `keeps trying when Nearby refuses, and says so after a few times`() = runTest {
        radio.advertiseFailures = 4
        val host = host()
        assertEquals(NearbyHost.Status.STARTING, host.status.value)
        advanceTimeBy(5_000)
        assertEquals(NearbyHost.Status.FAILED, host.status.value)
        advanceTimeBy(5_000)
        assertEquals(NearbyHost.Status.ON, host.status.value)
    }
}
