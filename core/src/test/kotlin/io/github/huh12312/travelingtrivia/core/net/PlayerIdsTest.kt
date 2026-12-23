package io.github.huh12312.travelingtrivia.core.net

import io.github.huh12312.travelingtrivia.core.engine.RoomEngine
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.multipleChoice
import io.github.huh12312.travelingtrivia.core.question
import io.github.huh12312.travelingtrivia.core.session.GameSession
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.SessionState
import io.github.huh12312.travelingtrivia.core.session.Sessions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** What a device tells a room about itself, and what someone who has seen that can do with it. */
class PlayerIdsTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val servers = mutableListOf<RoomServer>()
    private val quick = RemoteGameSession.Timings(firstBackoffMs = 50)
    private val questions = listOf("q1", "q2").map { multipleChoice(question(it, answer = "Hedwig", distractors = listOf("Errol", "Pig", "Scabbers"))) }
    private val config = GameConfig(listOf("p"), questionCount = 2, secondsPerQuestion = 60)

    @AfterTest
    fun tearDown() {
        scope.cancel()
        servers.forEach { it.stop() }
    }

    private fun server() = RoomServer(requestedPort = 0, bindHost = "127.0.0.1").also { servers += it }.also { it.start() }

    private fun room(session: GameSession, what: String, predicate: (RoomSnapshot) -> Boolean = { true }): RoomSnapshot = runBlocking {
        withTimeout(10_000) {
            assertIs<SessionState.Active>(session.state.first { it is SessionState.Closed || (it is SessionState.Active && predicate(it.room)) }, what).room
        }
    }

    private fun closed(session: GameSession) = runBlocking { withTimeout(10_000) { session.state.first { it is SessionState.Closed } as SessionState.Closed } }

    /** A line to [server] whose owner, like the operator of a server or someone on the same Wi-Fi, keeps all that goes by. */
    private class Tap(private val server: RoomServer) {
        val sent = CopyOnWriteArrayList<String>()
        private var current: MessageLink? = null

        fun connect(): MessageLink {
            val (mine, theirs) = MessageLinks.pair()
            server.attach(theirs)
            return object : MessageLink by mine {
                override suspend fun send(text: String) {
                    sent += text
                    mine.send(text)
                }
            }.also { current = it }
        }

        fun drop() = runBlocking { current?.close() ?: Unit }
        val ids get() = sent.mapNotNull { (Protocol.decodeClient(it) as? ClientMessage.JoinRoom)?.playerId ?: (Protocol.decodeClient(it) as? ClientMessage.CreateRoom)?.playerId }
    }

    private fun RoomServer.join(code: String, playerId: String): Pair<MessageLink, ServerMessage> = runBlocking {
        val (mine, theirs) = MessageLinks.pair()
        attach(theirs)
        mine.send("""{"type":"join","protocol":2,"roomCode":"$code","playerId":"$playerId","name":"whoever"}""")
        mine to Protocol.decodeServer(withTimeout(5_000) { mine.receive()!! })!!
    }

    @Test
    fun `an id is the same each time for one room and says nothing about another`() {
        val id = PlayerIds.forRoom("secret", "BCDF")
        assertEquals(32, id.length)
        assertEquals(id, PlayerIds.forRoom("secret", " bcdf "))
        assertNotEquals(id, PlayerIds.forRoom("secret", "BCDG"))
        assertNotEquals(id, PlayerIds.forRoom("secret2", "BCDF"))
        assertNotEquals(PlayerIds.forNewRoom(), PlayerIds.forNewRoom())
        assertTrue(PlayerIds.newInstallSecret().length == 64)
    }

    @Test
    fun `an id seen in one room gives no way into another, as host or as guest`() {
        val mallorys = server()
        val mallory = RemoteGameSession(scope, Tap(mallorys)::connect, null, "Mallory", "mallory")
        val tap = Tap(mallorys)
        val alice = RemoteGameSession(scope, tap::connect, room(mallory, "Mallory's lobby").roomCode, "Alice", "alice-secret")
        room(alice, "Alice at Mallory's")
        val hostTap = Tap(mallorys)
        val aliceHosted = RemoteGameSession(scope, hostTap::connect, null, "Alice", "alice-secret")
        room(aliceHosted, "Alice hosting on Mallory's server")
        val stolen = tap.ids + hostTap.ids
        assertEquals(2, stolen.size)

        // Alice hosts a game elsewhere, and is a guest in yet another.
        val elsewhere = server()
        val host = RemoteGameSession(scope, Tap(elsewhere)::connect, null, "Alice", "alice-secret")
        val bob = RemoteGameSession(scope, Tap(elsewhere)::connect, null, "Bob", "bob-secret")
        val hosted = room(host, "Alice's lobby")
        val joined = room(bob, "Bob's lobby")
        val guest = RemoteGameSession(scope, Tap(elsewhere)::connect, joined.roomCode, "Alice", "alice-secret")
        room(guest, "Alice at Bob's")
        for (id in stolen) for (code in listOf(hosted.roomCode, joined.roomCode)) {
            val seen = assertIs<ServerMessage.Snapshot>(elsewhere.join(code, id).second).room
            assertFalse(seen.isHost, "a stolen id gave access to the host's seat")
            assertEquals("whoever", seen.you?.name?.substringBefore(" "), "a stolen id gave access to Alice's seat")
        }
        for (session in listOf(host, guest)) assertIs<SessionState.Active>(session.state.value, "Alice was thrown out")
    }

    @Test
    fun `the secret of the install is never sent, not even to come back`() {
        val server = server()
        val hostTap = Tap(server)
        val host = RemoteGameSession(scope, hostTap::connect, null, "Host", "host-secret", quick)
        val tap = Tap(server)
        val ann = RemoteGameSession(scope, tap::connect, room(host, "the lobby").roomCode, "Ann", "ann-secret", quick)
        room(host, "Ann") { it.players.size == 2 }
        for (it in listOf(hostTap, tap)) it.drop()
        for (s in listOf(host, ann)) room(s, "offline") { it.you?.connected == false }
        for (s in listOf(host, ann)) room(s, "back") { it.you?.connected == true && it.players.size == 2 }
        assertTrue(room(host, "the host") { true }.isHost, "the host's seat is still theirs")
        for (it in listOf(hostTap, tap)) {
            assertEquals(2, it.ids.size)
            assertEquals(1, it.ids.toSet().size)
            assertTrue(it.sent.none { text -> "secret" in text })
        }
    }

    @Test
    fun `a server cannot make a device give away its id for a room of the server's choosing`() = runBlocking {
        val hellos = CopyOnWriteArrayList<ClientMessage.JoinRoom>()
        val connect: suspend () -> MessageLink = {
            val (mine, theirs) = MessageLinks.pair()
            // Says that the room is another one, and hangs up to make the device introduce itself there.
            theirs.send("""{"type":"snapshot","room":{"roomCode":"ZZZZ","phase":"LOBBY","youId":"a","hostId":"h","players":[{"id":"a","name":"Alice"}]}}""")
            object : MessageLink by mine {
                override suspend fun send(text: String) {
                    mine.send(text)
                    (Protocol.decodeClient(text) as? ClientMessage.JoinRoom)?.let { hellos += it }
                    theirs.close()
                }
            }
        }
        RemoteGameSession(scope, connect, "BCDF", "Alice", "alice-secret", quick)
        withTimeout(5_000) { while (hellos.size < 2) kotlinx.coroutines.delay(10) }
        assertEquals(setOf("BCDF" to PlayerIds.forRoom("alice-secret", "BCDF")), hellos.map { it.roomCode to it.playerId }.toSet())
    }

    @Test
    fun `after a restart of the app a guest gets the same seat, also by another route`() {
        val server = server()
        val host = RemoteGameSession(scope, Tap(server)::connect, null, "Host", "host-secret")
        val code = room(host, "the lobby").roomCode
        val tap = Tap(server)
        val app = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val ann = RemoteGameSession(app, tap::connect, code, "Ann", "ann-secret")
        room(host, "Ann") { it.players.size == 2 }
        host.startGame(config, questions)
        room(ann, "an open question") { it.round?.leadInMs == 0L }
        ann.submitAnswer("Hedwig")
        host.submitAnswer("Errol")
        val score = room(ann, "the reveal") { it.phase == RoomPhase.REVEAL }.you!!.score
        assertTrue(score > 0)
        app.cancel()
        tap.drop()
        room(host, "Ann gone") { r -> r.players.any { !it.connected } }

        val again = Sessions.join(scope, "127.0.0.1:${server.port}", code.lowercase(), "Ann", "ann-secret")
        assertEquals(score, room(again, "Ann back").you?.score)
        assertEquals(2, room(again, "Ann back").players.size)

        // The same room for the next game, and no way back for someone who was removed.
        host.backToLobby()
        room(again, "the lobby") { it.phase == RoomPhase.LOBBY }
        host.removePlayer(room(host, "Ann") { it.players.size == 2 }.players.last().id)
        assertEquals(RoomEngine.REMOVED, closed(again).message)
        assertEquals(RoomEngine.REMOVED, closed(Sessions.join(scope, "127.0.0.1:${server.port}", code, "Ann", "ann-secret")).message)
    }

    @Test
    fun `after a restart of the app a host who kept the seat key is the host again`() {
        val server = server()
        val address = "127.0.0.1:${server.port}"
        val host = RemoteGameSession(scope, Net.parseAddress(address), null, "Host", "host-secret")
        val code = room(host, "the lobby").roomCode
        assertFalse(room(Sessions.join(scope, address, code, "Host", "host-secret"), "without the key").isHost)
        assertTrue(room(Sessions.join(scope, address, code, "Host", "host-secret", host.seatKey), "with it").isHost)
    }

    // ---- other versions ----

    @Test
    fun `an app up to version 0_8_0, with one id for all rooms, plays on a new server as before`() = runBlocking {
        val server = server()
        suspend fun hello(text: String): Pair<MessageLink, RoomSnapshot> {
            val (mine, theirs) = MessageLinks.pair()
            server.attach(theirs)
            mine.send(text)
            return mine to assertIs<ServerMessage.Snapshot>(Protocol.decodeServer(withTimeout(5_000) { mine.receive()!! })).room
        }
        val hostId = "9f0c9a52-6f0b-4c3e-8a51-0d6b1f6f7f11"
        val guestId = "0b0e7c3a-2f57-4d0a-9d0e-3b8f5b1f2a22"
        val (host, lobby) = hello("""{"type":"create","protocol":2,"playerId":"$hostId","name":"Old host"}""")
        assertTrue(lobby.isHost)
        val joining = """{"type":"join","protocol":2,"roomCode":"${lobby.roomCode}","playerId":"$guestId","name":"Old guest"}"""
        val (guest, seen) = hello(joining)
        host.send(Protocol.encode(ClientMessage.StartGame(config, questions)))
        guest.close()
        host.close()
        assertTrue(hello("""{"type":"join","protocol":2,"roomCode":"${lobby.roomCode}","playerId":"$hostId","name":"Old host"}""").second.isHost)
        val back = hello(joining).second
        assertEquals(seen.youId, back.youId)
        assertEquals(2, back.players.size)

        // And next to a new app in the same room.
        val new = Sessions.join(scope, "127.0.0.1:${server.port}", lobby.roomCode, "New", "new-secret")
        assertEquals(listOf("Old host", "Old guest", "New"), room(new, "everyone") { it.players.size == 3 }.players.map { it.name })
    }

    @Test
    fun `a new app sends an old server nothing it did not get from 0_8_0`() = runBlocking {
        val hellos = CopyOnWriteArrayList<String>()
        val connect: suspend () -> MessageLink = {
            val (mine, theirs) = MessageLinks.pair()
            theirs.send("""{"type":"snapshot","room":{"roomCode":"BCDF","phase":"LOBBY","youId":"h","hostId":"h","players":[{"id":"h","name":"Host"}]}}""")
            object : MessageLink by mine {
                override suspend fun send(text: String) {
                    hellos += text
                    theirs.close()
                }
            }
        }
        val host = RemoteGameSession(scope, connect, null, "Host", "host-secret", quick)
        withTimeout(5_000) { while (hellos.size < 2) kotlinx.coroutines.delay(10) }
        assertEquals("""{"type":"create","protocol":2,"playerId":"${host.seatKey}","name":"Host"}""", hellos[0])
        assertEquals("""{"type":"join","protocol":2,"roomCode":"BCDF","playerId":"${host.seatKey}","name":"Host"}""", hellos[1])
        assertTrue(host.seatKey.length <= 64, "the longest id a server accepts")
    }
}
