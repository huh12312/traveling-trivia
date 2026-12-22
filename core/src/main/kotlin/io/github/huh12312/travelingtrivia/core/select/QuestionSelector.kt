package io.github.huh12312.travelingtrivia.core.select

import io.github.huh12312.travelingtrivia.core.model.AnswerMode
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import kotlin.random.Random

/**
 * Picks the questions for one game on the host device.
 *
 * The selection is every question in the chosen packs at the chosen difficulties. The draw is:
 * 1. Split the requested count evenly across the packs, and each pack's share evenly across the
 *    difficulties (odd remainders go to randomly chosen packs/difficulties).
 * 2. Each pack/difficulty bucket gives its share, questions the player has not seen first.
 * 3. A bucket that runs short is topped up from the rest of its own pack, then from anything left
 *    in the selection, again unseen first.
 * 4. Fewer questions than requested come back only when the whole selection is used up.
 * 5. The result is shuffled.
 *
 * Presentation follows [GameConfig.answerMode]:
 * - MULTIPLE_CHOICE: everything is multiple choice.
 * - FILL_IN: questions with `fillIn = true` are drawn first and typed; a `fillIn = false` question is
 *   used only when the selection has nothing else left, and is shown as multiple choice.
 * - MIXED: about half of the drawn questions that allow typing are fill-in, the rest multiple choice.
 *
 * Passing a seeded [Random] makes the whole thing reproducible.
 */
object QuestionSelector {

    fun select(
        packs: List<Pack>,
        config: GameConfig,
        seenQuestionIds: Set<String> = emptySet(),
        random: Random = Random.Default,
    ): List<GameQuestion> {
        val chosenPacks = config.packIds.distinct().mapNotNull { id -> packs.firstOrNull { it.id == id } }
        val levels = config.difficulties.ifEmpty { Difficulty.entries.toSet() }.sortedBy { it.ordinal }
        val wanted = config.questionCount.coerceIn(0, GameConfig.MAX_QUESTIONS)
        if (chosenPacks.isEmpty() || wanted == 0) return emptyList()

        val picked = mutableListOf<Picked>()
        if (config.answerMode == AnswerMode.FILL_IN) {
            draw(chosenPacks, levels, wanted, seenQuestionIds, random, picked) { it.fillIn }
            draw(chosenPacks, levels, wanted - picked.size, seenQuestionIds, random, picked) { !it.fillIn }
        } else {
            draw(chosenPacks, levels, wanted, seenQuestionIds, random, picked) { true }
        }

        val typed: Set<Picked> = when (config.answerMode) {
            AnswerMode.MULTIPLE_CHOICE -> emptySet()
            AnswerMode.FILL_IN -> picked.filter { it.question.fillIn }.toSet()
            AnswerMode.MIXED -> {
                val typable = picked.filter { it.question.fillIn }.shuffled(random)
                // An odd count rounds up or down at random so neither kind is favoured over many games.
                val half = (typable.size + if (typable.size % 2 == 1 && random.nextBoolean()) 1 else 0) / 2
                typable.take(half).toSet()
            }
        }

        return picked.shuffled(random).map { item ->
            val q = item.question
            if (item in typed) {
                GameQuestion(q, item.pack.id, item.pack.name, QuestionKind.FILL_IN)
            } else {
                GameQuestion(q, item.pack.id, item.pack.name, QuestionKind.MULTIPLE_CHOICE, options(q, random))
            }
        }
    }

    /** The four multiple-choice options for [question]: the answer and its distractors, shuffled. */
    fun options(question: Question, random: Random = Random.Default): List<String> =
        (question.distractors + question.answer).distinct().shuffled(random)

    /** Identity semantics on purpose: two packs may reuse a question id. */
    private class Picked(val pack: Pack, val question: Question)

    /** Adds up to [count] questions matching [eligible] to [picked], spread evenly over packs and levels. */
    private fun draw(
        packs: List<Pack>,
        levels: List<Difficulty>,
        count: Int,
        seen: Set<String>,
        random: Random,
        picked: MutableList<Picked>,
        eligible: (Question) -> Boolean,
    ) {
        if (count <= 0) return
        val target = picked.size + count
        val taken = picked.mapTo(HashSet()) { it.question }

        fun unseenFirst(questions: List<Question>): MutableList<Question> =
            questions.shuffled(random).sortedBy { it.id in seen }.toMutableList()

        // buckets[pack][level]: what is still available, in the order it should be drawn.
        val buckets: List<List<MutableList<Question>>> = packs.map { pack ->
            val usable = pack.questions.filter { it.difficulty in levels && eligible(it) && it !in taken }
            levels.map { level -> unseenFirst(usable.filter { it.difficulty == level }) }
        }

        fun take(pack: Int, from: MutableList<Question>, n: Int): Int {
            var got = 0
            while (got < n && from.isNotEmpty() && picked.size < target) {
                picked += Picked(packs[pack], from.removeAt(0))
                got++
            }
            return got
        }

        val packShare = split(count, packs.size, random)
        for (p in packs.indices) {
            val levelShare = split(packShare[p], levels.size, random)
            var got = 0
            for (l in levels.indices) got += take(p, buckets[p][l], levelShare[l])
            if (got < packShare[p]) {
                // This pack is short at some level: make it up from its other levels.
                val rest = unseenFirst(buckets[p].flatten())
                buckets[p].forEach { it.clear() }
                take(p, rest, packShare[p] - got)
                buckets[p][0].addAll(rest)
            }
        }

        if (picked.size < target) {
            // Some pack is exhausted: make it up from whatever the other packs still have.
            val rest = buckets.flatMapIndexed { p, levelsOfPack -> levelsOfPack.flatten().map { p to it } }
                .shuffled(random)
                .sortedBy { (_, q) -> q.id in seen }
            for ((p, q) in rest) {
                if (picked.size >= target) break
                picked += Picked(packs[p], q)
            }
        }
    }

    /** [total] divided into [parts] whole numbers that differ by at most one; which parts get the extra is random. */
    private fun split(total: Int, parts: Int, random: Random): IntArray {
        val shares = IntArray(parts) { total / parts }
        (0 until parts).shuffled(random).take(total % parts).forEach { shares[it]++ }
        return shares
    }
}
