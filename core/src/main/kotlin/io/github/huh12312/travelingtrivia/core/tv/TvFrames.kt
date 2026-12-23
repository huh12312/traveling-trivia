package io.github.huh12312.travelingtrivia.core.tv

import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.session.GameSummary
import io.github.huh12312.travelingtrivia.core.session.PlayerState
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.RoundState

/**
 * Turns the snapshots of one room into [TvFrame]s. Feed it every snapshot with [record], whoever's they are: it takes
 * nothing personal from them. [frame] can be asked for at any time and is always up to date. Thread-safe.
 *
 * @param clock monotonic milliseconds
 */
class TvFrames(private val clock: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private var room: RoomSnapshot? = null
    private var recordedAt = 0L

    /** When the current reveal or the final results came up. */
    private var shownAt = 0L
    private val log = RoundLog()

    @Synchronized
    fun record(snapshot: RoomSnapshot) {
        val now = clock()
        val before = room
        val sameReveal = before != null && before.phase == snapshot.phase && before.round?.index == snapshot.round?.index
        if (!sameReveal) shownAt = now
        room = snapshot.copy(round = snapshot.round?.copy(yourAnswer = null))
        recordedAt = now
        log.record(snapshot)
    }

    /** Null until the first [record]. */
    @Synchronized
    fun frame(joinAddresses: List<String> = emptyList()): TvFrame? {
        val room = room ?: return null
        val awards = if (room.phase == RoomPhase.FINISHED) TvAwards.of(room.players, log.rounds, room.game?.totalQuestions ?: 0) else emptyList()
        return build(room, awards, recordedAt - shownAt).copy(joinAddresses = joinAddresses).aged(clock() - recordedAt)
    }

    private fun build(room: RoomSnapshot, awards: List<TvAward>, shownMs: Long): TvFrame {
        val round = room.round
        // Everything about answers hangs on this one condition.
        val reveal = if (room.phase == RoomPhase.REVEAL) round?.reveal else null
        val revealed = reveal != null
        val lobby = room.phase == RoomPhase.LOBBY
        val options = round?.options.orEmpty()
        val looks = TvLooks.assign(room.players.map { it.id to it.name })
        val ranks = ranks(room.players) { it.score }
        val before = if (revealed) ranks(room.players) { it.score - (it.lastRound?.points ?: 0) } else ranks

        return TvFrame(
            phase = room.phase,
            roomCode = room.roomCode,
            game = (if (lobby) room.planned else room.game)?.let { game(it, room) },
            players = room.players.map { p ->
                val look = looks.getValue(p.id)
                TvPlayer(
                    id = p.id,
                    name = p.name,
                    color = look.color,
                    letters = look.letters,
                    host = p.id == room.hostId,
                    connected = p.connected,
                    playing = round?.canAnswer(p.id) ?: true,
                    answered = p.answered,
                    score = if (lobby) 0 else p.score,
                    rank = if (lobby) 1 else ranks.getValue(p.id),
                    previousRank = if (lobby) 1 else before.getValue(p.id),
                    streak = p.streak,
                    correctCount = if (lobby) 0 else p.correctCount,
                    result = if (!revealed) null else p.lastRound?.let { r ->
                        TvResult(
                            correct = r.correct,
                            answered = r.answer != null,
                            points = r.points,
                            speedBonus = r.speedBonus,
                            streakBonus = r.streakBonus,
                            option = r.answer?.let { indexIn(options, it) },
                        )
                    },
                )
            },
            question = round?.let { question(it, room.game) },
            reveal = reveal?.let {
                TvReveal(
                    answer = it.correctAnswer.cut(MAX_ANSWER),
                    option = indexIn(options, it.correctAnswer),
                    explanation = it.explanation.cut(MAX_TEXT),
                    shownMs = shownMs,
                    autoAdvanceMs = it.autoAdvanceMs,
                    tieBreakNext = it.tieBreakNext,
                )
            },
            results = if (room.phase == RoomPhase.FINISHED) TvResults(awards, shownMs) else null,
        )
    }

    private fun question(round: RoundState, game: GameSummary?) = TvQuestion(
        number = round.index + 1,
        count = game?.totalQuestions ?: (round.index + 1),
        tieBreak = round.tieBreakNumber,
        theme = round.packName.cut(MAX_NAME),
        difficulty = round.difficulty,
        prompt = round.prompt.cut(MAX_TEXT),
        kind = round.kind,
        options = if (round.kind == QuestionKind.FILL_IN) emptyList() else round.options.take(MAX_OPTIONS).map { it.cut(MAX_ANSWER) },
        leadInMs = round.leadInMs,
        durationMs = round.durationMs,
        remainingMs = round.remainingMs,
    )

    private fun game(summary: GameSummary, room: RoomSnapshot) = TvGame(
        themes = summary.packNames.take(MAX_THEMES).map { it.cut(MAX_NAME) },
        themeCount = summary.packNames.size,
        // While a tie-break is on, the summary counts it too.
        questionCount = room.round?.let { r -> if (r.tieBreakNumber > 0) r.index + 1 - r.tieBreakNumber else null } ?: summary.totalQuestions,
        difficulties = summary.config.difficulties.sorted(),
        answerMode = summary.config.answerMode,
        secondsPerQuestion = summary.config.secondsPerQuestion,
    )

    private fun indexIn(options: List<String>, answer: String): Int? =
        options.take(MAX_OPTIONS).indexOfFirst { it.trim() == answer.trim() }.takeIf { it >= 0 }

    /** Highest first; players level on points share a rank. */
    private fun ranks(players: List<PlayerState>, scoreOf: (PlayerState) -> Int): Map<String, Int> =
        players.associate { p -> p.id to 1 + players.count { scoreOf(it) > scoreOf(p) } }

    companion object {
        const val MAX_THEMES = 8

        /*
         * A pack that passes `PackValidator` stays well within these. They are here because a room plays whatever its
         * host sends, and a frame has to fit in a Cast message regardless.
         */
        private const val MAX_TEXT = 400
        private const val MAX_ANSWER = 120
        private const val MAX_NAME = 60
        private const val MAX_OPTIONS = 6

        private fun String.cut(max: Int): String {
            if (length <= max) return this
            val end = if (this[max - 2].isHighSurrogate()) max - 2 else max - 1
            return take(end) + "…"
        }
    }
}
