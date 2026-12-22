package io.github.huh12312.travelingtrivia.core.select

import io.github.huh12312.travelingtrivia.core.model.AnswerMode
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.Difficulty.EASY
import io.github.huh12312.travelingtrivia.core.model.Difficulty.EXPERT
import io.github.huh12312.travelingtrivia.core.model.Difficulty.HARD
import io.github.huh12312.travelingtrivia.core.model.Difficulty.MEDIUM
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.pack
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class QuestionSelectorTest {
    private val seeds = 1..25

    private fun config(
        packs: List<String>,
        count: Int,
        levels: Set<Difficulty> = setOf(MEDIUM),
        mode: AnswerMode = AnswerMode.MULTIPLE_CHOICE,
    ) = GameConfig(packIds = packs, questionCount = count, difficulties = levels, answerMode = mode)

    private fun List<GameQuestion>.ids() = map { it.question.id }

    @Test
    fun `draws evenly across packs and difficulties`() {
        val packs = listOf(pack("a", 20), pack("b", 20))
        for (seed in seeds) {
            val picked = QuestionSelector.select(packs, config(listOf("a", "b"), 12, setOf(EASY, HARD)), random = Random(seed))
            assertEquals(12, picked.size)
            assertEquals(12, picked.ids().toSet().size, "no repeats")
            val buckets = picked.groupingBy { it.packId to it.question.difficulty }.eachCount()
            assertEquals(mapOf(("a" to EASY) to 3, ("a" to HARD) to 3, ("b" to EASY) to 3, ("b" to HARD) to 3), buckets)
        }
    }

    @Test
    fun `an uneven count is spread as evenly as it can be`() {
        val packs = listOf(pack("a", 20), pack("b", 20), pack("c", 20))
        val extraWentTo = mutableSetOf<String>()
        // Neighbouring small seeds give correlated first draws, so this one looks at a wider range.
        for (seed in 1..200) {
            val picked = QuestionSelector.select(packs, config(listOf("a", "b", "c"), 10, setOf(EASY, MEDIUM, HARD, EXPERT)), random = Random(seed))
            assertEquals(10, picked.size)
            val perPack = picked.groupingBy { it.packId }.eachCount()
            assertEquals(listOf(3, 3, 4), perPack.values.sorted())
            extraWentTo += perPack.entries.single { it.value == 4 }.key
            assertTrue(picked.groupingBy { it.packId to it.question.difficulty }.eachCount().values.all { it <= 1 })
        }
        assertEquals(setOf("a", "b", "c"), extraWentTo, "the odd question should not always land on the same pack")
    }

    @Test
    fun `only the chosen packs and difficulties are used and pack names are carried`() {
        val packs = listOf(pack("a", 10), pack("b", 10), pack("c", 10))
        val picked = QuestionSelector.select(packs, config(listOf("c", "a", "missing"), 8, setOf(EXPERT)), random = Random(1))
        assertEquals(8, picked.size)
        assertEquals(setOf("a", "c"), picked.map { it.packId }.toSet())
        assertTrue(picked.all { it.question.difficulty == EXPERT })
        assertTrue(picked.all { it.packName == "Pack ${it.packId}" })
    }

    @Test
    fun `unseen questions are preferred`() {
        val packs = listOf(pack("a", 10, listOf(MEDIUM)))
        val unseen = setOf("a-MEDIUM-2", "a-MEDIUM-5", "a-MEDIUM-7")
        val seen = packs[0].questions.map { it.id }.toSet() - unseen
        for (seed in seeds) {
            val three = QuestionSelector.select(packs, config(listOf("a"), 3), seen, Random(seed))
            assertEquals(unseen, three.ids().toSet())
            val five = QuestionSelector.select(packs, config(listOf("a"), 5), seen, Random(seed))
            assertEquals(5, five.size)
            assertTrue(five.ids().containsAll(unseen), "seen questions only fill the gap")
        }
    }

    @Test
    fun `unseen preference applies when topping up from another pack`() {
        val small = pack("a", 2, listOf(MEDIUM))
        val big = pack("b", 20, listOf(MEDIUM))
        val seen = big.questions.take(12).map { it.id }.toSet()
        for (seed in seeds) {
            val picked = QuestionSelector.select(listOf(small, big), config(listOf("a", "b"), 10), seen, Random(seed))
            assertEquals(10, picked.size)
            assertEquals(2, picked.count { it.packId == "a" })
            assertTrue(picked.none { it.question.id in seen }, "eight unseen questions were available in pack b")
        }
    }

    @Test
    fun `a short difficulty is topped up from the same pack first`() {
        val lopsided = pack("a", 1, listOf(EASY)).let { it.copy(questions = it.questions + pack("a", 20, listOf(MEDIUM)).questions) }
        val other = pack("b", 20)
        for (seed in seeds) {
            val picked = QuestionSelector.select(listOf(lopsided, other), config(listOf("a", "b"), 12, setOf(EASY, MEDIUM)), random = Random(seed))
            assertEquals(12, picked.size)
            assertEquals(6, picked.count { it.packId == "a" })
            assertEquals(1, picked.count { it.packId == "a" && it.question.difficulty == EASY })
            assertEquals(3, picked.count { it.packId == "b" && it.question.difficulty == EASY })
        }
    }

    @Test
    fun `returns fewer than requested only when the selection is exhausted`() {
        val packs = listOf(pack("a", 2), pack("b", 3))
        val picked = QuestionSelector.select(packs, config(listOf("a", "b"), 30, setOf(EASY)), random = Random(3))
        assertEquals(5, picked.size)
        assertEquals(5, picked.ids().toSet().size)

        val exact = QuestionSelector.select(packs, config(listOf("a", "b"), 20, Difficulty.entries.toSet()), random = Random(3))
        assertEquals(20, exact.size)
    }

    @Test
    fun `nothing to draw from gives an empty list`() {
        val packs = listOf(pack("a", 5, listOf(EASY)))
        assertEquals(emptyList(), QuestionSelector.select(packs, config(listOf("zzz"), 10)))
        assertEquals(emptyList(), QuestionSelector.select(packs, config(emptyList(), 10)))
        assertEquals(emptyList(), QuestionSelector.select(packs, config(listOf("a"), 10, setOf(EXPERT))))
        assertEquals(emptyList(), QuestionSelector.select(emptyList(), config(listOf("a"), 10)))
    }

    @Test
    fun `never more than the maximum game length`() {
        val picked = QuestionSelector.select(listOf(pack("a", 50)), config(listOf("a"), 500), random = Random(1))
        assertEquals(GameConfig.MAX_QUESTIONS, picked.size)
    }

    @Test
    fun `multiple choice mode gives four shuffled options including the answer`() {
        val packs = listOf(pack("a", 30, listOf(MEDIUM)))
        val picked = QuestionSelector.select(packs, config(listOf("a"), 30), random = Random(5))
        assertTrue(picked.all { it.kind == QuestionKind.MULTIPLE_CHOICE })
        for (q in picked) {
            assertEquals(4, q.options.size)
            assertEquals((q.question.distractors + q.question.answer).toSet(), q.options.toSet())
        }
        val answerPositions = picked.map { it.options.indexOf(it.question.answer) }.toSet()
        assertEquals(setOf(0, 1, 2, 3), answerPositions, "the answer should move around")
    }

    @Test
    fun `fill-in mode uses typable questions and never needlessly a multiple-choice-only one`() {
        // In each difficulty: questions 0..5 are typable, 6..9 are not.
        val packs = listOf(pack("a", 10, listOf(MEDIUM)) { it < 6 }, pack("b", 10, listOf(MEDIUM)) { it < 6 })
        for (seed in seeds) {
            val picked = QuestionSelector.select(packs, config(listOf("a", "b"), 10, mode = AnswerMode.FILL_IN), random = Random(seed))
            assertEquals(10, picked.size)
            assertTrue(picked.all { it.question.fillIn && it.kind == QuestionKind.FILL_IN && it.options.isEmpty() })
            assertEquals(5, picked.count { it.packId == "a" })
        }
    }

    @Test
    fun `fill-in mode falls back to multiple choice for questions that cannot be typed`() {
        val packs = listOf(pack("a", 10, listOf(MEDIUM)) { it < 3 })
        for (seed in seeds) {
            val picked = QuestionSelector.select(packs, config(listOf("a"), 5, mode = AnswerMode.FILL_IN), random = Random(seed))
            assertEquals(5, picked.size)
            assertEquals(3, picked.count { it.kind == QuestionKind.FILL_IN })
            for (q in picked) {
                assertEquals(q.question.fillIn, q.kind == QuestionKind.FILL_IN)
                assertEquals(if (q.question.fillIn) 0 else 4, q.options.size)
            }
        }
    }

    @Test
    fun `fill-in mode borrows typable questions from another pack before using untypable ones`() {
        val packs = listOf(pack("a", 10, listOf(MEDIUM)) { it < 1 }, pack("b", 10, listOf(MEDIUM)))
        val picked = QuestionSelector.select(packs, config(listOf("a", "b"), 8, mode = AnswerMode.FILL_IN), random = Random(2))
        assertEquals(8, picked.size)
        assertTrue(picked.all { it.kind == QuestionKind.FILL_IN })
        assertEquals(1, picked.count { it.packId == "a" })
    }

    @Test
    fun `mixed mode splits typable questions roughly in half`() {
        val allTypable = listOf(pack("a", 30, listOf(MEDIUM)))
        for (seed in seeds) {
            val even = QuestionSelector.select(allTypable, config(listOf("a"), 10, mode = AnswerMode.MIXED), random = Random(seed))
            assertEquals(5, even.count { it.kind == QuestionKind.FILL_IN })
            val odd = QuestionSelector.select(allTypable, config(listOf("a"), 9, mode = AnswerMode.MIXED), random = Random(seed))
            assertTrue(odd.count { it.kind == QuestionKind.FILL_IN } in 4..5)
        }

        val halfTypable = listOf(pack("a", 20, listOf(MEDIUM)) { it % 2 == 0 })
        val picked = QuestionSelector.select(halfTypable, config(listOf("a"), 20, mode = AnswerMode.MIXED), random = Random(9))
        assertEquals(5, picked.count { it.kind == QuestionKind.FILL_IN })
        assertTrue(picked.filter { !it.question.fillIn }.all { it.kind == QuestionKind.MULTIPLE_CHOICE && it.options.size == 4 })
    }

    @Test
    fun `the same seed gives the same game and the order is shuffled`() {
        val packs = listOf(pack("a", 20), pack("b", 20))
        val cfg = config(listOf("a", "b"), 16, setOf(EASY, MEDIUM), AnswerMode.MIXED)
        val first = QuestionSelector.select(packs, cfg, random = Random(42))
        val again = QuestionSelector.select(packs, cfg, random = Random(42))
        val other = QuestionSelector.select(packs, cfg, random = Random(43))
        assertEquals(first, again)
        assertNotEquals(first, other)
        assertNotEquals(first.map { it.packId }, first.map { it.packId }.sorted(), "packs should be interleaved, not grouped")
    }
}
