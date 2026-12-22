package io.github.huh12312.travelingtrivia.llm.internal

import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.llm.LlmErrorKind
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlin.random.Random

/**
 * One batch as handed to the second reader. The options are shuffled here and the letter of the
 * keyed answer stays on this side, so the reader cannot simply agree with the author.
 */
internal class ReaderSheet(private val questions: List<Question>, random: Random) {
    private val keys = mutableMapOf<String, String>()

    val blind: List<Prompts.Blind> = questions.mapIndexed { i, q ->
        val id = "q${i + 1}"
        // Index 0 is the answer; only the shuffled order leaves this class.
        val order = (0..q.distractors.size).shuffled(random)
        val all = listOf(q.answer) + q.distractors
        keys[id] = Prompts.optionLetters[order.indexOf(0)]
        Prompts.Blind(id, q.prompt, order.map { all[it] })
    }

    /** [kept] keeps the batch's order; [uncovered] counts kept questions the reply did not judge. */
    data class Verdict(val kept: List<Question>, val rejected: Int, val uncovered: Int)

    /**
     * Applies one reader reply. A question is rejected when the reader picks another option or
     * reports a defect, and kept when the reply has no usable entry for it. Throws BAD_OUTPUT when
     * the reply as a whole is unreadable.
     */
    fun judge(reply: String, context: CallContext): Verdict {
        val root = PackAssembly.parseReply(reply, context)
        val results = root as? JsonArray ?: (root as? JsonObject)?.get("results") as? JsonArray
            ?: throw context.failure(LlmErrorKind.BAD_OUTPUT)
        val bad = mutableSetOf<String>()
        val good = mutableSetOf<String>()
        for (item in results) {
            val entry = item as? JsonObject ?: continue
            val id = entry.str("id")?.trim() ?: continue
            val key = keys[id] ?: continue
            val choice = entry.str("choice")?.trim()?.trimEnd('.', ')')?.uppercase()
                ?.takeIf { it in Prompts.optionLetters || it == "NONE" }
            val flags = FLAGS.map { (entry[it] as? JsonPrimitive)?.booleanOrNull }
            when {
                (choice != null && choice != key) || true in flags -> bad += id
                // A missing verdict is not a pass.
                choice != null && null !in flags -> good += id
            }
        }
        val kept = questions.filterIndexed { i, _ -> "q${i + 1}" !in bad }
        val uncovered = blind.count { it.id !in bad && it.id !in good }
        return Verdict(kept, bad.size, uncovered)
    }

    private companion object {
        val FLAGS = listOf("otherDefensible", "ambiguous", "givesAway", "outdated")
    }
}
