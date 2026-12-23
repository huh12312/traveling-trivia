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
import io.github.huh12312.travelingtrivia.core.tv.TvClip
import io.github.huh12312.travelingtrivia.core.tv.TvClosed
import io.github.huh12312.travelingtrivia.core.tv.TvFrame
import io.github.huh12312.travelingtrivia.core.tv.TvMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The TV endpoint and page over real sockets, the switch for it, and the same frames within the app. */
class TvViewTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val server = RoomServer(requestedPort = 0, bindHost = "127.0.0.1").also { it.start() }
    private val http = HttpClient.newHttpClient()
    private val sockets = mutableListOf<WebSocket>()
    private val q = multipleChoice(question("q1", answer = "Hedwig", aliases = listOf("Snowy one"), distractors = listOf("Errol", "Pig", "Scabbers")))
    private val config = GameConfig(packIds = listOf("p"), questionCount = 1, secondsPerQuestion = 30)

    @AfterTest
    fun tearDown() {
        scope.cancel()
        sockets.forEach { it.abort() }
        server.stop()
    }

    private fun room(session: GameSession, what: String, predicate: (RoomSnapshot) -> Boolean): RoomSnapshot = runBlocking {
        withTimeout(10_000) {
            val state = session.state.first { it is SessionState.Closed || (it is SessionState.Active && predicate(it.room)) }
            assertIs<SessionState.Active>(state, "waiting for $what").room
        }
    }

    private fun host() = RemoteGameSession(scope, Net.parseAddress("127.0.0.1:${server.port}"), null, "Host", "host-key")
    private fun join(code: String, name: String) = Sessions.join(scope, "127.0.0.1:${server.port}", code, name, "$name-key")

    private inner class Tv(query: String, port: Int = server.port) : WebSocket.Listener {
        val received = CopyOnWriteArrayList<String>()
        private val partial = StringBuilder()

        @Volatile
        var hungUp = false
        val socket: WebSocket = http.newWebSocketBuilder().buildAsync(URI("ws://127.0.0.1:$port${Net.TV_WS_PATH}$query"), this)
            .get(5, TimeUnit.SECONDS).also { sockets += it }

        val messages: List<TvMessage> get() = received.map { checkNotNull(TvMessage.parse(it)) { it } }

        fun <T> await(what: String, find: Tv.() -> T?): T {
            val deadline = System.nanoTime() + 10_000_000_000
            while (System.nanoTime() < deadline) {
                find()?.let { return it }
                Thread.sleep(10)
            }
            throw AssertionError("no $what; got\n" + received.joinToString("\n"))
        }

        fun frame(what: String, predicate: (TvFrame) -> Boolean): TvFrame =
            await(what) { messages.filterIsInstance<TvMessage.Frame>().map { it.frame }.firstOrNull(predicate) }

        fun goodbye(): TvMessage.Closed = await("goodbye") { (messages.lastOrNull() as? TvMessage.Closed)?.takeIf { hungUp } }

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
    }

    @Test
    fun `a TV watches once the host allows it, and only until then`() {
        val host = host()
        val code = room(host, "the lobby") { it.tvView == false }.roomCode
        assertEquals(TvClosed.OFF, Tv("?code=$code").goodbye().reason)
        assertEquals(TvClosed.UNKNOWN_ROOM, Tv("?code=QQQQ").goodbye().reason)
        assertEquals(TvClosed.UNKNOWN_ROOM, Tv("").goodbye().reason)

        val guest = join(code, "Ann")
        room(host, "Ann") { it.players.size == 2 }
        guest.setTvView(true)
        host.setTvView(true)
        assertEquals(true, room(guest, "TV view on") { it.tvView == true }.tvView)
        val tvs = List(RoomEngine.MAX_SPECTATORS) { Tv("?code=${code.lowercase()}") }
        for (tv in tvs) assertEquals(listOf("Host", "Ann"), tv.frame("a first frame") { true }.players.map { it.name })
        assertEquals(TvClosed.FULL, Tv("?code=$code").goodbye().reason)
        assertEquals(2, room(host, "still two") { true }.players.size)

        // Nothing a TV says does anything.
        for (message in listOf(ClientMessage.Leave, ClientMessage.SetTvView(false), ClientMessage.StartGame(config, listOf(q)))) {
            tvs[0].socket.sendText(Protocol.encode(message), true).get(5, TimeUnit.SECONDS)
        }
        guest.setTvView(false)
        Thread.sleep(200)
        with(room(host, "no change") { true }) {
            assertEquals(RoomPhase.LOBBY, phase)
            assertEquals(true, tvView)
        }

        host.setTvView(false)
        for (tv in tvs) assertEquals(TvClosed.OFF, tv.goodbye().reason)
        host.setTvView(true)
        room(host, "on again") { it.tvView == true }
        val again = Tv("?code=$code").also { it.frame("a frame") { true } }
        host.leave()
        assertEquals(TvMessage.Closed(TvClosed.ENDED, RoomEngine.HOST_LEFT), again.goodbye())
        assertEquals(TvMessage.Closed(TvClosed.ENDED, RoomEngine.HOST_LEFT), Tv("?code=$code").goodbye(), "also for one that asks later")
    }

    @Test
    fun `the answer is never on the wire before the reveal, and a late TV sees the whole picture`() {
        val host = host()
        val code = room(host, "the lobby") { true }.roomCode
        val guest = join(code, "Ann")
        room(host, "Ann") { it.players.size == 2 }
        host.setTvView(true)
        room(host, "TV view on") { it.tvView == true }
        val tv = Tv("?code=$code")
        host.startGame(config, listOf(q))
        room(host, "an open question") { it.round?.leadInMs == 0L }
        host.submitAnswer("Hedwig")
        tv.frame("Host has answered") { f -> f.players.first().answered }

        val late = Tv("?code=$code").frame("a frame") { true }
        assertEquals(RoomPhase.QUESTION, late.phase)
        assertEquals(q.options, late.question?.options)
        assertTrue(late.players.first().answered)
        assertTrue(late.question!!.remainingMs in 1..29_999)

        val before = tv.received.toList()
        val options = """"options":["Errol","Hedwig","Pig","Scabbers"]"""
        assertTrue(before.any { options in it })
        for (text in before.map { it.replace(options, "") }) {
            for (secret in listOf("Hedwig", "Snowy", "Because", "yourAnswer", "\"correct\"")) assertFalse(secret in text, text)
        }

        guest.submitAnswer("Errol")
        val reveal = tv.frame("the reveal") { it.phase == RoomPhase.REVEAL }
        assertEquals("Hedwig", reveal.reveal?.answer)
        assertEquals(listOf(true, false), reveal.players.map { it.result?.correct })
    }

    @Test
    fun `a TV hears from the server even when nothing happens`() {
        server.tvHeartbeatMs = 100
        val host = host()
        val code = room(host, "the lobby") { true }.roomCode
        host.setTvView(true)
        room(host, "TV view on") { it.tvView == true }
        val tv = Tv("?code=$code")
        tv.await("some heartbeats") { received.takeIf { it.size >= 4 } }
        assertEquals(1, tv.received.toSet().size)
    }

    @Test
    fun `the app gets the same messages without a TV being let in`() = runBlocking {
        val host = host()
        val code = room(host, "the lobby") { true }.roomCode
        val all = scope.async { host.tvMessages().toList() }
        val guest = join(code, "Ann")
        room(host, "Ann") { it.players.size == 2 }
        host.startGame(config, listOf(q))
        room(host, "an open question") { it.round?.leadInMs == 0L }
        host.submitAnswer("Hedwig")
        room(host, "own answer") { it.round?.yourAnswer != null }

        val now = withTimeout(5_000) { host.tvMessages().first() } as TvMessage.Frame
        assertTrue(now.frame.players.first().answered)
        assertEquals(listOf("127.0.0.1:${server.port}"), now.frame.joinAddresses)
        val hidden = now.frame.copy(question = now.frame.question!!.copy(options = emptyList()))
        assertFalse("Hedwig" in TvMessage.Frame(hidden).toJson(), "the host's own answer is nobody's business")
        Thread.sleep(300)
        val later = withTimeout(5_000) { host.tvMessages().first() } as TvMessage.Frame
        assertTrue(later.frame.question!!.remainingMs <= now.frame.question!!.remainingMs - 300, "times are as of now")

        guest.submitAnswer("Errol")
        room(host, "the reveal") { it.phase == RoomPhase.REVEAL }
        host.leave()
        val messages = withTimeout(5_000) { all.await() }
        assertEquals(TvMessage.Closed(TvClosed.ENDED), messages.last())
        assertEquals(1, messages.count { it is TvMessage.Closed })
        assertEquals(emptyList(), Sessions.solo(scope, "Me").tvMessages().toList())
    }

    @Test
    fun `the switch keeps its position when the host's connection drops, or was set before there was one`() {
        val links = CopyOnWriteArrayList<MessageLink>()
        val timings = RemoteGameSession.Timings(firstBackoffMs = 50)
        val host = RemoteGameSession(scope, { MessageLinks.pair().let { (mine, theirs) -> server.attach(theirs); links += mine; mine } }, null, "Host", "host-key", timings)
        host.setTvView(true)
        val code = room(host, "TV view on") { it.tvView == true }.roomCode
        runBlocking { links.last().close() }
        room(host, "offline") { it.you?.connected == false }
        host.setTvView(false)
        room(host, "back, and off") { it.you?.connected == true && it.tvView == false }
        assertEquals(TvClosed.OFF, Tv("?code=$code").goodbye().reason)
    }

    @Test
    fun `an older server is never asked, and an older app is told nothing new`() {
        // A version 2 server from before TV view: its snapshots say nothing about it.
        val (mine, theirs) = MessageLinks.pair()
        val host = RemoteGameSession(scope, { mine }, null, "Host", "host-key")
        host.setTvView(true)
        val old = """{"type":"snapshot","room":{"roomCode":"BCDF","phase":"LOBBY","youId":"h","hostId":"h","players":[{"id":"h","name":"Host"}]}}"""
        runBlocking {
            assertIs<ClientMessage.CreateRoom>(Protocol.decodeClient(theirs.receive()!!))
            theirs.send(old)
            assertNull(room(host, "the lobby") { true }.tvView)
            host.backToLobby()
            assertEquals(ClientMessage.BackToLobby, Protocol.decodeClient(withTimeout(5_000) { theirs.receive()!! }), "nothing about TVs came first")
            val frame = withTimeout(5_000) { host.tvMessages().first() }
            assertEquals("BCDF", assertIs<TvMessage.Frame>(frame).frame.roomCode, "casting works all the same")
        }

        // Turning TV view on sends a player nothing but snapshots.
        val new = host()
        val code = room(new, "the lobby") { true }.roomCode
        val (guest, end) = MessageLinks.pair()
        server.attach(end)
        runBlocking {
            guest.send("""{"type":"join","protocol":2,"roomCode":"$code","playerId":"old-app","name":"Old"}""")
            new.setTvView(true)
            withTimeout(5_000) {
                do {
                    val text = guest.receive()!!
                    assertTrue(text.startsWith("""{"type":"snapshot","""), text)
                } while (""""tvView":true""" !in text)
            }
        }
    }

    @Test
    fun `the page comes with everything it needs and asks nothing of the internet`() {
        fun get(path: String): HttpResponse<String> =
            http.send(HttpRequest.newBuilder(URI("http://127.0.0.1:${server.port}$path")).build(), HttpResponse.BodyHandlers.ofString())

        val page = get("${Net.TV_PATH}?code=BCDF")
        assertEquals(200, page.statusCode())
        assertEquals("text/html; charset=utf-8", page.headers().firstValue("Content-Type").get().lowercase())
        assertTrue("default-src 'none'" in page.headers().firstValue("Content-Security-Policy").get())
        val linked = Regex("""(?:src|href)="(tv/[^"]+)"""").findAll(page.body()).map { "/" + it.groupValues[1] }.toList()
        assertEquals(4, linked.size)
        val css = get("/tv/tv.css").body()
        val fonts = Regex("""url\(([^)]+)\)""").findAll(css).map { "/tv/" + it.groupValues[1] }.toList()
        assertEquals(2, fonts.size)
        for (path in linked + fonts) {
            val file = get(path)
            assertEquals(200, file.statusCode(), path)
            assertTrue(file.body().isNotEmpty(), path)
        }
        for (text in listOf(page.body(), css) + linked.map { get(it).body() }) {
            val urls = Regex("""(?:https?:)?//[a-z0-9.-]+\.[a-z]+""").findAll(text).map { it.value }.toList()
            assertTrue(urls.all { it == "http://www.w3.org" }, urls.toString()) // the SVG namespace, which is only a name
        }
        val logo = get("/tv/logo.jpg") // put on the page by render.js, so not linked above
        assertEquals("image/jpeg", logo.headers().firstValue("Content-Type").get())
        assertTrue("logo.jpg" in get("/tv/render.js").body())
        assertEquals(302, get("${Net.TV_PATH}/?code=BCDF").statusCode())
        assertEquals(404, get("/tv/tv.html").statusCode())
        assertEquals("ok", get("/health").body())
    }

    @Test
    fun `a clip goes to every TV, and counts once one with its sound on has it`() = runBlocking {
        val hosted = Sessions.host(scope, "Host", "host-key", port = 47662)
        try {
            val audio = hosted.tvAudio
            val clip = TvClip("q1", "audio/wav", ByteArray(100_000) { it.toByte() }, questionIndex = 0)
            assertFalse(audio.play(clip), "nobody is watching")
            hosted.session.setTvView(true)
            room(hosted.session, "TV view on") { it.tvView == true }

            val quiet = Tv("?code=${hosted.roomCode}", hosted.port)
            quiet.frame("a frame") { true }
            assertFalse(audio.ready.value)
            assertFalse(audio.play(clip), "nobody would hear it")
            quiet.await("the clip all the same, to offer sound") { messages.filterIsInstance<TvMessage.Clip>().takeIf { it.size == 3 } }

            val loud = Tv("?code=${hosted.roomCode}", hosted.port)
            loud.frame("a frame") { true }
            loud.socket.sendText("""{"type":"sound","on":true}""", true).get(5, TimeUnit.SECONDS)
            withTimeout(5_000) { audio.ready.first { it } }
            assertTrue(audio.play(clip))
            val pieces = loud.await("the clip") { messages.filterIsInstance<TvMessage.Clip>().takeIf { it.size == 3 } }
            assertEquals(listOf(0, 1, 2), pieces.map { it.index })
            assertContentEquals(clip.bytes, pieces.map { Base64.getDecoder().decode(it.data) }.reduce(ByteArray::plus))
            audio.stop()
            loud.await("silence") { messages.lastOrNull { it is TvMessage.StopClip } }

            loud.socket.abort()
            withTimeout(5_000) { audio.ready.first { !it } }
            assertFalse(audio.play(clip))
        } finally {
            hosted.close()
        }
    }

    @Test
    fun `the address of the page follows from the address of the game`() {
        assertEquals("http://192.168.1.20:47600/tv?code=BCDF", Net.tvUrl("192.168.1.20", "bcdf"))
        assertEquals("http://192.168.1.20:5000/tv?code=BCDF", Net.tvUrl("ws://192.168.1.20:5000/ws", " BCDF "))
        assertEquals("https://pc.tailnet.ts.net/tv?code=BCDF", Net.tvUrl("https://pc.tailnet.ts.net", "BCDF"))
        assertEquals("https://example.org:8443/trivia/tv?code=BCDF", Net.tvUrl("wss://example.org:8443/trivia/ws", "BCDF"))
        assertEquals("http://[fd00::1]:47600/tv?code=BCDF", Net.tvUrl("fd00::1", "BCDF"))
        assertNull(Net.tvUrl("not an address", "BCDF"))
        for (typed in listOf("192.168.1.20", "192.168.1.20:5000", "https://pc.tailnet.ts.net", "https://example.org:8443", "[fd00::1]:5000")) {
            assertEquals(typed, Net.typedAddress(Net.parseAddress(typed)!!))
        }
    }

    @Test
    fun `hosting on this device gives the app everything for a TV`() = runBlocking {
        val hosted = Sessions.host(scope, "Host", "host-key", port = 47652)
        try {
            for (url in hosted.tvUrls()) assertTrue(url.endsWith(":${hosted.port}/tv?code=${hosted.roomCode}"), url)
            assertEquals(Net.localAddresses().size, hosted.tvUrls().size)
            hosted.session.setTvView(true)
            room(hosted.session, "TV view on") { it.tvView == true }
            val frame = (withTimeout(5_000) { hosted.session.tvMessages().first() } as TvMessage.Frame).frame
            assertEquals(Net.localAddresses().map { "${it.address}:${hosted.port}" }, frame.joinAddresses)
        } finally {
            hosted.close()
        }
    }
}
