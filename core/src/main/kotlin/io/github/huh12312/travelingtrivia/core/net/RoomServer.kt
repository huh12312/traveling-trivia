package io.github.huh12312.travelingtrivia.core.net

import io.github.huh12312.travelingtrivia.core.engine.RoomEngine
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.share.ThemeReply
import io.github.huh12312.travelingtrivia.core.tv.TvAudience
import io.github.huh12312.travelingtrivia.core.tv.TvAudio
import io.github.huh12312.travelingtrivia.core.tv.TvClosed
import io.github.huh12312.travelingtrivia.core.tv.TvFeed
import io.github.huh12312.travelingtrivia.core.tv.TvMessage
import io.ktor.http.HttpHeaders
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

/**
 * The game server: a WebSocket endpoint at `/ws` (see [Protocol]) and a plain `GET /health`. For TVs there is a web
 * page at `/tv` and the endpoint it listens to, `/tv/ws`; see [TvPage]. For people without the app there is one to play on at
 * `/play`, with its endpoint `/play/ws`; see [PlayPage].
 * Players on any other transport come in through [attach], and can share a room with the WebSocket ones.
 * It runs unchanged inside the Android app (the host's phone) and headless on a PC or in Docker.
 *
 * Rooms are held in memory by four-letter code. Whoever sends "create room" is that room's host;
 * a room disappears when its host leaves, stays away longer than [hostGraceMs], or the room sits
 * untouched for [IDLE_LIMIT_MS]; on a shared server, unused rooms go sooner (see [whyClose]).
 *
 * Anyone may connect, so what strangers can do is limited: [Admission] for opening rooms and guessing codes,
 * [WaitingRoom] for connections that say nothing, [WebGuard] for web pages from elsewhere.
 *
 * @param requestedPort port to listen on; if taken, the next [PORT_ATTEMPTS] - 1 ports are tried. 0 = any free port
 * @param maxRooms 1 for a phone hosting its own game; more for a shared server
 * @param clients how to tell clients apart for limits per client
 * @param publicHosts names, lower case and without a port, under which the web pages may be opened besides IP addresses,
 * `*.ts.net` and local names
 * @param clock monotonic milliseconds; tests move it on
 * @param log receives one-line operational messages (room opened/closed, listening port)
 */
class RoomServer(
    private val requestedPort: Int = Net.DEFAULT_PORT,
    private val maxRooms: Int = DEFAULT_MAX_ROOMS,
    private val bindHost: String = "0.0.0.0",
    private val hostGraceMs: Long = RoomEngine.HOST_GRACE_MS,
    private val clients: ClientAddresses = ClientAddresses.UNKNOWN,
    publicHosts: Set<String> = emptySet(),
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val log: (String) -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val rooms = ConcurrentHashMap<String, RoomEngine>()
    private val connections = AtomicInteger(0)
    private val admission = Admission(maxRooms, clock)
    private val waiting = WaitingRoom(maxWaiting(maxRooms), MAX_WAITING_PER_ADDRESS)
    private val guard = WebGuard(publicHosts, behindProxy = clients == ClientAddresses.FORWARDED, log)
    private val missingForwardReported = AtomicBoolean(false)

    /** TVs, counted apart so that they can never keep a player out. */
    private val tvConnections = AtomicInteger(0)

    /** By room code, for as long as the room is open. */
    private val audiences = ConcurrentHashMap<String, TvAudience>()

    /** Why recent rooms closed, for players who were offline at the time and come back to ask. Oldest first. */
    private val endedRooms = LinkedHashMap<String, EndedRoom>()

    private class EndedRoom(val message: String?, val unaware: MutableSet<String>)
    private val stopped = AtomicBoolean(false)
    private var server: EmbeddedServer<*, *>? = null

    internal val connectionCount: Int get() = connections.get()

    /** How long a new connection may take to say what it wants. Tests shorten it. */
    @Volatile
    internal var helloTimeoutMs = HELLO_TIMEOUT_MS

    /** How long one message may take to hand over before the player counts as gone. Tests shorten it. */
    @Volatile
    internal var sendTimeoutMs = SEND_TIMEOUT_MS

    /** How often a TV is sent a frame even if nothing happens, which is how it knows that we are still here. */
    @Volatile
    internal var tvHeartbeatMs = TvFeed.HEARTBEAT_MS

    /** How often a browser is told that we are still here. */
    @Volatile
    internal var webBeatMs = WEB_BEAT_MS

    /** The port actually bound. 0 until [start] has returned. */
    @Volatile
    var port: Int = 0
        private set

    /** Codes of the rooms that are open right now. */
    // Not toSet(): it reads the size first and then takes "the one element", which a room closing in between takes away.
    val roomCodes: Set<String> get() = rooms.keys.toCollection(HashSet())

    /**
     * Binds and starts serving. Blocks briefly; call it off the main thread.
     * @return the port actually bound
     * @throws IOException when none of the candidate ports could be bound
     */
    @Synchronized
    fun start(): Int {
        check(!stopped.get()) { "This server has been stopped" }
        if (server != null) return port

        val candidates = if (requestedPort == 0) listOf(0) else (requestedPort until requestedPort + PORT_ATTEMPTS).filter { it <= 65535 }
        var failure: Exception? = null
        for (candidate in candidates) {
            if (candidate != 0 && !isFree(candidate)) continue
            val attempt = embeddedServer(CIO, port = candidate, host = bindHost) { module() }
            try {
                attempt.start(wait = false)
                port = runBlocking { attempt.engine.resolvedConnectors().first().port }
                server = attempt
                break
            } catch (e: Exception) {
                failure = e
                quietly { attempt.stop(0, 0) }
            }
        }
        if (server == null) {
            throw IOException("No free port between ${candidates.first()} and ${candidates.last()}", failure)
        }

        scope.launch {
            while (isActive) {
                delay(JANITOR_PERIOD_MS)
                closeUnused()
            }
        }
        log("Listening on $bindHost:$port")
        return port
    }

    /** Runs every [JANITOR_PERIOD_MS]. */
    internal fun closeUnused() {
        val crowded = rooms.size * 2 >= maxRooms
        for (room in rooms.values) whyClose(room, crowded)?.let(room::close)
        admission.forgetIdleSources()
    }

    /**
     * On a phone, only a room that nobody has touched for [IDLE_LIMIT_MS]. A shared server also has to get rid of rooms
     * that are not used, and sooner when [crowded] (half full), as others need the space:
     * - A room nobody but the host was ever in goes by its age, since a lone host could keep it busy for ever.
     *   There is time for friends to get there, and longer if the host has started playing.
     * - Any other goes by how long nobody has done anything in it.
     */
    private fun whyClose(room: RoomEngine, crowded: Boolean): String? {
        val minute = 60_000L
        return when {
            maxRooms == 1 -> IDLE.takeIf { room.idleMs() > IDLE_LIMIT_MS }
            !room.hadCompany -> LONELY.takeIf { room.ageMs() > (if (crowded) 10 else 60) * minute * (if (room.wasPlayed) 3 else 1) }
            !room.wasPlayed -> IDLE.takeIf { room.idleMs() > (if (crowded) 30 else 120) * minute }
            else -> IDLE.takeIf { room.idleMs() > if (crowded) 60 * minute else IDLE_LIMIT_MS }
        }
    }

    /**
     * Closes every room (players see [message]) and stops listening. Idempotent, and safe to call
     * without [start]. Blocks for up to about a second while the goodbyes are flushed, or up to
     * [LINGER_MS] longer when a guest had just lost their connection and still has to come back to be told.
     */
    fun stop(message: String? = RoomEngine.HOST_LEFT) {
        if (!stopped.compareAndSet(false, true)) return
        // The host's own goodbye may already have closed the room, so go by the connections, not the rooms.
        val hadCompany = connections.get() + tvConnections.get() > 0
        // A copy that does not trust the size it read: rooms can close by themselves while this runs.
        for (room in ArrayList(rooms.values)) room.close(message)
        val running = synchronized(this) { server.also { server = null } }
        if (running != null) {
            quietly {
                if (hadCompany) Thread.sleep(FLUSH_MS)
                waitUntil(MAX_FLUSH_MS) { connections.get() + tvConnections.get() == 0 }
                if (anyoneUnaware()) {
                    waitUntil(LINGER_MS) { !anyoneUnaware() }
                    Thread.sleep(FLUSH_MS)
                }
            }
            quietly { running.stop(STOP_GRACE_MS, STOP_TIMEOUT_MS) }
            log("Stopped")
        }
        scope.cancel()
    }

    /**
     * Serves a player who is connected by [link] exactly like one on a WebSocket: the same handshake, checks,
     * limits and goodbyes. Returns at once. From here on the link belongs to the server, which closes it when the
     * player leaves, is refused or has been told that the room closed. Keep attaching links until [stop] has
     * returned, so that a guest coming back at the last moment can hear how the game ended; after that
     * they are just closed.
     *
     * @throws IllegalStateException if the server has not been started
     */
    @OptIn(DelicateCoroutinesApi::class, ExperimentalCoroutinesApi::class)
    fun attach(link: MessageLink) {
        check(port != 0 || stopped.get()) { "Start the server before attaching links" }
        // ATOMIC: even if the server has stopped by now, this runs far enough to close the link.
        scope.launch(start = CoroutineStart.ATOMIC) {
            try {
                accept(link)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("A connection failed: $e")
            }
        }
    }

    private fun anyoneUnaware(): Boolean = synchronized(endedRooms) { endedRooms.values.any { it.unaware.isNotEmpty() } }

    private inline fun waitUntil(timeoutMs: Long, done: () -> Boolean) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        while (!done() && System.nanoTime() < deadline) Thread.sleep(POLL_MS)
    }

    /** For shutdown steps where a failure leaves nothing better to do than carry on. */
    private inline fun quietly(block: () -> Unit) {
        try {
            block()
        } catch (_: Exception) {
        }
    }

    private fun isFree(candidate: Int): Boolean = try {
        ServerSocket(candidate, 1, InetAddress.getByName(bindHost)).use { true }
    } catch (_: IOException) {
        false
    }

    private fun Application.module() {
        install(WebSockets) {
            pingPeriodMillis = PING_PERIOD_MS
            timeoutMillis = PING_TIMEOUT_MS
            maxFrameSize = MessageLinks.MAX_MESSAGE_BYTES.toLong()
        }
        routing {
            get("/health") { call.respondText("ok") }
            route(Net.WS_PATH) {
                with(guard) { appsOnly() }
                webSocket { accept(WebSocketLink(this), clientOf(call)) }
            }
            route(Net.PLAY_PATH) {
                with(guard) { samePageOnly() }
                with(PlayPage) { serve() }
                route(Net.PLAY_WS_PATH.removePrefix(Net.PLAY_PATH)) {
                    with(guard) { ownPageOnly() }
                    webSocket { accept(WebSocketLink(this), clientOf(call), web = true) }
                }
            }
            route(Net.TV_PATH) {
                with(guard) { samePageOnly() }
                with(TvPage) { serve() }
                webSocket(Net.TV_WS_PATH.removePrefix(Net.TV_PATH)) {
                    acceptTv(WebSocketLink(this), call.request.queryParameters["code"].orEmpty(), clientOf(call))
                }
            }
        }
    }

    /** Who is calling, for the limits per client. Null if there is no telling. */
    private fun clientOf(call: ApplicationCall): String? = when (clients) {
        ClientAddresses.UNKNOWN -> null
        // On a phone, loopback is the host's own app or something that forwards connections for others.
        ClientAddresses.PEER -> Admission.clientName(call.request.local.remoteAddress)?.takeUnless { Net.isLoopback(call.request.local.remoteAddress) }
        ClientAddresses.FORWARDED -> {
            // A client can put anything it likes in front, but the proxy's own entry comes last.
            val name = call.request.headers.getAll(HttpHeaders.XForwardedFor)?.lastOrNull()?.substringAfterLast(',')?.let(Admission::clientName)
            if (name == null && missingForwardReported.compareAndSet(false, true)) {
                log("A connection came without a usable X-Forwarded-For. The limits per client do not apply to such connections.")
            }
            name
        }
    }

    private suspend fun acceptTv(link: MessageLink, code: String, client: String?) {
        try {
            if (tvConnections.incrementAndGet() <= maxTvConnections(maxRooms)) showTv(link, code.trim().uppercase(), client)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The TV is gone.
        } finally {
            withContext(NonCancellable) { hangUp(link) }
            tvConnections.decrementAndGet()
        }
    }

    /** One TV, from beginning to end. All it can say is whether its sound is on; anything else it sends is thrown away. */
    private suspend fun showTv(link: MessageLink, code: String, client: String?): Unit = coroutineScope {
        suspend fun send(message: TvMessage): Boolean = withTimeoutOrNull(sendTimeoutMs) { link.send(message.toJson()) } != null

        // If it is not our turn, just hang up: the page tries again by itself.
        val turn = admission.tryCode(client) ?: return@coroutineScope
        delay(turn.waitMs)
        val room = rooms[code]
        if (room != null) turn.giveBack()
        if (room == null) {
            val ended = synchronized(endedRooms) { endedRooms[code] }
            send(if (ended == null) TvMessage.Closed(TvClosed.UNKNOWN_ROOM) else TvMessage.Closed(TvClosed.ENDED, ended.message))
            return@coroutineScope
        }

        val feed = TvFeed(tvHeartbeatMs) { room.tvFrame()?.let(TvMessage::Frame) }
        val goodbye = AtomicReference<TvMessage.Closed?>(null)
        val spectator = object : RoomEngine.Spectator {
            override fun changed() = feed.changed()

            override fun closed(reason: TvClosed, message: String?) {
                goodbye.set(TvMessage.Closed(reason, message))
                feed.end()
            }
        }
        val refusal = room.watch(spectator)
        if (refusal != null) {
            send(TvMessage.Closed(refusal, room.closedMessage))
            return@coroutineScope
        }
        val audience = tvAudience(code)
        audience.add(feed)
        val reader = launch {
            try {
                while (true) {
                    val text = link.receive() ?: break
                    TvMessage.soundReport(text)?.let { audience.sound(feed, it) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Broken: the same as closed.
            }
            feed.end()
        }
        try {
            if (feed.run(::send)) goodbye.get()?.let { send(it) }
        } finally {
            audience.remove(feed)
            room.unwatch(spectator)
            reader.cancel()
        }
    }

    private fun tvAudience(code: String): TvAudience = audiences[code] ?: TvAudience()

    /** For clips to the TVs that watch room [code] through this server. */
    internal fun tvAudio(code: String): TvAudio = tvAudience(code)

    /** A new connection of any kind. Returns when it is over, with [link] closed. [web]: it comes from the page at [Net.PLAY_PATH]. */
    private suspend fun accept(link: MessageLink, client: String? = null, web: Boolean = false) {
        try {
            // Beyond the cap, hang up at once: a phone should not hold connections open for a flood.
            if (connections.incrementAndGet() <= maxConnections(maxRooms)) serve(link, client, web)
        } finally {
            withContext(NonCancellable) { hangUp(link) }
            connections.decrementAndGet()
        }
    }

    private suspend fun hangUp(link: MessageLink) {
        try {
            withTimeoutOrNull(CLOSE_TIMEOUT_MS) { link.close() }
        } catch (_: Exception) {
            // It was broken already.
        }
    }

    /** The next message, or null once the client is gone or has sent more than it may. */
    private suspend fun receive(link: MessageLink, web: Boolean): String? =
        link.receive()?.takeUnless { if (web) it.length > MAX_WEB_MESSAGE else MessageLinks.isOversized(it) }

    /** The first message, or null if none came in time or the wait had to be cut short to make room for others. */
    private suspend fun receiveHello(link: MessageLink, client: String?, web: Boolean): String? {
        if (maxRooms == 1) return withTimeoutOrNull(helloTimeoutMs) { receive(link, web) }
        val visitor = waiting.enter(client)
        return try {
            coroutineScope {
                val hello = async { withTimeoutOrNull(helloTimeoutMs) { receive(link, web) } }
                select {
                    hello.onAwait { it }
                    visitor.evicted.onAwait { null }
                }.also { hello.cancel() }
            }
        } finally {
            waiting.leave(visitor)
        }
    }

    /** One connection, from its first message to its last. */
    private suspend fun serve(link: MessageLink, client: String?, web: Boolean): Unit = coroutineScope {
        val outbox = Channel<ServerMessage>(Channel.UNLIMITED)
        val sink = object : RoomEngine.Sink {
            override fun snapshot(room: RoomSnapshot) {
                outbox.trySend(ServerMessage.Snapshot(room))
            }

            override fun theme(id: String, reply: ThemeReply) {
                outbox.trySend(
                    when (reply) {
                        is ThemeReply.Content -> ServerMessage.Theme(id, pack = reply.pack)
                        is ThemeReply.Refused -> ServerMessage.Theme(id, refusal = reply.reason)
                    },
                )
            }

            override fun closed(message: String?) {
                outbox.trySend(ServerMessage.Closed(message))
                outbox.close()
            }
        }
        // Everything the client is told goes through this one writer, so messages never interleave.
        val writer = launch {
            try {
                for (message in outbox) {
                    withTimeoutOrNull(sendTimeoutMs) { link.send(Protocol.encode(message)) } ?: return@launch
                }
                hangUp(link)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The client is gone; that ends the connection below.
            }
        }

        val beat = if (web) launch {
            while (true) {
                delay(webBeatMs)
                if (outbox.trySend(ServerMessage.Beat).isFailure) break
            }
        } else null

        var room: RoomEngine? = null
        var playerId = ""
        try {
            val hello = receiveHello(link, client, web)
            val entered = if (hello == null) null else enter(hello, client, web, sink) { message ->
                outbox.trySend(ServerMessage.Closed(message, unknownRoom = true))
                outbox.close()
            }
            if (entered == null) {
                // enter() has already queued the reason; a silent or vanished client just gets hung up on.
                if (hello == null) outbox.close()
                writer.join()
                return@coroutineScope
            }
            room = entered.first
            playerId = entered.second

            val reader = launch {
                try {
                    while (true) {
                        val message = Protocol.decodeClient(receive(link, web) ?: break)
                        if (!web || isForGuests(message)) handle(message, entered.first, entered.second)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // The connection broke; to the game that is the same as the player dropping out.
                }
            }
            // Once the writer has said goodbye (room closed, player left or replaced) there is nothing
            // more to read; returning lets the link be closed instead of waiting on the client.
            select<Unit> {
                reader.onJoin {}
                writer.onJoin {}
            }
            reader.cancel()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The connection broke before the player was in.
        } finally {
            room?.disconnect(playerId, sink)
            beat?.cancel()
            outbox.close()
            writer.cancel()
        }
    }

    /** All that a browser may do. Nothing else on its page needs, so nothing else gets through, whoever it turns out to be. */
    private fun isForGuests(message: ClientMessage?): Boolean = message is ClientMessage.SubmitAnswer || message == ClientMessage.Leave

    private fun handle(message: ClientMessage?, room: RoomEngine, playerId: String) {
        when (message) {
            is ClientMessage.PlanGame -> room.planGame(playerId, message.planned)
            is ClientMessage.StartGame -> room.startGame(playerId, message.config, message.questions)
            is ClientMessage.SubmitAnswer -> room.submitAnswer(playerId, message.answer, message.questionIndex)
            ClientMessage.Next -> room.next(playerId)
            ClientMessage.BackToLobby -> room.backToLobby(playerId)
            is ClientMessage.RemovePlayer -> room.removePlayer(playerId, message.playerId)
            is ClientMessage.ShareTheme -> room.shareTheme(playerId, message.id, message.name, message.questionCount, message.added, message.pack)
            is ClientMessage.KeepShared -> room.keepShared(playerId, message.ids)
            is ClientMessage.RequestTheme -> room.requestTheme(playerId, message.id)
            is ClientMessage.SetTvView -> room.setTvView(playerId, message.on)
            is ClientMessage.SetWebPlay -> room.setWebPlay(playerId, message.on)
            is ClientMessage.SetLeadIn -> room.setLeadIn(playerId, message.questionIndex, message.ms)
            ClientMessage.Leave -> room.leave(playerId)
            // One room per connection, and only with the first message.
            is ClientMessage.CreateRoom, is ClientMessage.JoinRoom, null -> Unit
        }
    }

    /** Handles the first message. Returns the room and player id, or null after telling the player why not. */
    private suspend fun enter(text: String, client: String?, web: Boolean, sink: RoomEngine.Sink, unknownRoom: (String) -> Unit): Pair<RoomEngine, String>? {
        val version = runCatching {
            Protocol.json.parseToJsonElement(text).jsonObject["protocol"]?.jsonPrimitive?.intOrNull
        }.getOrNull()
        if (version == null) {
            sink.closed("This doesn't look like a Traveling Trivia app")
            return null
        }
        if (version != Protocol.VERSION) {
            sink.closed(if (web) Protocol.RELOAD_PAGE else if (version < Protocol.VERSION) Protocol.UPDATE_APP else Protocol.UPDATE_HOST)
            return null
        }

        val room: RoomEngine
        val playerId: String
        val name: String
        when (val message = Protocol.decodeClient(text).takeIf { !web || it is ClientMessage.JoinRoom }) {
            is ClientMessage.CreateRoom -> {
                playerId = message.playerId
                name = message.name
                val turn = if (rooms.size < maxRooms) admission.openRoom(client) else Admission.Turn(0) {}
                if (turn == null) {
                    sink.closed(TOO_MANY_NEW_ROOMS)
                    return null
                }
                room = openRoom(turn) ?: run {
                    turn.giveBack()
                    sink.closed(
                        if (maxRooms == 1) "This device is already hosting a game. Join it with its room code."
                        else "This server is full right now. Try again later.",
                    )
                    return null
                }
            }
            is ClientMessage.JoinRoom -> {
                playerId = message.playerId
                name = message.name
                val code = message.roomCode.trim().uppercase()
                room = findRoom(code, playerId, client, busy = {
                    sink.closed(BUSY)
                    return null
                }) ?: run {
                    if (sayHowItEnded(code, playerId, sink)) return null
                    unknownRoom("No game found with the code ${code.take(8).ifEmpty { "you entered" }}. Check it and try again.")
                    return null
                }
            }
            else -> {
                sink.closed("Could not join this game")
                return null
            }
        }

        val seat = if (playerId.isBlank() || playerId.length > MAX_PLAYER_ID) "" else publicId(room.roomCode, playerId)
        return when (val result = room.join(seat, name, sink, web)) {
            is RoomEngine.JoinResult.Joined -> room to seat
            is RoomEngine.JoinResult.Rejected -> {
                if (room.playerCount == 0) room.close(null) // a room nobody managed to enter
                sink.closed(result.message)
                null
            }
        }
    }

    /** The room with this [code], once whoever asks has had their turn. Calls [busy], which must not return, if that would take too long. */
    private suspend inline fun findRoom(code: String, playerId: String, client: String?, busy: () -> Nothing): RoomEngine? {
        val seat = publicId(code, playerId)
        rooms[code]?.let { if (it.knows(seat)) return it }
        if (synchronized(endedRooms) { endedRooms[code]?.unaware?.contains(seat) } == true) return null
        val turn = admission.tryCode(client) ?: busy()
        delay(turn.waitMs)
        return rooms[code]?.also { turn.giveBack() }
    }

    /** Passes on the goodbye of a room that has closed. False if there was no such room lately. */
    private fun sayHowItEnded(code: String, playerId: String, sink: RoomEngine.Sink): Boolean {
        val ended = synchronized(endedRooms) { endedRooms[code]?.also { it.unaware -= publicId(code, playerId) } } ?: return false
        sink.closed(ended.message ?: RoomEngine.ENDED)
        return true
    }

    /**
     * What the engine, and so every snapshot, knows a player by. The id a device sends is what lets it back
     * into its seat (the host's included), so it must never be shown to the other players; a one-way hash can be.
     */
    private fun publicId(roomCode: String, playerId: String): String =
        MessageDigest.getInstance("SHA-256").digest("$roomCode:$playerId".toByteArray()).copyOf(12).toHexString()

    /** One at a time, so that two requests at once cannot both take the last room. */
    private fun openRoom(turn: Admission.Turn): RoomEngine? = synchronized(rooms) {
        repeat(CODE_ATTEMPTS) {
            if (stopped.get() || rooms.size >= maxRooms) return null
            val code = newRoomCode()
            val room = RoomEngine(
                scope = scope,
                roomCode = code,
                clock = clock,
                hostGraceMs = hostGraceMs,
                onClosed = { closedRoom ->
                    turn.giveBack()
                    // Nobody will ask after a room that only its host knew, and there may be a great many of those.
                    if (closedRoom.hadCompany) synchronized(endedRooms) {
                        endedRooms[code] = EndedRoom(closedRoom.closedMessage, closedRoom.unaware.toMutableSet())
                        if (endedRooms.size > MAX_ENDED_ROOMS) endedRooms.remove(endedRooms.keys.first())
                    }
                    rooms.remove(code, closedRoom)
                    audiences.remove(code)
                    log("Room $code closed")
                },
            )
            if (rooms.putIfAbsent(code, room) == null) {
                audiences[code] = TvAudience()
                synchronized(endedRooms) { endedRooms.remove(code) }
                log("Room $code opened")
                return room
            }
        }
        null
    }

    companion object {
        const val DEFAULT_MAX_ROOMS = 100
        const val PORT_ATTEMPTS = 10
        const val IDLE_LIMIT_MS = 3 * 60 * 60 * 1000L

        /** No vowels (so no accidental words) and no letters that are easy to confuse when read aloud or typed. */
        const val ROOM_CODE_ALPHABET = "BCDFGHJKMNPQRSTVWXYZ"
        const val ROOM_CODE_LENGTH = 4

        internal const val IDLE = "This room was closed after sitting idle"
        internal const val LONELY = "This room was closed because nobody joined it. Host again when your friends are ready."
        internal const val TOO_MANY_NEW_ROOMS = "Too many rooms are being opened on this server right now. Try again in a minute."
        internal const val BUSY = "This game can't let anyone new in just now. Wait a few seconds and try again."

        private const val MAX_PLAYER_ID = 64

        /** Several times what the page has to say at most. */
        internal const val MAX_WEB_MESSAGE = 4096
        private const val WEB_BEAT_MS = 5_000L
        private const val CODE_ATTEMPTS = 50
        private const val HELLO_TIMEOUT_MS = 10_000L
        private const val PING_PERIOD_MS = 5_000L
        private const val PING_TIMEOUT_MS = 10_000L

        /** Longer than the pings take to give up on a WebSocket, so this only ever ends other links. */
        private const val SEND_TIMEOUT_MS = 20_000L
        private const val CLOSE_TIMEOUT_MS = 2_000L
        private const val JANITOR_PERIOD_MS = 60_000L
        private const val FLUSH_MS = 250L
        private const val MAX_FLUSH_MS = 750L

        /** Longer than the longest pause between an app's attempts to reconnect. */
        private const val LINGER_MS = 4_000L
        private const val POLL_MS = 20L
        private const val MAX_ENDED_ROOMS = 200
        private const val MAX_WAITING_PER_ADDRESS = 20
        private const val STOP_GRACE_MS = 100L
        private const val STOP_TIMEOUT_MS = 500L

        /** Full rooms, twice over for reconnects that overlap the old connection, plus some for mistyped codes. */
        internal fun maxConnections(maxRooms: Int): Int = maxRooms * 16 + 32

        /** Connections that have not said anything yet. An app says hello as soon as it is connected. */
        internal fun maxWaiting(maxRooms: Int): Int = (maxRooms * 8).coerceAtMost(64)

        internal fun maxTvConnections(maxRooms: Int): Int = maxRooms * RoomEngine.MAX_SPECTATORS + 16

        /** Reads a list of names separated by commas or spaces; whole addresses will do too. */
        fun publicHosts(text: String): Set<String> = text.split(',', ' ').filter { it.isNotBlank() }.mapNotNull(WebGuard::publicHost).toSet()

        fun newRoomCode(random: Random = Random.Default): String =
            String(CharArray(ROOM_CODE_LENGTH) { ROOM_CODE_ALPHABET[random.nextInt(ROOM_CODE_ALPHABET.length)] })
    }
}
