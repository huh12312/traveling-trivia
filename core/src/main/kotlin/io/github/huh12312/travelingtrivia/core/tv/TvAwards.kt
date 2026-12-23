package io.github.huh12312.travelingtrivia.core.tv

import io.github.huh12312.travelingtrivia.core.session.PlayerState
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.RoundResult
import kotlin.math.roundToInt

/** Every player's result in each revealed round of the current game. The app's `GameLog`, less what only a review needs. */
internal class RoundLog {
    class Round(val index: Int, val tieBreak: Boolean, val results: Map<String, RoundResult>)

    var rounds: List<Round> = emptyList()
        private set

    /** The next round belongs to another game. */
    private var over = false
    private var last: RoomSnapshot? = null

    fun record(room: RoomSnapshot) {
        if (room.phase == RoomPhase.LOBBY || room.phase == RoomPhase.FINISHED) over = true
        val round = room.round ?: return
        // A session that was offline for a while can have missed the lobby in between.
        if (over || last?.let { startedAfresh(it, room) } == true) {
            rounds = emptyList()
            over = false
        }
        last = room
        if (room.phase != RoomPhase.REVEAL || rounds.any { it.index == round.index }) return
        rounds += Round(round.index, round.tieBreakNumber > 0, room.players.mapNotNull { p -> p.lastRound?.let { p.id to it } }.toMap())
    }

    /** Within one game questions only move forward, scores only rise and the settings stay put. */
    private fun startedAfresh(before: RoomSnapshot, now: RoomSnapshot): Boolean {
        val old = before.round ?: return false
        val new = now.round ?: return false
        val scores = before.players.associate { it.id to it.score }
        return new.index < old.index ||
            new.index == old.index && (new.questionId != old.questionId || new.prompt != old.prompt || old.reveal != null && new.reveal == null) ||
            now.game?.config != before.game?.config || now.game?.packNames != before.game?.packNames ||
            now.players.any { p -> scores[p.id]?.let { p.score < it } == true }
    }
}

/**
 * The end-of-game awards, by the same rules as the app's `Awards`: ties share, tie-break questions do not count, and the
 * two that need every round are left out when some were missed.
 */
internal object TvAwards {
    private const val MIN_STREAK = 2

    fun of(players: List<PlayerState>, log: List<RoundLog.Round>, totalQuestions: Int): List<TvAward> {
        if (players.size < 2) return emptyList()
        val rounds = log.filter { !it.tieBreak }.sortedBy { it.index }
        val complete = totalQuestions > 0 && rounds.map { it.index } == (0 until totalQuestions).toList()
        return listOfNotNull(
            best(TvAwardKind.MOST_CORRECT, players, highest = true) { p -> p.correctCount.takeIf { it > 0 } },
            if (complete) best(TvAwardKind.FASTEST, players, highest = false) { meanTenths(it.id, rounds) } else null,
            if (complete) best(TvAwardKind.LONGEST_STREAK, players, highest = true) { p -> longestStreak(p.id, rounds).takeIf { it >= MIN_STREAK } } else null,
        )
    }

    private fun best(kind: TvAwardKind, players: List<PlayerState>, highest: Boolean, valueOf: (PlayerState) -> Int?): TvAward? {
        val scored = players.mapNotNull { p -> valueOf(p)?.let { p.id to it } }
        val top = (if (highest) scored.maxOfOrNull { it.second } else scored.minOfOrNull { it.second }) ?: return null
        return TvAward(kind, scored.filter { it.second == top }.map { it.first }, top)
    }

    private fun meanTenths(playerId: String, rounds: List<RoundLog.Round>): Int? {
        val times = rounds.mapNotNull { r -> r.results[playerId]?.takeIf { it.correct }?.answerMs }
        return if (times.isEmpty()) null else (times.average() / 100).roundToInt()
    }

    private fun longestStreak(playerId: String, rounds: List<RoundLog.Round>): Int {
        var run = 0
        var best = 0
        for (r in rounds) {
            run = if (r.results[playerId]?.correct == true) run + 1 else 0
            best = maxOf(best, run)
        }
        return best
    }
}
