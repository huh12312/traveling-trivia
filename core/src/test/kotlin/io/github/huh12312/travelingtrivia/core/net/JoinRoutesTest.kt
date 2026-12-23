package io.github.huh12312.travelingtrivia.core.net

import io.github.huh12312.travelingtrivia.core.engine.RoomEngine
import io.github.huh12312.travelingtrivia.core.session.GameSession
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.SessionState
import io.github.huh12312.travelingtrivia.core.session.Sessions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Joining a room that may be reachable in several ways. */
class JoinRoutesTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val server = RoomServer(requestedPort = 0, bindHost = "127.0.0.1").also { it.start() }
    private val host = RemoteGameSession(scope, { attach() }, null, "Host", "host-id")
    private val code = room(host) { true }.roomCode

    /** Takes connections and never says a word, like an address that swallows everything. */
    private val silent = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val dead = JoinRoute.Address("127.0.0.1:${ServerSocket(0).use { it.localPort }}")
    private val swallowing = JoinRoute.Address("127.0.0.1:${silent.localPort}")
    private val real = JoinRoute.Address("127.0.0.1:${server.port}")

    /** The names of the link routes opened, in order. */
    private val opened = CopyOnWriteArrayList<String>()
    private val timings = RemoteGameSession.Timings(connectTimeoutMs = 500, reconnectWindowMs = 2_000, firstBackoffMs = 50)

    /**
     * For tests where the real server has to answer: on a busy machine a first connection can take longer than
     * half a second, and a route that runs out of time is rightly passed over.
     */
    private val patient = timings.copy(connectTimeoutMs = 10_000)

    @AfterTest
    fun tearDown() {
        scope.cancel()
        silent.close()
        server.stop()
    }

    private fun attach(): MessageLink {
        val (mine, theirs) = MessageLinks.pair()
        server.attach(theirs)
        return mine
    }

    private fun link(name: String, timeoutMs: Long = 1_000, connect: suspend () -> MessageLink) = JoinRoute.Link(timeoutMs) {
        opened += name
        connect()
    }

    private fun join(vararg routes: JoinRoute, roomCode: String = code, timings: RemoteGameSession.Timings = this.timings) =
        Sessions.join(scope, routes.toList(), roomCode, "Ann", "ann-id", timings)

    private fun room(session: GameSession, what: (RoomSnapshot) -> Boolean): RoomSnapshot = runBlocking {
        withTimeout(10_000) {
            assertIs<SessionState.Active>(session.state.first { it is SessionState.Closed || (it is SessionState.Active && what(it.room)) }).room
        }
    }

    private fun closed(session: GameSession): String? = runBlocking {
        withTimeout(10_000) { session.state.first { it is SessionState.Closed } as SessionState.Closed }.message
    }

    private fun awaitConnections(count: Int) = runBlocking { withTimeout(5_000) { while (server.connectionCount != count) delay(10) } }

    @Test
    fun `when the first route works the others are never opened`() {
        val ann = join(real, link("bluetooth") { attach() }, timings = patient)
        room(ann) { it.players.size == 2 }
        assertEquals(emptyList(), opened)
        assertFalse(ann.tryingAnotherRoute.value)
    }

    @Test
    fun `a dead address is followed by one that works`() {
        room(join(dead, real, link("bluetooth") { attach() }, timings = patient)) { it.players.size == 2 }
        assertEquals(emptyList(), opened)
    }

    @Test
    fun `a link takes over when addresses are dead or swallow everything`() {
        val gate = CompletableDeferred<Unit>()
        val started = System.nanoTime()
        val ann = join(dead, swallowing, link("bluetooth", 5_000) { gate.await(); attach() })
        runBlocking { withTimeout(5_000) { while (opened.isEmpty()) delay(10) } }
        assertTrue((System.nanoTime() - started) / 1_000_000 < 3_000, "an address gets its short time only")
        assertTrue(ann.tryingAnotherRoute.value)
        assertEquals(SessionState.Connecting, ann.state.value, "no word of failure while there is a route left")
        gate.complete(Unit)
        room(ann) { it.players.size == 2 }
        assertFalse(ann.tryingAnotherRoute.value)
    }

    @Test
    fun `a route that opens but gets no answer is closed and passed over`() {
        val (mine, theirs) = MessageLinks.pair()
        val ann = join(link("mute", 200) { mine }, link("good") { attach() })
        room(ann) { it.players.size == 2 }
        assertEquals(listOf("mute", "good"), opened)
        runBlocking {
            assertIs<ClientMessage.JoinRoom>(Protocol.decodeClient(theirs.receive()!!))
            assertNull(theirs.receive())
        }
    }

    @Test
    fun `when everything fails there is one message, in time`() {
        val started = System.nanoTime()
        val ann = join(dead, swallowing, link("bluetooth", 300) { awaitCancellation() })
        assertEquals(RemoteGameSession.ALL_UNREACHABLE, closed(ann))
        assertTrue((System.nanoTime() - started) / 1_000_000 < 3_500)
        assertEquals(listOf("bluetooth"), opened)
        assertFalse(ann.tryingAnotherRoute.value)

        assertEquals(RemoteGameSession.NETWORK_UNREACHABLE, closed(join(dead)))
        assertEquals(RemoteGameSession.LINK_UNREACHABLE, closed(join(link("x") { throw IOException("no") })))
        assertEquals(RemoteGameSession.BAD_ADDRESS, closed(join(JoinRoute.Address("not an address"))))
        assertEquals(RemoteGameSession.BAD_ADDRESS, closed(join()))
    }

    @Test
    fun `an answer from the host is final`() {
        val bluetooth = link("bluetooth") { attach() }
        assertTrue("ZZZZ" in closed(join(dead, real, bluetooth, roomCode = "ZZZZ", timings = patient)).orEmpty())

        val outdated = link("outdated") {
            val (mine, theirs) = MessageLinks.pair()
            theirs.send(Protocol.encode(ServerMessage.Closed(Protocol.UPDATE_APP) as ServerMessage))
            mine
        }
        assertEquals(Protocol.UPDATE_APP, closed(join(outdated, bluetooth)))

        val ann = join(real, bluetooth, timings = patient)
        room(ann) { it.players.size == 2 }
        host.removePlayer(room(host) { it.players.size == 2 }.players.last().id)
        assertEquals(RoomEngine.REMOVED, closed(ann))
        assertEquals(RoomEngine.REMOVED, closed(join(real, bluetooth, timings = patient)))

        val others = (2..8).map { n -> RemoteGameSession(scope, { attach() }, code, "G$n", "g$n-id").also { s -> room(s) { it.players.size == n } } }
        val late = Sessions.join(scope, listOf(real, bluetooth), code, "Late", "late-id", patient)
        assertEquals("This room is full (8 players)", closed(late))
        assertEquals(7, others.size)
        assertEquals(listOf("outdated"), opened)
    }

    /** A link route that a test can cut and bring back. */
    private inner class Radio(val name: String) {
        @Volatile
        var up = true

        @Volatile
        var current: MessageLink? = null
        val route = link(name) { if (up) attach().also { current = it } else throw IOException("Nobody there") }

        fun drop() = runBlocking { current?.close() ?: Unit }
    }

    @Test
    fun `reconnecting starts with the route that worked and moves on when it is gone`() {
        val first = Radio("first").also { it.up = false }
        val second = Radio("second")
        val ann = join(first.route, second.route)
        room(ann) { it.players.size == 2 }
        assertEquals(listOf("first", "second"), opened)

        first.up = true
        second.drop()
        room(ann) { it.you?.connected == false }
        room(ann) { it.you?.connected == true }
        assertEquals(listOf("first", "second", "second"), opened, "straight back the way it came")

        second.up = false
        second.drop()
        room(ann) { it.you?.connected == false }
        room(ann) { it.you?.connected == true }
        assertEquals("first", opened.last())
        assertFalse(ann.tryingAnotherRoute.value, "that is for joining only")

        first.up = false
        first.drop()
        assertEquals(RemoteGameSession.LOST_CONNECTION, closed(ann))
        assertEquals(setOf("first", "second"), opened.takeLast(2).toSet(), "every route was tried again before giving up")
    }

    @Test
    fun `a lost link is replaced by an address at once`() {
        val radio = Radio("bluetooth")
        val ann = join(radio.route, real, timings = timings.copy(reconnectWindowMs = 20_000))
        room(ann) { it.players.size == 2 }
        radio.up = false
        val started = System.nanoTime()
        radio.drop()
        room(ann) { it.you?.connected == false }
        room(ann) { it.you?.connected == true }
        assertTrue((System.nanoTime() - started) / 1_000_000 < 4_000)
        assertEquals(listOf("bluetooth", "bluetooth"), opened)
    }

    @Test
    fun `leaving halfway through leaves nothing behind`() {
        awaitConnections(1)
        val cancelled = CompletableDeferred<Unit>()
        val ann = join(
            dead,
            link("waiting", 10_000) {
                try {
                    awaitCancellation()
                } finally {
                    cancelled.complete(Unit)
                }
            },
            link("never") { attach() },
        )
        runBlocking { withTimeout(5_000) { while (opened.isEmpty()) delay(10) } }
        ann.leave()
        assertNull(closed(ann))
        runBlocking { withTimeout(5_000) { cancelled.await() } }

        // Opened, and waiting for an answer: the link is closed.
        val (mine, theirs) = MessageLinks.pair()
        val own = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        Sessions.join(own, listOf(dead, link("mute", 10_000) { mine }, link("never") { attach() }), code, "Bob", "bob-id", timings)
        runBlocking {
            withTimeout(5_000) { theirs.receive() }
            own.cancel()
            withTimeout(5_000) { assertNull(theirs.receive()) }
        }
        Thread.sleep(200)
        assertEquals(listOf("waiting", "mute"), opened)
        awaitConnections(1)
    }

    @Test
    fun `the usual times fit the routes`() {
        val address = JoinRoute.Address("10.0.0.1")
        val bluetooth = JoinRoute.Link(25_000) { attach() }
        assertEquals(RemoteGameSession.Timings(), JoinRoute.timings(listOf(address)), "alone, an address keeps its longer time")
        assertEquals(4_000, JoinRoute.timings(listOf(address, bluetooth)).connectTimeoutMs)
        assertEquals(60_000, JoinRoute.timings(listOf(bluetooth)).reconnectWindowMs)
        assertEquals(26_000, JoinRoute.timings(listOf(address, address)).reconnectWindowMs)
    }
}
