package io.github.huh12312.travelingtrivia.core.score

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.session.RoundResult
import kotlin.test.Test
import kotlin.test.assertEquals

class ScoringTest {
    @Test
    fun `base points by difficulty`() {
        assertEquals(100, Scoring.basePoints(Difficulty.EASY))
        assertEquals(150, Scoring.basePoints(Difficulty.MEDIUM))
        assertEquals(200, Scoring.basePoints(Difficulty.HARD))
        assertEquals(300, Scoring.basePoints(Difficulty.EXPERT))
    }

    @Test
    fun `speed bonus is linear in the time left and tops out at half the base`() {
        assertEquals(75, Scoring.speedBonus(150, answerMs = 0, durationMs = 20_000))
        assertEquals(56, Scoring.speedBonus(150, answerMs = 5_000, durationMs = 20_000))
        assertEquals(37, Scoring.speedBonus(150, answerMs = 10_000, durationMs = 20_000))
        assertEquals(0, Scoring.speedBonus(150, answerMs = 20_000, durationMs = 20_000))
        assertEquals(0, Scoring.speedBonus(150, answerMs = 25_000, durationMs = 20_000))
        assertEquals(75, Scoring.speedBonus(150, answerMs = -5, durationMs = 20_000))
        assertEquals(150, Scoring.speedBonus(300, answerMs = 0, durationMs = 10_000))
    }

    @Test
    fun `untimed games have no speed bonus`() {
        assertEquals(0, Scoring.speedBonus(300, answerMs = 10, durationMs = 0))
    }

    @Test
    fun `streak bonus is ten percent per prior correct answer capped at fifty`() {
        val expected = listOf(0, 20, 40, 60, 80, 100, 100, 100)
        assertEquals(expected, (0..7).map { Scoring.streakBonus(200, it) })
        assertEquals(0, Scoring.streakBonus(200, -3))
    }

    @Test
    fun `a correct answer adds base, speed and streak`() {
        val result = Scoring.score(Difficulty.HARD, correct = true, answer = "x", answerMs = 5_000, durationMs = 20_000, priorStreak = 2)
        assertEquals(RoundResult(correct = true, answer = "x", points = 315, speedBonus = 75, streakBonus = 40, answerMs = 5_000), result)
    }

    @Test
    fun `the best possible round doubles the base`() {
        val result = Scoring.score(Difficulty.EXPERT, correct = true, answer = "x", answerMs = 0, durationMs = 15_000, priorStreak = 9)
        assertEquals(600, result.points)
    }

    @Test
    fun `wrong or missing answers score nothing but keep what was submitted`() {
        assertEquals(
            RoundResult(correct = false, answer = "nope", answerMs = 3_000),
            Scoring.score(Difficulty.EXPERT, correct = false, answer = "nope", answerMs = 3_000, durationMs = 20_000, priorStreak = 4),
        )
        assertEquals(
            RoundResult(correct = false),
            Scoring.score(Difficulty.EASY, correct = false, answer = null, answerMs = null, durationMs = 20_000, priorStreak = 4),
        )
    }

    @Test
    fun `untimed correct answer earns base and streak only`() {
        val result = Scoring.score(Difficulty.EASY, correct = true, answer = "x", answerMs = 90_000, durationMs = 0, priorStreak = 1)
        assertEquals(110, result.points)
        assertEquals(0, result.speedBonus)
        assertEquals(10, result.streakBonus)
    }
}
