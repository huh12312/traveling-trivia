package io.github.huh12312.travelingtrivia.core.select

import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.core.pack.PackValidator
import java.util.IdentityHashMap

/**
 * Which questions give away the answers of others. The same rule as the pack-level report in
 * tools/validate_packs.py: question A spoils question B when A's prompt or explanation contains B's
 * answer or one of its aliases as whole words, all normalised with [PackValidator.normalize]. Answers
 * shorter than [MIN_LENGTH] characters and plain numbers turn up everywhere by chance and are ignored.
 *
 * Remembers each question's normalised text, so make one per game and throw it away.
 */
internal class Spoilers {
    private class Text(val prompt: String, val explanation: String, val giveaways: List<String>, val answerKey: String)

    private val texts = IdentityHashMap<Question, Text>()

    private fun text(q: Question): Text = texts.getOrPut(q) {
        val answer = PackValidator.normalize(q.answer)
        Text(
            prompt = " ${PackValidator.normalize(q.prompt)} ",
            explanation = " ${PackValidator.normalize(q.explanation)} ",
            giveaways = (q.aliases.map(PackValidator::normalize) + answer).distinct()
                .filter { it.length >= MIN_LENGTH && !it.all { c -> c.isDigit() || c == ' ' } }
                .map { " $it " },
            // Text in another script normalises to nothing; compare it as written.
            answerKey = answer.ifEmpty { q.answer.trim().lowercase() },
        )
    }

    /** Equal for two questions with the same canonical answer. */
    fun answerKey(q: Question): String = text(q).answerKey

    /** True when having seen [earlier] gives away the answer to [later]. */
    fun spoils(earlier: Question, later: Question): Boolean {
        if (earlier === later) return false
        val seen = text(earlier)
        return text(later).giveaways.any { it in seen.prompt || it in seen.explanation }
    }

    private companion object {
        const val MIN_LENGTH = 4
    }
}
