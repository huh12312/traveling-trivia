package io.github.huh12312.travelingtrivia.core.engine

import io.github.huh12312.travelingtrivia.core.match.AnswerMatcher
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.score.Scoring
import io.github.huh12312.travelingtrivia.core.session.GameSummary
import io.github.huh12312.travelingtrivia.core.session.PlayerState
import io.github.huh12312.travelingtrivia.core.session.RevealState
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.RoundResult
import io.github.huh12312.travelingtrivia.core.session.RoundState
import io.github.huh12312.travelingtrivia.core.share.OutgoingTheme
import io.github.huh12312.travelingtrivia.core.share.SharedTheme
import io.github.huh12312.travelingtrivia.core.share.ThemeRefusal
import io.github.huh12312.travelingtrivia.core.share.ThemeReply
import io.github.huh12312.travelingtrivia.core.share.ThemeSharing
import io.github.huh12312.travelingtrivia.core.tv.TvClosed
import io.github.huh12312.travelingtrivia.core.tv.TvFrame
import io.github.huh12312.travelingtrivia.core.tv.TvFrames
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * The authoritative state machine for one room: who is in it, which question is open, who answered
 * what and when, and the score. It knows nothing about sockets; each player is a [Sink] that receives
 * a complete, personalised [RoomSnapshot] after every change.
 *
 * The first player to [join] is the host. Calls that are not valid in the current phase, or that a
 * non-host may not make, are silently ignored.
 *
 * Thread-safe: every entry point takes one lock, and sinks are called while it is held, so a sink
 * must hand the snapshot off without blocking and must not call back into the engine.
 *
 * @param scope runs the question, auto-advance and host-grace timers
 * @param roomCode shown in snapshots; empty for solo
 * @param solo one player, may be untimed, closes as soon as that player disconnects
 * @param clock monotonic milliseconds; tests pass virtual time
 * @param leadIn reading time in ms for a prompt, before the clock of a timed question starts (0 = none)
 * @param hostGraceMs how long a multiplayer room survives without its host before closing for everyone
 * @param onClosed called once, after the room has closed and every sink has been told
 */
class RoomEngine(
    private val scope: CoroutineScope,
    val roomCode: String,
    private val solo: Boolean = false,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val leadIn: (prompt: String) -> Long = Pacing::leadInMs,
    private val hostGraceMs: Long = HOST_GRACE_MS,
    private val onClosed: (RoomEngine) -> Unit = {},
) {
    /** One player's connection. Called with the engine lock held: hand off quickly, never block. */
    interface Sink {
        fun snapshot(room: RoomSnapshot)

        /** The answer to this player's [requestTheme]. */
        fun theme(id: String, reply: ThemeReply) {}

        /** Terminal: this sink will not be called again. [message] is for the player, null for a normal leave. */
        fun closed(message: String?)
    }

    /** A TV watching the room. Like a [Sink] it is called with the engine lock held. */
    interface Spectator {
        /** Something changed: there is a new [tvFrame] to show. */
        fun changed()

        /** Terminal. [message] is what the players were told, if the room has closed. */
        fun closed(reason: TvClosed, message: String?)
    }

    sealed interface JoinResult {
        /** [name] is the display name actually given, after trimming and de-duplication. */
        data class Joined(val playerId: String, val name: String) : JoinResult
        data class Rejected(val message: String) : JoinResult
    }

    /** [web]: whether [sink], or the last one there was, leads to a browser. */
    private class Player(val id: String, val name: String, var sink: Sink?, var web: Boolean) {
        var score = 0
        var streak = 0
        var correctCount = 0
        var answer: String? = null
        var answerMs: Long? = null
        var lastRound: RoundResult? = null

        /** When this player last asked for shared themes; at most [THEME_REQUESTS] entries. */
        val themeRequests = ArrayDeque<Long>()
        val connected: Boolean get() = sink != null
    }

    private val lock = Any()

    /** Fed from the start, whether or not anyone watches, so that the awards are right however late a TV comes. */
    private val tvFrames = TvFrames(clock)
    private var tvView = false
    private var webPlay = false
    private val spectators = LinkedHashSet<Spectator>()
    private val players = LinkedHashMap<String, Player>()
    private var hostId: String = ""
    private var phase = RoomPhase.LOBBY
    private var summary: GameSummary? = null
    private var config: GameConfig? = null
    private var planned: GameSummary? = null

    /** What the host lets friends keep, by theme id. */
    private val shared = LinkedHashMap<String, OutgoingTheme>()

    /** The regular questions, then the tie-break reserves. */
    private var questions: List<GameQuestion> = emptyList()
    private var regularCount = 0
    private var index = 0

    /** False during the lead-in: the question is showing but its clock has not started. */
    private var accepting = false

    /** When the clock started or, during the lead-in, when it is due to. */
    private var startedAt = 0L
    private var durationMs = 0L
    private var advanceAt = 0L

    /** Lead-ins the host asked for, by question index; see [setLeadIn]. Of the next or current game only. */
    private val requestedLeadIns = HashMap<Int, Long>()

    /** When the current question appeared. */
    private var openedAt = 0L

    /** Ids of the players still in the running for first place. Only meaningful once a tie-break has begun. */
    private var contenders: Set<String> = emptySet()

    /** Ids of the players who may answer the current question; empty = everyone. */
    private var eligible: Set<String> = emptySet()

    private var timer: Job? = null
    private var timerToken = 0
    private var hostGrace: Job? = null

    /** When each player whose connection broke was last here. Someone who leaves on purpose is not in it. */
    private val droppedAt = HashMap<String, Long>()

    /** Ids the host removed, who may not come back. Oldest first; holds the last [MAX_REMOVED]. */
    private val removed = LinkedHashSet<String>()
    private var closed = false
    private var lastActivityAt = clock()
    private val createdAt = clock()

    /** Whether anyone but the host has ever been in here. */
    @Volatile
    var hadCompany: Boolean = false
        private set

    /** Whether a game was ever started in here. */
    @Volatile
    var wasPlayed: Boolean = false
        private set

    /** Once closed: what the players were told. */
    @Volatile
    var closedMessage: String? = null
        private set

    /** Once closed: guests who had just lost their connection, so they may be on their way back and do not know yet. */
    @Volatile
    var unaware: Set<String> = emptySet()
        private set

    val isClosed: Boolean get() = synchronized(lock) { closed }
    val playerCount: Int get() = synchronized(lock) { players.size }

    /** Milliseconds since a player last did anything in this room. */
    fun idleMs(): Long = synchronized(lock) { clock() - lastActivityAt }

    /** Milliseconds since this room was opened. */
    fun ageMs(): Long = clock() - createdAt

    /**
     * Whether [playerId] has had to do with this room before: they have a seat, have just lost it to a dropped
     * connection, or were removed. Nobody can know such an id by guessing.
     */
    fun knows(playerId: String): Boolean = synchronized(lock) { playerId in players || playerId in droppedAt || playerId in removed }

    /**
     * Adds a player, or reattaches one who was here before (same [playerId]): their score is restored,
     * they are marked connected, and any previous connection of theirs is closed.
     *
     * @param web they play in a browser, which is only for guests, and only while [setWebPlay] is on
     */
    fun join(playerId: String, name: String, sink: Sink, web: Boolean = false): JoinResult = synchronized(lock) {
        if (closed) return JoinResult.Rejected(closedMessage ?: ENDED)
        if (playerId.isBlank() || playerId.length > MAX_ID_LENGTH) return JoinResult.Rejected("Could not join this game")
        if (playerId in removed) return JoinResult.Rejected(REMOVED)
        if (web && !webPlay) return JoinResult.Rejected(WEB_CLOSED)
        if (web && playerId == hostId) return JoinResult.Rejected("Could not join this game")
        lastActivityAt = clock()
        droppedAt -= playerId

        val existing = players[playerId]
        if (existing != null) {
            val old = existing.sink
            if (old != null && old !== sink) old.closed("You joined this game from somewhere else")
            existing.sink = sink
            existing.web = web
            if (playerId == hostId) {
                hostGrace?.cancel()
                hostGrace = null
            }
            broadcast()
            return JoinResult.Joined(playerId, existing.name)
        }

        val capacity = if (solo) 1 else GameConfig.MAX_PLAYERS
        if (players.size >= capacity) return JoinResult.Rejected("This room is full (${GameConfig.MAX_PLAYERS} players)")

        val player = Player(playerId, uniqueName(name), sink, web)
        players[playerId] = player
        if (hostId.isEmpty()) hostId = playerId else hadCompany = true
        broadcast()
        JoinResult.Joined(playerId, player.name)
    }

    /**
     * The connection behind [sink] dropped. Ignored if the player has since reattached with a newer sink.
     * The player keeps their place and score (shown as not connected) and can [join] again; in the lobby,
     * where there is nothing to keep, a non-host is simply removed.
     */
    fun disconnect(playerId: String, sink: Sink): Unit = synchronized(lock) {
        val player = players[playerId] ?: return
        if (closed || player.sink !== sink) return
        droppedAt.values.removeAll { clock() - it > RETURN_WINDOW_MS }
        droppedAt[playerId] = clock()
        detach(player)
    }

    /** The player chose to leave. If they are the host the room closes for everyone. */
    fun leave(playerId: String): Unit = synchronized(lock) {
        val player = players[playerId] ?: return
        if (closed) return
        player.sink?.closed(null)
        player.sink = null
        if (playerId == hostId) close(HOST_LEFT) else detach(player)
    }

    /**
     * Host only, in any phase: takes another player out of the room, connected or not. Unlike someone who leaves
     * mid-game they do not keep their place on the scoreboard, and [join] refuses them from now on.
     */
    fun removePlayer(playerId: String, targetId: String): Unit = synchronized(lock) {
        if (closed || playerId != hostId || targetId == hostId) return
        val target = players.remove(targetId) ?: return
        lastActivityAt = clock()
        removed += targetId
        if (removed.size > MAX_REMOVED) removed.remove(removed.first())
        droppedAt -= targetId
        target.sink?.closed(REMOVED)
        detach(target)
    }

    /** Host only, in the LOBBY: the settings to show in lobby snapshots. */
    fun planGame(playerId: String, planned: GameSummary): Unit = synchronized(lock) {
        if (closed || playerId != hostId || phase != RoomPhase.LOBBY) return
        lastActivityAt = clock()
        val settled = planned.copy(config = settle(planned.config))
        if (settled == this.planned) return
        this.planned = settled
        broadcast()
    }

    /**
     * Host only, in any phase: lets the others keep a theme. A null [pack] lists it as too large to share, and so does
     * one that would take the room over [ThemeSharing.MAX_ROOM_BYTES]. Themes beyond [ThemeSharing.MAX_THEMES] and
     * anything malformed are ignored.
     */
    fun shareTheme(playerId: String, id: String, name: String, questionCount: Int, added: Boolean, pack: Pack?) {
        // Checking a theme takes a while: not with the lock held, and not for someone who may not share.
        if (solo || synchronized(lock) { closed || playerId != hostId }) return
        if (!ThemeSharing.isValidLabel(id, name)) return
        val listing = OutgoingTheme(SharedTheme(id, name, questionCount.coerceIn(0, MAX_LISTED_QUESTIONS), added = added, available = false), null)
        var theme = if (pack == null) listing else ThemeSharing.outgoing(pack, added)
        if (pack != null && (pack.id != id || theme.pack == null)) return
        synchronized(lock) {
            if (closed || playerId != hostId) return
            val others = shared.values.filter { it.summary.id != id }
            if (others.size >= ThemeSharing.MAX_THEMES) return
            if (others.sumOf { it.summary.bytes } + theme.summary.bytes > ThemeSharing.MAX_ROOM_BYTES) theme = listing
            lastActivityAt = clock()
            if (shared[id]?.summary == theme.summary) return
            shared[id] = theme
            broadcast()
        }
    }

    /** Host only, in any phase: stops sharing every theme but [ids]. */
    fun keepShared(playerId: String, ids: List<String>): Unit = synchronized(lock) {
        if (closed || playerId != hostId) return
        lastActivityAt = clock()
        if (shared.keys.retainAll(ids.toSet())) broadcast()
    }

    /**
     * Sends a shared theme to the player who asks, through [Sink.theme]. Not while a game is on: the theme holds its
     * answers.
     */
    fun requestTheme(playerId: String, id: String): Unit = synchronized(lock) {
        val player = players[playerId] ?: return
        val sink = player.sink ?: return
        if (closed) return
        val now = clock()
        val recent = player.themeRequests
        while (recent.isNotEmpty() && now - recent.first() >= THEME_REQUEST_WINDOW_MS) recent.removeFirst()
        val pack = shared[id]?.pack
        val refusal = when {
            recent.size >= THEME_REQUESTS -> ThemeRefusal.TOO_SOON
            phase == RoomPhase.QUESTION || phase == RoomPhase.REVEAL -> ThemeRefusal.IN_GAME
            pack == null -> ThemeRefusal.NOT_SHARED
            else -> null
        }
        if (refusal != ThemeRefusal.TOO_SOON) recent.addLast(now)
        sink.theme(id, if (refusal == null && pack != null) ThemeReply.Content(pack) else ThemeReply.Refused(refusal ?: ThemeRefusal.NOT_SHARED))
    }

    /** Host only, in any phase: whether TVs may [watch]. Off to begin with; switching it off sends them away. */
    fun setTvView(playerId: String, on: Boolean): Unit = synchronized(lock) {
        if (closed || solo || playerId != hostId || on == tvView) return
        lastActivityAt = clock()
        tvView = on
        if (!on) dismissSpectators(TvClosed.OFF, null)
        broadcast()
    }

    /**
     * Host only, in any phase: whether people may play in a browser. Off to begin with. Switching it off ends the connections
     * of those who do, as if they had dropped out: during a game they keep their place, for when it is on again.
     */
    fun setWebPlay(playerId: String, on: Boolean): Unit = synchronized(lock) {
        if (closed || solo || playerId != hostId || on == webPlay) return
        lastActivityAt = clock()
        webPlay = on
        val leaving = if (on) emptyList() else players.values.filter { it.web && it.connected }
        for (p in leaving) {
            p.sink?.closed(WEB_CLOSED)
            p.sink = null
        }
        // Tells the others as well.
        if (leaving.isEmpty()) broadcast() else leaving.forEach(::detach)
    }

    /**
     * Lets a TV look on. It takes no seat, does not keep the room open and has no say in anything.
     * @return null when it may, in which case [Spectator.changed] has been called; otherwise why not
     */
    fun watch(spectator: Spectator): TvClosed? = synchronized(lock) {
        when {
            closed -> TvClosed.ENDED
            !tvView -> TvClosed.OFF
            spectators.size >= MAX_SPECTATORS -> TvClosed.FULL
            else -> {
                spectators += spectator
                spectator.changed()
                null
            }
        }
    }

    fun unwatch(spectator: Spectator) {
        synchronized(lock) { spectators -= spectator }
    }

    /** What a TV should show right now. Null before anyone has joined. */
    fun tvFrame(joinAddresses: List<String> = emptyList()): TvFrame? = tvFrames.frame(joinAddresses)

    /** Host only, from LOBBY. Questions beyond the configured count are tie-break reserves; see `GameSession.startGame`. */
    fun startGame(playerId: String, config: GameConfig, questions: List<GameQuestion>): Unit = synchronized(lock) {
        if (closed || playerId != hostId || phase != RoomPhase.LOBBY || questions.isEmpty()) return
        lastActivityAt = clock()
        wasPlayed = true
        val settled = settle(config)
        this.config = settled
        val regular = questions.take(config.questionCount.coerceIn(1, GameConfig.MAX_QUESTIONS))
        val reserves = if (settled.tieBreak) questions.drop(regular.size).take(GameConfig.MAX_TIE_BREAKS) else emptyList()
        this.questions = (regular + reserves).map(::playable)
        regularCount = regular.size
        contenders = emptySet()
        summary = GameSummary(
            config = settled,
            packNames = regular.map { it.packName }.distinct(),
            totalQuestions = regular.size,
        )
        for (p in players.values) {
            p.score = 0
            p.streak = 0
            p.correctCount = 0
        }
        openQuestion(0)
    }

    /**
     * During QUESTION: lock in [answer]. The first answer wins; blanks are ignored, and so is anything sent
     * during the lead-in or by a player who is not in the tie-break being played.
     * @param questionIndex the question the player was looking at, so a late message cannot land on the next one
     */
    fun submitAnswer(playerId: String, answer: String, questionIndex: Int? = null): Unit = synchronized(lock) {
        if (closed || phase != RoomPhase.QUESTION || !accepting) return
        if (questionIndex != null && questionIndex != index) return
        val player = players[playerId] ?: return
        val text = answer.trim().take(MAX_ANSWER_LENGTH)
        if (player.answer != null || text.isEmpty() || !canAnswer(player)) return
        lastActivityAt = clock()
        val elapsed = (clock() - startedAt).coerceAtLeast(0)
        player.answer = text
        player.answerMs = if (durationMs > 0) elapsed.coerceAtMost(durationMs) else elapsed
        if (everyoneConnectedAnswered()) endRound() else broadcast()
    }

    /** Host only: how long the clock of a timed question should wait. See `GameSession.setLeadIn`. */
    fun setLeadIn(playerId: String, questionIndex: Int, ms: Long): Unit = synchronized(lock) {
        if (closed || solo || playerId != hostId) return
        val inGame = phase == RoomPhase.QUESTION || phase == RoomPhase.REVEAL
        if (phase == RoomPhase.QUESTION && questionIndex == index) {
            if (accepting) return
            val now = clock()
            val usual = leadIn(questions[index].question.prompt)
            val due = (now + ms.coerceIn(0, Pacing.MAX_SPOKEN_LEAD_IN_MS))
                .coerceIn(openedAt + usual, openedAt + maxOf(usual, Pacing.MAX_SPOKEN_LEAD_IN_MS))
            if (due <= now) {
                startClock()
            } else if (due != startedAt) {
                startedAt = due
                schedule(due - now) { startClock() }
                broadcast()
            }
        } else if (questionIndex in (if (inGame) index + 1 else 0) until GameConfig.MAX_QUESTIONS + GameConfig.MAX_TIE_BREAKS) {
            if (ms > 0) requestedLeadIns[questionIndex] = ms else requestedLeadIns -= questionIndex
        }
    }

    /** Host only, during REVEAL: the next question (or tie-break), or FINISHED after the last. */
    fun next(playerId: String): Unit = synchronized(lock) {
        if (closed || playerId != hostId || phase != RoomPhase.REVEAL) return
        lastActivityAt = clock()
        advance()
    }

    /** Host only, from any phase but LOBBY: abandon or wrap up the game. Players who dropped out are removed. */
    fun backToLobby(playerId: String): Unit = synchronized(lock) {
        if (closed || playerId != hostId || phase == RoomPhase.LOBBY) return
        lastActivityAt = clock()
        cancelTimer()
        phase = RoomPhase.LOBBY
        questions = emptyList()
        requestedLeadIns.clear()
        players.values.removeAll { !it.connected && it.id != hostId }
        for (p in players.values) {
            p.answer = null
            p.answerMs = null
            p.lastRound = null
            p.streak = 0
        }
        broadcast()
    }

    /** Closes the room for everyone. Idempotent. */
    fun close(message: String?): Unit = synchronized(lock) {
        if (closed) return
        closed = true
        closedMessage = message
        unaware = droppedAt.filter { (id, at) -> id != hostId && clock() - at <= RETURN_WINDOW_MS }.keys.toSet()
        cancelTimer()
        hostGrace?.cancel()
        hostGrace = null
        for (p in players.values) {
            p.sink?.closed(message)
            p.sink = null
        }
        dismissSpectators(TvClosed.ENDED, message)
        onClosed(this)
    }

    // ---- everything below runs with the lock held ----

    private fun dismissSpectators(reason: TvClosed, message: String?) {
        for (spectator in spectators) spectator.closed(reason, message)
        spectators.clear()
    }

    private fun detach(player: Player) {
        player.sink = null
        if (player.id == hostId) {
            if (solo) {
                close(null)
                return
            }
            hostGrace?.cancel()
            hostGrace = scope.launch {
                delay(hostGraceMs)
                synchronized(lock) {
                    if (!closed && players[hostId]?.connected == false) close(HOST_GONE)
                }
            }
        } else if (phase == RoomPhase.LOBBY) {
            players.remove(player.id)
        }
        if (phase == RoomPhase.QUESTION && everyoneConnectedAnswered()) endRound() else broadcast()
    }

    /** [config] with every value this room will actually play by. */
    private fun settle(config: GameConfig): GameConfig = config.copy(
        secondsPerQuestion = when {
            config.secondsPerQuestion > 0 -> config.secondsPerQuestion.coerceAtMost(MAX_SECONDS_PER_QUESTION)
            solo -> 0
            else -> GameConfig.DEFAULT_SECONDS // multiplayer is always timed
        },
        // Multiplayer-only settings: a solo player always moves on when ready, and has nobody to tie with.
        autoAdvanceSeconds = if (solo) 0 else config.autoAdvanceSeconds.coerceIn(0, MAX_AUTO_ADVANCE_SECONDS),
        tieBreak = config.tieBreak && !solo,
    )

    private fun openQuestion(i: Int) {
        index = i
        phase = RoomPhase.QUESTION
        for (p in players.values) {
            p.answer = null
            p.answerMs = null
            p.lastRound = null
        }
        eligible = if (inTieBreak) contenders else emptySet()
        durationMs = Pacing.durationMs(config?.secondsPerQuestion ?: 0, questions[i].kind)
        advanceAt = 0
        openedAt = clock()
        val usual = leadIn(questions[i].question.prompt)
        val requested = requestedLeadIns.remove(i)?.coerceAtMost(Pacing.MAX_SPOKEN_LEAD_IN_MS) ?: 0
        val readingMs = if (durationMs > 0) maxOf(usual, requested) else 0
        if (readingMs > 0) {
            accepting = false
            startedAt = clock() + readingMs
            schedule(readingMs) { startClock() }
            broadcast()
        } else {
            startClock()
        }
    }

    /** Answers open, and in a timed game the countdown begins. */
    private fun startClock() {
        accepting = true
        startedAt = clock()
        if (durationMs > 0) schedule(durationMs) { endRound() } else cancelTimer()
        broadcast()
    }

    private val inTieBreak: Boolean get() = index >= regularCount

    private fun canAnswer(player: Player): Boolean = eligible.isEmpty() || player.id in eligible

    /**
     * True when at least one player who may answer is connected and none of those players is still thinking.
     * Also when the host has removed everyone who was in the tie-break: there is nobody left to wait for.
     */
    private fun everyoneConnectedAnswered(): Boolean {
        if (players.values.none(::canAnswer)) return true
        val awaited = players.values.filter { it.connected && canAnswer(it) }
        return awaited.isNotEmpty() && awaited.all { it.answer != null }
    }

    private fun endRound() {
        if (phase != RoomPhase.QUESTION) return
        cancelTimer()
        if (inTieBreak) scoreTieBreak() else scoreRound()
        phase = RoomPhase.REVEAL
        val autoMs = (config?.autoAdvanceSeconds ?: 0) * 1000L
        if (autoMs > 0) {
            advanceAt = clock() + autoMs
            schedule(autoMs) { advance() }
        }
        broadcast()
    }

    private fun scoreRound() {
        val current = questions[index]
        for (p in players.values) {
            val answer = p.answer
            val result = Scoring.score(
                difficulty = current.question.difficulty,
                correct = answer != null && isCorrect(current, answer),
                answer = answer,
                answerMs = p.answerMs,
                durationMs = durationMs,
                priorStreak = p.streak,
            )
            p.lastRound = result
            if (result.correct) {
                p.score += result.points
                p.streak += 1
                p.correctCount += 1
            } else {
                p.streak = 0
            }
        }
    }

    /** A round that some contenders get right and others miss knocks the latter out; any other changes nothing. */
    private fun scoreTieBreak() {
        val current = questions[index]
        val playing = players.values.filter { it.id in contenders }
        val right = playing.filter { p -> p.answer?.let { isCorrect(current, it) } == true }
        val decisive = right.isNotEmpty() && right.size < playing.size
        for (p in playing) {
            val correct = p in right
            val points = if (decisive && correct) Scoring.TIE_BREAK_POINTS else 0
            p.lastRound = RoundResult(correct = correct, answer = p.answer, points = points, answerMs = p.answerMs)
            p.score += points
        }
        if (decisive) contenders = right.mapTo(LinkedHashSet()) { it.id }
    }

    /** Who is level at the top: everyone with the highest score or, once a tie-break is on, whoever it has left in. */
    private fun tiedForFirst(): List<Player> {
        if (inTieBreak) return players.values.filter { it.id in contenders }
        val best = players.values.maxOfOrNull { it.score }
        return players.values.filter { it.score == best }
    }

    /** True when first place is undecided and there is a reserve question to decide it with. */
    private fun tieBreakPossible(): Boolean =
        index + 1 in regularCount until questions.size && tiedForFirst().size > 1

    /** Players who dropped out stay in the tie (they may be back in time) but do not keep one going by themselves. */
    private fun tieBreakNext(): Boolean = tieBreakPossible() && tiedForFirst().count { it.connected } > 1

    private fun advance() {
        if (phase != RoomPhase.REVEAL) return
        cancelTimer()
        if (index + 1 < regularCount) {
            openQuestion(index + 1)
        } else if (tieBreakNext()) {
            contenders = tiedForFirst().mapTo(LinkedHashSet()) { it.id }
            openQuestion(index + 1)
        } else {
            if (inTieBreak && tieBreakPossible()) {
                // Another question was due but the opponents have gone: whoever is still here wins.
                tiedForFirst().singleOrNull { it.connected }?.let { it.score += Scoring.TIE_BREAK_POINTS }
            }
            phase = RoomPhase.FINISHED
            broadcast()
        }
    }

    private fun isCorrect(q: GameQuestion, answer: String): Boolean = when (q.kind) {
        QuestionKind.MULTIPLE_CHOICE -> answer == q.question.answer.trim()
        QuestionKind.FILL_IN -> AnswerMatcher.matches(answer, q.question)
    }

    /** Repairs a multiple-choice question that arrived without usable options, so it can always be answered. */
    private fun playable(q: GameQuestion): GameQuestion = when {
        q.kind == QuestionKind.FILL_IN -> q.copy(options = emptyList())
        q.options.size >= 2 && q.question.answer in q.options -> q
        else -> q.copy(
            options = (q.question.distractors + q.question.answer).distinct().shuffled(Random(q.question.id.hashCode())),
        )
    }

    private fun schedule(delayMs: Long, action: () -> Unit) {
        timer?.cancel()
        val token = ++timerToken
        timer = scope.launch {
            delay(delayMs)
            synchronized(lock) {
                // The token guards against a timer that fired just as the phase moved on without it.
                if (!closed && token == timerToken) action()
            }
        }
    }

    private fun cancelTimer() {
        timerToken++
        timer?.cancel()
        timer = null
    }

    private fun uniqueName(requested: String): String {
        val clean = PlayerNames.clean(requested, MAX_NAME_LENGTH).ifEmpty { "Player" }
        val taken = players.values.map { it.name.lowercase() }.toSet()
        if (clean.lowercase() !in taken) return clean
        var n = 2
        while (true) {
            val suffix = " $n"
            val candidate = PlayerNames.clean(clean, MAX_NAME_LENGTH - suffix.length).ifEmpty { "Player" } + suffix
            if (candidate.lowercase() !in taken) return candidate
            n++
        }
    }

    private fun broadcast() {
        if (closed) return
        val now = clock()
        val showResults = phase == RoomPhase.REVEAL || phase == RoomPhase.FINISHED
        val inRound = phase == RoomPhase.QUESTION || phase == RoomPhase.REVEAL
        val states = players.values.map { p ->
            PlayerState(
                id = p.id,
                name = p.name,
                connected = p.connected,
                score = p.score,
                streak = p.streak,
                correctCount = p.correctCount,
                answered = inRound && p.answer != null,
                lastRound = if (showResults) p.lastRound else null,
                web = p.web,
            )
        }
        val round = if (inRound) roundState(now) else null
        val sharing = if (solo) null else shared.values.map { it.summary }
        val game = if (inRound && inTieBreak) summary?.copy(totalQuestions = index + 1) else summary
        // As it looks to nobody in particular; each player gets their own copy.
        val room = RoomSnapshot(
            roomCode = roomCode,
            phase = phase,
            youId = "",
            hostId = hostId,
            players = states,
            game = game,
            round = round,
            solo = solo,
            planned = if (phase == RoomPhase.LOBBY) planned else null,
            sharedThemes = sharing,
            tvView = if (solo) null else tvView,
            webPlay = if (solo) null else webPlay,
        )
        if (!solo) tvFrames.record(room)
        for (p in players.values) p.sink?.snapshot(room.copy(youId = p.id, round = round?.copy(yourAnswer = p.answer)))
        for (spectator in spectators) spectator.changed()
    }

    private fun roundState(now: Long): RoundState {
        val q = questions[index]
        val reveal = if (phase == RoomPhase.REVEAL) {
            RevealState(
                correctAnswer = q.question.answer,
                explanation = q.question.explanation,
                // Never 0 while the timer is pending: 0 means "waiting for the host".
                autoAdvanceMs = if (advanceAt > 0) (advanceAt - now).coerceAtLeast(1) else 0,
                tieBreakNext = tieBreakNext(),
            )
        } else {
            null
        }
        val reading = phase == RoomPhase.QUESTION && !accepting
        return RoundState(
            index = index,
            prompt = q.question.prompt,
            kind = q.kind,
            options = if (reading) emptyList() else q.options,
            packId = q.packId,
            packName = q.packName,
            difficulty = q.question.difficulty,
            durationMs = durationMs,
            remainingMs = if (phase == RoomPhase.QUESTION && durationMs > 0) {
                (startedAt + durationMs - now).coerceIn(0, durationMs)
            } else {
                0
            },
            reveal = reveal,
            questionId = q.question.id,
            // Never 0 before the clock has really started: 0 means "answers are open".
            leadInMs = if (reading) (startedAt - now).coerceAtLeast(1) else 0,
            tieBreak = inTieBreak,
            tieBreakNumber = if (inTieBreak) index - regularCount + 1 else 0,
            eligiblePlayerIds = eligible.toList(),
        )
    }

    companion object {
        const val HOST_GRACE_MS = 45_000L
        const val MAX_NAME_LENGTH = 16
        const val ENDED = "This game has ended"
        const val HOST_LEFT = "The host ended the game"
        const val HOST_GONE = "The host lost connection, so the game has ended"

        /** A television, a laptop and a couple to spare. */
        const val MAX_SPECTATORS = 4

        const val REMOVED = "The host removed you from the game"
        const val WEB_CLOSED = "This game isn’t open to web browsers. Ask the host to switch on “Play in a browser”."
        internal const val MAX_REMOVED = 32

        /** Each player may ask for this many themes per [THEME_REQUEST_WINDOW_MS]: all of them, and a few again. */
        internal const val THEME_REQUESTS = ThemeSharing.MAX_THEMES + 5
        internal const val THEME_REQUEST_WINDOW_MS = 60_000L
        private const val MAX_LISTED_QUESTIONS = 100_000

        /** A little longer than an app keeps trying to reconnect. */
        private const val RETURN_WINDOW_MS = 25_000L
        private const val MAX_ID_LENGTH = 64
        private const val MAX_ANSWER_LENGTH = 120
        private const val MAX_SECONDS_PER_QUESTION = 300
        private const val MAX_AUTO_ADVANCE_SECONDS = 60
    }
}
