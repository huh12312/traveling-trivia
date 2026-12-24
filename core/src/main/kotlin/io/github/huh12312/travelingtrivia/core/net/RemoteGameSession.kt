package io.github.huh12312.travelingtrivia.core.net

import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.session.GameSession
import io.github.huh12312.travelingtrivia.core.session.GameSummary
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.RoundState
import io.github.huh12312.travelingtrivia.core.session.SessionState
import io.github.huh12312.travelingtrivia.core.share.OutgoingTheme
import io.github.huh12312.travelingtrivia.core.share.ThemeRefusal
import io.github.huh12312.travelingtrivia.core.share.ThemeReply
import io.github.huh12312.travelingtrivia.core.tv.TvClosed
import io.github.huh12312.travelingtrivia.core.tv.TvFrames
import io.github.huh12312.travelingtrivia.core.tv.TvMessage
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A [GameSession] played over a connection to a [RoomServer], whether that server is on this device
 * (hosting), on a friend's phone, or on a PC. The connection is a WebSocket to an [Endpoint] or, with the other
 * constructor, any [MessageLink]; everything below is the same for both.
 *
 * - Starts in [SessionState.Connecting]. If the server cannot be reached, or refuses (wrong code,
 *   room full, version mismatch), the session ends in [SessionState.Closed] with a message for the
 *   player, within about [Timings.connectTimeoutMs].
 * - Given several routes to the same room, it tries them in order until the server answers on one. Any answer
 *   settles it, a refusal included. Reconnecting starts with the route that worked last and then tries the others.
 * - If the connection drops mid-session it reconnects by itself with the same player id, backing
 *   off between attempts, for [Timings.reconnectWindowMs]. Meanwhile the last snapshot stays up with
 *   this player marked `connected = false`. After that: `Closed("Lost connection to the game")`.
 * - Commands given while disconnected are dropped. An answer given just before the drop was noticed may have been
 *   lost with the connection, so it is sent again on coming back, if the same question is still open and unanswered.
 * - Cancelling [scope] releases everything, like [leave].
 *
 * What the server gets to see is an id for this room only, never the install's secret: see [PlayerIds].
 *
 * @param roomCode the room to join, or null to create a new room and become its host
 */
class RemoteGameSession private constructor(
    private val scope: CoroutineScope,
    private val routes: List<Route>,
    /** What to tell the player if no route works the first time. */
    private val unreachable: String,
    roomCode: String?,
    private val playerName: String,
    installSecret: String,
    seatKey: String?,
    private val timings: Timings,
    private val protocolVersion: Int,
    /** Where friends can join, for a TV to show. */
    private val joinAddresses: () -> List<String>,
) : GameSession {

    /**
     * Plays over a WebSocket.
     *
     * @param endpoint where the server is; null (an address that could not be parsed) closes immediately with a message
     * @param installSecret known to nobody but this install, and the same each time. It is not sent anywhere
     * @param seatKey the [RemoteGameSession.seatKey] of the session that created the room, to come back as its host
     * @param joinAddresses what [tvMessages] should tell people to type to join
     */
    constructor(
        scope: CoroutineScope,
        endpoint: Endpoint?,
        roomCode: String?,
        playerName: String,
        installSecret: String,
        timings: Timings = Timings(),
        protocolVersion: Int = Protocol.VERSION,
        seatKey: String? = null,
        joinAddresses: () -> List<String> = { listOfNotNull(endpoint?.let(Net::typedAddress)) },
    ) : this(
        scope,
        listOfNotNull(endpoint).map { Route(WebSocketTransport(it, SharedHttp(timings)), timings.connectTimeoutMs) },
        endpoint?.let { "Couldn't reach a game at ${it.host}. Check the address and that you're on the same network." } ?: BAD_ADDRESS,
        roomCode, playerName, installSecret, seatKey, timings, protocolVersion, joinAddresses,
    )

    /**
     * Plays over links from [connect].
     *
     * @param connect opens a new link to the server. Called for the first connection and again for every attempt to
     * reconnect, never twice at once. It may throw to say that it failed, and is cancelled after
     * [Timings.connectTimeoutMs]; in both cases it must clean up after itself. A link it returns is closed by this session.
     */
    constructor(
        scope: CoroutineScope,
        connect: suspend () -> MessageLink,
        roomCode: String?,
        playerName: String,
        installSecret: String,
        timings: Timings = Timings(),
        protocolVersion: Int = Protocol.VERSION,
    ) : this(
        scope, listOf(Route(LinkTransport(connect), timings.connectTimeoutMs)), LINK_UNREACHABLE,
        roomCode, playerName, installSecret, null, timings, protocolVersion, { emptyList() },
    )

    /**
     * Joins the room over the first of [routes] that works. Addresses that cannot be parsed are skipped.
     *
     * @param timings `connectTimeoutMs` is for each [JoinRoute.Address]; a [JoinRoute.Link] brings its own
     */
    constructor(
        scope: CoroutineScope,
        routes: List<JoinRoute>,
        roomCode: String,
        playerName: String,
        installSecret: String,
        timings: Timings = JoinRoute.timings(routes),
    ) : this(scope, transports(routes, timings), unreachable(routes), roomCode, playerName, installSecret, null, timings, Protocol.VERSION, { emptyList() })

    data class Timings(
        /** Longest wait for the connection to open, and then for the server's first reply. */
        val connectTimeoutMs: Long = 6_000,
        /** How long to keep trying after a drop before giving up. */
        val reconnectWindowMs: Long = 20_000,
        val firstBackoffMs: Long = 400,
        val maxBackoffMs: Long = 3_000,
        /** WebSocket only. */
        val pingMs: Long = 5_000,
    )

    private val _state = MutableStateFlow<SessionState>(SessionState.Connecting)
    override val state: StateFlow<SessionState> = _state.asStateFlow()

    private val _tryingAnotherRoute = MutableStateFlow(false)

    /** True once the first route has failed and another is being tried, until the session gets in or gives up. */
    val tryingAnotherRoute: StateFlow<Boolean> = _tryingAnotherRoute.asStateFlow()

    @Volatile
    private var roomCode: String? = roomCode?.trim()?.uppercase()

    /**
     * What gets this player back into their seat, and the only thing about this install that the server is told. For a
     * room this session created it is random, so to come back to that one in a new session it has to be remembered.
     */
    val seatKey: String = seatKey ?: this.roomCode?.let { PlayerIds.forRoom(installSecret, it) } ?: PlayerIds.forNewRoom()

    /** Commands waiting for the writer of the current connection. Emptied whenever a new connection opens. */
    private val outbox = Channel<ClientMessage>(Channel.UNLIMITED)
    private val left = AtomicBoolean(false)

    @Volatile
    private var connected = false

    /** The latest settings from [planGame], sent again on every new connection in case they were lost with the old one. */
    @Volatile
    private var plan: GameSummary? = null

    /** Guards the three below, which are used from the caller's thread and from [job]. */
    private val shareLock = Any()

    /** The latest from [shareThemes]; null until the first call. */
    private var shares: List<OutgoingTheme>? = null

    /** The themes the server holds, or will once it has read what is in [outbox], by id. */
    private val uploaded = HashMap<String, String>()

    /** True while [uploaded] can be trusted: from the first snapshot of a connection until it ends. */
    private var sharingOpen = false

    /** Requests for a theme that the server has not answered yet, by theme id. */
    private val themeRequests = ConcurrentHashMap<String, CompletableDeferred<ThemeReply>>()

    /** An answer given while connected that no snapshot has shown as [RoundState.yourAnswer] yet, and its question. */
    private class Unconfirmed(val message: ClientMessage.SubmitAnswer, val round: RoundState)

    @Volatile
    private var unconfirmed: Unconfirmed? = null

    /** The latest from [setTvView]; null until the first call. */
    @Volatile
    private var tvView: Boolean? = null

    /** The same from [setWebPlay]. */
    @Volatile
    private var webPlay: Boolean? = null
    private val tvFrames = TvFrames()

    /** Counts what [tvFrames] has recorded; [TV_OVER] once the session has closed. */
    private val tvChanges = MutableStateFlow(0L)

    /** The last snapshot received and when. Only touched by [job]. */
    private var lastRoom: RoomSnapshot? = null
    private var lastRoomAt = 0L

    private val job: Job = scope.launch(Dispatchers.IO) { run() }

    init {
        // Also runs when the scope was cancelled before the coroutine ever started.
        job.invokeOnCompletion {
            finish(null)
            routes.forEach { it.transport.close() }
        }
    }

    override fun planGame(planned: GameSummary) {
        plan = planned
        send(ClientMessage.PlanGame(planned))
    }

    override fun shareThemes(themes: List<OutgoingTheme>) = synchronized(shareLock) {
        shares = themes
        if (sharingOpen) uploadShares()
    }

    /** Starts from what the server says it holds, so a reconnecting host uploads only what got lost. */
    private fun openSharing(room: RoomSnapshot): Unit = synchronized(shareLock) {
        val held = room.sharedThemes
        if (!room.isHost || held == null) return
        uploaded.clear()
        held.associateTo(uploaded) { it.id to it.fingerprint }
        sharingOpen = true
        uploadShares()
    }

    /** With [shareLock] held. */
    private fun uploadShares() {
        val wanted = shares ?: return
        val ids = wanted.map { it.summary.id }
        if (uploaded.keys.retainAll(ids.toSet())) send(ClientMessage.KeepShared(ids))
        for (theme in wanted) {
            val summary = theme.summary
            if (uploaded.put(summary.id, summary.fingerprint) == summary.fingerprint) continue
            send(ClientMessage.ShareTheme(summary.id, summary.name, summary.questionCount, summary.added, theme.pack))
        }
    }

    override suspend fun requestTheme(id: String): ThemeReply {
        val lost = ThemeReply.Refused(ThemeRefusal.NO_ANSWER)
        if (!connected) return lost
        val mine = CompletableDeferred<ThemeReply>()
        val waiting = themeRequests.putIfAbsent(id, mine) ?: mine
        if (waiting === mine) send(ClientMessage.RequestTheme(id))
        // The connection may have ended between the check and the request.
        if (!connected) waiting.complete(lost)
        try {
            return withTimeoutOrNull(THEME_TIMEOUT_MS) { waiting.await() } ?: lost
        } finally {
            themeRequests.remove(id, waiting)
        }
    }

    override fun startGame(config: GameConfig, questions: List<GameQuestion>) = send(ClientMessage.StartGame(config, questions))

    override fun submitAnswer(answer: String) {
        val room = (_state.value as? SessionState.Active)?.room ?: return
        val round = room.round ?: return
        val message = ClientMessage.SubmitAnswer(answer, round.index)
        // The first answer to a question is the one that counts, so it is also the one to keep.
        if (room.you?.connected == true && unconfirmed?.round?.isSameQuestion(round) != true) unconfirmed = Unconfirmed(message, round)
        send(message)
    }

    /** Forgets the answer in [unconfirmed] once [room] shows that it arrived or no longer matters; otherwise returns it. */
    private fun stillUnconfirmed(room: RoomSnapshot): ClientMessage.SubmitAnswer? {
        val waiting = unconfirmed ?: return null
        val round = room.round
        if (room.phase == RoomPhase.QUESTION && round != null && round.yourAnswer == null && round.isSameQuestion(waiting.round)) return waiting.message
        unconfirmed = null
        return null
    }

    /** The number alone would also match a question of the next game. */
    private fun RoundState.isSameQuestion(other: RoundState): Boolean =
        index == other.index && packId == other.packId && questionId == other.questionId && prompt == other.prompt

    override fun setLeadIn(questionIndex: Int, ms: Long) = send(ClientMessage.SetLeadIn(questionIndex, ms))

    override fun next() = send(ClientMessage.Next)

    override fun backToLobby() = send(ClientMessage.BackToLobby)

    override fun removePlayer(playerId: String) = send(ClientMessage.RemovePlayer(playerId))

    override fun setTvView(on: Boolean) {
        tvView = on
        send(ClientMessage.SetTvView(on))
    }

    override fun setWebPlay(on: Boolean) {
        webPlay = on
        send(ClientMessage.SetWebPlay(on))
    }

    override fun tvMessages(): Flow<TvMessage> = tvChanges.transformWhile { change ->
        if (change == TV_OVER) {
            emit(TvMessage.Closed(TvClosed.ENDED, (_state.value as? SessionState.Closed)?.message))
        } else {
            tvFrames.frame(joinAddresses())?.let { emit(TvMessage.Frame(it)) }
        }
        change != TV_OVER
    }

    override fun leave() {
        if (!left.compareAndSet(false, true)) return
        finish(null)
        if (connected) {
            // Let the writer say goodbye so the others see us go at once, then tear down regardless.
            outbox.trySend(ClientMessage.Leave)
            scope.launch {
                delay(LEAVE_FLUSH_MS)
                job.cancel()
            }
        } else {
            job.cancel()
        }
    }

    private fun send(message: ClientMessage) {
        if (_state.value is SessionState.Active) outbox.trySend(message)
    }

    private fun finish(message: String?) {
        // Before the state: whoever sees the session closed must not still see it trying another route.
        _tryingAnotherRoute.value = false
        _state.update { if (it is SessionState.Closed) it else SessionState.Closed(message) }
        tvChanges.value = TV_OVER
    }

    private sealed interface Outcome {
        /** The server said goodbye. */
        data class Ended(val message: String?) : Outcome

        /** The connection failed or broke. [joined] = we were in the room on this connection. */
        data class Dropped(val joined: Boolean) : Outcome
    }

    private suspend fun run() {
        // Loading the networking code can take seconds on a slow phone, which the short time per route has no room for.
        if (routes.size > 1) routes.forEach { route -> runCatching { route.transport.prepare() } }
        var order = routes
        var everJoined = false
        var lostAt = 0L
        var backoff = timings.firstBackoffMs
        while (true) {
            for ((index, route) in order.withIndex()) {
                if (everJoined && index > 0) {
                    val away = nowMs() - lostAt
                    if (away >= timings.reconnectWindowMs) break
                    // A search by radio would keep us from noticing that the usual route is back after a short dip.
                    if (route.transport is LinkTransport && away < LINK_PATIENCE_MS.coerceAtMost(timings.reconnectWindowMs / 2)) continue
                }
                if (!everJoined && index > 0) _tryingAnotherRoute.value = true
                val outcome = connectAndServe(route, rejoining = everJoined)
                if (left.get()) return
                when (outcome) {
                    is Outcome.Ended -> return finish(outcome.message)
                    is Outcome.Dropped -> if (outcome.joined) {
                        everJoined = true
                        lostAt = nowMs()
                        backoff = timings.firstBackoffMs
                        order = listOf(route) + (routes - route)
                        break
                    }
                }
            }
            if (!everJoined) return finish(unreachable)
            showDisconnected()
            val remaining = timings.reconnectWindowMs - (nowMs() - lostAt)
            if (remaining <= 0) return finish(LOST_CONNECTION)
            delay(backoff.coerceAtMost(remaining))
            backoff = (backoff * 2).coerceAtMost(timings.maxBackoffMs)
        }
    }

    private suspend fun connectAndServe(route: Route, rejoining: Boolean): Outcome {
        var joined = false
        try {
            var opened: MessageLink? = null
            try {
                // Assigned inside, so that a link which opens just as the time runs out still gets closed.
                withTimeoutOrNull(route.timeoutMs) { opened = route.transport.open() }
                val link = opened ?: return Outcome.Dropped(false)
                while (outbox.tryReceive().isSuccess) {
                    // Commands queued while offline belonged to a moment that has passed.
                }
                val code = roomCode
                val hello = if (code == null) {
                    ClientMessage.CreateRoom(protocolVersion, seatKey, playerName)
                } else {
                    ClientMessage.JoinRoom(protocolVersion, code, seatKey, playerName)
                }
                withTimeoutOrNull(route.timeoutMs) { link.send(Protocol.encode(hello)) } ?: return Outcome.Dropped(false)

                return coroutineScope {
                    val writer = launch {
                        for (message in outbox) {
                            link.send(Protocol.encode(message))
                            if (message == ClientMessage.Leave) {
                                link.close()
                                break
                            }
                        }
                    }
                    try {
                        var message = withTimeoutOrNull(route.timeoutMs) { receive(link) }
                        while (message != null) {
                            when (message) {
                                is ServerMessage.Snapshot -> {
                                    val room = message.room
                                    val first = !joined
                                    joined = true
                                    _tryingAnotherRoute.value = false
                                    connected = true
                                    // Only for a room just created: a server has no business sending us to another one.
                                    if (roomCode == null) roomCode = room.roomCode
                                    lastRoom = room
                                    lastRoomAt = nowMs()
                                    tvFrames.record(room)
                                    tvChanges.update { if (it == TV_OVER) it else it + 1 }
                                    val lostAnswer = stillUnconfirmed(room).takeIf { first }
                                    _state.update { if (it is SessionState.Closed) it else SessionState.Active(room) }
                                    // After the state change: from here on planGame() sends for itself.
                                    if (first && room.isHost && room.phase == RoomPhase.LOBBY) plan?.let { send(ClientMessage.PlanGame(it)) }
                                    if (first) openSharing(room)
                                    // Said before the room existed, or lost with the last connection.
                                    if (first && room.isHost && room.tvView != null) tvView?.let { if (it != room.tvView) send(ClientMessage.SetTvView(it)) }
                                    if (first && room.isHost && room.webPlay != null) webPlay?.let { if (it != room.webPlay) send(ClientMessage.SetWebPlay(it)) }
                                    lostAnswer?.let(::send)
                                }
                                is ServerMessage.Theme -> {
                                    val pack = message.pack
                                    val reply = if (pack != null) ThemeReply.Content(pack) else ThemeReply.Refused(message.refusal ?: ThemeRefusal.NO_ANSWER)
                                    themeRequests.remove(message.id)?.complete(reply)
                                }
                                ServerMessage.Beat -> Unit
                                is ServerMessage.Closed -> {
                                    // Coming back to find the room gone is, to the player, a lost game, and so is
                                    // a host hearing that the room gave up waiting for it. A guest who missed the
                                    // goodbye while away is told how the game ended.
                                    val vanished = message.unknownRoom || lastRoom?.isHost == true
                                    val reason = if (rejoining && !joined && vanished) LOST_CONNECTION else message.message
                                    return@coroutineScope Outcome.Ended(reason)
                                }
                            }
                            message = receive(link)
                        }
                        Outcome.Dropped(joined)
                    } finally {
                        writer.cancel()
                    }
                }
            } finally {
                connected = false
                synchronized(shareLock) { sharingOpen = false }
                themeRequests.values.forEach { it.complete(ThemeReply.Refused(ThemeRefusal.NO_ANSWER)) }
                withContext(NonCancellable) { withTimeoutOrNull(CLOSE_TIMEOUT_MS) { runCatching { opened?.close() } } }
            }
        } catch (_: Exception) {
            // Being cancelled ourselves is not a dropped connection.
            currentCoroutineContext().ensureActive()
        }
        return Outcome.Dropped(joined)
    }

    /** The next message from the server, or null once the connection has ended. */
    private suspend fun receive(link: MessageLink): ServerMessage? {
        while (true) {
            val text = link.receive() ?: return null
            Protocol.decodeServer(text)?.let { return it }
        }
    }

    /** Shows the last snapshot again with us offline, and its clocks moved on by the time since it arrived. */
    private fun showDisconnected() {
        val aged = offlineView(lastRoom ?: return, nowMs() - lastRoomAt)
        _state.update { if (it is SessionState.Active) SessionState.Active(aged) else it }
    }

    private fun nowMs(): Long = System.nanoTime() / 1_000_000

    companion object {
        const val LOST_CONNECTION = "Lost connection to the game"
        const val BAD_ADDRESS = "That address doesn't look right. Try something like 192.168.1.20"
        const val LINK_UNREACHABLE = "Couldn't reach the game. Make sure the host is nearby and the game is still open."
        const val NETWORK_UNREACHABLE = "Couldn't reach the game over the network. This Wi-Fi may be keeping devices apart, or a VPN on " +
            "this device may be in the way. Turn the VPN off and try again, or ask the host to turn on “Let friends join " +
            "without Wi-Fi” and join over Bluetooth."
        const val ALL_UNREACHABLE = "Couldn't reach the game over the network or over Bluetooth. Move closer to the host and make sure " +
            "the game is still open. If this device uses a VPN, turn it off and try again."

        private fun unreachable(routes: List<JoinRoute>): String {
            val byNetwork = routes.any { it is JoinRoute.Address && Net.parseAddress(it.address) != null }
            val byLink = routes.any { it is JoinRoute.Link }
            return if (byNetwork && byLink) ALL_UNREACHABLE else if (byNetwork) NETWORK_UNREACHABLE else if (byLink) LINK_UNREACHABLE else BAD_ADDRESS
        }

        private fun transports(routes: List<JoinRoute>, timings: Timings): List<Route> {
            val http = SharedHttp(timings)
            return routes.mapNotNull { route ->
                when (route) {
                    is JoinRoute.Address -> Net.parseAddress(route.address)?.let { Route(WebSocketTransport(it, http), timings.connectTimeoutMs) }
                    is JoinRoute.Link -> Route(LinkTransport(route.connect), route.timeoutMs)
                }
            }
        }

        /** [room] as its own player should see it [age] ms after it arrived, now that the connection is gone. */
        internal fun offlineView(room: RoomSnapshot, age: Long): RoomSnapshot = room.copy(
            players = room.players.map { if (it.id == room.youId) it.copy(connected = false) else it },
            round = room.round?.let { round ->
                round.copy(
                    // 0 would mean "answers are open", but the options never got here.
                    leadInMs = if (round.leadInMs > 0) (round.leadInMs - age).coerceAtLeast(1) else 0,
                    // The clock only runs once the lead-in is over.
                    remainingMs = (round.remainingMs - (age - round.leadInMs).coerceAtLeast(0)).coerceAtLeast(0),
                    // 0 would mean "waiting for the host", so a running countdown stops at 1.
                    reveal = round.reveal?.let { if (it.autoAdvanceMs > 0) it.copy(autoAdvanceMs = (it.autoAdvanceMs - age).coerceAtLeast(1)) else it },
                )
            },
        )

        /** How long a lost connection has to be gone before a link that was not in use is tried in its place. */
        private const val LINK_PATIENCE_MS = 5_000L
        /** Everything ahead of a theme has to get through too, and the largest takes a while over Bluetooth. */
        private const val THEME_TIMEOUT_MS = 40_000L
        private const val TV_OVER = -1L
        private const val LEAVE_FLUSH_MS = 500L
        private const val CLOSE_TIMEOUT_MS = 500L
    }
}

/** One way to the server. [timeoutMs] is the longest wait for a connection to open, and then for the first reply. */
private class Route(val transport: Transport, val timeoutMs: Long)

/** How a [RemoteGameSession] gets its connections. */
private interface Transport {
    /** Does slow work that need not count towards the time [open] is given. */
    fun prepare() {}

    /** Opens a new connection, or throws. */
    suspend fun open(): MessageLink

    /** Releases whatever is shared between connections. */
    fun close() {}
}

private class LinkTransport(private val connect: suspend () -> MessageLink) : Transport {
    override suspend fun open(): MessageLink = connect()
}

private class WebSocketTransport(private val endpoint: Endpoint, private val http: SharedHttp) : Transport {
    override fun prepare() {
        http.client()
    }

    override suspend fun open(): MessageLink = WebSocketLink(http.client().webSocketSession(endpoint.url))

    override fun close() = http.close()
}

/** The one HTTP client of a session, made when first needed. */
private class SharedHttp(private val timings: RemoteGameSession.Timings) {
    @Volatile
    private var client: HttpClient? = null

    fun close() {
        client?.close()
    }

    fun client(): HttpClient = client ?: HttpClient(OkHttp) {
        install(WebSockets) { pingIntervalMillis = timings.pingMs }
        engine {
            config {
                // A redirect could lead from wss to ws. Ktor has these off as well, but it matters too much to leave to a default.
                followRedirects(false)
                followSslRedirects(false)
                connectTimeout(timings.connectTimeoutMs, TimeUnit.MILLISECONDS)
                pingInterval(timings.pingMs, TimeUnit.MILLISECONDS)
            }
        }
    }.also { client = it }
}
