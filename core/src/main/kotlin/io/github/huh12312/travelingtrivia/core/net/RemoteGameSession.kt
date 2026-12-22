package io.github.huh12312.travelingtrivia.core.net

import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.session.GameSession
import io.github.huh12312.travelingtrivia.core.session.GameSummary
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.RoundState
import io.github.huh12312.travelingtrivia.core.session.SessionState
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
 * - If the connection drops mid-session it reconnects by itself with the same player id, backing
 *   off between attempts, for [Timings.reconnectWindowMs]. Meanwhile the last snapshot stays up with
 *   this player marked `connected = false`. After that: `Closed("Lost connection to the game")`.
 * - Commands given while disconnected are dropped. An answer given just before the drop was noticed may have been
 *   lost with the connection, so it is sent again on coming back, if the same question is still open and unanswered.
 * - Cancelling [scope] releases everything, like [leave].
 *
 * @param roomCode the room to join, or null to create a new room and become its host
 */
class RemoteGameSession private constructor(
    private val scope: CoroutineScope,
    private val transport: Transport?,
    roomCode: String?,
    private val playerName: String,
    private val playerId: String,
    private val timings: Timings,
    private val protocolVersion: Int,
) : GameSession {

    /**
     * Plays over a WebSocket.
     *
     * @param endpoint where the server is; null (an address that could not be parsed) closes immediately with a message
     */
    constructor(
        scope: CoroutineScope,
        endpoint: Endpoint?,
        roomCode: String?,
        playerName: String,
        playerId: String,
        timings: Timings = Timings(),
        protocolVersion: Int = Protocol.VERSION,
    ) : this(scope, endpoint?.let { WebSocketTransport(it, timings) }, roomCode, playerName, playerId, timings, protocolVersion)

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
        playerId: String,
        timings: Timings = Timings(),
        protocolVersion: Int = Protocol.VERSION,
    ) : this(scope, LinkTransport(connect), roomCode, playerName, playerId, timings, protocolVersion)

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

    @Volatile
    private var roomCode: String? = roomCode?.trim()?.uppercase()

    /** Commands waiting for the writer of the current connection. Emptied whenever a new connection opens. */
    private val outbox = Channel<ClientMessage>(Channel.UNLIMITED)
    private val left = AtomicBoolean(false)

    @Volatile
    private var connected = false

    /** The latest settings from [planGame], sent again on every new connection in case they were lost with the old one. */
    @Volatile
    private var plan: GameSummary? = null

    /** An answer given while connected that no snapshot has shown as [RoundState.yourAnswer] yet, and its question. */
    private class Unconfirmed(val message: ClientMessage.SubmitAnswer, val round: RoundState)

    @Volatile
    private var unconfirmed: Unconfirmed? = null

    /** The last snapshot received and when. Only touched by [job]. */
    private var lastRoom: RoomSnapshot? = null
    private var lastRoomAt = 0L

    private val job: Job = scope.launch(Dispatchers.IO) { run() }

    init {
        // Also runs when the scope was cancelled before the coroutine ever started.
        job.invokeOnCompletion {
            finish(null)
            transport?.close()
        }
    }

    override fun planGame(planned: GameSummary) {
        plan = planned
        send(ClientMessage.PlanGame(planned))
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

    override fun next() = send(ClientMessage.Next)

    override fun backToLobby() = send(ClientMessage.BackToLobby)

    override fun removePlayer(playerId: String) = send(ClientMessage.RemovePlayer(playerId))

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

    private fun finish(message: String?) = _state.update { if (it is SessionState.Closed) it else SessionState.Closed(message) }

    private sealed interface Outcome {
        /** The server said goodbye. */
        data class Ended(val message: String?) : Outcome

        /** The connection failed or broke. [joined] = we were in the room on this connection. */
        data class Dropped(val joined: Boolean) : Outcome
    }

    private suspend fun run() {
        val transport = transport ?: return finish(BAD_ADDRESS)
        var everJoined = false
        var lostAt = 0L
        var backoff = timings.firstBackoffMs
        while (true) {
            val outcome = connectAndServe(transport, rejoining = everJoined)
            if (left.get()) return
            when (outcome) {
                is Outcome.Ended -> return finish(outcome.message)
                is Outcome.Dropped -> {
                    if (outcome.joined) {
                        everJoined = true
                        lostAt = nowMs()
                        backoff = timings.firstBackoffMs
                    } else if (!everJoined) {
                        return finish(transport.unreachable)
                    }
                }
            }
            showDisconnected()
            val remaining = timings.reconnectWindowMs - (nowMs() - lostAt)
            if (remaining <= 0) return finish(LOST_CONNECTION)
            delay(backoff.coerceAtMost(remaining))
            backoff = (backoff * 2).coerceAtMost(timings.maxBackoffMs)
        }
    }

    private suspend fun connectAndServe(transport: Transport, rejoining: Boolean): Outcome {
        var joined = false
        try {
            var opened: MessageLink? = null
            try {
                // Assigned inside, so that a link which opens just as the time runs out still gets closed.
                withTimeoutOrNull(timings.connectTimeoutMs) { opened = transport.open() }
                val link = opened ?: return Outcome.Dropped(false)
                while (outbox.tryReceive().isSuccess) {
                    // Commands queued while offline belonged to a moment that has passed.
                }
                val code = roomCode
                val hello = if (code == null) {
                    ClientMessage.CreateRoom(protocolVersion, playerId, playerName)
                } else {
                    ClientMessage.JoinRoom(protocolVersion, code, playerId, playerName)
                }
                withTimeoutOrNull(timings.connectTimeoutMs) { link.send(Protocol.encode(hello)) } ?: return Outcome.Dropped(false)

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
                        var message = withTimeoutOrNull(timings.connectTimeoutMs) { receive(link) }
                        while (message != null) {
                            when (message) {
                                is ServerMessage.Snapshot -> {
                                    val room = message.room
                                    val first = !joined
                                    joined = true
                                    connected = true
                                    roomCode = room.roomCode
                                    lastRoom = room
                                    lastRoomAt = nowMs()
                                    val lostAnswer = stillUnconfirmed(room).takeIf { first }
                                    _state.update { if (it is SessionState.Closed) it else SessionState.Active(room) }
                                    // After the state change: from here on planGame() sends for itself.
                                    if (first && room.isHost && room.phase == RoomPhase.LOBBY) plan?.let { send(ClientMessage.PlanGame(it)) }
                                    lostAnswer?.let(::send)
                                }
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

        private const val LEAVE_FLUSH_MS = 500L
        private const val CLOSE_TIMEOUT_MS = 500L
    }
}

/** How a [RemoteGameSession] gets its connections. */
private interface Transport {
    /** What to tell the player if the first connection fails. */
    val unreachable: String

    /** Opens a new connection, or throws. */
    suspend fun open(): MessageLink

    /** Releases whatever is shared between connections. */
    fun close() {}
}

private class LinkTransport(private val connect: suspend () -> MessageLink) : Transport {
    override val unreachable get() = RemoteGameSession.LINK_UNREACHABLE
    override suspend fun open(): MessageLink = connect()
}

private class WebSocketTransport(private val endpoint: Endpoint, private val timings: RemoteGameSession.Timings) : Transport {
    @Volatile
    private var client: HttpClient? = null

    override val unreachable
        get() = "Couldn't reach a game at ${endpoint.host}. Check the address and that you're on the same network."

    override suspend fun open(): MessageLink = WebSocketLink(http().webSocketSession(endpoint.url))

    override fun close() {
        client?.close()
    }

    private fun http(): HttpClient = client ?: HttpClient(OkHttp) {
        install(WebSockets) { pingIntervalMillis = timings.pingMs }
        engine {
            config {
                connectTimeout(timings.connectTimeoutMs, TimeUnit.MILLISECONDS)
                pingInterval(timings.pingMs, TimeUnit.MILLISECONDS)
            }
        }
    }.also { client = it }
}
