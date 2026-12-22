package io.github.huh12312.travelingtrivia.net.nearby

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class NearbyLinkTest {
    private val radio = ScriptedRadio()
    private var endings = 0
    private val link = NearbyLink("host", radio, onEnded = { endings++ })

    @Test
    fun `one payload per message, in the order sent`() = runTest {
        repeat(200) { link.send("message $it") }
        assertEquals(List(200) { "message $it" }, radio.sent.map { it.text })
    }

    @Test
    fun `messages that arrive before anyone listens are kept in order`() = runTest {
        repeat(500) { link.onBytes("m$it é".encodeToByteArray()) }
        link.lost()
        assertEquals(List(500) { "m$it é" }, List(500) { link.receive() })
        assertNull(link.receive())
        assertNull(link.receive())
    }

    @Test
    fun `send waits for the transfer, and senders take turns`() = runTest {
        radio.autoComplete = false
        val first = launch { link.send("a") }
        val second = launch { link.send("b") }
        advanceUntilIdle()
        assertEquals(listOf("a"), radio.sent.map { it.text })
        assertFalse(first.isCompleted)
        radio.sent[0].onDone(true)
        advanceUntilIdle()
        assertTrue(first.isCompleted)
        assertEquals(listOf("a", "b"), radio.sent.map { it.text })
        assertFalse(second.isCompleted)
        radio.sent[1].onDone(true)
        advanceUntilIdle()
        assertTrue(second.isCompleted)
    }

    @Test
    fun `a failed outgoing transfer ends the link`() = runTest {
        radio.autoComplete = false
        val sending = async { assertFailsWith<IOException> { link.send("a") } }
        runCurrent()
        radio.sent[0].onDone(false)
        sending.await()
        assertNull(link.receive())
        assertFailsWith<IOException> { link.send("b") }
        assertEquals(listOf("host"), radio.disconnected)
        assertEquals(1, endings)
    }

    @Test
    fun `a failed or garbled incoming transfer ends the link`() = runTest {
        link.onFailed()
        assertNull(link.receive())
        assertEquals(listOf("host"), radio.disconnected)

        val other = NearbyLink("other", radio)
        other.onBytes(byteArrayOf(0xC3.toByte(), 0x28))
        assertNull(other.receive())
        assertEquals(listOf("host", "other"), radio.disconnected)
    }

    @Test
    fun `a disconnect wakes both the receiver and a waiting sender`() = runTest {
        radio.autoComplete = false
        val receiving = async { link.receive() }
        val sending = async { assertFailsWith<IOException> { link.send("a") } }
        runCurrent()
        link.lost()
        assertNull(receiving.await())
        sending.await()
        assertFailsWith<IOException> { link.send("b") }
        assertTrue(radio.disconnected.isEmpty(), "Nearby has already let go, and the id may be in use again")
        assertEquals(1, endings)
    }

    @Test
    fun `close waits for what is under way, then disconnects once`() = runTest {
        radio.autoComplete = false
        val sending = launch { link.send("goodbye") }
        runCurrent()
        val closing = launch { link.close() }
        advanceUntilIdle()
        assertFalse(closing.isCompleted)
        assertTrue(radio.disconnected.isEmpty())
        radio.sent[0].onDone(true)
        advanceUntilIdle()
        assertTrue(closing.isCompleted && sending.isCompleted)
        link.close()
        link.close("again")
        assertEquals(listOf("host"), radio.disconnected)
        assertEquals(1, endings)
        assertFailsWith<IOException> { link.send("late") }
        assertNull(link.receive())
    }

    @Test
    fun `a transfer whose sender gave up is still flushed`() = runTest {
        radio.autoComplete = false
        val sending = launch { link.send("goodbye") }
        runCurrent()
        sending.cancel()
        val closing = launch { link.close() }
        advanceUntilIdle()
        assertTrue(radio.disconnected.isEmpty())
        radio.sent[0].onDone(true)
        closing.join()
        assertEquals(listOf("host"), radio.disconnected)
    }

    @Test
    fun `cancelling close cuts the link at once`() = runTest {
        radio.autoComplete = false
        val sending = async { assertFailsWith<IOException> { link.send("stuck") } }
        runCurrent()
        assertNull(withTimeoutOrNull(500) { link.close() })
        assertEquals(listOf("host"), radio.disconnected)
        sending.await()
    }

    @Test
    fun `closing after the other side has gone leaves its endpoint alone`() = runTest {
        link.lost()
        link.close()
        assertTrue(radio.disconnected.isEmpty())
    }

    @Test
    fun `a message over Nearby's limit closes the link instead of being sent`() = runTest {
        assertFailsWith<IOException> { link.send("x".repeat(NearbyRadio.MAX_PAYLOAD_BYTES + 1)) }
        assertTrue(radio.sent.isEmpty())
        assertEquals(listOf("host"), radio.disconnected)
        assertNull(link.receive())
    }
}
