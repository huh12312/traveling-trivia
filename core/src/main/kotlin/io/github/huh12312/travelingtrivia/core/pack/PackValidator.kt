package io.github.huh12312.travelingtrivia.core.pack

import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.Question
import java.text.Normalizer

/**
 * Structural rules every question must meet before it can be played. Mirrors tools/validate_packs.py.
 * Used on bundled packs in tests and on freshly generated packs before they are saved.
 */
object PackValidator {
    const val MIN_PROMPT = 10
    const val MAX_PROMPT = 160
    const val MAX_ANSWER = 40
    const val MAX_EXPLANATION = 180

    /** Of a pack or a question. A pack's id is also a file name. */
    const val MAX_ID = 64
    const val MAX_ALIASES = 50
    const val MAX_TAGS = 50

    /** One alias or tag. The bundled packs get by with 11 aliases of up to 49 characters. */
    const val MAX_ENTRY = 200

    const val MAX_QUESTIONS = 1_000

    /**
     * A whole pack as a file. The bundled ones, with 200 questions each, are 93 to 114 KB, and up to 140 KB the way
     * [PackJson] writes them, so [MAX_QUESTIONS] of that kind fit. `ThemeSharing.MAX_THEME_BYTES`, for one that is to be
     * sent to other devices, is lower.
     */
    const val MAX_PACK_BYTES = 1024 * 1024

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

    fun isValidPackId(id: String): Boolean = id.length <= MAX_ID && packIdPattern.matches(id)

    /** Problems with a single question, ignoring its relationship to the rest of the pack. */
    fun check(q: Question): List<String> {
        val problems = mutableListOf<String>()
        if (q.id.isBlank()) problems += "missing id"
        if (q.id.length > MAX_ID) problems += "id longer than $MAX_ID"
        if (q.prompt.trim().length < MIN_PROMPT || q.prompt.length > MAX_PROMPT) {
            problems += "prompt length ${q.prompt.length} outside $MIN_PROMPT..$MAX_PROMPT"
        }
        if (q.answer.isBlank() || q.answer.length > MAX_ANSWER) problems += "answer length ${q.answer.length} outside 1..$MAX_ANSWER"
        if (q.explanation.length > MAX_EXPLANATION) problems += "explanation longer than $MAX_EXPLANATION"
        if (q.aliases.any { it.isBlank() }) problems += "blank alias"
        if (q.aliases.size > MAX_ALIASES) problems += "more than $MAX_ALIASES aliases"
        if (q.aliases.any { it.length > MAX_ENTRY }) problems += "alias longer than $MAX_ENTRY"
        if (q.tags.size > MAX_TAGS) problems += "more than $MAX_TAGS tags"
        if (q.tags.any { it.length > MAX_ENTRY }) problems += "tag longer than $MAX_ENTRY"
        if (q.distractors.any { it.length > MAX_ANSWER }) problems += "distractor longer than $MAX_ANSWER"
        if (q.distractors.size != 3 || q.distractors.any { it.isBlank() }) {
            problems += "needs exactly 3 non-empty distractors"
        }
        // Whatever is compared below has a sensible size.
        if (problems.isNotEmpty()) return problems
        val accepted = (q.aliases + q.answer).map(::normalize).toSet()
        val wrong = q.distractors.map(::normalize)
        if (wrong.toSet().size != 3) problems += "duplicate distractors"
        if (wrong.any { it in accepted }) problems += "a distractor equals an accepted answer"
        return problems
    }

    /** Every problem in the pack: per-question issues plus duplicate ids and duplicate prompts. */
    fun validate(pack: Pack): List<Issue> {
        val issues = mutableListOf<Issue>()
        if (!isValidPackId(pack.id)) issues += Issue("", "pack id '${pack.id}' must be lowercase kebab-case")
        if (pack.name.isBlank()) issues += Issue("", "pack name is blank")
        if (pack.questions.size > MAX_QUESTIONS) issues += Issue("", "more than $MAX_QUESTIONS questions")
        if (fileSize(pack) > MAX_PACK_BYTES) issues += Issue("", "larger than ${MAX_PACK_BYTES / 1024} KB")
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
     * [alreadyHave], and those at the end for which there is no [Room] after [alreadyHave]. Returns the cleaned pack and
     * how many questions were removed.
     */
    fun sanitize(pack: Pack, alreadyHave: Pack? = null): Pair<Pack, Int> {
        val seenIds = alreadyHave?.questions?.map { it.id }?.toMutableSet() ?: mutableSetOf()
        val seenPrompts = alreadyHave?.questions?.map { normalize(it.prompt) }?.toMutableSet() ?: mutableSetOf()
        val room = Room(alreadyHave ?: pack.copy(questions = emptyList()))
        val kept = pack.questions.filter { q ->
            check(q).isEmpty() && seenIds.add(q.id) && seenPrompts.add(normalize(q.prompt)) && room.take(q)
        }
        return pack.copy(questions = kept) to (pack.questions.size - kept.size)
    }

    /** What is left of [MAX_QUESTIONS] and [MAX_PACK_BYTES] in a pack that is being added to. */
    class Room(pack: Pack) {
        private var questions = MAX_QUESTIONS - pack.questions.size
        private var bytes = MAX_PACK_BYTES - fileSize(pack)

        /** Whether [q] still fits. If so, there is that much less room. */
        fun take(q: Question): Boolean {
            val size = fileSize(q)
            if (questions < 1 || size > bytes) return false
            questions--
            bytes -= size
            return true
        }
    }

    /** At least the size of the file [PackJson] makes of [pack], without making it. */
    internal fun fileSize(pack: Pack): Long =
        PACK_FRAME + jsonSize(pack.id) + jsonSize(pack.name) + jsonSize(pack.category.orEmpty()) + jsonSize(pack.description) +
            pack.questions.sumOf(::fileSize)

    private fun fileSize(q: Question): Long =
        QUESTION_FRAME + jsonSize(q.id) + jsonSize(q.prompt) + jsonSize(q.answer) + jsonSize(q.explanation) +
            (q.aliases + q.distractors + q.tags).sumOf { LINE_FRAME + jsonSize(it) }

    private fun jsonSize(text: String): Long = text.sumOf { c ->
        when {
            c < ' ' -> 6L
            c == '"' || c == '\\' -> 2L
            c < '\u0080' -> 1L
            c < '\u0800' -> 2L
            else -> 3L
        }
    }

    /** Names of fields, indentation and punctuation. */
    private const val PACK_FRAME = 200L
    private const val QUESTION_FRAME = 350L
    private const val LINE_FRAME = 24L
}
