package io.github.huh12312.travelingtrivia.core.net

import io.github.huh12312.travelingtrivia.core.engine.RoomEngine
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.multipleChoice
import io.github.huh12312.travelingtrivia.core.question
import io.github.huh12312.travelingtrivia.core.score.Scoring
import io.github.huh12312.travelingtrivia.core.session.GameSession
import io.github.huh12312.travelingtrivia.core.session.GameSummary
import io.github.huh12312.travelingtrivia.core.session.HostedGame
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.RoundState
import io.github.huh12312.travelingtrivia.core.session.SessionState
import io.github.huh12312.travelingtrivia.core.session.Sessions
import io.github.huh12312.travelingtrivia.core.typed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Real sockets on loopback: a [RoomServer], and players connected through [RemoteGameSession]. */
class RoomServerEndToEndTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val servers = mutableListOf<RoomServer>()
    private val closeables = mutableListOf<AutoCloseable>()

    private val q1 = multipleChoice(question("q1", Difficulty.EASY, answer = "Hedwig", distractors = listOf("Errol", "Pig", "Scabbers")))
    private val q2 = typed(question("q2", Difficulty.MEDIUM, answer = "Zzyzx Quillfeather", distractors = listOf("Legolas", "Boromir", "Gloin")))
    private val q3 = multipleChoice(question("q3", Difficulty.HARD, answer = "Pikachu", distractors = listOf("Raichu", "Pichu", "Eevee")))
    private val config = GameConfig(packIds = listOf("p"), questionCount = 3, secondsPerQuestion = 30)

    @AfterTest
    fun tearDown() {
        scope.cancel()
        closeables.forEach { quietly { it.close() } }
        servers.forEach { it.stop() }
    }

    private fun server(maxRooms: Int = 10, hostGraceMs: Long = RoomEngine.HOST_GRACE_MS): RoomServer =
        RoomServer(requestedPort = 0, maxRooms = maxRooms, bindHost = "127.0.0.1", hostGraceMs = hostGraceMs)
            .also { servers += it }
            .also { it.start() }

    private fun endpoint(port: Int) = checkNotNull(Net.parseAddress("127.0.0.1:$port"))

    private fun create(port: Int, name: String, id: String): GameSession =
        RemoteGameSession(scope, endpoint(port), roomCode = null, playerName = name, installSecret = id)

    private fun awaitRoom(session: GameSession, what: String, predicate: (RoomSnapshot) -> Boolean): RoomSnapshot = runBlocking {
        try {
            withTimeout(10_000) {
                val state = session.state.first { it is SessionState.Closed || (it is SessionState.Active && predicate(it.room)) }
                assertIs<SessionState.Active>(state, "waiting for $what").room
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw AssertionError("timed out waiting for $what; state is ${session.state.value}")
        }
    }

    private fun awaitClosed(session: GameSession, timeoutMs: Long = 10_000): SessionState.Closed = runBlocking {
        try {
            withTimeout(timeoutMs) { session.state.first { it is SessionState.Closed } as SessionState.Closed }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw AssertionError("timed out waiting for Closed; state is ${session.state.value}")
        }
    }

    private fun awaitPhase(session: GameSession, phase: RoomPhase, index: Int? = null) =
        awaitRoom(session, "$phase ${index ?: ""}") {
            // A question counts as open once its lead-in is over and answers are accepted.
            it.phase == phase && (index == null || it.round?.index == index) && (it.round?.leadInMs ?: 0L) == 0L
        }

    @Test
    fun `three players play a whole game and agree on the scores`() {
        val port = server().port
        val host = create(port, "Hermione", "host-id")
        val code = awaitPhase(host, RoomPhase.LOBBY).roomCode
        assertTrue(Regex("[${RoomServer.ROOM_CODE_ALPHABET}]{4}").matches(code), code)

        val ann = Sessions.join(scope, "127.0.0.1:$port", code.lowercase(), "Ann", "ann-id")
        val bob = Sessions.join(scope, "ws://localhost:$port", " $code ", "Hermione", "bob-id")
        val all = listOf(host, ann, bob)
        for (s in all) awaitRoom(s, "three players") { it.players.size == 3 }
        with(awaitPhase(bob, RoomPhase.LOBBY)) {
            assertEquals("Hermione 2", you?.name)
            assertEquals("Hermione", players.single { it.id == hostId }.name)
            assertFalse(isHost)
            assertEquals(listOf("Hermione", "Ann", "Hermione 2"), players.map { it.name })
        }

        // Only the host may start.
        ann.startGame(config, listOf(q3))
        host.startGame(config, listOf(q1, q2, q3))
        for (s in all) {
            val room = awaitPhase(s, RoomPhase.QUESTION, 0)
            assertEquals(3, room.game?.totalQuestions)
            assertEquals(q1.options, room.round?.options)
            assertNull(room.round?.reveal)
            assertTrue((room.round?.remainingMs ?: 0) in 25_000..30_000)
        }

        // Q1: all three answer; Bob is wrong.
        host.submitAnswer("Hedwig")
        awaitRoom(ann, "host answered") { r -> r.players.first { it.name == "Hermione" }.answered }
        assertEquals(RoomPhase.QUESTION, (ann.state.value as SessionState.Active).room.phase)
        ann.submitAnswer("Hedwig")
        ann.submitAnswer("Errol") // first answer wins
        bob.submitAnswer("Errol")
        for (s in all) {
            val room = awaitPhase(s, RoomPhase.REVEAL, 0)
            assertEquals("Hedwig", room.round?.reveal?.correctAnswer)
            assertEquals(listOf(true, true, false), room.players.map { it.lastRound?.correct })
        }
        assertEquals("Errol", awaitPhase(bob, RoomPhase.REVEAL, 0).round?.yourAnswer)

        // Q2 (typed): a guest cannot advance; the host can.
        bob.next()
        host.next()
        for (s in all) assertEquals(emptyList(), awaitPhase(s, RoomPhase.QUESTION, 1).round?.options)
        host.submitAnswer("zzyzx quilfeather") // forgiven typo
        ann.submitAnswer("Legolas")
        bob.submitAnswer("Zzyzx Quillfeather")
        for (s in all) {
            val room = awaitPhase(s, RoomPhase.REVEAL, 1)
            assertEquals(listOf(true, false, true), room.players.map { it.lastRound?.correct })
            assertEquals(listOf(2, 0, 1), room.players.map { it.streak })
        }

        // Q3
        host.next()
        for (s in all) awaitPhase(s, RoomPhase.QUESTION, 2)
        for (s in all) s.submitAnswer("Pikachu")
        for (s in all) awaitPhase(s, RoomPhase.REVEAL, 2)
        host.next()

        val finals = all.map { awaitPhase(it, RoomPhase.FINISHED) }
        assertEquals(listOf("Hermione", "Ann", "Hermione 2"), finals.map { it.you?.name })
        for (room in finals) {
            assertNull(room.round)
            assertEquals(finals[0].players, room.players, "every device shows the same scoreboard")
            assertEquals(listOf(3, 2, 2), room.players.map { it.correctCount })
        }
        val scores = finals[0].players.map { it.score }
        // Base points alone: host 100+150+200, Ann 100+200, Bob 150+200; bonuses only ever add.
        assertTrue(scores[0] in 450 + 15 + 40..450 + 225 + 55, scores.toString())
        assertTrue(scores[1] in 300..300 + 150, scores.toString())
        assertTrue(scores[2] in 350 + 20..350 + 175 + 20, scores.toString())

        // Same room, another game.
        host.backToLobby()
        for (s in all) assertEquals(code, awaitPhase(s, RoomPhase.LOBBY).roomCode)
        host.startGame(config, listOf(q3))
        for (s in all) awaitRoom(s, "fresh game") { it.phase == RoomPhase.QUESTION && it.players.all { p -> p.score == 0 } }

        // A guest leaving mid-game stays on the board as disconnected; the host leaving ends it for everyone.
        ann.leave()
        assertEquals(SessionState.Closed(null), ann.state.value)
        awaitRoom(bob, "Ann shown as gone") { r -> !r.players.first { it.name == "Ann" }.connected }
        host.leave()
        assertEquals(SessionState.Closed(RoomEngine.HOST_LEFT), awaitClosed(bob))
        awaitNoRooms(servers.single())
    }

    @Test
    fun `the answer is never on the wire before the reveal`() {
        val port = server().port
        val host = create(port, "Host", "host-id")
        val code = awaitPhase(host, RoomPhase.LOBBY).roomCode

        val spy = RawClient(port)
        spy.send(Protocol.encode(ClientMessage.JoinRoom(Protocol.VERSION, code, "spy-id", "Spy")))
        awaitRoom(host, "spy joined") { it.players.size == 2 }

        host.startGame(config, listOf(q2))
        awaitPhase(host, RoomPhase.QUESTION, 0)
        host.submitAnswer("Zzyzx Quillfeather")
        awaitRoom(host, "own answer echoed") { it.round?.yourAnswer != null }
        spy.awaitFrame { """"answered":true""" in it }
        val beforeReveal = spy.frames.toList()
        assertTrue(beforeReveal.any { """"phase":"QUESTION"""" in it })
        assertTrue(beforeReveal.none { "Zzyzx" in it || "Because q2" in it }, "answer or explanation leaked:\n" + beforeReveal.joinToString("\n"))

        spy.send(Protocol.encode(ClientMessage.SubmitAnswer("no idea", 0)))
        val reveal = spy.awaitFrame { """"phase":"REVEAL"""" in it }
        assertTrue("Zzyzx Quillfeather" in reveal)
    }

    @Test
    fun `a wrong room code is explained`() {
        val port = server().port
        val session = Sessions.join(scope, "127.0.0.1:$port", "zzzz", "Ann", "ann-id")
        val closed = awaitClosed(session)
        assertTrue("ZZZZ" in closed.message.orEmpty(), closed.toString())
        assertTrue("No game found" in closed.message.orEmpty(), closed.toString())
    }

    @Test
    fun `a different protocol version is told who must update`() {
        val port = server().port
        val old = RemoteGameSession(scope, endpoint(port), null, "Old", "old-id", protocolVersion = Protocol.VERSION - 1)
        assertEquals(SessionState.Closed("Update the app to join this game"), awaitClosed(old))
        val new = RemoteGameSession(scope, endpoint(port), "BCDF", "New", "new-id", protocolVersion = Protocol.VERSION + 1)
        assertEquals(SessionState.Closed(Protocol.UPDATE_HOST), awaitClosed(new))
        assertTrue(servers.single().roomCodes.isEmpty(), "a refused client must not leave a room behind")
    }

    @Test
    fun `something that is not the app is turned away`() {
        val port = server().port
        val stranger = RawClient(port)
        stranger.send("hello?")
        assertTrue(""""type":"closed"""" in stranger.awaitFrame { true })
        val wrongOrder = RawClient(port)
        wrongOrder.send("""{"type":"next","protocol":${Protocol.VERSION}}""")
        assertTrue(""""type":"closed"""" in wrongOrder.awaitFrame { true })
    }

    @Test
    fun `an unreachable or malformed address fails quickly with a message`() {
        val deadPort = ServerSocket(0).use { it.localPort }
        val started = System.nanoTime()
        val unreachable = Sessions.join(scope, "127.0.0.1:$deadPort", "BCDF", "Ann", "ann-id")
        assertEquals(SessionState.Connecting, unreachable.state.value)
        val closed = awaitClosed(unreachable, timeoutMs = 8_000)
        assertTrue("Couldn't reach" in closed.message.orEmpty(), closed.toString())
        assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) < 8_000)

        val malformed = Sessions.join(scope, "not an address", "BCDF", "Ann", "ann-id")
        assertEquals(SessionState.Closed(RemoteGameSession.BAD_ADDRESS), awaitClosed(malformed))
        malformed.leave()
        assertEquals(SessionState.Closed(RemoteGameSession.BAD_ADDRESS), malformed.state.value)
    }

    @Test
    fun `a server that accepts the connection but never answers is given up on`() {
        val silent = ServerSocket(0, 5, InetAddress.getLoopbackAddress()).also { closeables += it }
        val timings = RemoteGameSession.Timings(connectTimeoutMs = 700)
        val started = System.nanoTime()
        val session = RemoteGameSession(scope, endpoint(silent.localPort), "BCDF", "Ann", "ann-id", timings)
        val closed = awaitClosed(session, timeoutMs = 5_000)
        val took = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        assertTrue("Couldn't reach" in closed.message.orEmpty(), closed.toString())
        assertTrue(took in 600..3_000, "gave up after $took ms")
    }

    @Test
    fun `the ninth player over the network is told the room is full`() {
        val port = server().port
        val host = create(port, "Host", "p1")
        val code = awaitPhase(host, RoomPhase.LOBBY).roomCode
        val guests = (2..GameConfig.MAX_PLAYERS).map { Sessions.join(scope, "127.0.0.1:$port", code, "Guest", "p$it") }
        for (guest in guests) awaitRoom(guest, "a full room") { it.players.size == GameConfig.MAX_PLAYERS }
        assertEquals(GameConfig.MAX_PLAYERS, awaitRoom(host, "a full room") { it.players.size == 8 }.players.map { it.name }.toSet().size)

        val ninth = Sessions.join(scope, "127.0.0.1:$port", code, "Late", "p9")
        assertEquals(SessionState.Closed("This room is full (8 players)"), awaitClosed(ninth))
        assertEquals(8, (host.state.value as SessionState.Active).room.players.size)

        // When a seat frees up in the lobby, a new player fits.
        guests.last().leave()
        awaitRoom(host, "seven players") { it.players.size == 7 }
        val tenth = Sessions.join(scope, "127.0.0.1:$port", code, "Late", "p10")
        awaitRoom(tenth, "eight again") { it.players.size == 8 }
    }

    @Test
    fun `a dropped player reconnects by itself and keeps score`() {
        val port = server().port
        val relay = Relay(port).also { closeables += it }
        val host = create(port, "Host", "host-id")
        val code = awaitPhase(host, RoomPhase.LOBBY).roomCode
        val timings = RemoteGameSession.Timings(reconnectWindowMs = 10_000, firstBackoffMs = 100)
        val ann = RemoteGameSession(scope, endpoint(relay.port), code, "Ann", "ann-id", timings)
        awaitRoom(host, "Ann joined") { it.players.size == 2 }

        host.startGame(config, listOf(q1, q3))
        awaitPhase(ann, RoomPhase.QUESTION, 0)
        ann.submitAnswer("Hedwig")
        host.submitAnswer("Errol")
        val annScore = awaitPhase(ann, RoomPhase.REVEAL, 0).you!!.score
        assertTrue(annScore >= 100)

        relay.accepting = false
        relay.dropConnections()
        awaitRoom(host, "host sees Ann gone") { r -> !r.players.first { it.name == "Ann" }.connected }
        awaitRoom(ann, "Ann sees herself offline") { it.you?.connected == false }
        // The game goes on without her.
        host.next()
        awaitPhase(host, RoomPhase.QUESTION, 1)
        ann.submitAnswer("Pikachu") // typed while offline: must not be replayed later

        relay.accepting = true
        val back = awaitRoom(ann, "Ann back in the game") { it.you?.connected == true && it.round?.index == 1 }
        assertEquals(RoomPhase.QUESTION, back.phase)
        assertEquals(annScore, back.you?.score)
        assertNull(back.round?.yourAnswer)
        awaitRoom(host, "host sees Ann back") { r -> r.players.size == 2 && r.players.all { it.connected } }

        host.submitAnswer("Pikachu")
        runBlocking { delay(300) }
        assertEquals(RoomPhase.QUESTION, (host.state.value as SessionState.Active).room.phase, "the round waits for Ann again")
        ann.submitAnswer("Pikachu")
        awaitPhase(host, RoomPhase.REVEAL, 1)
        host.next()
        val hostFinal = awaitPhase(host, RoomPhase.FINISHED)
        val annFinal = awaitPhase(ann, RoomPhase.FINISHED)
        assertEquals(hostFinal.players, annFinal.players)
        assertTrue(annFinal.you!!.score >= annScore + 200)
    }

    @Test
    fun `reconnecting gives up after the window`() {
        val port = server().port
        val relay = Relay(port).also { closeables += it }
        val host = create(port, "Host", "host-id")
        val code = awaitPhase(host, RoomPhase.LOBBY).roomCode
        val timings = RemoteGameSession.Timings(reconnectWindowMs = 1_500, firstBackoffMs = 100)
        val ann = RemoteGameSession(scope, endpoint(relay.port), code, "Ann", "ann-id", timings)
        awaitPhase(ann, RoomPhase.LOBBY)

        relay.accepting = false
        val started = System.nanoTime()
        relay.dropConnections()
        assertEquals(SessionState.Closed("Lost connection to the game"), awaitClosed(ann))
        val took = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        assertTrue(took in 1_000..6_000, "gave up after $took ms")
        // In the lobby a dropped guest is simply removed.
        awaitRoom(host, "Ann removed from lobby") { it.players.size == 1 }
    }

    @Test
    fun `a room whose host stays away is closed for the guests`() {
        val port = server(hostGraceMs = 600).port
        val relay = Relay(port).also { closeables += it }
        val timings = RemoteGameSession.Timings(reconnectWindowMs = 400, firstBackoffMs = 100)
        val host = RemoteGameSession(scope, endpoint(relay.port), null, "Host", "host-id", timings)
        val code = awaitPhase(host, RoomPhase.LOBBY).roomCode
        val ann = Sessions.join(scope, "127.0.0.1:$port", code, "Ann", "ann-id")
        awaitRoom(ann, "both in lobby") { it.players.size == 2 }

        relay.accepting = false
        relay.dropConnections()
        awaitRoom(ann, "host shown offline") { r -> !r.players.first { it.name == "Host" }.connected }
        assertEquals(SessionState.Closed(RoomEngine.HOST_GONE), awaitClosed(ann))
        assertEquals(SessionState.Closed(RemoteGameSession.LOST_CONNECTION), awaitClosed(host))
        awaitNoRooms(servers.single())
    }

    @Test
    fun `hosting on this device, a friend joining, and the host closing`() = runBlocking {
        val hosted = Sessions.host(scope, "Host", "host-id", port = 0)
        assertTrue(hosted.port > 0)
        val room = assertIs<SessionState.Active>(hosted.session.state.value).room
        assertEquals(hosted.roomCode, room.roomCode)
        assertTrue(room.isHost)
        assertEquals("ok", health(hosted.port))

        val friend = Sessions.join(scope, "127.0.0.1:${hosted.port}", hosted.roomCode, "Friend", "friend-id")
        awaitRoom(friend, "friend in lobby") { it.players.size == 2 }

        // A phone hosts one game: nobody else can open a second room on it.
        val squatter = create(hosted.port, "Squatter", "squatter-id")
        assertTrue("already hosting" in awaitClosed(squatter).message.orEmpty())

        hosted.session.startGame(config, listOf(q1))
        awaitPhase(friend, RoomPhase.QUESTION, 0)

        hosted.close()
        hosted.close()
        assertEquals(SessionState.Closed(null), hosted.session.state.value)
        assertEquals(SessionState.Closed(RoomEngine.HOST_LEFT), awaitClosed(friend))
        awaitPortFree(hosted.port)
    }

    @Test
    fun `cancelling the scope of a hosted game stops its server`() = runBlocking {
        val own = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val hosted = Sessions.host(own, "Host", "host-id", port = 0)
        assertEquals("ok", health(hosted.port))
        own.cancel()
        assertEquals(SessionState.Closed(null), awaitClosed(hosted.session))
        awaitPortFree(hosted.port)
    }

    @Test
    fun `a busy port falls through to the next one and stop is idempotent`() {
        // Find a port whose neighbour is free too, then occupy it.
        val blocker = ServerSocket(0, 1, InetAddress.getByName("0.0.0.0"))
        closeables += blocker
        val busy = blocker.localPort
        val server = RoomServer(requestedPort = busy).also { servers += it }
        assertEquals(0, server.port)
        val actual = server.start()
        assertNotEquals(busy, actual)
        assertTrue(actual in busy + 1 until busy + RoomServer.PORT_ATTEMPTS, "requested $busy, got $actual")
        assertEquals(actual, server.port)
        assertEquals(actual, server.start(), "starting twice is harmless")
        assertEquals("ok", health(actual))

        server.stop()
        server.stop()
        awaitPortFree(actual)
        assertFailsWith<IllegalStateException> { server.start() }

        RoomServer(requestedPort = busy).stop() // never started: nothing to do
    }

    @Test
    fun `no free port is reported as an error`() {
        // The top of the port range leaves a single candidate; occupy it.
        val server = RoomServer(requestedPort = 65535, bindHost = "127.0.0.1").also { servers += it }
        val holder = runCatching { ServerSocket(65535, 1, InetAddress.getByName("127.0.0.1")) }.getOrNull()?.also { closeables += it }
        if (holder == null) return // something else already owns 65535; the case cannot be staged here
        assertFailsWith<IOException> { server.start() }
    }

    @Test
    fun `knowing the ids shown in a snapshot does not let a guest take another seat`() {
        val port = server().port
        val host = create(port, "Host", "host-secret")
        val code = awaitPhase(host, RoomPhase.LOBBY).roomCode
        val mallory = Sessions.join(scope, "127.0.0.1:$port", code, "Mallory", "mallory-secret")
        val seen = awaitRoom(mallory, "both in lobby") { it.players.size == 2 }

        val spy = RawClient(port)
        spy.send(Protocol.encode(ClientMessage.JoinRoom(Protocol.VERSION, code, seen.hostId, "Fake host")))
        val fake = assertIs<ServerMessage.Snapshot>(Protocol.decodeServer(spy.awaitFrame { true })).room
        assertFalse(fake.isHost, "a guest became the host by replaying the host's public id")
        assertIs<SessionState.Active>(host.state.value)
        assertTrue(spy.frames.none { "host-secret" in it || "mallory-secret" in it }, "a private id was sent to another player")

        // The real host, who knows the private id, can still come back to the host's seat.
        val key = (host as RemoteGameSession).seatKey
        assertTrue(spy.frames.none { key in it })
        val again = Sessions.join(scope, "127.0.0.1:$port", code, "Host", "host-secret", key)
        assertTrue(awaitPhase(again, RoomPhase.LOBBY).isHost)
    }

    @Test
    fun `guests always hear that the host left, however the shutdown is timed`() {
        repeat(15) { round ->
            val hosted = runBlocking { Sessions.host(scope, "Host", "host-id", port = 0) }
            val friends = (1..3).map { Sessions.join(scope, "127.0.0.1:${hosted.port}", hosted.roomCode, "F$it", "f$it") }
            for (f in friends) awaitRoom(f, "everyone in lobby") { it.players.size == 4 }
            hosted.close()
            for (f in friends) assertEquals(SessionState.Closed(RoomEngine.HOST_LEFT), awaitClosed(f, 3_000), "round $round")
        }
    }

    @Test
    fun `a guest who dropped and reconnected still hears that the host left`() {
        val timings = RemoteGameSession.Timings(firstBackoffMs = 50)
        repeat(6) { round ->
            val hosted = runBlocking { Sessions.host(scope, "Host", "host-id", port = 0) }
            val relay = Relay(hosted.port).also { closeables += it }
            val ann = RemoteGameSession(scope, endpoint(relay.port), hosted.roomCode, "Ann", "ann-id", timings)
            awaitRoom(ann, "both in lobby") { it.players.size == 2 }
            hosted.session.startGame(config, listOf(q1))
            awaitRoom(ann, "a question") { it.phase == RoomPhase.QUESTION }

            relay.dropConnections()
            awaitRoom(ann, "Ann offline") { it.you?.connected == false }
            awaitRoom(ann, "Ann back") { it.you?.connected == true }
            Thread.sleep(round * 20L)
            hosted.close()
            assertEquals(SessionState.Closed(RoomEngine.HOST_LEFT), awaitClosed(ann, 5_000), "round $round")
        }
    }

    @Test
    fun `a guest whose connection drops again just as the host leaves is told so when they get back`() {
        for (inGame in listOf(true, false)) {
            val hosted = runBlocking { Sessions.host(scope, "Host", "host-id", port = 0) }
            val relay = Relay(hosted.port).also { closeables += it }
            val timings = RemoteGameSession.Timings(firstBackoffMs = 100)
            val ann = RemoteGameSession(scope, endpoint(relay.port), hosted.roomCode, "Ann", "ann-id", timings)
            awaitRoom(ann, "both in lobby") { it.players.size == 2 }
            if (inGame) {
                hosted.session.startGame(config, listOf(q1))
                awaitRoom(ann, "a question") { it.phase == RoomPhase.QUESTION }
            }
            relay.dropConnections()
            awaitRoom(ann, "Ann offline") { it.you?.connected == false }
            awaitRoom(ann, "Ann back") { it.you?.connected == true }

            relay.accepting = false
            relay.dropConnections()
            awaitRoom(hosted.session, "host sees Ann gone") { r -> r.players.none { it.name == "Ann" && it.connected } }
            hosted.close()
            Thread.sleep(600)
            relay.accepting = true
            assertEquals(SessionState.Closed(RoomEngine.HOST_LEFT), awaitClosed(ann, 6_000), "in game: $inGame")
            // Once she has been told, the server has no reason to stay.
            awaitPortFree(hosted.port)
        }
    }

    @Test
    fun `everyone in the lobby sees what the host is planning, also after a reconnect`() {
        val port = server().port
        val relay = Relay(port).also { closeables += it }
        val timings = RemoteGameSession.Timings(firstBackoffMs = 100)
        val host = RemoteGameSession(scope, endpoint(relay.port), null, "Host", "host-id", timings)
        val first = GameSummary(config, listOf("Disney"), 3)
        host.planGame(first) // not connected yet: sent as soon as it is
        val code = awaitRoom(host, "own plan") { it.planned == first }.roomCode
        val ann = Sessions.join(scope, "127.0.0.1:$port", code, "Ann", "ann-id")
        awaitRoom(ann, "the plan") { it.planned == first && it.game == null }

        ann.planGame(GameSummary(config, listOf("Mine"), 1)) // guests have no say
        relay.accepting = false
        relay.dropConnections()
        awaitRoom(host, "host offline") { it.you?.connected == false }
        val second = GameSummary(config.copy(questionCount = 12), listOf("Disney", "Pokemon"), 12)
        host.planGame(second)
        relay.accepting = true
        awaitRoom(ann, "the new plan") { it.planned == second }

        host.startGame(config, listOf(q1))
        assertNull(awaitPhase(ann, RoomPhase.QUESTION, 0).planned)
    }

    @Test
    fun `a tie-break is played over the network with the reserves the host sent`() {
        val hosted = runBlocking { Sessions.host(scope, "Host", "host-id", port = 0) }
        val host = hosted.session
        val ann = Sessions.join(scope, "127.0.0.1:${hosted.port}", hosted.roomCode, "Ann", "ann-id")
        awaitRoom(ann, "both in lobby") { it.players.size == 2 }
        host.startGame(config.copy(questionCount = 1), listOf(q1, q3))
        for (s in listOf(host, ann)) assertEquals(1, awaitPhase(s, RoomPhase.QUESTION, 0).game?.totalQuestions)
        host.submitAnswer("Errol")
        ann.submitAnswer("Errol")
        assertEquals(true, awaitPhase(host, RoomPhase.REVEAL, 0).round?.reveal?.tieBreakNext)
        host.next()
        for (s in listOf(host, ann)) assertEquals(true, awaitPhase(s, RoomPhase.QUESTION, 1).round?.tieBreak)
        host.submitAnswer("Raichu")
        ann.submitAnswer("Pikachu")
        awaitPhase(host, RoomPhase.REVEAL, 1)
        host.next()
        assertEquals(listOf(0, Scoring.TIE_BREAK_POINTS), awaitPhase(ann, RoomPhase.FINISHED).players.map { it.score })
        hosted.close()
    }

    @Test
    fun `the view while offline ages the lead-in before the clock`() {
        val round = RoundState(
            0, "Prompt?", QuestionKind.MULTIPLE_CHOICE, emptyList(), "p", "P", Difficulty.EASY,
            durationMs = 20_000, remainingMs = 20_000, leadInMs = 2_000,
        )
        val room = RoomSnapshot("BCDF", RoomPhase.QUESTION, "a", "h", emptyList(), round = round)
        fun after(ms: Long) = RemoteGameSession.offlineView(room, ms).round!!.let { it.leadInMs to it.remainingMs }
        assertEquals(1_500L to 20_000L, after(500))
        assertEquals(1L to 17_000L, after(5_000)) // never "open" without its options
        assertEquals(1L to 0L, after(60_000))
    }

    @Test
    fun `giving up on hosting while the server is starting leaves nothing listening`() {
        val base = ServerSocket(0).use { it.localPort }.coerceAtMost(65_500)
        for (wait in listOf(0L, 1L, 2L, 4L, 8L, 12L, 20L, 30L, 50L)) {
            runBlocking {
                var finished: HostedGame? = null
                val hosting = scope.launch { finished = Sessions.host(scope, "Host", "host-id", port = base) }
                delay(wait)
                hosting.cancelAndJoin()
                finished?.close() // it got there first, so stopping it is up to us
            }
        }
        for (port in base until base + RoomServer.PORT_ATTEMPTS) awaitPortFree(port)
    }

    @Test
    fun `a second game can be hosted on the same port straight after the first`() {
        val base = ServerSocket(0).use { it.localPort }.coerceAtMost(65_500)
        repeat(4) {
            val hosted = runBlocking { Sessions.host(scope, "Host", "host-id", port = base) }
            assertEquals(base, hosted.port, "game $it")
            val friend = Sessions.join(scope, "127.0.0.1:${hosted.port}", hosted.roomCode, "Friend", "friend-id")
            awaitRoom(friend, "friend in lobby") { r -> r.players.size == 2 }
            hosted.close()
            awaitPortFree(hosted.port)
        }
    }

    @Test
    fun `hosting many games does not pile up threads`() {
        fun play() {
            val hosted = runBlocking { Sessions.host(scope, "Host", "host-id", port = 0) }
            val friend = Sessions.join(scope, "127.0.0.1:${hosted.port}", hosted.roomCode, "Friend", "friend-id")
            awaitRoom(friend, "friend in lobby") { it.players.size == 2 }
            hosted.close()
            awaitClosed(friend)
            awaitPortFree(hosted.port)
        }
        play()
        Thread.sleep(1_000)
        val before = Thread.getAllStackTraces().keys.map { it.name }
        repeat(8) { play() }
        Thread.sleep(2_000)
        val after = Thread.getAllStackTraces().keys.map { it.name }
        assertTrue(after.size <= before.size + 12, "threads went from ${before.size} to ${after.size}:\n" + after.sorted().joinToString("\n"))
    }

    @Test
    fun `while offline the countdown on screen keeps going down`() {
        val port = server().port
        val relay = Relay(port).also { closeables += it }
        val host = create(port, "Host", "host-id")
        val code = awaitPhase(host, RoomPhase.LOBBY).roomCode
        val ann = Sessions.join(scope, "127.0.0.1:${relay.port}", code, "Ann", "ann-id")
        awaitPhase(ann, RoomPhase.LOBBY)
        awaitRoom(host, "Ann joined") { it.players.size == 2 }
        host.startGame(config, listOf(q1))
        awaitPhase(ann, RoomPhase.QUESTION, 0)
        Thread.sleep(1_500)

        relay.accepting = false
        relay.dropConnections()
        val offline = awaitRoom(ann, "Ann offline") { it.you?.connected == false }
        // The UI restarts its countdown from remainingMs whenever a snapshot arrives.
        assertTrue(offline.round!!.remainingMs <= 28_600, "countdown jumped back to ${offline.round?.remainingMs}")
    }

    @Test
    fun `junk from a player is ignored and an oversized frame only costs them their connection`() {
        val port = server().port
        val host = create(port, "Host", "host-id")
        val code = awaitPhase(host, RoomPhase.LOBBY).roomCode
        val pest = RawClient(port)
        pest.send(Protocol.encode(ClientMessage.JoinRoom(Protocol.VERSION, code, "pest-id", "Pest")))
        awaitRoom(host, "pest joined") { it.players.size == 2 }
        host.startGame(config, listOf(q1, q3))
        awaitPhase(host, RoomPhase.QUESTION, 0)
        for (junk in listOf(
            "", "null", "[]", "42", "{", """{"type":"nope"}""", """{"type":"answer"}""", """{"type":"answer","answer":{"a":1}}""",
            """{"type":"answer","answer":"Hedwig","questionIndex":"x"}""", """{"type":"answer","answer":"Hedwig","questionIndex":99999999999}""",
            """{"type":"start","config":7,"questions":null}""", "[".repeat(100_000), """{"type":"answer","answer":""" + "[".repeat(100_000),
            Protocol.encode(ClientMessage.Next), Protocol.encode(ClientMessage.BackToLobby),
            Protocol.encode(ClientMessage.StartGame(config, listOf(q3))), Protocol.encode(ClientMessage.CreateRoom(1, "x", "x")),
        )) pest.send(junk)
        pest.send(Protocol.encode(ClientMessage.SubmitAnswer("Errol", 0)))
        val room = awaitRoom(host, "the pest's real answer still counts") { r -> r.players.last().answered }
        assertEquals(RoomPhase.QUESTION, room.phase)
        assertEquals(q1.question.prompt, room.round?.prompt)

        quietly { pest.send("x".repeat(600 * 1024)) }
        awaitRoom(host, "pest cut off") { r -> !r.players.last().connected }
        host.submitAnswer("Hedwig")
        awaitPhase(host, RoomPhase.REVEAL, 0)
    }

    @Test
    fun `a flood of idle connections is capped and players can still join afterwards`() {
        val port = server(maxRooms = 1).port
        val host = create(port, "Host", "host-id")
        val code = awaitPhase(host, RoomPhase.LOBBY).roomCode
        val flood = (1..RoomServer.maxConnections(1) + 20).map { RawClient(port) }
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (flood.count { it.closed } < 20 && System.nanoTime() < deadline) Thread.sleep(20)
        assertTrue(flood.count { it.closed } >= 20, "only ${flood.count { it.closed }} of ${flood.size} were turned away")
        assertIs<SessionState.Active>(host.state.value)
        flood.forEach { it.abort() }
        Thread.sleep(500)
        awaitRoom(Sessions.join(scope, "127.0.0.1:$port", code, "Friend", "friend-id"), "friend joined") { it.players.size == 2 }
    }

    @Test
    fun `simultaneous create requests cannot exceed the room limit`() {
        repeat(10) {
            val server = server(maxRooms = 1)
            val clients = (1..12).map { RawClient(server.port) }
            val go = CountDownLatch(1)
            val senders = clients.mapIndexed { i, c ->
                thread {
                    go.await()
                    c.send(Protocol.encode(ClientMessage.CreateRoom(Protocol.VERSION, "p$i", "P$i")))
                }
            }
            go.countDown()
            senders.forEach { it.join() }
            clients.forEach { c -> c.awaitFrame { true } }
            assertEquals(1, server.roomCodes.size)
            server.stop()
        }
    }

    // ---- helpers ----

    private companion object {
        fun quietly(block: () -> Unit) {
            try {
                block()
            } catch (_: Exception) {
            }
        }
    }

    private fun health(port: Int): String {
        val connection = URI("http://127.0.0.1:$port/health").toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 2_000
        connection.readTimeout = 2_000
        return try {
            assertEquals(200, connection.responseCode)
            connection.inputStream.bufferedReader().readText()
        } finally {
            connection.disconnect()
        }
    }

    private fun awaitPortFree(port: Int) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (System.nanoTime() < deadline) {
            val open = runCatching { Socket(InetAddress.getLoopbackAddress(), port).close() }.isSuccess
            if (!open) return
            Thread.sleep(50)
        }
        throw AssertionError("port $port is still accepting connections")
    }

    private fun awaitNoRooms(server: RoomServer) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (System.nanoTime() < deadline) {
            if (server.roomCodes.isEmpty()) return
            Thread.sleep(25)
        }
        throw AssertionError("rooms still open: ${server.roomCodes}")
    }

    /** A bare WebSocket client that records every text frame exactly as the server sent it. */
    private inner class RawClient(port: Int) : WebSocket.Listener {
        val frames = CopyOnWriteArrayList<String>()
        private val partial = StringBuilder()
        private val socket: WebSocket = HttpClient.newHttpClient().newWebSocketBuilder()
            .buildAsync(URI("ws://127.0.0.1:$port/ws"), this).get(5, TimeUnit.SECONDS)

        init {
            closeables += AutoCloseable { socket.abort() }
        }

        fun send(text: String) {
            socket.sendText(text, true).get(5, TimeUnit.SECONDS)
        }

        fun awaitFrame(predicate: (String) -> Boolean): String {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (System.nanoTime() < deadline) {
                frames.firstOrNull(predicate)?.let { return it }
                Thread.sleep(20)
            }
            throw AssertionError("no matching frame; got:\n" + frames.joinToString("\n"))
        }

        @Volatile
        var closed = false
            private set

        fun abort() = socket.abort()

        override fun onClose(webSocket: WebSocket, statusCode: Int, reason: String): CompletionStage<*>? {
            closed = true
            return null
        }

        override fun onError(webSocket: WebSocket, error: Throwable) {
            closed = true
        }

        override fun onText(webSocket: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*> {
            partial.append(data)
            if (last) {
                frames += partial.toString()
                partial.setLength(0)
            }
            webSocket.request(1)
            return CompletableFuture.completedFuture(Unit)
        }
    }

    /** A TCP pass-through in front of the server whose connections can be cut, to stage network drops. */
    private class Relay(private val targetPort: Int) : AutoCloseable {
        private val listener = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        private val sockets = CopyOnWriteArrayList<Socket>()
        val port: Int get() = listener.localPort

        /** While false, new connections are hung up on immediately. */
        @Volatile
        var accepting = true

        init {
            thread(isDaemon = true, name = "relay-accept") {
                while (!listener.isClosed) {
                    val inbound = try {
                        listener.accept()
                    } catch (_: IOException) {
                        break
                    }
                    val outbound = if (accepting) runCatching { Socket(InetAddress.getLoopbackAddress(), targetPort) }.getOrNull() else null
                    if (outbound == null) {
                        inbound.close()
                        continue
                    }
                    sockets += inbound
                    sockets += outbound
                    pump(inbound, outbound)
                    pump(outbound, inbound)
                }
            }
        }

        private fun pump(from: Socket, to: Socket) = thread(isDaemon = true, name = "relay-pump") {
            try {
                from.getInputStream().copyTo(to.getOutputStream())
            } catch (_: IOException) {
                // cut
            } finally {
                quietly { from.close() }
                quietly { to.close() }
            }
        }

        fun dropConnections() {
            sockets.forEach { quietly { it.close() } }
            sockets.clear()
        }

        override fun close() {
            listener.close()
            dropConnections()
        }
    }

    @Test
    fun `a hosting phone can remove a player over WebSockets`() {
        val hosted = runBlocking { Sessions.host(scope, "Host", "host-id", port = 0) }
        fun join(name: String, id: String) = Sessions.join(scope, "127.0.0.1:${hosted.port}", hosted.roomCode, name, id)
        val ann = join("Ann", "ann-id")
        val bob = join("Bob", "bob-id")
        for (s in listOf(hosted.session, ann, bob)) awaitRoom(s, "three players") { it.players.size == 3 }
        hosted.session.startGame(config, listOf(q1, q2, q3))
        val room = awaitPhase(hosted.session, RoomPhase.QUESTION, 0)
        hosted.session.submitAnswer("Hedwig")
        bob.submitAnswer("Hedwig")

        hosted.session.removePlayer(room.players.single { it.name == "Ann" }.id)
        assertEquals(SessionState.Closed(RoomEngine.REMOVED), awaitClosed(ann))
        for (s in listOf(hosted.session, bob)) assertEquals(2, awaitPhase(s, RoomPhase.REVEAL, 0).players.size)
        assertEquals(SessionState.Closed(RoomEngine.REMOVED), awaitClosed(join("Ann again", "ann-id")))
        awaitRoom(join("Ann", "another-device"), "a new device gets in") { it.players.size == 3 }
        hosted.close()
    }
}
