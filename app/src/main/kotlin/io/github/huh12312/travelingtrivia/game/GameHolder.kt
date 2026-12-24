package io.github.huh12312.travelingtrivia.game

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.net.LocalAddress
import io.github.huh12312.travelingtrivia.core.net.Net
import io.github.huh12312.travelingtrivia.core.net.RemoteGameSession
import io.github.huh12312.travelingtrivia.core.select.QuestionSelector
import io.github.huh12312.travelingtrivia.core.session.GameSession
import io.github.huh12312.travelingtrivia.core.session.GameSummary
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.RoundResult
import io.github.huh12312.travelingtrivia.core.session.SessionState
import io.github.huh12312.travelingtrivia.core.session.Sessions
import io.github.huh12312.travelingtrivia.data.FlagNote
import io.github.huh12312.travelingtrivia.data.FlagReason
import io.github.huh12312.travelingtrivia.data.HostedSeat
import io.github.huh12312.travelingtrivia.data.PackRepository
import io.github.huh12312.travelingtrivia.data.QuestionProgress
import io.github.huh12312.travelingtrivia.data.SettingsStore
import io.github.huh12312.travelingtrivia.data.ThemeCatalog
import io.github.huh12312.travelingtrivia.net.HostAdvert
import io.github.huh12312.travelingtrivia.net.LanDiscovery
import io.github.huh12312.travelingtrivia.net.NearbyGame
import io.github.huh12312.travelingtrivia.net.nearby.BluetoothPlay
import io.github.huh12312.travelingtrivia.net.nearby.HostRoom
import io.github.huh12312.travelingtrivia.net.nearby.NearbyAdvert
import io.github.huh12312.travelingtrivia.tv.Hosting
import io.github.huh12312.travelingtrivia.voice.Narrator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class PlayMode { SOLO, HOST, JOIN }

/** What the game screen should show. A pure function of the session, plus when the snapshot arrived. */
sealed interface GameUi {
    /** No game in progress. */
    data object Idle : GameUi

    /** [anotherRoute]: the first way to the game did not work, and the next one is being tried. */
    data class Connecting(val mode: PlayMode, val anotherRoute: Boolean = false) : GameUi

    data class Active(
        val room: RoomSnapshot,
        /** Monotonic clock reading when [room] arrived; countdowns are anchored to this, not to wall clocks. */
        val receivedAt: Long,
        val mode: PlayMode,
    ) : GameUi

    /**
     * The session ended on its own; [message] says why and stays up until the player dismisses it.
     * [wasConnected] tells "never got in" apart from "was in, then it ended".
     */
    data class Closed(val message: String?, val mode: PlayMode, val wasConnected: Boolean) : GameUi
}

/** One finished question, kept on this device for "Review answers", for flagging and for the end-of-game awards. */
data class ReviewEntry(
    val index: Int,
    /** Null only if the room did not say. */
    val questionId: String?,
    val prompt: String,
    val kind: QuestionKind,
    val options: List<String>,
    val packId: String,
    val packName: String,
    val difficulty: Difficulty,
    val yourAnswer: String?,
    val correctAnswer: String,
    val explanation: String,
    /** Null when this player took no part (sitting out a tie-break). */
    val result: RoundResult?,
    /** From 1 for a tie-break question; 0 for a regular one. */
    val tieBreakNumber: Int = 0,
    /** Everyone's result, by player id. */
    val results: Map<String, RoundResult> = emptyMap(),
)

/** Where friends can reach the game this device is hosting. */
data class HostInfo(
    val port: Int,
    val roomCode: String,
    /** This device's own addresses, when the game runs on its embedded server. */
    val addresses: List<LocalAddress>,
    /** Set when the room lives on an external room server instead: the address friends type. */
    val serverAddress: String? = null,
)

/**
 * Owns the one game this app can be in. Lives in the Application so the session, and the embedded server
 * when hosting, survive rotation and moving between screens. Main-thread only.
 */
class GameHolder(
    private val scope: CoroutineScope,
    private val packs: PackRepository,
    private val settings: SettingsStore,
    private val progress: QuestionProgress,
    private val discovery: LanDiscovery,
    private val clock: () -> Long,
    private val bluetooth: BluetoothPlay,
    private val themes: ThemeExchange,
    private val narrator: Narrator,
) {
    private val _ui = MutableStateFlow<GameUi>(GameUi.Idle)
    val ui: StateFlow<GameUi> = _ui.asStateFlow()

    private val _config = MutableStateFlow<GameConfig?>(null)

    /** The options the host (or solo player) chose; what the next [startGame] will use. */
    val config: StateFlow<GameConfig?> = _config.asStateFlow()

    private val _hostInfo = MutableStateFlow<HostInfo?>(null)
    val hostInfo: StateFlow<HostInfo?> = _hostInfo.asStateFlow()

    private val _hosting = MutableStateFlow<Hosting?>(null)

    /** The room this device is the host of, for showing it on TVs. Null once it has closed, and for solo games and guests. */
    val hosting: StateFlow<Hosting?> = _hosting.asStateFlow()

    private val log = GameLog()
    private val _review = MutableStateFlow<List<ReviewEntry>>(emptyList())

    /** The finished questions of the current game, or of the one that just ended. Never of an earlier session. */
    val review: StateFlow<List<ReviewEntry>> = _review.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)

    /** A one-off problem to show (for example "no questions match"); cleared with [clearNotice]. */
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private var session: GameSession? = null
    private var mode: PlayMode = PlayMode.SOLO
    private var collector: Job? = null
    private var starter: Job? = null
    private var wasConnected = false

    val inGame: Boolean get() = _ui.value !is GameUi.Idle

    fun clearNotice() {
        _notice.value = null
    }

    // ---- starting ----

    fun startSolo(config: GameConfig) {
        release()
        mode = PlayMode.SOLO
        _config.value = config
        _ui.value = GameUi.Connecting(PlayMode.SOLO)
        starter = scope.launch {
            val name = settings.current().playerName
            val s = Sessions.solo(scope, name)
            attach(s)
            beginGame(s, config)
        }
    }

    /**
     * Opens a lobby. By default the game runs on this device's embedded server. With [serverAddress] the
     * room is created on that external room server instead (for friends on other networks), and nothing
     * is advertised on the local Wi-Fi. Failures surface as [GameUi.Closed].
     */
    fun host(config: GameConfig, serverAddress: String? = null) {
        release()
        mode = PlayMode.HOST
        _config.value = config.forMultiplayer()
        _ui.value = GameUi.Connecting(PlayMode.HOST)
        starter = scope.launch {
            val me = settings.current()
            if (serverAddress != null) {
                val endpoint = Net.parseAddress(serverAddress)
                // A null room code asks the server to create a room and make this player its host.
                val remote = RemoteGameSession(scope, endpoint, roomCode = null, playerName = me.playerName, installSecret = settings.installSecret())
                _hostInfo.value = HostInfo(endpoint?.port ?: Net.DEFAULT_PORT, "", emptyList(), serverAddress = serverAddress.trim())
                _hosting.value = Hosting(remote, browsers = null)
                attach(remote)
                if (endpoint != null) scope.launch {
                    val first = remote.state.first { it !is SessionState.Connecting }
                    if (first is SessionState.Active) settings.rememberHostedSeat(HostedSeat(endpoint.url, first.room.roomCode, remote.seatKey))
                }
                return@launch
            }
            try {
                // Binding the port and waiting for the room must not hold up the main thread.
                val hosted = withContext(Dispatchers.Default) { Sessions.host(scope, me.playerName, settings.installSecret()) }
                _hostInfo.value = HostInfo(hosted.port, hosted.roomCode, localAddresses())
                bluetooth.roomOpened(HostRoom(NearbyAdvert(hosted.roomCode, me.playerName), hosted::attach))
                _hosting.value = Hosting(hosted.session, hosted.tvAudio)
                attach(hosted.session)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.value = GameUi.Closed(HOST_FAILED, PlayMode.HOST, wasConnected = false)
            }
        }
    }

    /** @param playerName the nickname just typed on the Join screen, when it may not have reached storage yet */
    fun join(address: String, roomCode: String, playerName: String? = null) {
        release()
        mode = PlayMode.JOIN
        _ui.value = GameUi.Connecting(PlayMode.JOIN)
        starter = scope.launch {
            val me = settings.current()
            val name = playerName?.takeIf { it.isNotBlank() } ?: me.playerName
            val seatKey = Net.parseAddress(address)?.let { settings.hostedSeatKey(it.url, roomCode) }
            attach(Sessions.join(scope, address.trim(), roomCode.trim().uppercase(), name, settings.installSecret(), seatKey))
        }
    }

    /** Joins a game from the list, by whichever known way in works first. */
    fun join(game: NearbyGame, playerName: String? = null) {
        release()
        mode = PlayMode.JOIN
        _ui.value = GameUi.Connecting(PlayMode.JOIN)
        starter = scope.launch {
            val me = settings.current()
            val name = playerName?.takeIf { it.isNotBlank() } ?: me.playerName
            val routes = game.routes(BluetoothPlay.CONNECT_TIMEOUT_MS) { bluetooth.guest.connect(game.roomCode) }
            attach(Sessions.join(scope, routes, game.roomCode, name, settings.installSecret()))
        }
    }

    /** Host, in the lobby: change the settings for the next game. */
    fun updateConfig(config: GameConfig) {
        _config.value = if (mode == PlayMode.SOLO) config else config.forMultiplayer()
        advertise()
        publishPlan()
        themes.hosting(_config.value?.packIds.orEmpty())
    }

    /** Host, in the lobby: let everyone see the settings being lined up. Does nothing when they already do. */
    private fun publishPlan() {
        val room = (_ui.value as? GameUi.Active)?.room ?: return
        if (room.solo || !room.isHost || room.phase != RoomPhase.LOBBY) return
        val config = _config.value ?: return
        val chosen = config.packIds.mapNotNull(packs::find)
        if (chosen.isEmpty()) return
        val available = availableQuestions(chosen, config.difficulties, progress.flagged)
        val plan = GameSummary(config, chosen.sortedWith(ThemeCatalog.byName).map { it.name }, minOf(available, config.questionCount))
        if (room.planned != plan) session?.planGame(plan)
    }

    fun refreshAddresses() {
        val info = _hostInfo.value ?: return
        if (info.serverAddress != null) return
        scope.launch {
            val addresses = localAddresses()
            // The room may have closed meanwhile.
            _hostInfo.update { if (it?.roomCode == info.roomCode) it.copy(addresses = addresses) else it }
            advertise()
        }
    }

    private suspend fun localAddresses(): List<LocalAddress> = withContext(Dispatchers.IO) { Net.localAddresses() }

    private fun attach(s: GameSession) {
        session = s
        collector?.cancel()
        collector = scope.launch {
            if (s is RemoteGameSession) launch { s.tryingAnotherRoute.collect { if (it && s.state.value is SessionState.Connecting) onState(s, SessionState.Connecting) } }
            s.state.collect { onState(s, it) }
        }
    }

    // ---- playing ----

    /** Host, from the lobby: pick the questions on this device and start. */
    fun startGame() {
        val s = session ?: return
        val config = _config.value ?: return
        if (starter?.isActive == true) return
        starter = scope.launch { beginGame(s, config) }
    }

    private suspend fun beginGame(s: GameSession, config: GameConfig) {
        val picked = selectQuestions(config)
        if (picked.isEmpty()) {
            _notice.value = "No questions match these settings. Try more themes or difficulty levels."
            if (mode == PlayMode.SOLO) leave()
            return
        }
        // startGame is only valid in the lobby; solo sessions are there at once, a fresh host session within moments.
        withTimeoutOrNull(START_WAIT_MS) {
            s.state.first { it is SessionState.Active && it.room.phase == RoomPhase.LOBBY || it is SessionState.Closed }
        }
        if (session !== s) return
        settings.rememberSetup(config, solo = mode == PlayMode.SOLO)
        if (mode == PlayMode.HOST) narrator.gameStarting(s, picked)
        s.startGame(config, picked)
    }

    private suspend fun selectQuestions(config: GameConfig): List<GameQuestion> {
        val installed = packs.packs.value ?: packs.reload()
        val flagged = progress.flagged
        val chosen = installed.filter { it.id in config.packIds }
            .map { QuestionProgress.withoutFlagged(it.pack, flagged) }
        val pool = QuestionProgress.pool(chosen, config.difficulties.ifEmpty { Difficulty.entries.toSet() })
        val plan = QuestionProgress.planSeen(pool, progress.seen, config.questionCount)
        val seenIds = plan.seenKeys.map { it.substringAfter('/') }.toSet()
        val picked = withContext(Dispatchers.Default) {
            // The extras come after the game's own questions, which is how startGame tells them apart.
            val reserve = if (mode != PlayMode.SOLO && config.tieBreak) GameConfig.MAX_TIE_BREAKS else 0
            QuestionSelector.select(chosen, config, seenIds, reserve = reserve)
        }
        // The pool ran dry: start a fresh cycle so the next game is not all repeats of this one.
        progress.forgetSeen(plan.forget)
        return picked
    }

    fun submitAnswer(answer: String) {
        session?.submitAnswer(answer)
    }

    fun next() {
        session?.next()
    }

    /** Host or solo: same settings, fresh questions, same players. */
    fun playAgain() {
        val s = session ?: return
        val config = _config.value ?: return
        if (starter?.isActive == true) return
        starter = scope.launch {
            s.backToLobby()
            beginGame(s, config)
        }
    }

    /** Host: wrap up (or abandon) the game and take everyone back to the lobby. */
    fun backToLobby() {
        session?.backToLobby()
    }

    /** Host: take another player out of the room for good. */
    fun removePlayer(playerId: String) {
        session?.removePlayer(playerId)
    }

    /** Host: lets browsers show the game, or sends them away. */
    fun setTvView(on: Boolean) {
        session?.setTvView(on)
    }

    /** Host: lets friends play from a web browser, or sends those who do away. */
    fun setWebPlay(on: Boolean) {
        session?.setWebPlay(on)
    }

    /** Leaves the game. If this device is the host, the room closes for everyone. */
    fun leave() {
        val s = session
        release()
        s?.leave()
        _ui.value = GameUi.Idle
    }

    /** Acknowledges a [GameUi.Closed] message. */
    fun dismissClosed() {
        release()
        _ui.value = GameUi.Idle
    }

    private fun release() {
        starter?.cancel()
        starter = null
        collector?.cancel()
        collector = null
        val old = session
        session = null
        wasConnected = false
        log.clear()
        _review.value = emptyList()
        if (old != null && _ui.value !is GameUi.Closed) old.leave()
        _hostInfo.value = null
        _hosting.value = null
        discovery.stopAdvertising()
        bluetooth.roomClosed()
        themes.closed()
        narrator.closed()
    }

    // ---- observing ----

    private fun onState(s: GameSession, state: SessionState) {
        if (session !== s) return
        when (state) {
            SessionState.Connecting -> _ui.value = GameUi.Connecting(mode, anotherRoute = (s as? RemoteGameSession)?.tryingAnotherRoute?.value == true)
            is SessionState.Active -> {
                val room = state.room
                wasConnected = true
                _ui.value = GameUi.Active(room, clock(), mode)
                record(room)
                advertise()
                publishPlan()
                themes.onRoom(s, room, _config.value?.packIds.orEmpty())
                narrator.onRoom(s, room)
            }
            is SessionState.Closed -> {
                discovery.stopAdvertising()
                bluetooth.roomClosed()
                themes.closed()
                narrator.closed()
                _hostInfo.value = null
                _hosting.value = null
                _ui.value = GameUi.Closed(state.message, mode, wasConnected)
            }
        }
    }

    /** Remembers each revealed question for the review screen and the awards, and marks it as seen. */
    private fun record(room: RoomSnapshot) {
        val added = log.record(room)
        _review.value = log.entries
        if (added?.questionId != null) progress.markSeen(added.packId, added.questionId, added.result?.correct)
    }

    fun isFlagged(entry: ReviewEntry, flagged: Set<String>): Boolean =
        QuestionProgress.isFlagged(flagged, entry.packId, entry.questionId, entry.prompt)

    fun flag(entry: ReviewEntry, reason: FlagReason) = progress.flag(
        entry.packId,
        entry.questionId,
        FlagNote(reason, entry.prompt, entry.packName, typed = entry.yourAnswer.takeIf { reason == FlagReason.MINE_COUNTS }),
    )

    fun unflag(entry: ReviewEntry) = progress.unflag(entry.packId, entry.questionId, entry.prompt)

    private fun advertise() {
        val info = _hostInfo.value ?: return
        val active = _ui.value as? GameUi.Active ?: return
        // A room on an external server is not on this Wi-Fi, so there is nothing to announce here.
        if (mode != PlayMode.HOST || info.serverAddress != null) return
        val room = active.room
        val themeNames = _config.value?.packIds.orEmpty().mapNotNull(packs::find).sortedWith(ThemeCatalog.byName).map { it.name }
        discovery.advertise(
            HostAdvert(
                port = info.port,
                roomCode = info.roomCode,
                hostName = room.players.firstOrNull { it.id == room.hostId }?.name ?: "Host",
                players = room.players.size,
                themes = themeNames.joinToString(", "),
                inGame = room.phase != RoomPhase.LOBBY,
                addresses = info.addresses,
            ),
        )
    }

    private fun GameConfig.forMultiplayer(): GameConfig =
        if (secondsPerQuestion <= 0) copy(secondsPerQuestion = GameConfig.DEFAULT_SECONDS) else this

    private companion object {
        const val START_WAIT_MS = 5_000L
        const val HOST_FAILED = "This device could not open a room. Close other apps that might be hosting a game, then try again."
    }
}
