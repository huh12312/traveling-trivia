package io.github.huh12312.travelingtrivia.game

import io.github.huh12312.travelingtrivia.core.session.PlayerState
import kotlin.math.roundToInt

enum class AwardKind { MOST_CORRECT, FASTEST, LONGEST_STREAK }

/**
 * One award on the results screen. [winners] holds more than one player when they are level.
 * [value] is a number of answers, a number in a row or, for [AwardKind.FASTEST], tenths of a second.
 */
data class Award(val kind: AwardKind, val winners: List<PlayerState>, val value: Int)

/**
 * The end-of-game awards. The room only reports each player's latest round, so speed and streaks come from the
 * [ReviewEntry] log this device kept. Tie-breaks do not count towards any award.
 */
object Awards {
    /** One lucky answer is not a streak. */
    const val MIN_STREAK = 2

    /**
     * @param totalQuestions regular questions in the game. A device that missed some of them (it joined late)
     *   cannot know who was fastest or had the longest streak, so it leaves those two out rather than guess.
     */
    fun of(players: List<PlayerState>, log: List<ReviewEntry>, totalQuestions: Int): List<Award> {
        if (players.size < 2) return emptyList()
        val rounds = log.filter { it.tieBreakNumber == 0 }.sortedBy { it.index }
        val seen = rounds.map { it.index }.toSet()
        val complete = totalQuestions > 0 && (0 until totalQuestions).all { it in seen }
        return listOfNotNull(
            best(AwardKind.MOST_CORRECT, players, highest = true) { p -> p.correctCount.takeIf { it > 0 } },
            if (complete) best(AwardKind.FASTEST, players, highest = false) { meanTenths(it.id, rounds) } else null,
            if (complete) best(AwardKind.LONGEST_STREAK, players, highest = true) { p -> longestStreak(p.id, rounds).takeIf { it >= MIN_STREAK } } else null,
        )
    }

    private fun best(kind: AwardKind, players: List<PlayerState>, highest: Boolean, valueOf: (PlayerState) -> Int?): Award? {
        val scored = players.mapNotNull { p -> valueOf(p)?.let { p to it } }
        val top = (if (highest) scored.maxOfOrNull { it.second } else scored.minOfOrNull { it.second }) ?: return null
        return Award(kind, scored.filter { it.second == top }.map { it.first }, top)
    }

    /** Mean time over correct answers, in the tenths of a second it is shown in, so equal-looking times share the award. */
    fun meanTenths(playerId: String, rounds: List<ReviewEntry>): Int? {
        val times = rounds.mapNotNull { r -> r.results[playerId]?.takeIf { it.correct }?.answerMs }
        return if (times.isEmpty()) null else (times.average() / 100).roundToInt()
    }

    fun longestStreak(playerId: String, rounds: List<ReviewEntry>): Int {
        var run = 0
        var best = 0
        for (r in rounds) {
            run = if (r.results[playerId]?.correct == true) run + 1 else 0
            best = maxOf(best, run)
        }
        return best
    }
}
