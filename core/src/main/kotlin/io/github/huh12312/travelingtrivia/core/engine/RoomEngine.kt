package io.github.huh12312.travelingtrivia.core.engine

import io.github.huh12312.travelingtrivia.core.match.AnswerMatcher
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.score.Scoring
import io.github.huh12312.travelingtrivia.core.session.GameSummary
import io.github.huh12312.travelingtrivia.core.session.PlayerState
import io.github.huh12312.travelingtrivia.core.session.RevealState
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.RoundResult
import io.github.huh12312.travelingtrivia.core.session.RoundState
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
 * @param hostGraceMs how long a multiplayer room survives without its host before closing for everyone
 * @param onClosed called once, after the room has closed and every sink has been told
 */
class RoomEngine(
    private val scope: CoroutineScope,
    val roomCode: String,
    private val solo: Boolean = false,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val hostGraceMs: Long = HOST_GRACE_MS,
    private val onClosed: (RoomEngine) -> Unit = {},
) {
    /** One player's connection. Called with the engine lock held: hand off quickly, never block. */
    interface Sink {
        fun snapshot(room: RoomSnapshot)

        /** Terminal: this sink will not be called again. [message] is for the player, null for a normal leave. */
        fun closed(message: String?)
    }

    sealed interface JoinResult {
        /** [name] is the display name actually given, after trimming and de-duplication. */
        data class Joined(val playerId: String, val name: String) : JoinResult
        data class Rejected(val message: String) : JoinResult
    }

    private class Player(val id: String, val name: String, var sink: Sink?) {
        var score = 0
        var streak = 0
        var correctCount = 0
        var answer: String? = null
        var answerMs: Long? = null
        var lastRound: RoundResult? = null
        val connected: Boolean get() = sink != null
    }

    private val lock = Any()
    private val players = LinkedHashMap<String, Player>()
    private var hostId: String = ""
    private var phase = RoomPhase.LOBBY
    private var summary: GameSummary? = null
    private var config: GameConfig? = null
    private var questions: List<GameQuestion> = emptyList()
    private var index = 0
    private var startedAt = 0L
    private var durationMs = 0L
    private var advanceAt = 0L

    private var timer: Job? = null
    private var timerToken = 0
    private var hostGrace: Job? = null
    private var closed = false
    private var lastActivityAt = clock()

    val isClosed: Boolean get() = synchronized(lock) { closed }
    val playerCount: Int get() = synchronized(lock) { players.size }

    /** Milliseconds since a player last did anything in this room. */
    fun idleMs(): Long = synchronized(lock) { clock() - lastActivityAt }

    /**
     * Adds a player, or reattaches one who was here before (same [playerId]): their score is restored,
     * they are marked connected, and any previous connection of theirs is closed.
     */
    fun join(playerId: String, name: String, sink: Sink): JoinResult = synchronized(lock) {
        if (closed) return JoinResult.Rejected("This game has ended")
        if (playerId.isBlank() || playerId.length > MAX_ID_LENGTH) return JoinResult.Rejected("Could not join this game")
        lastActivityAt = clock()

        val existing = players[playerId]
        if (existing != null) {
            val old = existing.sink
            if (old != null && old !== sink) old.closed("You joined this game from somewhere else")
            existing.sink = sink
            if (playerId == hostId) {
                hostGrace?.cancel()
                hostGrace = null
            }
            broadcast()
            return JoinResult.Joined(playerId, existing.name)
        }

        val capacity = if (solo) 1 else GameConfig.MAX_PLAYERS
        if (players.size >= capacity) return JoinResult.Rejected("This room is full (${GameConfig.MAX_PLAYERS} players)")

        val player = Player(playerId, uniqueName(name), sink)
        players[playerId] = player
        if (hostId.isEmpty()) hostId = playerId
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

    /** Host only, from LOBBY. */
    fun startGame(playerId: String, config: GameConfig, questions: List<GameQuestion>): Unit = synchronized(lock) {
        if (closed || playerId != hostId || phase != RoomPhase.LOBBY || questions.isEmpty()) return
        lastActivityAt = clock()
        val seconds = when {
            config.secondsPerQuestion > 0 -> config.secondsPerQuestion.coerceAtMost(MAX_SECONDS_PER_QUESTION)
            solo -> 0
            else -> GameConfig.DEFAULT_SECONDS // multiplayer is always timed
        }
        val settled = config.copy(
            secondsPerQuestion = seconds,
            // A multiplayer-only setting: a solo player always moves on when ready.
            autoAdvanceSeconds = if (solo) 0 else config.autoAdvanceSeconds.coerceIn(0, MAX_AUTO_ADVANCE_SECONDS),
        )
        this.config = settled
        this.questions = questions.take(GameConfig.MAX_QUESTIONS).map(::playable)
        summary = GameSummary(
            config = settled,
            packNames = this.questions.map { it.packName }.distinct(),
            totalQuestions = this.questions.size,
        )
        for (p in players.values) {
            p.score = 0
            p.streak = 0
            p.correctCount = 0
        }
        openQuestion(0)
    }

    /**
     * During QUESTION: lock in [answer]. The first answer wins; blanks are ignored.
     * @param questionIndex the question the player was looking at, so a late message cannot land on the next one
     */
    fun submitAnswer(playerId: String, answer: String, questionIndex: Int? = null): Unit = synchronized(lock) {
        if (closed || phase != RoomPhase.QUESTION) return
        if (questionIndex != null && questionIndex != index) return
        val player = players[playerId] ?: return
        val text = answer.trim().take(MAX_ANSWER_LENGTH)
        if (player.answer != null || text.isEmpty()) return
        lastActivityAt = clock()
        val elapsed = (clock() - startedAt).coerceAtLeast(0)
        player.answer = text
        player.answerMs = if (durationMs > 0) elapsed.coerceAtMost(durationMs) else elapsed
        if (everyoneConnectedAnswered()) endRound() else broadcast()
    }

    /** Host only, during REVEAL: the next question, or FINISHED after the last. */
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
        cancelTimer()
        hostGrace?.cancel()
        hostGrace = null
        for (p in players.values) {
            p.sink?.closed(message)
            p.sink = null
        }
        onClosed(this)
    }

    // ---- everything below runs with the lock held ----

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

    private fun openQuestion(i: Int) {
        index = i
        phase = RoomPhase.QUESTION
        for (p in players.values) {
            p.answer = null
            p.answerMs = null
            p.lastRound = null
        }
        startedAt = clock()
        durationMs = (config?.secondsPerQuestion ?: 0) * 1000L
        advanceAt = 0
        if (durationMs > 0) schedule(durationMs) { endRound() } else cancelTimer()
        broadcast()
    }

    /** True when at least one player is connected and none of the connected players is still thinking. */
    private fun everyoneConnectedAnswered(): Boolean {
        val connected = players.values.filter { it.connected }
        return connected.isNotEmpty() && connected.all { it.answer != null }
    }

    private fun endRound() {
        if (phase != RoomPhase.QUESTION) return
        cancelTimer()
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
        phase = RoomPhase.REVEAL
        val autoMs = (config?.autoAdvanceSeconds ?: 0) * 1000L
        if (autoMs > 0) {
            advanceAt = clock() + autoMs
            schedule(autoMs) { advance() }
        }
        broadcast()
    }

    private fun advance() {
        if (phase != RoomPhase.REVEAL) return
        cancelTimer()
        if (index + 1 < questions.size) {
            openQuestion(index + 1)
        } else {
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
        val visible = requested.take(MAX_RAW_NAME).filter { !it.isISOControl() && it !in invisible }
        val clean = shorten(visible.trim().replace(Regex("\\s+"), " "), MAX_NAME_LENGTH).ifEmpty { "Player" }
        val taken = players.values.map { it.name.lowercase() }.toSet()
        if (clean.lowercase() !in taken) return clean
        var n = 2
        while (true) {
            val suffix = " $n"
            val candidate = shorten(clean, MAX_NAME_LENGTH - suffix.length) + suffix
            if (candidate.lowercase() !in taken) return candidate
            n++
        }
    }

    /** Cuts without leaving half an emoji behind. */
    private fun shorten(text: String, length: Int): String =
        text.take(length).let { if (it.isNotEmpty() && it.last().isHighSurrogate()) it.dropLast(1) else it }.trim()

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
            )
        }
        val round = if (inRound) roundState(now) else null
        for (p in players.values) {
            val sink = p.sink ?: continue
            sink.snapshot(
                RoomSnapshot(
                    roomCode = roomCode,
                    phase = phase,
                    youId = p.id,
                    hostId = hostId,
                    players = states,
                    game = summary,
                    round = round?.copy(yourAnswer = p.answer),
                    solo = solo,
                ),
            )
        }
    }

    private fun roundState(now: Long): RoundState {
        val q = questions[index]
        val reveal = if (phase == RoomPhase.REVEAL) {
            RevealState(
                correctAnswer = q.question.answer,
                explanation = q.question.explanation,
                // Never 0 while the timer is pending: 0 means "waiting for the host".
                autoAdvanceMs = if (advanceAt > 0) (advanceAt - now).coerceAtLeast(1) else 0,
            )
        } else {
            null
        }
        return RoundState(
            index = index,
            prompt = q.question.prompt,
            kind = q.kind,
            options = q.options,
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
        )
    }

    companion object {
        const val HOST_GRACE_MS = 45_000L
        const val MAX_NAME_LENGTH = 16
        const val HOST_LEFT = "The host ended the game"
        const val HOST_GONE = "The host lost connection, so the game has ended"

        /** Zero-width and text-direction characters: a name made of these looks blank or garbles the scoreboard. */
        private val invisible = ('\u200B'..'\u200C') + ('\u200E'..'\u200F') + ('\u202A'..'\u202E') + ('\u2060'..'\u2069') + '\uFEFF'
        private const val MAX_RAW_NAME = 200
        private const val MAX_ID_LENGTH = 64
        private const val MAX_ANSWER_LENGTH = 120
        private const val MAX_SECONDS_PER_QUESTION = 300
        private const val MAX_AUTO_ADVANCE_SECONDS = 60
    }
}
