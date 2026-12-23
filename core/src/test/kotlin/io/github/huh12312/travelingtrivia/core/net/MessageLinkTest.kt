package io.github.huh12312.travelingtrivia.core.net

import io.github.huh12312.travelingtrivia.core.engine.RoomEngine
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.multipleChoice
import io.github.huh12312.travelingtrivia.core.question
import io.github.huh12312.travelingtrivia.core.session.GameSession
import io.github.huh12312.travelingtrivia.core.session.GameSummary
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.SessionState
import io.github.huh12312.travelingtrivia.core.session.Sessions
import io.github.huh12312.travelingtrivia.core.typed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** [RoomServer] and [RemoteGameSession] over in-memory [MessageLink]s, alone and mixed with real WebSockets. */
class MessageLinkTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val servers = mutableListOf<RoomServer>()
    private val timings = RemoteGameSession.Timings(reconnectWindowMs = 10_000, firstBackoffMs = 50)

    private val q1 = multipleChoice(question("q1", Difficulty.EASY, answer = "Hedwig", distractors = listOf("Errol", "Pig", "Scabbers")))
    private val q2 = typed(question("q2", Difficulty.MEDIUM, answer = "Pokémon 🦉", distractors = listOf("Legolas", "Boromir", "Gloin")))
    private val config = GameConfig(packIds = listOf("p"), questionCount = 2, secondsPerQuestion = 30)

    @AfterTest
    fun tearDown() {
        scope.cancel()
        servers.forEach { it.stop() }
    }

    private fun server(maxRooms: Int = 10): RoomServer =
        RoomServer(requestedPort = 0, maxRooms = maxRooms, bindHost = "127.0.0.1").also { servers += it }.also { it.start() }

    /** One device's radio: opens links to the host, and can lose them. */
    private class Radio(private val attach: (MessageLink) -> Unit) {
        @Volatile
        var inRange = true
        val attempts = AtomicInteger(0)

        @Volatile
        private var current: MessageLink? = null

        suspend fun connect(): MessageLink {
            attempts.incrementAndGet()
            if (!inRange) throw IOException("Nobody there")
            val (mine, theirs) = MessageLinks.pair()
            current = mine
            attach(theirs)
            return mine
        }

        fun drop() = runBlocking { current?.close() ?: Unit }
    }

    private fun Radio.play(code: String?, name: String, version: Int = Protocol.VERSION): GameSession =
        RemoteGameSession(scope, ::connect, code, name, "$name-id", timings, version)

    private fun RoomServer.player(code: String?, name: String): GameSession = Radio(::attach).play(code, name)

    /** A client that speaks no protocol: the test sends and receives by hand. */
    private fun RoomServer.raw(): MessageLink {
        val (mine, theirs) = MessageLinks.pair()
        attach(theirs)
        return mine
    }

    private fun MessageLink.say(text: String) = runBlocking { send(text) }

    private fun MessageLink.hear(): ServerMessage? = runBlocking { withTimeout(5_000) { receive() }?.let { checkNotNull(Protocol.decodeServer(it)) } }

    private fun hello(code: String, name: String) = Protocol.encode(ClientMessage.JoinRoom(Protocol.VERSION, code, "$name-id", name))

    private fun awaitRoom(session: GameSession, what: String, predicate: (RoomSnapshot) -> Boolean): RoomSnapshot = runBlocking {
        try {
            withTimeout(10_000) {
                val state = session.state.first { it is SessionState.Closed || (it is SessionState.Active && predicate(it.room)) }
                assertIs<SessionState.Active>(state, "waiting for $what").room
            }
        } catch (e: TimeoutCancellationException) {
            throw AssertionError("timed out waiting for $what; state is ${session.state.value}")
        }
    }

    private fun awaitPhase(session: GameSession, phase: RoomPhase, index: Int? = null) = awaitRoom(session, "$phase ${index ?: ""}") {
        it.phase == phase && (index == null || it.round?.index == index) && (it.round?.leadInMs ?: 0L) == 0L
    }

    private fun awaitClosed(session: GameSession): SessionState.Closed = runBlocking {
        withTimeout(10_000) { session.state.first { it is SessionState.Closed } as SessionState.Closed }
    }

    private fun playThrough(host: GameSession, guests: List<GameSession>) {
        val all = guests + host
        for (s in all) awaitRoom(s, "everyone") { it.players.size == all.size }
        host.startGame(config, listOf(q1, q2))
        for (s in all) assertEquals(q1.options, awaitPhase(s, RoomPhase.QUESTION, 0).round?.options)
        host.submitAnswer("Errol")
        for (s in guests) s.submitAnswer("Hedwig")
        for (s in all) assertEquals("Hedwig", awaitPhase(s, RoomPhase.REVEAL, 0).round?.reveal?.correctAnswer)
        guests.first().next() // only the host may
        host.next()
        for (s in all) awaitPhase(s, RoomPhase.QUESTION, 1)
        for (s in all) s.submitAnswer("Pokémon 🦉")
        for (s in all) assertEquals("Pokémon 🦉", awaitPhase(s, RoomPhase.REVEAL, 1).round?.reveal?.correctAnswer)
        host.next()
        val finals = all.map { awaitPhase(it, RoomPhase.FINISHED).players }
        assertEquals(1, finals.toSet().size, "every device shows the same scoreboard")
        assertEquals(listOf(1) + guests.map { 2 }, finals[0].map { it.correctCount })
    }

    @Test
    fun `a full room plays a whole game over links only`() {
        val server = server()
        val host = server.player(null, "Host")
        val summary = GameSummary(config, listOf("Birds"), 2)
        host.planGame(summary) // not connected yet: sent as soon as it is
        val code = awaitRoom(host, "own plan") { it.planned == summary }.roomCode
        val guests = (2..GameConfig.MAX_PLAYERS).map { n ->
            Sessions.join(scope, Radio(server::attach)::connect, " ${code.lowercase()} ", "G$n", "g$n-id")
                .also { awaitRoom(it, "seat $n") { r -> r.players.size == n && r.planned == summary } }
        }
        playThrough(host, guests)

        val ninth = server.player(code, "Late")
        assertEquals(SessionState.Closed("This room is full (8 players)"), awaitClosed(ninth))

        guests.last().leave()
        awaitRoom(host, "one gone") { r -> r.players.count { it.connected } == 7 }
        host.leave()
        for (guest in guests.dropLast(1)) assertEquals(SessionState.Closed(RoomEngine.HOST_LEFT), awaitClosed(guest))
    }

    @Test
    fun `a hosted game mixes WebSocket and link guests`() {
        val hosted = runBlocking { Sessions.host(scope, "Host", "host-id", port = 0) }
        val wifi = Sessions.join(scope, "127.0.0.1:${hosted.port}", hosted.roomCode, "Wifi", "wifi-id")
        awaitRoom(wifi, "wifi in lobby") { it.players.size == 2 }
        val bluetooth = Radio(hosted::attach).play(hosted.roomCode, "Bluetooth")
        playThrough(hosted.session, listOf(wifi, bluetooth))

        hosted.close()
        for (guest in listOf(wifi, bluetooth)) assertEquals(SessionState.Closed(RoomEngine.HOST_LEFT), awaitClosed(guest))
    }

    @Test
    fun `a guest whose link dies mid-round gets the same seat back`() {
        val server = server()
        val host = server.player(null, "Host")
        val code = awaitPhase(host, RoomPhase.LOBBY).roomCode
        val radio = Radio(server::attach)
        val ann = radio.play(code, "Ann")
        awaitRoom(host, "Ann joined") { it.players.size == 2 }
        host.startGame(config, listOf(q1, q2))
        val before = awaitPhase(ann, RoomPhase.QUESTION, 0)

        radio.inRange = false
        radio.drop()
        awaitRoom(host, "host sees Ann gone") { !it.players.last().connected }
        awaitRoom(ann, "Ann sees herself offline") { it.you?.connected == false }
        ann.submitAnswer("Errol") // typed while offline: must not be replayed later
        val failed = radio.attempts.get()
        while (radio.attempts.get() < failed + 2) Thread.sleep(10)

        radio.inRange = true
        val back = awaitRoom(ann, "Ann back") { it.you?.connected == true }
        assertEquals(before.youId, back.youId)
        assertEquals(RoomPhase.QUESTION, back.phase)
        assertNull(back.round?.yourAnswer)
        ann.submitAnswer("Hedwig")
        host.submitAnswer("Errol")
        assertEquals(listOf(false, true), awaitPhase(host, RoomPhase.REVEAL, 0).players.map { it.lastRound?.correct })
        assertEquals(2, awaitPhase(ann, RoomPhase.REVEAL, 0).players.size)
    }

    @Test
    fun `stopping the server tells link guests, even one who is just coming back`() {
        val server = server()
        val host = server.player(null, "Host")
        val code = awaitPhase(host, RoomPhase.LOBBY).roomCode
        val ann = server.player(code, "Ann")
        val radio = Radio(server::attach)
        val bob = radio.play(code, "Bob")
        // Bob too: the host can see him before he has heard back, and a link lost by then was never joined.
        for (s in listOf(host, bob)) awaitRoom(s, "three players") { it.players.size == 3 }
        radio.inRange = false
        radio.drop()
        awaitRoom(host, "Bob gone") { it.players.size == 2 }

        val stopping = kotlin.concurrent.thread { server.stop() }
        assertEquals(SessionState.Closed(RoomEngine.HOST_LEFT), awaitClosed(ann))
        radio.inRange = true
        assertEquals(SessionState.Closed(RoomEngine.HOST_LEFT), awaitClosed(bob))
        stopping.join()

        assertNull(server.raw().hear(), "a link attached after the stop is just closed")
    }

    @Test
    fun `links need a started server`() {
        assertFailsWith<IllegalStateException> { RoomServer().attach(MessageLinks.pair().first) }
    }

    @Test
    fun `bad hellos, versions and codes are refused with a reason and the link is closed`() {
        val server = server()
        fun refusal(hello: String): String? = with(server.raw()) {
            say(hello)
            val closed = assertIs<ServerMessage.Closed>(hear())
            assertNull(hear(), "nothing follows a goodbye")
            assertFailsWith<IOException> { say("anyone?") }
            closed.message
        }
        assertEquals("This doesn't look like a Traveling Trivia app", refusal("hello?"))
        assertEquals("Could not join this game", refusal("""{"type":"next","protocol":${Protocol.VERSION}}"""))
        assertTrue("ZZZZ" in refusal(hello("zzzz", "Ann")).orEmpty())

        val old = Radio(server::attach).play(null, "Old", Protocol.VERSION - 1)
        assertEquals(SessionState.Closed(Protocol.UPDATE_APP), awaitClosed(old))
        val new = Radio(server::attach).play("BCDF", "New", Protocol.VERSION + 1)
        assertEquals(SessionState.Closed(Protocol.UPDATE_HOST), awaitClosed(new))
        assertTrue(server.roomCodes.isEmpty(), "a refused client must not leave a room behind")
    }

    @Test
    fun `a link that never says hello is closed`() {
        val server = server().also { it.helloTimeoutMs = 200 }
        val started = System.nanoTime()
        assertNull(server.raw().hear())
        assertTrue((System.nanoTime() - started) / 1_000_000 >= 150)
    }

    @Test
    fun `links count towards the connection cap and free their place`() {
        val server = server(maxRooms = 1)
        val host = server.player(null, "Host")
        val code = awaitPhase(host, RoomPhase.LOBBY).roomCode
        val idle = List(RoomServer.maxConnections(1) - 1) { server.raw() }
        // Attaching is asynchronous, so wait until the last place is taken.
        val deadline = System.nanoTime() + 5_000_000_000
        while (server.connectionCount < RoomServer.maxConnections(1) && System.nanoTime() < deadline) Thread.sleep(5)
        assertNull(server.raw().hear(), "one too many is hung up on")
        val wifi = Sessions.join(scope, "127.0.0.1:${server.port}", code, "Wifi", "wifi-id")
        assertTrue("Couldn't reach" in awaitClosed(wifi).message.orEmpty(), "WebSockets share the cap")

        runBlocking { idle.forEach { it.close() } }
        while (server.connectionCount > 1 && System.nanoTime() < deadline) Thread.sleep(5)
        awaitRoom(server.player(code, "Friend"), "friend joined") { it.players.size == 2 }
    }

    @Test
    fun `junk is ignored and an oversized message only costs the sender their link`() {
        val server = server()
        val host = server.player(null, "Host")
        val code = awaitPhase(host, RoomPhase.LOBBY).roomCode
        val pest = server.raw()
        pest.say(hello(code, "Pest"))
        awaitRoom(host, "pest joined") { it.players.size == 2 }
        host.startGame(config, listOf(q1, q2))
        awaitPhase(host, RoomPhase.QUESTION, 0)
        for (junk in listOf("", "null", "{", """{"type":"nope"}""", "[".repeat(100_000), Protocol.encode(ClientMessage.Next), hello(code, "Other"))) pest.say(junk)
        pest.say(Protocol.encode(ClientMessage.SubmitAnswer("Errol", 0)))
        assertEquals(RoomPhase.QUESTION, awaitRoom(host, "the pest's real answer counts") { it.players.last().answered }.phase)

        pest.say("漢".repeat(200 * 1024)) // under the limit in characters, over it in bytes
        awaitRoom(host, "pest cut off") { !it.players.last().connected }
        host.submitAnswer("Hedwig")
        awaitPhase(host, RoomPhase.REVEAL, 0)

        val shouter = server.raw()
        shouter.say("x".repeat(MessageLinks.MAX_MESSAGE_BYTES + 1))
        assertNull(shouter.hear())
    }

    @Test
    fun `a link that stops taking messages or breaks with an error counts as a lost player`() {
        val server = server().also { it.sendTimeoutMs = 300 }
        val host = server.player(null, "Host")
        val code = awaitPhase(host, RoomPhase.LOBBY).roomCode

        val stuckClosed = AtomicBoolean(false)
        val greeted = AtomicBoolean(false)
        server.attach(object : MessageLink {
            override suspend fun send(text: String) = awaitCancellation()
            override suspend fun receive(): String? = if (greeted.compareAndSet(false, true)) hello(code, "Stuck") else awaitCancellation()
            override suspend fun close(reason: String?) = stuckClosed.set(true)
        })
        awaitRoom(host, "stuck player in") { it.players.size == 2 }
        awaitRoom(host, "stuck player out") { it.players.size == 1 }

        server.attach(object : MessageLink {
            override suspend fun send(text: String) = throw IllegalStateException("broken")
            override suspend fun receive(): String? = throw IllegalStateException("broken")
            override suspend fun close(reason: String?) = throw IllegalStateException("broken")
        })
        runBlocking { withTimeout(5_000) { while (server.connectionCount > 1) delay(10) } }
        assertTrue(stuckClosed.get())
    }

    @Test
    fun `failing to connect the first time ends the session with a message`() {
        val radio = Radio { }.also { it.inRange = false }
        assertEquals(SessionState.Closed(RemoteGameSession.LINK_UNREACHABLE), awaitClosed(radio.play("BCDF", "Ann")))
        assertEquals(1, radio.attempts.get())

        // Connecting takes forever, or works but nobody answers.
        val quick = RemoteGameSession.Timings(connectTimeoutMs = 200)
        val never = Sessions.join(scope, { awaitCancellation() }, "BCDF", "Ann", "ann-id", quick)
        assertEquals(SessionState.Closed(RemoteGameSession.LINK_UNREACHABLE), awaitClosed(never))
        val (mine, theirs) = MessageLinks.pair()
        val silent = Sessions.join(scope, { mine }, "BCDF", "Ann", "ann-id", quick)
        assertEquals(SessionState.Closed(RemoteGameSession.LINK_UNREACHABLE), awaitClosed(silent))
        runBlocking {
            assertEquals(hello("BCDF", "Ann").replace("Ann-id", PlayerIds.forRoom("ann-id", "BCDF")), theirs.receive())
            assertNull(theirs.receive(), "the session closes the links it was given")
        }
    }

    @Test
    fun `the in-memory pair keeps the link contract`() = runBlocking {
        val (a, b) = MessageLinks.pair()
        repeat(100) { a.send("$it") }
        b.send("back")
        a.close()
        a.close("again")
        assertEquals((0 until 100).map { "$it" }, List(100) { b.receive() }, "what was sent before the close still arrives")
        assertNull(b.receive())
        assertNull(b.receive())
        assertFailsWith<IOException> { a.send("x") }
        assertFailsWith<IOException> { b.send("x") }
        repeat(2_000) {
            val (near, far) = MessageLinks.pair()
            val closing = scope.launch { near.close() }
            assertNull(far.receive())
            assertFailsWith<IOException>("sending after receive() said it was over") { far.send("x") }
            closing.join()
        }
        assertFalse(MessageLinks.isOversized("x".repeat(MessageLinks.MAX_MESSAGE_BYTES)))
        assertTrue(MessageLinks.isOversized("x".repeat(MessageLinks.MAX_MESSAGE_BYTES + 1)))
    }

    @Test
    fun `a removed player is told, stops reconnecting and is refused on every transport`() {
        val server = server()
        val host = server.player(null, "Host")
        val code = awaitPhase(host, RoomPhase.LOBBY).roomCode
        val radio = Radio(server::attach)
        val ann = radio.play(code, "Ann")
        awaitRoom(ann, "Ann in") { it.players.size == 2 }
        val seat = awaitRoom(host, "Ann joined") { it.players.size == 2 }.players.last().id

        ann.removePlayer(awaitPhase(ann, RoomPhase.LOBBY).hostId) // only the host may
        host.removePlayer(seat)
        assertEquals(SessionState.Closed(RoomEngine.REMOVED), awaitClosed(ann))
        assertEquals(listOf("Host"), awaitRoom(host, "Ann gone") { it.players.size == 1 }.players.map { it.name })
        Thread.sleep(300) // several times the first pause before reconnecting
        assertEquals(1, radio.attempts.get())

        assertEquals(SessionState.Closed(RoomEngine.REMOVED), awaitClosed(server.player(code, "Ann")))
        val overWifi = Sessions.join(scope, "127.0.0.1:${server.port}", code, "Someone else", "Ann-id")
        assertEquals(SessionState.Closed(RoomEngine.REMOVED), awaitClosed(overWifi))
        awaitRoom(server.player(code, "Bob"), "a new device gets in") { it.players.size == 2 }
    }

    @Test
    fun `a player removed while offline is told on coming back`() {
        val server = server()
        val host = server.player(null, "Host")
        val code = awaitPhase(host, RoomPhase.LOBBY).roomCode
        val radio = Radio(server::attach)
        val ann = radio.play(code, "Ann")
        awaitRoom(ann, "Ann in") { it.players.size == 2 }
        awaitRoom(host, "Ann joined") { it.players.size == 2 }
        host.startGame(config, listOf(q1, q2))
        awaitPhase(ann, RoomPhase.QUESTION, 0)
        radio.inRange = false
        radio.drop()
        val away = awaitRoom(host, "Ann offline") { !it.players.last().connected }
        host.removePlayer(away.players.last().id)
        awaitRoom(host, "seat cleared") { it.players.size == 1 }
        radio.inRange = true
        assertEquals(SessionState.Closed(RoomEngine.REMOVED), awaitClosed(ann))
        val attempts = radio.attempts.get()
        Thread.sleep(300)
        assertEquals(attempts, radio.attempts.get())
    }

    @Test
    fun `a server ignores a command it does not know and the player stays`() {
        val server = server()
        val host = server.raw()
        host.say(Protocol.encode(ClientMessage.CreateRoom(Protocol.VERSION, "host-id", "Host")))
        val room = assertIs<ServerMessage.Snapshot>(host.hear()).room
        host.say("""{"type":"from-a-newer-app","playerId":"${room.youId}"}""")
        host.say(Protocol.encode(ClientMessage.StartGame(config, listOf(q1, q2))))
        assertEquals(RoomPhase.QUESTION, assertIs<ServerMessage.Snapshot>(host.hear()).room.phase)
        assertEquals("""{"type":"remove","playerId":"x"}""", Protocol.encode(ClientMessage.RemovePlayer("x")))
    }
}
