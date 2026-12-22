package io.github.huh12312.travelingtrivia.core.score

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.session.RoundResult

/**
 * How a round turns into points. Pure integer arithmetic, so every device and the server agree.
 *
 * - **Base**: easy 100, medium 150, hard 200, expert 300.
 * - **Speed bonus** (timed games only): up to +50% of base, linear in the fraction of the question's
 *   time that was still left when the answer arrived. Instant = +50%, at the buzzer = +0.
 * - **Streak bonus**: +10% of base for each correct answer in a row *before* this one, capped at +50%
 *   (five or more in a row).
 * - A wrong answer or no answer scores 0 and resets the streak.
 *
 * **Tie-break questions** are outside all of this. When one splits the tied players, each who got it right
 * earns a flat [TIE_BREAK_POINTS]; otherwise nobody scores. Everyone in a tie-break already has the highest
 * score, so this puts the survivors strictly above those they eliminated and cannot reorder anyone else.
 * Streaks and correct-answer counts are left alone.
 */
object Scoring {
    const val MAX_SPEED_BONUS_PERCENT = 50
    const val STREAK_STEP_PERCENT = 10
    const val MAX_STREAK_BONUS_PERCENT = 50
    const val TIE_BREAK_POINTS = 10

    fun basePoints(difficulty: Difficulty): Int = when (difficulty) {
        Difficulty.EASY -> 100
        Difficulty.MEDIUM -> 150
        Difficulty.HARD -> 200
        Difficulty.EXPERT -> 300
    }

    /** [durationMs] 0 means untimed: no speed bonus. */
    fun speedBonus(base: Int, answerMs: Long, durationMs: Long): Int {
        if (durationMs <= 0) return 0
        val remaining = (durationMs - answerMs).coerceIn(0, durationMs)
        return (base.toLong() * MAX_SPEED_BONUS_PERCENT * remaining / (100 * durationMs)).toInt()
    }

    /** [priorStreak] is the number of consecutive correct answers before this round. */
    fun streakBonus(base: Int, priorStreak: Int): Int {
        val percent = (priorStreak.coerceAtLeast(0) * STREAK_STEP_PERCENT).coerceAtMost(MAX_STREAK_BONUS_PERCENT)
        return base * percent / 100
    }

    /**
     * The result of one player's round.
     * @param answer what the player submitted, or null if they did not answer
     * @param answerMs how long they took, or null if they did not answer
     * @param durationMs the time allowed for the question; 0 = untimed
     */
    fun score(
        difficulty: Difficulty,
        correct: Boolean,
        answer: String?,
        answerMs: Long?,
        durationMs: Long,
        priorStreak: Int,
    ): RoundResult {
        if (!correct || answer == null) return RoundResult(correct = false, answer = answer, answerMs = answerMs)
        val base = basePoints(difficulty)
        val speed = speedBonus(base, answerMs ?: durationMs, durationMs)
        val streak = streakBonus(base, priorStreak)
        return RoundResult(
            correct = true,
            answer = answer,
            points = base + speed + streak,
            speedBonus = speed,
            streakBonus = streak,
            answerMs = answerMs,
        )
    }
}
