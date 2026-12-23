package io.github.huh12312.travelingtrivia.core.net

import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.multipleChoice
import io.github.huh12312.travelingtrivia.core.question
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.tv.TvClosed
import io.github.huh12312.travelingtrivia.core.tv.TvMessage
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What strangers can and cannot do to a server that anyone may connect to. */
class PublicServerTest {
    private val ahead = AtomicLong()
    private val clock = { System.nanoTime() / 1_000_000 + ahead.get() }
    private val servers = mutableListOf<RoomServer>()

    private val sockets = ConcurrentLinkedQueue<Socket>()

    @AfterTest
    fun tearDown() {
        sockets.forEach { it.close() }
        servers.forEach { it.stop() }
    }

    private fun server(maxRooms: Int = 100, clients: ClientAddresses = ClientAddresses.UNKNOWN, publicHosts: Set<String> = emptySet(), hostGraceMs: Long = 45_000) =
        RoomServer(requestedPort = 0, maxRooms = maxRooms, bindHost = "127.0.0.1", hostGraceMs = hostGraceMs, clients = clients, publicHosts = publicHosts, clock = clock)
            .also { servers += it }.also { it.start() }

    private fun pass(minutes: Int) = ahead.addAndGet(minutes * 60_000L)

    private fun RoomServer.line(): MessageLink = MessageLinks.pair().let { (mine, theirs) -> attach(theirs); mine }

    private fun MessageLink.hear(): ServerMessage? = runBlocking { withTimeout(5_000) { receive() }?.let(Protocol::decodeServer) }

    private fun RoomServer.create(id: String): Pair<MessageLink, ServerMessage?> {
        val link = line()
        runBlocking { link.send(Protocol.encode(ClientMessage.CreateRoom(2, id, id))) }
        return link to link.hear()
    }

    private fun RoomServer.join(code: String, id: String): Pair<MessageLink, ServerMessage?> {
        val link = line()
        runBlocking { link.send(Protocol.encode(ClientMessage.JoinRoom(2, code, id, id))) }
        return link to link.hear()
    }

    private val Pair<MessageLink, ServerMessage?>.room: RoomSnapshot get() = assertIs<ServerMessage.Snapshot>(second).room
    private val Pair<MessageLink, ServerMessage?>.refusal: String? get() = assertIs<ServerMessage.Closed>(second).message

    private fun await(what: String, condition: () -> Boolean) = runBlocking {
        val deadline = System.nanoTime() + 5_000_000_000
        while (!condition()) {
            if (System.nanoTime() > deadline) throw AssertionError("still not: $what")
            delay(10)
        }
    }

    // ---- opening rooms ----

    @Test
    fun `one client cannot fill the server, and a real host gets in soon after it tried`() {
        val server = server()
        val flood = (1..105).map { server.create("flood-$it") }
        assertEquals(10, flood.count { it.second is ServerMessage.Snapshot }, "rooms opened in one go")
        assertEquals(RoomServer.TOO_MANY_NEW_ROOMS, flood.last().refusal)
        pass(1)
        server.create("a real host").room
    }

    @Test
    fun `someone who keeps at it for hours never gets the server full`() {
        val server = server()
        val links = ArrayList<MessageLink>()
        var most = 0
        repeat(180) { minute ->
            repeat(12) { n -> links += server.create("m$minute-$n").first }
            most = maxOf(most, server.roomCodes.size)
            pass(1)
            server.closeUnused()
        }
        assertTrue(most in 50..80, "$most rooms")
    }

    @Test
    fun `a connection opens one room, whatever it says next`() {
        val server = server()
        val (link, first) = server.create("greedy")
        runBlocking {
            repeat(5) { link.send(Protocol.encode(ClientMessage.CreateRoom(2, "again-$it", "x"))) }
            link.send(Protocol.encode(ClientMessage.SetTvView(true)))
        }
        assertIs<ServerMessage.Snapshot>(first)
        assertEquals(true, assertIs<ServerMessage.Snapshot>(link.hear()).room.tvView)
        assertEquals(1, server.roomCodes.size)
    }

    @Test
    fun `a host may change their mind a few times`() {
        val server = server(maxRooms = 10)
        repeat(8) {
            if (it >= 5) pass(1)
            val (link, room) = server.create("fussy")
            assertIs<ServerMessage.Snapshot>(room, "attempt $it")
            runBlocking { link.send(Protocol.encode(ClientMessage.Leave)) }
            await("closed") { server.roomCodes.isEmpty() }
        }
    }

    @Test
    fun `rooms nobody uses are closed, and rooms in use are not`() {
        val question = multipleChoice(question("q1"))
        val server = server(maxRooms = 12)
        val lonely = server.create("lonely")
        val lobby = server.create("lobby")
        server.join(lobby.room.roomCode, "friend")
        val game = server.create("game")
        server.join(game.room.roomCode, "friend")
        runBlocking { game.first.send(Protocol.encode(ClientMessage.StartGame(GameConfig(listOf("p"), 1), listOf(question)))) }
        val started = generateSequence { game.first.hear() as? ServerMessage.Snapshot }.first { it.room.round != null }
        assertEquals(2, started.room.players.size)
        fun open() = listOf(lonely, lobby, game).map { it.room.roomCode in server.roomCodes }

        pass(55)
        server.closeUnused()
        assertEquals(listOf(true, true, true), open(), "with space to spare, a host may wait for an hour")
        pass(10)
        server.closeUnused()
        assertEquals(listOf(false, true, true), open())
        val told = generateSequence { lonely.first.hear() }.last()
        assertEquals(RoomServer.LONELY, assertIs<ServerMessage.Closed>(told).message)
        pass(60)
        server.closeUnused()
        assertEquals(listOf(false, false, true), open())
        pass(60)
        server.closeUnused()
        assertEquals(listOf(false, false, false), open())
    }

    @Test
    fun `on a crowded server a lone host still has ten minutes`() {
        val server = server(maxRooms = 4)
        val hosts = (1..2).map { server.create("h$it") }
        server.join(hosts[1].room.roomCode, "friend")
        pass(9)
        server.closeUnused()
        assertEquals(2, server.roomCodes.size)
        pass(2)
        server.closeUnused()
        assertEquals(setOf(hosts[1].room.roomCode), server.roomCodes)
    }

    @Test
    fun `a phone keeps its one room as long as before`() {
        val server = server(maxRooms = 1, clients = ClientAddresses.PEER)
        val host = server.create("host")
        pass(179)
        server.closeUnused()
        assertEquals(setOf(host.room.roomCode), server.roomCodes)
        pass(2)
        server.closeUnused()
        assertEquals(emptySet(), server.roomCodes)
        repeat(20) {
            val again = server.create("host $it")
            runBlocking { again.first.send(Protocol.encode(ClientMessage.Leave)) }
            assertIs<ServerMessage.Snapshot>(again.second)
            await("closed") { server.roomCodes.isEmpty() }
        }
    }

    @Test
    fun `behind a trusted proxy the limits apply to each client, and others notice nothing`() {
        val server = server(clients = ClientAddresses.FORWARDED)
        fun create(from: String, id: String) = Ws(server, headers = listOf("X-Forwarded-For: $from")).also { it.send(Protocol.encode(ClientMessage.CreateRoom(2, id, id))) }.receive()!!
        // The client may write what it likes in front of what the proxy adds.
        val greedy = (1..8).map { create("10.0.0.$it, 203.0.113.7", "g$it") }
        assertEquals(5, greedy.count { "snapshot" in it })
        assertTrue("snapshot" in create("198.51.100.1", "someone else"))

        repeat(10) { assertTrue("unknownRoom\":true" in joinFrom(server, "203.0.113.7", "ZZZ${"BCDFGHJKMN"[it]}")) }
        assertTrue(RoomServer.BUSY in joinFrom(server, "203.0.113.7", "ZZZZ"))
        assertTrue("unknownRoom\":true" in joinFrom(server, "198.51.100.1", "ZZZZ"))
    }

    private fun joinFrom(server: RoomServer, from: String, code: String): String =
        Ws(server, headers = listOf("X-Forwarded-For: $from")).also { it.send(Protocol.encode(ClientMessage.JoinRoom(2, code, "x", "x"))) }.receive()!!

    @Test
    fun `without a trusted proxy the header means nothing`() {
        val server = server()
        val answers = (1..12).map { n ->
            Ws(server, headers = listOf("X-Forwarded-For: 203.0.113.$n")).also { it.send(Protocol.encode(ClientMessage.CreateRoom(2, "g$n", "x"))) }.receive()!!
        }
        assertEquals(10, answers.count { "snapshot" in it })
    }

    @Test
    fun `silent connections make way for one that has something to say`() {
        val server = server()
        val silent = List(200) { server.line() }
        server.create("host").room
        await("most are hung up on") { server.connectionCount <= RoomServer.maxWaiting(100) + 1 }
        assertNull(silent.first().hear())
        // The last ones are still there.
        runBlocking { silent.last().send(Protocol.encode(ClientMessage.CreateRoom(2, "slow", "slow"))) }
        assertIs<ServerMessage.Snapshot>(silent.last().hear())
    }

    // ---- guessing codes ----

    @Test
    fun `sweeping the codes takes hours, for players and for TVs`() {
        // Alone against the clock, as fast as it lets us: this is the most that any number of connections can get out of it.
        var now = 0L
        val admission = Admission(maxRooms = 100) { now }
        var tries = 0
        while (now < 3_600_000) {
            val turn = admission.tryCode(null)
            if (turn == null) now += 10 else tries++
        }
        assertTrue(tries in 7_000..7_300, "$tries codes in an hour; all of them would take ${160_000 / tries} hours")

        val server = server()
        val host = server.create("host")
        val codes = generateSequence { RoomServer.newRoomCode() }.filter { it != host.room.roomCode }.take(400).toList()
        // Threads of its own: the server uses those of Dispatchers.IO.
        val pool = Executors.newFixedThreadPool(32)
        val answered = codes.mapIndexed { i, code ->
            pool.submit<Boolean> {
                if (i % 2 == 1) return@submit "UNKNOWN_ROOM" in Ws(server, "/tv/ws?code=$code").receive().orEmpty()
                "\"unknownRoom\":true" in Ws(server).also { it.send(Protocol.encode(ClientMessage.JoinRoom(2, code, "x", "x"))) }.receive().orEmpty()
            }
        }.count { it.get() }
        pool.shutdown()
        assertTrue(answered in Admission.FREE_MISSES..80, "$answered of 400 codes were told to be wrong")
    }

    @Test
    fun `while codes are being tried, a right one is not told apart by a quicker answer`() {
        val server = server()
        val host = server.create("host")
        val code = host.room.roomCode
        runBlocking { host.first.send(Protocol.encode(ClientMessage.SetTvView(true))) }
        repeat(Admission.FREE_MISSES) { assertEquals(true, assertIs<ServerMessage.Closed>(server.join("ZZZZ", "x").second).unknownRoom) }
        // Everything until the longest wait is taken.
        val queue = List(20) { server.line().also { link -> runBlocking { link.send(Protocol.encode(ClientMessage.JoinRoom(2, "ZZZZ", "x", "x"))) } } }
        Thread.sleep(200)
        assertEquals(RoomServer.BUSY, server.join(code, "newcomer").refusal, "a right code")
        assertEquals(RoomServer.BUSY, server.join("ZZZZ", "newcomer").refusal, "and a wrong one")
        assertNull(Ws(server, "/tv/ws?code=$code").receive(), "a TV is hung up on, and tries again by itself")
        // The host has a seat to come back to and does not have to wait.
        assertTrue(server.join(code, "host").room.isHost)
        queue.forEach { assertNotNull(it.hear()) }
        pass(1)
        server.join(code, "newcomer").room
    }

    @Test
    fun `a full room of friends and a few typing errors are answered at once`() {
        val server = server(maxRooms = 1, clients = ClientAddresses.PEER)
        val host = server.create("host")
        val started = System.nanoTime()
        repeat(5) { assertTrue("No game found" in server.join("ZZZ" + "BCDFG"[it], "typo").refusal.orEmpty()) }
        repeat(7) { server.join(host.room.roomCode, "friend $it").room }
        assertTrue((System.nanoTime() - started) / 1_000_000 < 2_000)
    }

    @Test
    fun `a guest who comes back after the end is told so even while codes are being tried`() {
        val server = server()
        val host = server.create("host")
        val guest = server.join(host.room.roomCode, "guest")
        runBlocking { guest.first.close() }
        await("the guest is gone") { server.connectionCount == 1 }
        runBlocking { host.first.send(Protocol.encode(ClientMessage.Leave)) }
        await("closed") { server.roomCodes.isEmpty() }
        repeat(60) { server.line().also { link -> runBlocking { link.send(Protocol.encode(ClientMessage.JoinRoom(2, "ZZZZ", "x", "x"))) } } }
        Thread.sleep(200)
        assertEquals("The host ended the game", server.join(host.room.roomCode, "guest").refusal)
    }

    @Test
    fun `clients are told apart by address, or by network for IPv6`() {
        val cases = mapOf(
            "203.0.113.7" to "203.0.113.7", " 203.0.113.7:5123 " to "203.0.113.7", "::ffff:203.0.113.7" to "203.0.113.7",
            "2001:db8:1:2:3:4:5:6" to "2001:db8:1:2::/64", "[2001:db8:1:2::9]:443" to "2001:db8:1:2::/64", "2001:0db8:1:2::1" to "2001:db8:1:2::/64",
            "::1" to "0:0:0:0::/64", "fe80::1%eth0" to "fe80:0:0:0::/64", "unknown" to null, "" to null, "example.org" to null, "1:2:3:4:5:6:7:8:9" to null,
        )
        for ((text, expected) in cases) assertEquals(expected, Admission.clientName(text), text)
    }

    // ---- web pages from elsewhere ----

    @Test
    fun `a web page cannot connect to the game, wherever it is from`() {
        val server = server()
        val own = "127.0.0.1:${server.port}"
        for (origin in listOf("https://evil.example", "null", "http://$own", "")) {
            for (path in listOf("/ws", "/%77s", "/ws/", "//ws")) {
                val status = status(server, path, listOf("Origin: $origin"))
                assertTrue(status != 101, "$path with '$origin' was let in")
            }
            assertEquals(403, status(server, "/ws", listOf("Origin: $origin")))
        }
        assertEquals(101, status(server, "/ws"))
        // A name of any kind is all right for an app.
        assertEquals(101, status(server, "/ws", host = "trivia.example.com"))
        assertEquals(0, server.roomCodes.size)
    }

    @Test
    fun `the app sends no Origin`() {
        java.net.ServerSocket(0, 5, InetAddress.getLoopbackAddress()).use { listener ->
            val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
            RemoteGameSession(scope, Net.parseAddress("127.0.0.1:${listener.localPort}"), "BCDF", "Ann", "ann")
            val head = listener.accept().use { s -> s.getInputStream().bufferedReader().lineSequence().takeWhile { it.isNotEmpty() }.toList() }
            assertTrue(head.any { it.startsWith("Upgrade: websocket", ignoreCase = true) }, head.toString())
            assertTrue(head.none { it.startsWith("Origin", ignoreCase = true) }, head.toString())
            scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        }
    }

    @Test
    fun `the TV page works from its own address and for nobody else`() {
        val server = server(publicHosts = RoomServer.publicHosts("https://Trivia.Example.com/, games.example.org"))
        val port = server.port
        fun tv(host: String, vararg headers: String) = status(server, "/tv/ws?code=ZZZZ", headers.toList(), host)
        fun page(host: String, vararg headers: String) = status(server, "/tv?code=ZZZZ", headers.toList(), host, upgrade = false)
        // The host as the browser sends it, and the origin it then gives.
        val good = listOf(
            "192.168.1.20:$port" to "http://192.168.1.20:$port", "127.0.0.1:$port" to "http://127.0.0.1:$port", "localhost:$port" to "http://localhost:$port",
            "[fd00::1]:$port" to "http://[fd00::1]:$port", "100.101.102.103:$port" to "http://100.101.102.103:$port",
            "pc.tailnet.ts.net" to "https://pc.tailnet.ts.net", "pc.tailnet.ts.net:8443" to "https://pc.tailnet.ts.net:8443", "my-pc:$port" to "http://my-pc:$port",
            "my-pc.local:$port" to "http://my-pc.local:$port", "trivia.example.com" to "https://trivia.example.com", "GAMES.example.org:443" to "https://games.example.org",
            // A proxy that puts in a Host of its own.
            "127.0.0.1:$port" to "https://trivia.example.com",
        )
        for ((host, origin) in good) {
            assertEquals(101, tv(host, "Origin: $origin"), "$host $origin")
            assertEquals(200, page(host), host)
            assertEquals(200, page(host, "Origin: $origin", "Sec-Fetch-Site: same-origin", "Sec-Fetch-Mode: cors"), host)
        }
        assertEquals(200, page("192.168.1.20:$port", "Sec-Fetch-Site: cross-site", "Sec-Fetch-Mode: navigate"), "following a link to it")

        // DNS rebinding: the browser thinks that it is still talking to evil.example.
        for (host in listOf("evil.example", "evil.example:$port", "192.168.1.20.evil.example", "ts.net.evil.example", "evilts.net", "trivia.example.com.evil.example", "2130706433.evil.example", "")) {
            assertEquals(403, tv(host, "Origin: http://$host"), host)
            assertEquals(403, page(host), host)
        }
        // Another site's page, with the address of this server in its script.
        for (origin in listOf("https://evil.example", "null", "http://192.168.1.20:${port + 1}", "http://192.168.1.21:$port", "file://")) {
            assertEquals(403, tv("192.168.1.20:$port", "Origin: $origin"), origin)
            assertEquals(403, page("192.168.1.20:$port", "Origin: $origin"), origin)
        }
        assertEquals(403, status(server, "/tv/render.js", listOf("Sec-Fetch-Site: cross-site", "Sec-Fetch-Mode: no-cors"), upgrade = false))
        assertEquals(403, status(server, "/t%76/ws?code=ZZZZ", listOf("Origin: https://evil.example")))
    }

    @Test
    fun `a TV on the page's own address gets its answer`() {
        val server = server()
        val tv = Ws(server, "/tv/ws?code=ZZZZ", listOf("Origin: http://127.0.0.1:${server.port}"))
        assertEquals(TvClosed.UNKNOWN_ROOM, assertIs<TvMessage.Closed>(TvMessage.parse(tv.receive()!!)).reason)
    }

    /** A WebSocket client that can lie about its headers, which the ones in the libraries cannot. */
    private inner class Ws(server: RoomServer, path: String = "/ws", headers: List<String> = emptyList()) {
        private val socket = open(server, path, headers, "127.0.0.1:${server.port}", upgrade = true)

        init {
            sockets += socket
            check(head(socket).first().contains(" 101 "))
        }

        fun send(text: String) {
            val bytes = text.encodeToByteArray()
            val header = if (bytes.size < 126) byteArrayOf(0x81.toByte(), (0x80 or bytes.size).toByte())
            else byteArrayOf(0x81.toByte(), 0xFE.toByte(), (bytes.size shr 8).toByte(), bytes.size.toByte())
            socket.getOutputStream().write(header + ByteArray(4) + bytes)
        }

        /** The next text, or null when the server hangs up. */
        fun receive(): String? {
            val input = java.io.DataInputStream(socket.getInputStream())
            while (true) {
                val op = try {
                    input.readUnsignedByte() and 15
                } catch (_: java.io.EOFException) {
                    return null
                }
                val short = input.readUnsignedByte() and 127
                val data = ByteArray(if (short == 126) input.readUnsignedShort() else short).also(input::readFully)
                if (op == 1) return data.decodeToString()
                if (op == 8) return null
            }
        }
    }

    companion object {
        private fun open(server: RoomServer, path: String, headers: List<String>, host: String, upgrade: Boolean): Socket {
            val socket = Socket(InetAddress.getLoopbackAddress(), server.port)
            socket.soTimeout = 10_000
            val upgrading = if (upgrade) listOf("Upgrade: websocket", "Connection: Upgrade", "Sec-WebSocket-Key: AAAAAAAAAAAAAAAAAAAAAA==", "Sec-WebSocket-Version: 13") else listOf("Connection: close")
            val lines = listOf("GET $path HTTP/1.1", "Host: $host") + upgrading + headers
            socket.getOutputStream().write((lines.joinToString("\r\n") + "\r\n\r\n").toByteArray())
            return socket
        }

        private fun head(socket: Socket): List<String> {
            val text = StringBuilder()
            while (!text.endsWith("\r\n\r\n")) text.append(socket.getInputStream().read().also { check(it >= 0) }.toChar())
            return text.lines()
        }

        fun status(server: RoomServer, path: String, headers: List<String> = emptyList(), host: String = "127.0.0.1:${server.port}", upgrade: Boolean = true): Int =
            open(server, path, headers, host, upgrade).use { head(it).first().split(' ')[1].toInt() }
    }
}
