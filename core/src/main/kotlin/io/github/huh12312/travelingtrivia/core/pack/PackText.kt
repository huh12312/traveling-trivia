package io.github.huh12312.travelingtrivia.core.pack

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.Question
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.security.MessageDigest

/**
 * A theme somebody wrote by hand or had an AI write, as plain text (docs/MAKE_A_THEME.md):
 *
 * ```
 * Theme: Rivers of the world
 * About: Long, short, famous and odd.
 * Category: knowledge
 *
 * Easy
 *
 * Q: Which river runs through Paris?
 * A: Seine
 * X: Loire | Rhône | Thames
 * Why: It flows through the city for about 13 kilometres.
 * ```
 *
 * Reading forgives a great deal, because the text comes out of chat windows and text editors: labels in any case,
 * Markdown decoration, code fences, numbered questions, wrapped lines. A question that cannot be used is left out and
 * said so, with its line; the rest still load. The app's own JSON (content/SCHEMA.md) is read as well, with or without
 * the fields a person would not bother with.
 */
object PackText {
    /**
     * What was wrong with one question, or with the text as a whole when [line] is 0. In a [Draft.json] theme [line] counts
     * questions.
     */
    data class Problem(val line: Int, val prompt: String, val kind: Kind, val detail: String = "") {
        enum class Kind {
            NO_QUESTION, NO_ANSWER, WRONG_ANSWERS, PROMPT_LENGTH, ANSWER_LENGTH, WRONG_ANSWER_LENGTH, WRONG_EQUALS_RIGHT,
            REPEATED, TOO_MANY, NOT_A_THEME,
        }
    }

    /**
     * A theme as read. [id] is only there when the text was the app's own JSON and said so; a caller that saves it picks the
     * id. [category] is whatever the text said, known to the app or not.
     */
    data class Draft(
        val name: String,
        val description: String,
        val questions: List<Question>,
        val problems: List<Problem>,
        val id: String? = null,
        val category: String? = null,
        /** The text was JSON and not lines. */
        val json: Boolean = false,
    ) {
        fun toPack(id: String, name: String = this.name): Pack = Pack(id = id, name = name, description = description, questions = questions)
    }

    /** At most this much of an explanation is kept; the rest is cut at a word. */
    private const val CUT = "…"

    fun read(text: String): Draft {
        val clean = text.removePrefix("\uFEFF")
        val start = clean.trimStart()
        val draft = if (start.startsWith("{") || start.startsWith("[")) readJson(clean) ?: readLines(clean) else readLines(clean)
        return finish(draft)
    }

    /** The same theme as text a person can read and change. Ids and tags are left out: reading makes new ids. */
    fun write(pack: Pack): String = buildString {
        append("Theme: ").append(oneLine(pack.name)).append('\n')
        if (pack.description.isNotBlank()) append("About: ").append(oneLine(pack.description)).append('\n')
        pack.category?.let(::oneLine)?.takeIf { it.isNotEmpty() }?.let { append("Category: ").append(it).append('\n') }
        for (level in Difficulty.entries) {
            val questions = pack.questions.filter { it.difficulty == level }
            if (questions.isEmpty()) continue
            append('\n').append(level.name.lowercase().replaceFirstChar(Char::uppercase)).append('\n')
            for (q in questions) {
                append('\n')
                append("Q: ").append(oneLine(q.prompt)).append('\n')
                append("A: ").append(oneLine(q.answer)).append('\n')
                if (q.aliases.isNotEmpty()) append("Also: ").append(q.aliases.joinToString(" | ", transform = ::oneLine)).append('\n')
                append("X: ").append(q.distractors.joinToString(" | ", transform = ::oneLine)).append('\n')
                if (q.explanation.isNotBlank()) append("Why: ").append(oneLine(q.explanation)).append('\n')
                if (q.fillIn != typable(q.answer)) append("Type: ").append(if (q.fillIn) "typed" else "choice").append('\n')
            }
        }
    }

    /** Whether an answer is one a player could fairly be asked to type, when the text does not say. */
    fun typable(answer: String): Boolean = answer.length <= 30 && answer.trim().split(Regex("\\s+")).size <= 4

    /** The id a question gets from what it asks, so that the same question keeps it when its theme is read again. */
    fun idFor(prompt: String): String =
        "q-" + MessageDigest.getInstance("SHA-256").digest(PackValidator.normalize(prompt).toByteArray()).copyOf(5).joinToString("") { "%02x".format(it) }

    // ---- lines ----

    private class Block(val line: Int, val level: Difficulty) {
        val fields = mutableMapOf<Field, MutableList<String>>()
        var last: Field? = null
    }

    private enum class Field(vararg val labels: String) {
        Q("q", "question"),
        A("a", "answer", "correct", "correct answer", "right answer"),
        ALSO("also", "also accept", "accept", "accepted", "alias", "aliases", "other answers"),
        X("x", "wrong", "wrong answer", "wrong answers", "incorrect", "distractor", "distractors"),
        WHY("why", "explanation", "note", "fact", "because"),
        LEVEL("level", "difficulty"),
        TYPE("type", "typing", "typed"),
        TAGS("tags", "tag"),
    }

    private class Raw(
        val line: Int,
        val id: String?,
        val level: Difficulty,
        val prompt: String,
        val answer: String,
        val also: List<String>,
        val wrong: List<String>,
        val why: String,
        val fillIn: Boolean?,
        val tags: List<String>,
    )

    private class Loose(val name: String, val description: String, val raws: List<Raw>, val problems: MutableList<Problem>, val id: String? = null, val category: String? = null, val json: Boolean = false)

    private enum class Header(vararg val labels: String) {
        NAME("theme", "name", "title", "topic"),
        ABOUT("about", "description", "summary"),
        CATEGORY("category"),
    }

    private val labelled = Regex("^([A-Za-z][A-Za-z ]{0,15}?)\\s*\\d{0,4}\\s*:\\s*(.*)$")
    private val numbered = Regex("^\\d{1,4}\\s*[.):]\\s+")
    private val decoration = Regex("^[\\s>*_#=\\-\\[\\]]+|[\\s*_#=\\-\\[\\]:]+$")
    /** "**Q:** ...", "**Q**: ..." and "__Q:__ ...": Markdown around a label. What a question says is left alone ("___ (Da Ba Dee)"). */
    private val boldLabel = Regex("^(?:\\*\\*|__)\\s*([A-Za-z][A-Za-z ]{0,15}?\\s*\\d{0,4})\\s*(:?)\\s*(?:\\*\\*|__)\\s*:?\\s*")
    private val boldLine = Regex("^(?:\\*\\*|__)(.*?)(?:\\*\\*|__)$")
    /** The header as the guide writes it. Found again further down, it starts another piece of the same theme. */
    private val repeatedHeader = setOf("theme", "about", "category")
    private val levels = mapOf(
        "easy" to Difficulty.EASY, "medium" to Difficulty.MEDIUM, "normal" to Difficulty.MEDIUM, "hard" to Difficulty.HARD,
        "difficult" to Difficulty.HARD, "expert" to Difficulty.EXPERT,
    )

    private fun readLines(text: String): Loose {
        var name = ""
        var about = ""
        var category: String? = null
        // Said with a label, as opposed to guessed from the first lines.
        var named = false
        var described = false
        var titled = false
        var level = Difficulty.MEDIUM
        val blocks = mutableListOf<Block>()
        var block: Block? = null
        val problems = mutableListOf<Problem>()

        text.lineSequence().forEachIndexed { index, original ->
            val number = index + 1
            var line = original.trim()
            if (line.isEmpty() || line.startsWith("```") || line.startsWith("//")) return@forEachIndexed
            val heading = line.startsWith("#") || line.startsWith("=")
            // "- **Q:** ...", "> Q: ...", "3. Q: ...", "## Theme: ..."
            line = line.trimStart('-', '>', '#', '=', ' ', '\t').replace(Regex("^\\*\\s+"), "").replace(numbered, "")
            line = boldLine.replace(line, "$1").replace(boldLabel, "$1: ").trim()
            if (line.isEmpty()) return@forEachIndexed

            val bare = original.replace(decoration, "").lowercase().removeSuffix(" questions").removeSuffix(" level")
            levels[bare]?.let {
                level = it
                block = null
                return@forEachIndexed
            }

            val match = labelled.matchEntire(line)
            val label = match?.groupValues?.get(1)?.trim()?.lowercase()
            val value = match?.groupValues?.get(2)?.trim().orEmpty()
            val field = label?.let { l -> Field.entries.firstOrNull { l in it.labels } }
            val header = if (field == null) label?.let { l -> Header.entries.firstOrNull { l in it.labels } } else null

            if (header != null && blocks.isEmpty()) {
                when (header) {
                    Header.NAME -> {
                        if (!named) name = value
                        named = true
                    }
                    Header.ABOUT -> {
                        if (!described) about = value
                        described = true
                    }
                    Header.CATEGORY -> if (category == null) category = value.lowercase().takeIf { it.isNotEmpty() }
                }
                return@forEachIndexed
            }
            // Several replies of an AI in one file, each with its own heading, which is not the end of the question above it.
            if (label in repeatedHeader && block?.fields?.keys?.containsAll(listOf(Field.A, Field.X)) != false) {
                block = null
                return@forEachIndexed
            }
            if (field == null && block == null) {
                // The first free lines: "# Rivers of the world", then a sentence about it.
                if (blocks.isEmpty()) {
                    if (name.isEmpty()) {
                        name = original.replace(decoration, "")
                        titled = heading
                    } else if (about.isEmpty() && !heading && titled && !named) {
                        about = line
                    }
                }
                return@forEachIndexed
            }
            when (field) {
                Field.Q -> block = Block(number, level).also {
                    it.fields[Field.Q] = mutableListOf(value)
                    it.last = Field.Q
                    blocks += it
                }
                null -> {
                    // A wrapped line belongs to what came before it. A heading inside the questions is a section title.
                    val current = block ?: return@forEachIndexed
                    val last = current.last
                    if (heading || last == null) return@forEachIndexed
                    val values = current.fields.getValue(last)
                    values[values.lastIndex] = (values.last() + " " + line).trim()
                }
                else -> {
                    val current = block
                    if (current == null) {
                        problems += Problem(number, "", Problem.Kind.NO_QUESTION)
                    } else {
                        current.fields.getOrPut(field) { mutableListOf() } += value
                        current.last = field
                    }
                }
            }
        }

        val raws = blocks.map { b ->
            fun one(field: Field) = b.fields[field]?.firstOrNull { it.isNotBlank() }.orEmpty()
            fun many(field: Field) = split(b.fields[field].orEmpty())
            Raw(
                line = b.line,
                id = null,
                level = levels[one(Field.LEVEL).lowercase()] ?: b.level,
                prompt = one(Field.Q),
                answer = one(Field.A),
                also = many(Field.ALSO),
                wrong = split(b.fields[Field.X].orEmpty(), three = true),
                why = b.fields[Field.WHY].orEmpty().filter { it.isNotBlank() }.joinToString(" "),
                fillIn = typed(one(Field.TYPE)),
                tags = many(Field.TAGS),
            )
        }
        return Loose(name, about, raws, problems, category = category)
    }

    /**
     * One per line, or several on a line with `|` between them. Where exactly three are wanted, three with commas between
     * them will do for a single line; elsewhere a comma is part of the answer ("Earth, Wind & Fire").
     */
    private fun split(lines: List<String>, three: Boolean = false): List<String> {
        val parts = lines.flatMap { it.split('|') }.map { it.trim() }.filter { it.isNotEmpty() }
        if (three && lines.size == 1 && parts.size == 1) {
            val byComma = parts[0].split(Regex("[,;]")).map { it.trim() }.filter { it.isNotEmpty() }
            if (byComma.size == 3) return byComma
        }
        return parts
    }

    private fun typed(value: String): Boolean? = when (value.lowercase().trim()) {
        "" -> null
        "choice", "choices", "multiple choice", "pick", "no", "false" -> false
        else -> true
    }

    // ---- JSON ----

    private fun readJson(text: String): Loose? {
        val root = runCatching { PackJson.json.parseToJsonElement(text) }.getOrNull() ?: return null
        val obj = root as? JsonObject
        val list = (obj?.let { pick(it, "questions", "items") } ?: root) as? JsonArray ?: return null
        val raws = list.mapIndexedNotNull { index, element ->
            val q = element as? JsonObject ?: return@mapIndexedNotNull null
            Raw(
                line = index + 1,
                id = string(q, "id").takeIf { it.isNotBlank() },
                level = levels[string(q, "difficulty", "level").lowercase()] ?: Difficulty.MEDIUM,
                prompt = string(q, "prompt", "q", "question"),
                answer = string(q, "answer", "a", "correct"),
                also = strings(q, "aliases", "also", "accept"),
                wrong = strings(q, "distractors", "wrong", "x", "incorrect"),
                why = string(q, "explanation", "why", "note"),
                fillIn = (pick(q, "fillIn", "fill_in") as? JsonPrimitive)?.booleanOrNull ?: typed(string(q, "type")),
                tags = strings(q, "tags"),
            )
        }
        return Loose(
            name = obj?.let { string(it, "name", "theme", "title") }.orEmpty(),
            description = obj?.let { string(it, "description", "about") }.orEmpty(),
            raws = raws,
            problems = mutableListOf(),
            id = obj?.let { string(it, "id") }?.takeIf(PackValidator::isValidPackId),
            category = obj?.let { string(it, "category") }?.takeIf { it.isNotBlank() },
            json = true,
        )
    }

    private fun pick(obj: JsonObject, vararg keys: String): JsonElement? = keys.firstNotNullOfOrNull { obj[it] }

    private fun string(obj: JsonObject, vararg keys: String): String =
        (pick(obj, *keys) as? JsonPrimitive)?.takeIf { it.isString || it.booleanOrNull == null }?.content?.trim().orEmpty()

    private fun strings(obj: JsonObject, vararg keys: String): List<String> = when (val found = pick(obj, *keys)) {
        is JsonArray -> found.mapNotNull { (it as? JsonPrimitive)?.content?.trim() }.filter { it.isNotEmpty() }
        is JsonPrimitive -> split(listOf(found.content), three = "distractors" in keys)
        else -> emptyList()
    }

    // ---- both ----

    private fun finish(loose: Loose): Draft {
        val problems = loose.problems
        val ids = mutableSetOf<String>()
        val prompts = mutableSetOf<String>()
        val questions = mutableListOf<Question>()
        for (raw in loose.raws) {
            val prompt = oneLine(raw.prompt)
            val answer = oneLine(raw.answer)
            val wrong = raw.wrong.map(::oneLine).distinctBy(PackValidator::normalize)
            fun skip(kind: Problem.Kind, detail: String = "") {
                problems += Problem(raw.line, prompt.take(60), kind, detail)
            }
            val accepted = (raw.also + answer).map(PackValidator::normalize).toSet()
            val usable = wrong.filter { PackValidator.normalize(it) !in accepted }
            when {
                prompt.length < PackValidator.MIN_PROMPT || prompt.length > PackValidator.MAX_PROMPT ->
                    skip(Problem.Kind.PROMPT_LENGTH, "${prompt.length}")
                answer.isEmpty() -> skip(Problem.Kind.NO_ANSWER)
                answer.length > PackValidator.MAX_ANSWER -> skip(Problem.Kind.ANSWER_LENGTH, "${answer.length}")
                usable.size < wrong.size && usable.size < 3 -> skip(Problem.Kind.WRONG_EQUALS_RIGHT)
                usable.size < 3 -> skip(Problem.Kind.WRONG_ANSWERS, "${usable.size}")
                usable.take(3).any { it.length > PackValidator.MAX_ANSWER } -> skip(Problem.Kind.WRONG_ANSWER_LENGTH)
                !prompts.add(PackValidator.normalize(prompt)) -> skip(Problem.Kind.REPEATED)
                questions.size >= PackValidator.MAX_QUESTIONS -> skip(Problem.Kind.TOO_MANY)
                else -> {
                    var id = raw.id?.take(PackValidator.MAX_ID) ?: idFor(prompt)
                    if (!ids.add(id)) id = idFor(prompt).also { ids += it }
                    questions += Question(
                        id = id,
                        difficulty = raw.level,
                        prompt = prompt,
                        answer = answer,
                        aliases = raw.also.map(::oneLine).filter { it.isNotEmpty() && it.length <= PackValidator.MAX_ENTRY }.distinct().take(PackValidator.MAX_ALIASES),
                        distractors = usable.take(3),
                        fillIn = raw.fillIn ?: typable(answer),
                        explanation = shorten(oneLine(raw.why)),
                        tags = raw.tags.map(::oneLine).filter { it.isNotEmpty() && it.length <= PackValidator.MAX_ENTRY }.take(PackValidator.MAX_TAGS),
                    )
                }
            }
        }
        if (loose.raws.isEmpty()) problems += Problem(0, "", Problem.Kind.NOT_A_THEME)
        return Draft(oneLine(loose.name).take(60), oneLine(loose.description).take(200), questions, problems.sortedBy { it.line }, loose.id, loose.category, loose.json)
    }

    private fun shorten(text: String): String {
        if (text.length <= PackValidator.MAX_EXPLANATION) return text
        val cut = text.take(PackValidator.MAX_EXPLANATION - CUT.length)
        return cut.substringBeforeLast(' ', cut).trimEnd(',', ';', ':', ' ') + CUT
    }

    private val gaps = Regex("\\s+")

    private fun oneLine(text: String): String = text.replace(gaps, " ").trim()
}
