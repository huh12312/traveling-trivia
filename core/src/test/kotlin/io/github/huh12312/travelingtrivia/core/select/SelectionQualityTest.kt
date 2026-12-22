package io.github.huh12312.travelingtrivia.core.select

import io.github.huh12312.travelingtrivia.core.model.AnswerMode
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.pack.PackJson
import io.github.huh12312.travelingtrivia.core.pack.PackValidator
import io.github.huh12312.travelingtrivia.core.question
import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Questions that give each other away, repeated answers, subtopic balance and tie-break reserves. */
class SelectionQualityTest {
    private val bundled: List<Pack> = File(System.getProperty("packs.dir") ?: error("system property packs.dir is not set"))
        .listFiles { f -> f.name.endsWith(".json") }.orEmpty().sortedBy { it.name }.map { PackJson.decode(it.readText()) }

    private fun config(count: Int, vararg packs: String, levels: Set<Difficulty> = setOf(Difficulty.MEDIUM), mode: AnswerMode = AnswerMode.MULTIPLE_CHOICE) =
        GameConfig(packs.toList(), questionCount = count, difficulties = levels, answerMode = mode)

    private fun q(id: String, answer: String, explanation: String = "Nothing to see.", aliases: List<String> = emptyList(), tag: String = "t") =
        question(id, answer = answer, aliases = aliases).copy(explanation = explanation, tags = listOf(tag))

    private fun pack(vararg questions: Question) = Pack("p", "P", questions = questions.toList())

    /** The rule spelled out a second time, on purpose, rather than borrowed from the code under test. */
    private fun spoils(a: Question, b: Question): Boolean {
        val texts = listOf(a.prompt, a.explanation).map(PackValidator::normalize)
        return (b.aliases + b.answer).map(PackValidator::normalize)
            .filter { it.length >= 4 && !Regex("[0-9 ]+").matches(it) }
            .any { answer -> texts.any { Regex("\\b" + Regex.escape(answer) + "\\b").containsMatchIn(it) } }
    }

    private fun spoiled(game: List<Question>): List<Pair<String, String>> = game.indices.flatMap { i ->
        (i + 1 until game.size).filter { spoils(game[i], game[it]) }.map { game[i].id to game[it].id }
    }

    private fun answers(game: List<Question>) = game.map { PackValidator.normalize(it.answer) }

    @Test
    fun `a chain of spoilers is played from its end`() {
        val chain = pack(
            q("a", "Hedwig", "Bought by Rubeus Hagrid."),
            q("b", "Hagrid", "He lost his wand to Fudge.", aliases = listOf("Rubeus Hagrid")),
            q("c", "Cornelius Fudge", aliases = listOf("Fudge")),
        )
        val orders = (1..100).map { seed -> QuestionSelector.select(listOf(chain), config(3, "p"), random = Random(seed)).map { it.question.id } }
        assertEquals(setOf(listOf("c", "b", "a")), orders.toSet())
    }

    @Test
    fun `short answers, plain numbers and parts of words are not spoilers`() {
        val fine = pack(q("a", "Ash", "He was 1997 years old with Hamlet and Mist."), q("b", "1997", "By Ash."), q("c", "Ham", "x"), q("d", "Mistletoe"))
        val orders = (1..200).map { seed -> QuestionSelector.select(listOf(fine), config(4, "p"), random = Random(seed)).map { it.question.id } }
        assertEquals(24, orders.toSet().size, "nothing constrains the order")
    }

    @Test
    fun `questions that spoil each other are split up when there is something to swap in`() {
        val a = q("a", "Sirius", "Best friend of Lupin.")
        val b = q("b", "Lupin", "Best friend of Sirius.")
        val spare = q("s", "Dobby")
        for (seed in 1..100) {
            val split = QuestionSelector.select(listOf(pack(a, b, spare)), config(2, "p"), random = Random(seed)).map { it.question }
            assertEquals(2, split.size)
            assertEquals(emptyList(), spoiled(split))
            // The spare has been seen, but a repeat is better than a giveaway.
            val seen = QuestionSelector.select(listOf(pack(a, b, spare)), config(2, "p"), setOf("s"), Random(seed)).map { it.question }
            assertEquals(emptyList(), spoiled(seen))
            val stuck = QuestionSelector.select(listOf(pack(a, b)), config(2, "p"), random = Random(seed)).map { it.question.id }
            assertEquals(setOf("a", "b"), stuck.toSet(), "kept when nothing can replace them")
        }
        // A longer loop: any one of the three has to go.
        val loop = pack(q("x", "Alpha", "See Bravo."), q("y", "Bravo", "See Charlie."), q("z", "Charlie", "See Alpha."), spare)
        for (seed in 1..100) assertEquals(emptyList(), spoiled(QuestionSelector.select(listOf(loop), config(3, "p"), random = Random(seed)).map { it.question }))
    }

    @Test
    fun `a replacement comes from the same difficulty and keeps typed games typed`() {
        val a = q("a", "Sirius", "Best friend of Lupin.")
        val b = q("b", "Lupin", "Best friend of Sirius.")
        val other = pack(a, b, q("e", "Dobby").copy(difficulty = Difficulty.EASY), q("n", "Winky").copy(fillIn = false), q("s", "Kreacher"))
        for (seed in 1..50) {
            val game = QuestionSelector.select(listOf(other), config(2, "p", mode = AnswerMode.FILL_IN), random = Random(seed))
            assertTrue(game.all { it.kind == QuestionKind.FILL_IN && it.question.difficulty == Difficulty.MEDIUM })
            assertEquals(emptyList(), spoiled(game.map { it.question }))
        }
    }

    @Test
    fun `no answer comes up twice, even if that makes the game shorter`() {
        val same = pack(q("a", "The Hobbit"), q("b", "hobbit!"), q("c", "Hobbit"), q("d", "Orc"))
        val twin = Pack("r", "R", questions = listOf(q("e", "HOBBIT"), q("f", "Elf")))
        for (seed in 1..50) {
            val game = QuestionSelector.select(listOf(same, twin), config(6, "p", "r"), random = Random(seed)).map { it.question }
            assertEquals(listOf("elf", "hobbit", "orc"), answers(game).sorted())
        }
    }

    @Test
    fun `subtopics are spread more evenly than chance`() {
        // Half the pack is one subtopic; five others share the rest.
        val questions = (0 until 50).map { i -> q("q$i", "Answer number $i", tag = if (i < 25) "characters" else "tag${i % 5}") }
        val lopsided = Pack("p", "P", questions = questions)
        fun largest(game: List<Question>) = game.groupingBy { it.tags.first() }.eachCount().values.max()
        val selected = (1..200).map { seed -> largest(QuestionSelector.select(listOf(lopsided), config(12, "p"), random = Random(seed)).map { it.question }) }
        val chance = (1..200).map { seed -> largest(questions.shuffled(Random(seed)).take(12)) }
        assertEquals(setOf(2), selected.toSet(), "six subtopics, twelve questions")
        assertTrue(chance.average() > 5, "chance gives ${chance.average()}")

        // Unseen still comes first, whatever the subtopic.
        val seen = questions.filter { it.tags.first() != "characters" }.map { it.id }.toSet()
        val fresh = QuestionSelector.select(listOf(lopsided), config(12, "p"), seen, Random(1))
        assertTrue(fresh.none { it.question.id in seen })
        // And within a subtopic every question still gets its turn.
        val used = (1..300).flatMap { seed -> QuestionSelector.select(listOf(lopsided), config(12, "p"), random = Random(seed)).map { it.question.id } }.toSet()
        assertEquals(50, used.size)
    }

    @Test
    fun `reserves follow the game, fit in with it and do not change its make-up`() {
        for (pack in bundled) for (seed in 1..40) {
            val config = config(20, pack.id, levels = Difficulty.entries.toSet(), mode = AnswerMode.MIXED)
            val all = QuestionSelector.select(bundled, config, random = Random(seed), reserve = GameConfig.MAX_TIE_BREAKS)
            assertEquals(all, QuestionSelector.select(bundled, config, random = Random(seed), reserve = GameConfig.MAX_TIE_BREAKS))
            assertEquals(23, all.size)
            assertEquals(setOf(5), all.take(20).groupingBy { it.question.difficulty }.eachCount().values.toSet())
            assertEquals(23, answers(all.map { it.question }).toSet().size)
            assertEquals(emptyList(), spoiled(all.map { it.question }))
        }
        val small = pack(q("a", "Hedwig"), q("b", "Dobby"), q("c", "Winky"))
        fun size(count: Int) = QuestionSelector.select(listOf(small), config(count, "p"), random = Random(1), reserve = 3).size
        assertEquals(3, size(2), "as many reserves as there are")
        assertEquals(3, size(5), "a short game has none")
        // A reserve the game would give away is left out.
        val telling = pack(q("a", "Sirius", "Best friend of Lupin."), q("b", "Lupin", "Best friend of Sirius."))
        assertEquals(1, QuestionSelector.select(listOf(telling), config(1, "p"), random = Random(1), reserve = 1).size)
    }

    @Test
    fun `games from the bundled packs do not give answers away`() {
        val everyLevel = Difficulty.entries.toSet()
        val modes = listOf(everyLevel) + everyLevel.map { setOf(it) }
        val problems = mutableListOf<String>()
        for (pack in bundled) {
            val games = 300
            var before = 0
            var after = 0
            for (seed in 1..games) {
                // Before: an even random draw in random order, which is what select() used to be.
                val random = Random(seed)
                val naive = everyLevel.flatMap { level -> pack.questions.filter { it.difficulty == level }.shuffled(random).take(5) }.shuffled(random)
                if (spoiled(naive).isNotEmpty()) before++
                for (levels in modes) {
                    val game = QuestionSelector.select(listOf(pack), config(20, pack.id, levels = levels), random = Random(seed)).map { it.question }
                    assertEquals(20, game.size)
                    assertEquals(20, answers(game).toSet().size, "${pack.id} seed $seed repeats an answer")
                    val bad = spoiled(game)
                    if (levels == everyLevel && bad.isNotEmpty()) after++
                    // Allowed only if neither question of the pair could have been swapped for one that fits.
                    for ((x, y) in bad) if (replaceable(pack, game, x) || replaceable(pack, game, y)) problems += "${pack.id} $levels seed $seed: $x gives away $y"
                }
            }
            println("SPOILERS ${pack.id}: 20-question games with an answer given away: before ${before * 100.0 / games}%, after ${after * 100.0 / games}%")
        }
        assertEquals(emptyList(), problems.take(20))
    }

    /** Whether some unused question of the same difficulty has no spoiler relation at all with the rest of [game]. */
    private fun replaceable(pack: Pack, game: List<Question>, id: String): Boolean {
        val out = game.single { it.id == id }
        val rest = game - out
        return pack.questions.any { c ->
            c.difficulty == out.difficulty && c !in game && PackValidator.normalize(c.answer) !in answers(rest) && rest.none { spoils(it, c) || spoils(c, it) }
        }
    }
}
