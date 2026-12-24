package io.github.huh12312.travelingtrivia.core.net

import io.github.huh12312.travelingtrivia.core.engine.RoomEngine
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.multipleChoice
import io.github.huh12312.travelingtrivia.core.net.PublicServerTest.Companion.status
import io.github.huh12312.travelingtrivia.core.question
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.SessionState
import io.github.huh12312.travelingtrivia.core.typed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Playing from a web browser: who gets in, what they may do there, and what they are told. */
class WebPlayTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val servers = mutableListOf<RoomServer>()
    private val http = HttpClient.newHttpClient()
    private val sockets = mutableListOf<WebSocket>()
    private val q = multipleChoice(question("q1", answer = "Hedwig", aliases = listOf("Snowy one"), distractors = listOf("Errol", "Pig", "Scabbers")))
    private val config = GameConfig(packIds = listOf("p"), questionCount = 1, secondsPerQuestion = 30)

    @AfterTest
    fun tearDown() {
        scope.cancel()
        sockets.forEach { it.abort() }
        servers.forEach { it.stop() }
    }

    private fun server(maxRooms: Int = 100, publicHosts: Set<String> = emptySet(), clients: ClientAddresses = ClientAddresses.UNKNOWN) =
        RoomServer(requestedPort = 0, maxRooms = maxRooms, bindHost = "127.0.0.1", publicHosts = publicHosts, clients = clients).also { servers += it }.also { it.start() }

    private fun host(server: RoomServer) = RemoteGameSession(scope, Net.parseAddress("127.0.0.1:${server.port}"), null, "Host", "host-key")

    private fun room(session: RemoteGameSession, what: String, predicate: (RoomSnapshot) -> Boolean): RoomSnapshot = runBlocking {
        try {
            withTimeout(10_000) {
                assertIs<SessionState.Active>(session.state.first { it is SessionState.Closed || (it is SessionState.Active && predicate(it.room)) }, what).room
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw AssertionError("no $what; state is ${session.state.value}")
        }
    }

    private fun open(server: RoomServer): Pair<RemoteGameSession, String> {
        val host = host(server)
        host.setWebPlay(true)
        return host to room(host, "open to browsers") { it.webPlay == true }.roomCode
    }

    /** What the page does, down to the Origin that a browser adds. */
    private inner class Web(server: RoomServer) : WebSocket.Listener {
        val received = CopyOnWriteArrayList<String>()
        private val partial = StringBuilder()

        @Volatile
        var hungUp = false
        val socket: WebSocket = http.newWebSocketBuilder().header("Origin", "http://127.0.0.1:${server.port}")
            .buildAsync(URI("ws://127.0.0.1:${server.port}${Net.PLAY_WS_PATH}"), this).get(5, TimeUnit.SECONDS).also { sockets += it }

        val rooms: List<RoomSnapshot> get() = received.mapNotNull { (Protocol.decodeServer(it) as? ServerMessage.Snapshot)?.room }

        fun say(text: String) = apply { socket.sendText(text, true).get(5, TimeUnit.SECONDS) }
        fun say(message: ClientMessage) = say(Protocol.encode(message))
        fun join(code: String, id: String = "web-key", name: String = "Ann") = say(ClientMessage.JoinRoom(2, code, id, name))

        fun <T> await(what: String, find: Web.() -> T?): T {
            val deadline = System.nanoTime() + 10_000_000_000
            while (System.nanoTime() < deadline) {
                find()?.let { return it }
                Thread.sleep(10)
            }
            throw AssertionError("no $what; got\n" + received.joinToString("\n"))
        }

        fun room(what: String, predicate: (RoomSnapshot) -> Boolean): RoomSnapshot = await(what) { rooms.lastOrNull()?.takeIf(predicate) }
        fun goodbye(): ServerMessage.Closed = await("goodbye") { (received.lastOrNull()?.let(Protocol::decodeServer) as? ServerMessage.Closed)?.takeIf { hungUp } }

        override fun onText(webSocket: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*> {
            partial.append(data)
            if (last) {
                received += partial.toString()
                partial.setLength(0)
            }
            webSocket.request(1)
            return CompletableFuture.completedFuture(Unit)
        }

        override fun onClose(webSocket: WebSocket, statusCode: Int, reason: String): CompletionStage<*>? {
            hungUp = true
            return null
        }

        override fun onError(webSocket: WebSocket, error: Throwable) {
            hungUp = true
        }
    }

    // ---- which browser may connect at all ----

    @Test
    fun `only the page of this server, under a name it trusts, may connect`() {
        val server = server(publicHosts = RoomServer.publicHosts("trivia.example.com"))
        val port = server.port
        fun ws(host: String, vararg headers: String) = status(server, "/play/ws", headers.toList(), host)
        val good = listOf(
            "192.168.1.20:$port" to "http://192.168.1.20:$port", "127.0.0.1:$port" to "http://127.0.0.1:$port", "[fd00::1]:$port" to "http://[fd00::1]:$port",
            "100.101.102.103:$port" to "http://100.101.102.103:$port", "pc.tailnet.ts.net" to "https://pc.tailnet.ts.net", "my-pc.local:$port" to "http://my-pc.local:$port",
            "trivia.example.com" to "https://trivia.example.com", "trivia.example.com:8443" to "https://trivia.example.com:8443",
            // A proxy that puts in a Host of its own.
            "127.0.0.1:$port" to "https://trivia.example.com",
        )
        for ((host, origin) in good) assertEquals(101, ws(host, "Origin: $origin"), "$host $origin")
    }

    @Test
    fun `DNS rebinding - a stranger's name that points here gets neither page nor connection`() {
        val server = server(publicHosts = setOf("trivia.example.com"))
        val port = server.port
        for (host in listOf("evil.example", "evil.example:$port", "192.168.1.20.evil.example", "ts.net.evil.example", "evilts.net", "trivia.example.com.evil.example", "")) {
            assertEquals(403, status(server, "/play/ws", listOf("Origin: http://$host"), host), host)
            assertEquals(403, status(server, "/play?code=BCDF", host = host, upgrade = false), host)
            assertEquals(403, status(server, "/play/main.js", host = host, upgrade = false), host)
        }
    }

    @Test
    fun `cross-site hijacking - another site's page cannot connect to this server's address`() {
        val server = server()
        val own = "192.168.1.20:${server.port}"
        for (origin in listOf("https://evil.example", "null", "", "file://", "http://", "chrome-extension://$own", "ws://$own", "http://$own.evil.example", "http://evil.example#$own", "http://evil.example/$own", "http://x@$own")) {
            for (path in listOf("/play/ws", "/pl%61y/ws", "/play/%77s")) assertEquals(403, status(server, path, listOf("Origin: $origin"), own), "$path $origin")
        }
        assertEquals(403, status(server, "/play/ws", listOf("Origin: http://$own", "Origin: https://evil.example"), own), "two of them")
        assertEquals(403, status(server, "/play/ws", listOf("Origin: http://$own", "Sec-Fetch-Site: cross-site", "Sec-Fetch-Mode: websocket"), own))
        assertEquals(403, status(server, "/play/ws", emptyList(), own), "a browser always says where a page is from")
        assertEquals(403, status(server, "/play/main.js", listOf("Sec-Fetch-Site: cross-site", "Sec-Fetch-Mode: no-cors"), own, upgrade = false))
    }

    @Test
    fun `a malicious page on the same network, or on another port of the same machine, cannot connect`() {
        val server = server(publicHosts = setOf("trivia.example.com"))
        val own = "192.168.1.20:${server.port}"
        for (origin in listOf("http://192.168.1.21:${server.port}", "http://192.168.1.20:8080", "http://192.168.1.20", "http://router.local", "http://localhost:${server.port}")) {
            assertEquals(403, status(server, "/play/ws", listOf("Origin: $origin"), own), origin)
        }
        // Something else that runs on the public machine, whether or not the proxy passes on the name.
        assertEquals(403, status(server, "/play/ws", listOf("Origin: http://trivia.example.com:8080"), "trivia.example.com"))
        assertEquals(403, status(server, "/play/ws", listOf("Origin: http://trivia.example.com:8080"), own))
    }

    @Test
    fun `the way in for apps stays closed to every browser, open room or not`() {
        val server = server()
        open(server)
        for (origin in listOf("http://127.0.0.1:${server.port}", "https://evil.example", "null")) assertEquals(403, status(server, "/ws", listOf("Origin: $origin")))
        assertEquals(101, status(server, "/ws"))
    }

    // ---- which room ----

    @Test
    fun `a browser gets in once the host allows it, and only until then`() {
        val server = server()
        val host = host(server)
        val code = room(host, "the lobby") { it.webPlay == false }.roomCode
        assertEquals(RoomEngine.WEB_CLOSED, Web(server).join(code).goodbye().message)

        val app = RemoteGameSession(scope, Net.parseAddress("127.0.0.1:${server.port}"), code, "Bob", "bob-key")
        room(app, "the lobby") { true }
        app.setWebPlay(true)
        app.leave()
        room(host, "a guest cannot open it") { it.players.size == 1 && it.webPlay == false }

        host.setWebPlay(true)
        room(host, "open") { it.webPlay == true }
        val web = Web(server).join(code.lowercase())
        assertEquals(listOf(false, true), room(host, "Ann") { it.players.size == 2 }.players.map { it.web })
        host.startGame(config, listOf(q))
        web.room("a question") { it.phase == RoomPhase.QUESTION }

        host.setWebPlay(false)
        assertEquals(RoomEngine.WEB_CLOSED, web.goodbye().message)
        assertEquals(RoomEngine.WEB_CLOSED, Web(server).join(code).goodbye().message, "not even to come back")
        val seat = room(host, "Ann is away") { it.players.size == 2 && !it.players[1].connected }.players[1].id
        host.setWebPlay(true)
        room(host, "open") { it.webPlay == true }
        assertEquals(seat, Web(server).join(code).room("back") { true }.youId)
    }

    @Test
    fun `closing the entrance leaves the players with the app alone`() {
        val server = server()
        val (host, code) = open(server)
        val app = RemoteGameSession(scope, Net.parseAddress("127.0.0.1:${server.port}"), code, "Bob", "bob-key")
        val webs = List(2) { Web(server).join(code, "web-$it", "Web $it") }
        room(host, "everyone") { it.players.size == 4 }
        host.setWebPlay(false)
        webs.forEach { it.goodbye() }
        assertEquals(setOf("Host", "Bob"), room(host, "two left") { it.players.size == 2 }.players.map { it.name }.toSet())
        assertTrue(room(app, "still in") { it.players.size == 2 }.you!!.connected)
    }

    @Test
    fun `the entrance stays as the host left it when their connection drops`() {
        val server = server()
        val links = CopyOnWriteArrayList<MessageLink>()
        val connect: suspend () -> MessageLink = { MessageLinks.pair().let { (mine, theirs) -> server.attach(theirs); links += mine; mine } }
        val host = RemoteGameSession(scope, connect, null, "Host", "host-key", RemoteGameSession.Timings(firstBackoffMs = 50))
        host.setWebPlay(true)
        room(host, "open") { it.webPlay == true }
        runBlocking { links.last().close() }
        room(host, "offline") { it.you?.connected == false }
        host.setWebPlay(false)
        room(host, "back, and closed") { it.you?.connected == true && it.webPlay == false }
    }

    // ---- what a browser may do ----

    @Test
    fun `a browser is a guest whatever it says`() {
        val server = server()
        val (host, code) = open(server)
        for (hello in listOf(ClientMessage.CreateRoom(2, "x", "x"), ClientMessage.SetWebPlay(true), ClientMessage.Next)) {
            assertIs<ServerMessage.Closed>(Protocol.decodeServer(Web(server).say(hello).await("a refusal") { received.firstOrNull() }))
        }
        assertEquals(setOf(code), server.roomCodes)
        // Whoever has the host's own key, however they got it, does not get to be the host from a web page.
        assertEquals("Could not join this game", Web(server).join(code, host.seatKey).goodbye().message)
        assertTrue(room(host, "the host is still here") { true }.you!!.connected)

        val web = Web(server).join(code)
        web.room("the lobby") { true }
        for (message in listOf(ClientMessage.StartGame(config, listOf(q)), ClientMessage.SetTvView(true), ClientMessage.RequestTheme("p"), ClientMessage.CreateRoom(2, "x", "x"))) web.say(message)
        web.say("junk").say("[]").say(ClientMessage.Leave)
        assertNull(web.goodbye().message)
        assertTrue(web.received.none { "\"type\":\"theme\"" in it })
        assertEquals(RoomPhase.LOBBY, room(host, "alone again") { it.players.size == 1 && it.tvView == false }.phase)
        assertEquals(1, server.roomCodes.size)
    }

    @Test
    fun `a browser that sends far more than the page would is hung up on`() {
        val server = server()
        val (host, code) = open(server)
        val web = Web(server).join(code)
        web.room("the lobby") { true }
        web.say(ClientMessage.SubmitAnswer("x".repeat(RoomServer.MAX_WEB_MESSAGE)))
        web.await("the end") { hungUp.takeIf { it } }
        room(host, "gone") { it.players.size == 1 }
    }

    @Test
    fun `names, seats and removal work as for the app`() {
        val server = server()
        val (host, code) = open(server)
        val web = Web(server).join(code, name = "\u202e H\u0000ost\n")
        val seat = web.room("in") { true }
        assertEquals("Host 2", seat.you?.name)
        assertNotEquals("web-key", seat.youId)
        assertTrue(web.received.none { "web-key" in it || host.seatKey in it }, "nobody is shown a key to a seat")
        val again = Web(server).join(code)
        assertEquals("You joined this game from somewhere else", web.goodbye().message)
        assertEquals(seat.youId, again.room("the same seat") { true }.youId)
        host.removePlayer(seat.youId)
        assertEquals(RoomEngine.REMOVED, again.goodbye().message)
        assertEquals(RoomEngine.REMOVED, Web(server).join(code).goodbye().message)
        repeat(GameConfig.MAX_PLAYERS - 1) { Web(server).join(code, "w$it", "W$it").room("in") { true } }
        assertTrue("full" in Web(server).join(code, "late").goodbye().message!!)
    }

    @Test
    fun `guessing codes from browsers counts together with everything else`() {
        // Time stands still for the limit, so no turn comes free while this looks.
        val server = RoomServer(requestedPort = 0, maxRooms = 100, bindHost = "127.0.0.1", clock = { 0L }).also { servers += it }.also { it.start() }
        val (_, code) = open(server)
        repeat(Admission.FREE_MISSES) { assertTrue(Web(server).join("ZZZZ").goodbye().unknownRoom) }
        // The queue behind that is as long as it gets, so there is no turn left for anyone new.
        val queue = List((Admission.MAX_WAIT_MS / Admission.MISS_REFILL_MS).toInt()) { Web(server).join("ZZZZ", "q$it") }
        Thread.sleep(500)
        assertEquals(RoomServer.BUSY, Web(server).join(code).goodbye().message, "a right code")
        assertEquals(RoomServer.BUSY, Web(server).join("ZZZZ").goodbye().message, "and a wrong one")
        val (mine, theirs) = MessageLinks.pair()
        server.attach(theirs)
        val app = runBlocking {
            mine.send(Protocol.encode(ClientMessage.JoinRoom(2, code, "app", "App")))
            Protocol.decodeServer(mine.receive()!!)
        }
        assertEquals(RoomServer.BUSY, assertIs<ServerMessage.Closed>(app).message, "the same limit for the app")
        queue.forEach { it.goodbye() }
    }

    // ---- what a browser is told ----

    @Test
    fun `the answer never reaches a browser before the reveal`() {
        val typed = typed(question("q2", answer = "Zzyzx", aliases = listOf("Zed road")))
        val server = server()
        val (host, code) = open(server)
        val web = Web(server).join(code)
        room(host, "Ann") { it.players.size == 2 }
        host.startGame(config.copy(questionCount = 2), listOf(q, typed))
        for ((index, secrets) in listOf(listOf("Hedwig", "Snowy", "Because q1"), listOf("Zzyzx", "Zed road", "Because q2")).withIndex()) {
            room(host, "question $index") { it.phase == RoomPhase.QUESTION && it.round?.index == index && it.round.leadInMs == 0L }
            host.submitAnswer(secrets[0])
            web.room("the host has answered") { it.phase == RoomPhase.QUESTION && it.round?.index == index && it.players[0].answered }
            val asked = web.received.filter { "\"phase\":\"QUESTION\"" in it && "\"index\":$index" in it }
            val options = """"options":["Errol","Hedwig","Pig","Scabbers"]"""
            assertTrue(index == 1 || asked.first().contains("\"options\":[]") && asked.last().contains(options), "options come with the clock")
            for (text in asked.map { it.replace(options, "") }) for (secret in secrets + "\"correct\":") assertFalse(secret in text, text)
            web.say(ClientMessage.SubmitAnswer("no idea", index))
            assertEquals(secrets[0], web.room("the reveal") { it.phase == RoomPhase.REVEAL && it.round?.index == index }.round?.reveal?.correctAnswer)
            host.next()
        }
    }

    @Test
    fun `a browser hears from the server when nothing happens, and an app does not need to`() {
        val server = server().also { it.webBeatMs = 50 }
        val (_, code) = open(server)
        val web = Web(server).join(code)
        web.await("some beats") { received.takeIf { all -> all.count { it == """{"type":"beat"}""" } >= 3 } }
        val (mine, theirs) = MessageLinks.pair()
        server.attach(theirs)
        runBlocking {
            mine.send("""{"type":"join","protocol":2,"roomCode":"$code","playerId":"old-app","name":"Old"}""")
            repeat(2) { if (it == 0) assertTrue(mine.receive()!!.startsWith("""{"type":"snapshot","""")) }
            assertNull(kotlinx.coroutines.withTimeoutOrNull(300) { mine.receive() })
        }
    }

    @Test
    fun `a page from another version of the server is told to reload`() {
        val server = server()
        val (_, code) = open(server)
        for (version in listOf(1, 3)) assertEquals(Protocol.RELOAD_PAGE, Web(server).say(ClientMessage.JoinRoom(version, code, "x", "x")).goodbye().message)
        val script = get(server, "/play/link.js").body()
        assertTrue("const PROTOCOL = ${Protocol.VERSION};" in script, "the page itself speaks the current one")
    }

    @Test
    fun `an older server is never asked, and older apps can play alongside`() {
        val (mine, theirs) = MessageLinks.pair()
        val host = RemoteGameSession(scope, { mine }, null, "Host", "host-key")
        host.setWebPlay(true)
        runBlocking {
            assertIs<ClientMessage.CreateRoom>(Protocol.decodeClient(theirs.receive()!!))
            theirs.send("""{"type":"snapshot","room":{"roomCode":"BCDF","phase":"LOBBY","youId":"h","hostId":"h","players":[{"id":"h","name":"Host"}]}}""")
            assertNull(room(host, "the lobby") { true }.webPlay)
            host.backToLobby()
            assertEquals(ClientMessage.BackToLobby, Protocol.decodeClient(withTimeout(5_000) { theirs.receive()!! }), "nothing about browsers came first")
        }

        // 0.8.0 ignores fields it does not know and gives up on message types it does not know, so there must be no new ones.
        val server = server()
        val (new, code) = open(server)
        val (old, end) = MessageLinks.pair()
        server.attach(end)
        runBlocking {
            old.send("""{"type":"join","protocol":2,"roomCode":"$code","playerId":"old-app","name":"Old"}""")
            Web(server).join(code).room("in") { true }
            new.setWebPlay(false)
            withTimeout(5_000) {
                do {
                    val text = old.receive()!!
                    assertTrue(text.startsWith("""{"type":"snapshot","""), text)
                } while (""""webPlay":false""" !in text)
            }
        }
    }

    // ---- the page ----

    private fun get(server: RoomServer, path: String): HttpResponse<String> =
        http.send(HttpRequest.newBuilder(URI("http://127.0.0.1:${server.port}$path")).build(), HttpResponse.BodyHandlers.ofString())

    @Test
    fun `the page comes with everything it needs, asks nothing of the internet and says so to the browser`() {
        val server = server()
        val page = get(server, "${Net.PLAY_PATH}?code=BCDF")
        assertEquals(200, page.statusCode())
        fun HttpResponse<*>.header(name: String) = headers().firstValue(name).orElse("")
        assertEquals("text/html; charset=utf-8", page.header("Content-Type").lowercase())
        assertEquals("no-store", page.header("Cache-Control"), "the address has the room code in it")
        assertFalse("BCDF" in page.body())
        val linked = Regex("""(?:src|href)="(play/[^"]+)"""").findAll(page.body()).map { "/" + it.groupValues[1] }.toSet()
        val css = get(server, "/play/play.css").body()
        val fonts = Regex("""url\(([^)]+)\)""").findAll(css).map { "/play/" + it.groupValues[1] }.toSet()
        assertEquals(6, linked.size)
        assertEquals(2, fonts.size)
        for (path in linked + fonts) {
            val file = get(server, path)
            assertEquals(200, file.statusCode(), path)
            assertEquals("nosniff", file.header("X-Content-Type-Options"), path)
        }
        val policy = page.header("Content-Security-Policy")
        assertEquals("no-referrer", page.header("Referrer-Policy"))
        assertEquals("nosniff", page.header("X-Content-Type-Options"))
        for (rule in listOf("default-src 'none'", "script-src 'self'", "style-src 'self'", "frame-ancestors 'none'", "base-uri 'none'", "form-action 'none'", "connect-src 'self' ws://127.0.0.1:${server.port} wss://127.0.0.1:${server.port}")) {
            assertTrue(rule in policy.split("; "), "$rule in $policy")
        }
        assertFalse("unsafe" in policy)
        assertFalse(Regex("""<script(?![^>]* src=)|<style| style=| on[a-z]+=""").containsMatchIn(page.body()), "nothing inline")
        for (path in linked.filter { it.endsWith(".js") } + "/play/play.css") {
            val text = get(server, path).body()
            val urls = Regex("""(?:https?:)?//[a-z0-9.-]+\.[a-z]+""").findAll(text).map { it.value }.filter { it != "http://www.w3.org" }.toList()
            // An example address in a comment of link.js.
            assertTrue(urls.all { it.startsWith("http://192.168.") }, "$path $urls")
            for (sink in listOf("innerHTML", "outerHTML", "insertAdjacentHTML", "document.write", "DOMParser", "createContextualFragment", "eval(", "new Function", "srcdoc")) assertFalse(sink in text, "$sink in $path")
        }
        assertEquals("no-store", get(server, "${Net.PLAY_PATH}/?code=BCDF").header("Cache-Control"))
        assertEquals(302, get(server, "${Net.PLAY_PATH}/?code=BCDF").statusCode())
        assertEquals(404, get(server, "/play/play.html").statusCode())
    }

    @Test
    fun `only a plain name gets into the policy`() {
        for (host in listOf("a b", "x;script-src *", "x\r\ny", "[fd00::1]:80", "", "x:123456", "a,b")) assertTrue("connect-src 'self';" in PlayPage.policy(host), host)
        assertTrue("connect-src 'self' ws://my-pc.local:47600 wss://my-pc.local:47600;" in PlayPage.policy("my-pc.local:47600"))
    }

    @Test
    fun `the address of the page follows from the address of the game`() {
        assertEquals("http://192.168.1.20:47600/play?code=BCDF", Net.playUrl("192.168.1.20", "bcdf"))
        assertEquals("https://pc.tailnet.ts.net/play?code=BCDF", Net.playUrl("https://pc.tailnet.ts.net", " BCDF "))
        assertEquals("https://trivia.example.com/play?code=BCDF", Net.playUrl("trivia.example.com", "BCDF"))
        assertEquals("https://example.org:8443/trivia/play?code=BCDF", Net.playUrl("wss://example.org:8443/trivia/ws", "BCDF"))
        assertNull(Net.playUrl("not an address", "BCDF"))
    }
}
