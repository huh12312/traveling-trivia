package io.github.huh12312.travelingtrivia.game

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.session.PlayerState
import io.github.huh12312.travelingtrivia.core.session.RoundResult
import kotlin.test.Test
import kotlin.test.assertEquals

class AwardsTest {
    private fun hit(ms: Long) = RoundResult(correct = true, answer = "x", points = 100, answerMs = ms)
    private fun miss(ms: Long) = RoundResult(correct = false, answer = "y", answerMs = ms)
    private val nothing = RoundResult(correct = false)

    private fun round(index: Int, vararg results: Pair<String, RoundResult>, tieBreak: Int = 0) = ReviewEntry(
        index = index, questionId = "q$index", prompt = "p$index", kind = QuestionKind.MULTIPLE_CHOICE, options = emptyList(), packId = "a", packName = "A",
        difficulty = Difficulty.EASY, yourAnswer = null, correctAnswer = "x", explanation = "", result = null, tieBreakNumber = tieBreak, results = results.toMap(),
    )

    private fun players(log: List<ReviewEntry>, vararg ids: String) =
        ids.map { id -> PlayerState(id, id, correctCount = log.count { it.tieBreakNumber == 0 && it.results[id]?.correct == true }) }

    private fun winners(awards: List<Award>) = awards.associate { a -> a.kind to a.winners.map { it.id } }

    @Test
    fun `each award goes to the best player`() {
        val log = listOf(
            round(0, "ann" to hit(5_000), "bob" to hit(1_000)),
            round(1, "ann" to hit(5_000), "bob" to miss(100)),
            round(2, "ann" to hit(5_000), "bob" to hit(3_000)),
        )
        val awards = Awards.of(players(log, "ann", "bob"), log, totalQuestions = 3)
        assertEquals(
            mapOf(AwardKind.MOST_CORRECT to listOf("ann"), AwardKind.FASTEST to listOf("bob"), AwardKind.LONGEST_STREAK to listOf("ann")),
            winners(awards),
        )
        // The quick wrong answer does not count: (1.0 + 3.0) / 2.
        assertEquals(listOf(3, 20, 3), awards.map { it.value })
    }

    @Test
    fun `level players share an award`() {
        // 2.04 s and 1.96 s both show as 2.0 s, so they share it.
        val log = listOf(round(0, "ann" to hit(2_040), "bob" to hit(1_960)), round(1, "ann" to hit(2_040), "bob" to hit(1_960)))
        val awards = Awards.of(players(log, "ann", "bob"), log, totalQuestions = 2)
        assertEquals(3, awards.size)
        awards.forEach { assertEquals(listOf("ann", "bob"), it.winners.map { p -> p.id }) }
    }

    @Test
    fun `nobody right means no awards`() {
        val log = listOf(round(0, "ann" to nothing, "bob" to miss(900)))
        assertEquals(emptyList(), Awards.of(players(log, "ann", "bob"), log, totalQuestions = 1))
        assertEquals(emptyList(), Awards.of(emptyList(), emptyList(), totalQuestions = 0))
    }

    @Test
    fun `one right answer is not a streak`() {
        val log = listOf(round(0, "ann" to hit(900), "bob" to nothing), round(1, "ann" to nothing, "bob" to nothing))
        assertEquals(setOf(AwardKind.MOST_CORRECT, AwardKind.FASTEST), winners(Awards.of(players(log, "ann", "bob"), log, totalQuestions = 2)).keys)
    }

    @Test
    fun `tie-break rounds do not count`() {
        val log = listOf(
            round(0, "ann" to hit(2_000), "bob" to hit(2_000)),
            round(1, "ann" to hit(100), "bob" to miss(100), tieBreak = 1),
        )
        val awards = Awards.of(players(log, "ann", "bob"), log, totalQuestions = 1)
        assertEquals(mapOf(AwardKind.MOST_CORRECT to listOf("ann", "bob"), AwardKind.FASTEST to listOf("ann", "bob")), winners(awards))
    }

    @Test
    fun `a device that missed rounds leaves out what it cannot know`() {
        val log = listOf(round(1, "ann" to hit(2_000), "bob" to nothing), round(2, "ann" to hit(2_000), "bob" to nothing))
        val awards = Awards.of(listOf(PlayerState("ann", "ann", correctCount = 2), PlayerState("bob", "bob", correctCount = 1)), log, totalQuestions = 3)
        assertEquals(mapOf(AwardKind.MOST_CORRECT to listOf("ann")), winners(awards))
    }

    @Test
    fun `as many rounds as the game had is not the same as every round`() {
        val log = listOf(0, 2, 3).map { round(it, "ann" to hit(2_000), "bob" to nothing) }
        assertEquals(setOf(AwardKind.MOST_CORRECT), winners(Awards.of(players(log, "ann", "bob"), log, totalQuestions = 3)).keys)
    }

    @Test
    fun `awards need company`() {
        val log = listOf(round(0, "ann" to hit(900)))
        assertEquals(emptyList(), Awards.of(players(log, "ann"), log, totalQuestions = 1))
    }

    @Test
    fun `a streak is broken by a miss, a timeout or not being there`() {
        val log = listOf(round(0, "ann" to hit(1)), round(1, "ann" to hit(1)), round(2, "ann" to nothing), round(3, "ann" to hit(1)), round(4), round(5, "ann" to hit(1)))
        assertEquals(2, Awards.longestStreak("ann", log))
        assertEquals(0, Awards.longestStreak("bob", log))
    }
}
