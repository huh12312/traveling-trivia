package io.github.huh12312.travelingtrivia.core.select

import io.github.huh12312.travelingtrivia.core.model.AnswerMode
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.random.Random

/**
 * Picks the questions for one game on the host device.
 *
 * The selection is every question in the chosen packs at the chosen difficulties. The draw is:
 * 1. Split the requested count evenly across the packs, and each pack's share evenly across the
 *    difficulties (odd remainders go to randomly chosen packs/difficulties).
 * 2. Each pack/difficulty bucket gives its share: questions the player has not seen first, then those
 *    whose subtopic (first tag) has come up least in this game so far, then at random.
 * 3. A bucket that runs short is topped up from the rest of its own pack, then from anything left
 *    in the selection, by the same preferences.
 * 4. Two questions with the same answer never meet in one game.
 * 5. Fewer questions than requested come back only when the whole selection is used up.
 * 6. The result is shuffled, except that a question which gives away another's answer in its prompt or
 *    explanation comes after it. Where no order can do that (two questions that spoil each other), one of
 *    them is swapped for another from the same pack and difficulty, a seen one if need be. If there is
 *    nothing to swap in, it stays.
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

    /**
     * @param reserve how many extra questions to add after the game itself, for tie-breaks
     *   ([GameConfig.MAX_TIE_BREAKS] is as many as a game will use). They are drawn by the same rules, and
     *   nothing before a reserve gives away its answer. Pass the whole list to `GameSession.startGame`. There
     *   may be fewer than asked for, and there are none when the game itself came up short.
     */
    fun select(
        packs: List<Pack>,
        config: GameConfig,
        seenQuestionIds: Set<String> = emptySet(),
        random: Random = Random.Default,
        reserve: Int = 0,
    ): List<GameQuestion> {
        val chosenPacks = config.packIds.distinct().mapNotNull { id -> packs.firstOrNull { it.id == id } }
        val levels = config.difficulties.ifEmpty { Difficulty.entries.toSet() }.sortedBy { it.ordinal }
        val wanted = config.questionCount.coerceIn(0, GameConfig.MAX_QUESTIONS)
        if (chosenPacks.isEmpty() || wanted == 0) return emptyList()

        val draw = Draw(chosenPacks, levels, config.answerMode, seenQuestionIds, random)
        val main = draw.questions(wanted)
        val extra = if (reserve > 0 && main.size == wanted) draw.questions(reserve.coerceAtMost(GameConfig.MAX_QUESTIONS), after = main) else emptyList()
        return present(main, config.answerMode, random) + present(extra, config.answerMode, random)
    }

    private fun present(picked: List<Picked>, mode: AnswerMode, random: Random): List<GameQuestion> {
        val typed: Set<Picked> = when (mode) {
            AnswerMode.MULTIPLE_CHOICE -> emptySet()
            AnswerMode.FILL_IN -> picked.filter { it.question.fillIn }.toSet()
            AnswerMode.MIXED -> {
                val typable = picked.filter { it.question.fillIn }.shuffled(random)
                // An odd count rounds up or down at random so neither kind is favoured over many games.
                val half = (typable.size + if (typable.size % 2 == 1 && random.nextBoolean()) 1 else 0) / 2
                typable.take(half).toSet()
            }
        }
        return picked.map { item ->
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

    /** One game's draw. Remembers what has been picked, so that later picks fit in with earlier ones. */
    private class Draw(
        private val packs: List<Pack>,
        private val levels: List<Difficulty>,
        private val mode: AnswerMode,
        private val seen: Set<String>,
        private val random: Random,
    ) {
        private val spoilers = Spoilers()
        private val usedQuestions: MutableSet<Question> = Collections.newSetFromMap(IdentityHashMap())
        private val usedAnswers = HashSet<String>()
        private val tagCounts = HashMap<String, Int>()

        /** [count] questions in playing order (fewer if they run out), to be played once [after] have been. */
        fun questions(count: Int, after: List<Picked> = emptyList()): List<Picked> {
            val picked = mutableListOf<Picked>()
            if (mode == AnswerMode.FILL_IN) {
                draw(count, picked) { it.fillIn }
                draw(count - picked.size, picked) { !it.fillIn }
            } else {
                draw(count, picked) { true }
            }
            untangle(picked, after)
            // Unlike a regular question, a spoiled reserve is worse than none.
            picked.removeAll { isSpoiled(it, after) }
            return inPlayingOrder(picked)
        }

        private fun tag(q: Question) = q.tags.firstOrNull().orEmpty()

        private fun use(q: Question) {
            usedQuestions += q
            usedAnswers += spoilers.answerKey(q)
            tagCounts.merge(tag(q), 1, Int::plus)
        }

        private fun release(q: Question) {
            usedQuestions -= q
            usedAnswers -= spoilers.answerKey(q)
            tagCounts.merge(tag(q), -1, Int::plus)
        }

        private fun isFree(q: Question) = q !in usedQuestions && spoilers.answerKey(q) !in usedAnswers

        /** Best first: not seen before, then the least used subtopic so far. */
        private val preference = compareBy<Picked>({ it.question.id in seen }, { tagCounts[tag(it.question)] ?: 0 })

        /** Moves up to [n] of the best questions in [from], which is in random order, to [picked]. */
        private fun take(from: MutableList<Picked>, n: Int, picked: MutableList<Picked>): Int {
            var got = 0
            while (got < n) {
                val best = from.minWithOrNull(preference) ?: break
                from.remove(best)
                if (!isFree(best.question)) continue
                use(best.question)
                picked += best
                got++
            }
            return got
        }

        /** Adds up to [count] questions matching [eligible] to [picked], spread evenly over packs and levels. */
        private fun draw(count: Int, picked: MutableList<Picked>, eligible: (Question) -> Boolean) {
            if (count <= 0) return
            // buckets[pack][level]: what is still available, in random order.
            val buckets = packs.map { pack ->
                levels.map { level ->
                    pack.questions.filter { it.difficulty == level && eligible(it) && isFree(it) }
                        .shuffled(random).mapTo(mutableListOf()) { Picked(pack, it) }
                }
            }
            var missing = count
            val packShare = split(count, packs.size, random)
            for (p in packs.indices) {
                val levelShare = split(packShare[p], levels.size, random)
                var got = 0
                for (l in levels.indices) got += take(buckets[p][l], levelShare[l], picked)
                if (got < packShare[p]) {
                    // This pack is short at some level: make it up from its other levels.
                    val rest = buckets[p].flatten().shuffled(random).toMutableList()
                    buckets[p].forEach { it.clear() }
                    got += take(rest, packShare[p] - got, picked)
                    buckets[p][0].addAll(rest)
                }
                missing -= got
            }
            // Some pack is exhausted: make it up from whatever the other packs still have.
            if (missing > 0) take(buckets.flatten().flatten().shuffled(random).toMutableList(), missing, picked)
        }

        private fun isSpoiled(item: Picked, after: List<Picked>) = after.any { spoilers.spoils(it.question, item.question) }

        /**
         * True when no order of [items] can keep [item] clear of spoilers. Whatever [item] spoils has to come
         * before it, and so on down the line; the trouble starts when that line leads back to [item].
         */
        private fun isTangled(item: Picked, items: List<Picked>): Boolean {
            val visited = HashSet<Picked>()
            val queue = ArrayDeque(listOf(item))
            while (queue.isNotEmpty()) {
                val current = queue.removeFirst()
                for (other in items) {
                    if (!spoilers.spoils(current.question, other.question)) continue
                    if (other === item) return true
                    if (visited.add(other)) queue += other
                }
            }
            return false
        }

        /** Swaps out questions that ordering cannot help, as long as there is something better to swap in. */
        private fun untangle(picked: MutableList<Picked>, after: List<Picked>) {
            // A replacement is never tangled itself, so each swap leaves fewer tangled questions than before.
            for (i in picked.indices.shuffled(random)) {
                val item = picked[i]
                if (!isSpoiled(item, after) && !isTangled(item, picked)) continue
                release(item.question)
                val others = picked.filter { it !== item }
                val replacement = item.pack.questions
                    .filter {
                        it !== item.question && it.difficulty == item.question.difficulty && isFree(it) &&
                            (mode != AnswerMode.FILL_IN || it.fillIn == item.question.fillIn)
                    }
                    .shuffled(random).map { Picked(item.pack, it) }.sortedWith(preference)
                    .firstOrNull { !isSpoiled(it, after) && !isTangled(it, others + it) }
                use((replacement ?: item).question)
                if (replacement != null) picked[i] = replacement
            }
        }

        /** Shuffled, but with everything a question would spoil moved ahead of it. */
        private fun inPlayingOrder(picked: List<Picked>): List<Picked> {
            val shuffled = picked.shuffled(random)
            val ordered = LinkedHashSet<Picked>()
            val visited = HashSet<Picked>()
            fun place(item: Picked) {
                if (!visited.add(item)) return
                for (other in shuffled) if (spoilers.spoils(item.question, other.question)) place(other)
                ordered += item
            }
            shuffled.forEach(::place)
            return ordered.toList()
        }
    }

    /** [total] divided into [parts] whole numbers that differ by at most one; which parts get the extra is random. */
    private fun split(total: Int, parts: Int, random: Random): IntArray {
        val shares = IntArray(parts) { total / parts }
        (0 until parts).shuffled(random).take(total % parts).forEach { shares[it]++ }
        return shares
    }
}
