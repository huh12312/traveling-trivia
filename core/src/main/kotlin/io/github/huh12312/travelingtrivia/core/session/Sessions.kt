package io.github.huh12312.travelingtrivia.core.session

import io.github.huh12312.travelingtrivia.core.net.ClientAddresses
import io.github.huh12312.travelingtrivia.core.net.Endpoint
import io.github.huh12312.travelingtrivia.core.net.JoinRoute
import io.github.huh12312.travelingtrivia.core.net.MessageLink
import io.github.huh12312.travelingtrivia.core.net.Net
import io.github.huh12312.travelingtrivia.core.net.PlayerIds
import io.github.huh12312.travelingtrivia.core.net.RemoteGameSession
import io.github.huh12312.travelingtrivia.core.net.RoomServer
import io.github.huh12312.travelingtrivia.core.tv.TvAudio
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** How the app gets a [GameSession]. */
object Sessions {

    /** A single-player game on this device. Active (in the LOBBY) immediately; no network involved. */
    fun solo(scope: CoroutineScope, playerName: String): GameSession = LocalGameSession(scope, playerName)

    /**
     * Hosts a multiplayer game on this device: starts a [RoomServer] here, connects to it over
     * loopback as the host, and returns once the room exists.
     *
     * Friends join with [HostedGame.roomCode] and this device's address ([Net.localAddresses]) on
     * [HostedGame.port]. The server stops when the session ends for any reason: [GameSession.leave],
     * [HostedGame.close], or [scope] being cancelled.
     *
     * @param installSecret a stored random secret of this install. It never leaves the device: see [PlayerIds]
     * @param port preferred port; the next nine are tried if it is busy
     * @throws IOException when no port could be bound or the room could not be created
     */
    suspend fun host(
        scope: CoroutineScope,
        playerName: String,
        installSecret: String,
        port: Int = Net.DEFAULT_PORT,
    ): HostedGame {
        val server = RoomServer(requestedPort = port, maxRooms = 1, clients = ClientAddresses.PEER)
        val stopped = AtomicBoolean(false)
        val stopServer = {
            // stop() waits for goodbyes to flush, so it gets its own thread rather than the caller's.
            if (stopped.compareAndSet(false, true)) thread(name = "trivia-server-stop", isDaemon = true) { server.stop() }
        }
        val actualPort = try {
            withContext(Dispatchers.IO) { server.start() }
        } catch (e: Throwable) {
            // Cancelled while start() was running: it may well have succeeded, with nobody left to stop it.
            stopServer()
            throw e
        }
        val loopback = Endpoint("ws://127.0.0.1:$actualPort${Net.WS_PATH}", "127.0.0.1", actualPort, secure = false)
        // The server is on this device, so a slow first reply means a slow start (the first game after an install
        // has all of the networking code to load), not an unreachable host: wait far longer than for a friend's game.
        val remote = RemoteGameSession(
            scope, loopback, roomCode = null, playerName = playerName, installSecret = installSecret,
            timings = RemoteGameSession.Timings(connectTimeoutMs = HOST_START_TIMEOUT_MS),
            joinAddresses = { Net.localAddresses().map { if (actualPort == Net.DEFAULT_PORT) it.address else "${it.address}:$actualPort" } },
        )
        // The session always reaches Closed, even when the scope is cancelled, so this never leaks the server.
        SERVER_WATCH.launch {
            remote.state.first { it is SessionState.Closed }
            stopServer()
        }
        try {
            val session = object : GameSession by remote {
                override fun leave() {
                    remote.leave()
                    stopServer()
                }
            }
            return when (val first = remote.state.first { it !is SessionState.Connecting }) {
                is SessionState.Active -> HostedGame(session, actualPort, first.room.roomCode, server)
                else -> throw IOException((first as? SessionState.Closed)?.message ?: "Could not start hosting a game")
            }
        } catch (e: Throwable) {
            // Failed, or the caller was cancelled while waiting: leave nothing running.
            remote.leave()
            stopServer()
            throw e
        }
    }

    /** How long the host's own connection to its new server may take. A cold start on a slow phone needs several seconds. */
    private const val HOST_START_TIMEOUT_MS = 30_000L

    /**
     * Joins a friend's game. Returns at once with a session in [SessionState.Connecting]; a wrong
     * address or room code shows up shortly afterwards as [SessionState.Closed] with a message.
     *
     * @param address anything [Net.parseAddress] accepts: a LAN or Tailscale IP, a host name, or a `ws(s)://` / `http(s)://` URL
     * @param roomCode the four letters shown on the host's screen (case and surrounding spaces are ignored)
     * @param installSecret a stored random secret of this install, from which follows what lets a dropped player back into
     * their seat. It never leaves the device: see [PlayerIds]
     * @param seatKey to come back as the host of a room on a room server: the [RemoteGameSession.seatKey] of the session that created it
     */
    fun join(
        scope: CoroutineScope,
        address: String,
        roomCode: String,
        playerName: String,
        installSecret: String,
        seatKey: String? = null,
    ): GameSession = RemoteGameSession(scope, Net.parseAddress(address), roomCode, playerName, installSecret, seatKey = seatKey)

    /**
     * Joins a friend's game over links from [connect] instead of the network. Otherwise the same as joining by address.
     *
     * @param connect opens a new link to the host's device; called again whenever the connection has to be
     * restored. See the matching [RemoteGameSession] constructor.
     * @param timings raise `connectTimeoutMs` (and `reconnectWindowMs` with it) for a transport that is slow to connect
     */
    fun join(
        scope: CoroutineScope,
        connect: suspend () -> MessageLink,
        roomCode: String,
        playerName: String,
        installSecret: String,
        timings: RemoteGameSession.Timings = RemoteGameSession.Timings(),
    ): GameSession = RemoteGameSession(scope, connect, roomCode, playerName, installSecret, timings)

    /**
     * Joins a friend's game that may be reachable in several ways, trying [routes] in order. The first on which the host
     * answers is used, and preferred when reconnecting; if the host's answer is a refusal, that is final. The
     * session closes as unreachable only after every route has failed.
     */
    fun join(
        scope: CoroutineScope,
        routes: List<JoinRoute>,
        roomCode: String,
        playerName: String,
        installSecret: String,
        timings: RemoteGameSession.Timings = JoinRoute.timings(routes),
    ): RemoteGameSession = RemoteGameSession(scope, routes, roomCode, playerName, installSecret, timings)

    private val SERVER_WATCH = CoroutineScope(Dispatchers.Default)
}

/** A multiplayer game this device is hosting. */
class HostedGame internal constructor(
    /** The host's own seat in the game. [GameSession.leave] ends the game for everyone and stops the server. */
    val session: GameSession,
    /** The port the server is listening on (it may differ from the one requested). */
    val port: Int,
    /** The four-letter code friends type to join. */
    val roomCode: String,
    private val server: RoomServer,
) {
    /** Lets in a friend who is connected by something other than the network. See [RoomServer.attach]. */
    fun attach(link: MessageLink) = server.attach(link)

    /**
     * The page to open in a TV's browser, by each of this device's addresses, the likeliest first. Empty without a
     * network. The page only shows the game while `session.setTvView(true)` is in force.
     */
    fun tvUrls(): List<String> = Net.localAddresses().mapNotNull { Net.tvUrl("${it.address}:$port", roomCode) }

    /** For making the browsers that show this game play a sound. A Chromecast is not among them: the app reaches that itself. */
    val tvAudio: TvAudio = server.tvAudio(roomCode)

    /** Same as `session.leave()`. Safe to call more than once. */
    fun close() = session.leave()
}
