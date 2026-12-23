package io.github.huh12312.travelingtrivia.core.pack

import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.Question
import java.text.Normalizer

/**
 * Structural rules every question must meet before it can be played. Mirrors tools/validate_packs.py.
 * Used on bundled packs in tests and on freshly generated packs before they are saved.
 */
object PackValidator {
    const val MAX_PROMPT = 160
    const val MAX_ANSWER = 40
    const val MAX_EXPLANATION = 180

    data class Issue(val questionId: String, val message: String)

    private val packIdPattern = Regex("^[a-z0-9]+(-[a-z0-9]+)*$")

    // Compiled once: loading the bundled themes normalises tens of thousands of strings.
    private val marks = Regex("\\p{M}+")
    private val punctuation = Regex("[^a-z0-9 ]+")
    private val article = Regex("^(the|a|an) ")
    private val spaces = Regex("\\s+")

    /** Simple normalisation for duplicate detection (not the fill-in matcher). */
    fun normalize(text: String): String {
        val stripped = Normalizer.normalize(text, Normalizer.Form.NFKD)
            .replace(marks, "")
            .lowercase()
            .replace(punctuation, " ")
            .trim()
            .replace(article, "")
        return stripped.replace(spaces, " ").trim()
    }

    fun isValidPackId(id: String): Boolean = packIdPattern.matches(id)

    /** Problems with a single question, ignoring its relationship to the rest of the pack. */
    fun check(q: Question): List<String> {
        val problems = mutableListOf<String>()
        if (q.id.isBlank()) problems += "missing id"
        if (q.prompt.trim().length !in 10..MAX_PROMPT) problems += "prompt length ${q.prompt.length} outside 10..$MAX_PROMPT"
        if (q.answer.trim().length !in 1..MAX_ANSWER) problems += "answer length ${q.answer.length} outside 1..$MAX_ANSWER"
        if (q.explanation.length > MAX_EXPLANATION) problems += "explanation longer than $MAX_EXPLANATION"
        if (q.aliases.any { it.isBlank() }) problems += "blank alias"
        if (q.distractors.size != 3 || q.distractors.any { it.isBlank() }) {
            problems += "needs exactly 3 non-empty distractors"
            return problems
        }
        val accepted = (q.aliases + q.answer).map(::normalize).toSet()
        val wrong = q.distractors.map(::normalize)
        if (wrong.toSet().size != 3) problems += "duplicate distractors"
        if (wrong.any { it in accepted }) problems += "a distractor equals an accepted answer"
        if (q.distractors.any { it.length > MAX_ANSWER }) problems += "distractor longer than $MAX_ANSWER"
        return problems
    }

    /** Every problem in the pack: per-question issues plus duplicate ids and duplicate prompts. */
    fun validate(pack: Pack): List<Issue> {
        val issues = mutableListOf<Issue>()
        if (!isValidPackId(pack.id)) issues += Issue("", "pack id '${pack.id}' must be lowercase kebab-case")
        if (pack.name.isBlank()) issues += Issue("", "pack name is blank")
        val seenIds = mutableSetOf<String>()
        val seenPrompts = mutableSetOf<String>()
        for (q in pack.questions) {
            check(q).forEach { issues += Issue(q.id, it) }
            if (!seenIds.add(q.id)) issues += Issue(q.id, "duplicate question id")
            if (!seenPrompts.add(normalize(q.prompt))) issues += Issue(q.id, "duplicate prompt")
        }
        return issues
    }

    /**
     * Drops every question that fails [check], repeats an earlier id or prompt, or repeats a prompt in
     * [alreadyHave]. Returns the cleaned pack and how many questions were removed.
     */
    fun sanitize(pack: Pack, alreadyHave: Pack? = null): Pair<Pack, Int> {
        val seenIds = alreadyHave?.questions?.map { it.id }?.toMutableSet() ?: mutableSetOf()
        val seenPrompts = alreadyHave?.questions?.map { normalize(it.prompt) }?.toMutableSet() ?: mutableSetOf()
        val kept = pack.questions.filter { q ->
            check(q).isEmpty() && seenIds.add(q.id) && seenPrompts.add(normalize(q.prompt))
        }
        return pack.copy(questions = kept) to (pack.questions.size - kept.size)
    }
}
