package io.github.huh12312.travelingtrivia.llm.internal

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.core.pack.PackValidator
import io.github.huh12312.travelingtrivia.llm.LlmErrorKind
import io.github.huh12312.travelingtrivia.llm.LlmException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.text.Normalizer

/** Turns model replies into pack questions: parsing, ids, and the final validation pass. */
internal object PackAssembly {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** `<prefix>-<e|m|h|x>-<NNN>`, the id scheme from content/SCHEMA.md. */
    private val idPattern = Regex("^([a-z0-9]+(?:-[a-z0-9]+)*)-([emhx])-(\\d+)$")

    data class Batch(val description: String?, val questions: List<Question>, val malformed: Int)

    /**
     * Reads one write-step reply. Entries that are not usable question objects are counted in
     * [Batch.malformed] instead of failing the batch. Throws [LlmException] (BAD_OUTPUT) when the
     * reply as a whole is not JSON, which is what a cut-off reply looks like.
     */
    fun parseBatch(reply: String, difficulty: Difficulty, context: CallContext): Batch {
        val root = try {
            json.parseToJsonElement(extractJson(reply))
        } catch (e: SerializationException) {
            throw context.failure(LlmErrorKind.BAD_OUTPUT)
        } catch (e: IllegalArgumentException) {
            throw context.failure(LlmErrorKind.BAD_OUTPUT)
        }
        val items: JsonArray = when (root) {
            is JsonArray -> root
            is JsonObject -> root["questions"] as? JsonArray ?: throw context.failure(LlmErrorKind.BAD_OUTPUT)
            else -> throw context.failure(LlmErrorKind.BAD_OUTPUT)
        }
        val description = (root as? JsonObject)?.string("description")
        var malformed = 0
        val questions = items.mapNotNull { item ->
            (item as? JsonObject)?.let { toQuestion(it, difficulty) } ?: run { malformed++; null }
        }
        return Batch(description, questions, malformed)
    }

    /** Models without enforced structured output sometimes wrap the object in a code fence or a sentence. */
    private fun extractJson(reply: String): String {
        val text = reply.trim()
        if (text.startsWith("{") || text.startsWith("[")) return text
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        return if (start in 0 until end) text.substring(start, end + 1) else text
    }

    private fun toQuestion(o: JsonObject, difficulty: Difficulty): Question? {
        val prompt = o.string("prompt") ?: return null
        val answer = o.string("answer") ?: return null
        val distractors = o.strings("distractors") ?: return null
        val answerKey = PackValidator.normalize(answer)
        if (givesAwayAnswer(prompt, answerKey)) return null
        val aliases = o.strings("aliases").orEmpty()
            .filter { it.isNotBlank() && PackValidator.normalize(it) != answerKey }
            .distinctBy(PackValidator::normalize)
        val tags = o.strings("tags").orEmpty().map { it.lowercase() }.filter { it.isNotBlank() }.distinct().take(2)
        val fillIn = (o["fillIn"] as? JsonPrimitive)?.booleanOrNull ?: true
        return Question(
            id = "",
            difficulty = difficulty,
            prompt = prompt,
            answer = answer,
            aliases = aliases,
            distractors = distractors,
            // Long or many-word answers are unfair to type whatever the model said.
            fillIn = fillIn && answer.length <= 30 && answer.split(' ').size <= 4,
            explanation = shorten(o.string("explanation").orEmpty(), PackValidator.MAX_EXPLANATION),
            tags = tags.ifEmpty { listOf("general") },
        )
    }

    /** The same check as tools/validate_packs.py: the whole answer appears in the prompt. */
    private fun givesAwayAnswer(prompt: String, answerKey: String): Boolean =
        answerKey.length >= 4 && " $answerKey " in " ${PackValidator.normalize(prompt)} "

    /** Models overshoot character limits a little; that is no reason to lose a good question. */
    private fun shorten(text: String, max: Int): String =
        if (text.length <= max) text else text.take(max - 1).substringBeforeLast(' ').trimEnd(' ', ',', ';', ':', '.') + "…"

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.strings(key: String): List<String>? =
        (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.content?.trim() }

    /** A kebab-case pack id for a new theme, e.g. "Studio Ghibli films" -> "studio-ghibli-films". */
    fun slug(themeName: String): String {
        val ascii = Normalizer.normalize(themeName, Normalizer.Form.NFKD).replace(Regex("\\p{M}+"), "")
        val full = ascii.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        val slug = full.take(48).trim('-')
        val lostLetters = ascii.any { it.isLetterOrDigit() && it.lowercaseChar() !in 'a'..'z' && it !in '0'..'9' }
        if (slug.isNotEmpty() && slug == full && !lostLetters) return slug
        // Part of the name is missing from the slug, so two themes could share it and overwrite each
        // other. A hash of the whole name keeps the id stable and distinct.
        val hash = (themeName.trim().lowercase().hashCode().toLong() and 0xffffffffL).toString(36)
        return slug.ifEmpty { "theme" } + "-" + hash
    }

    /**
     * The id prefix for new questions: whatever the existing pack already uses, otherwise initials
     * of the pack id ("lord-of-the-rings" -> "lotr") or the start of a one-word id ("disney" -> "dis").
     */
    fun idPrefix(packId: String, existing: Pack?): String {
        existing?.questions
            ?.mapNotNull { idPattern.matchEntire(it.id)?.groupValues?.get(1) }
            ?.groupingBy { it }?.eachCount()?.maxByOrNull { it.value }?.key
            ?.let { return it }
        val words = packId.split('-').filter { it.isNotEmpty() }
        val prefix = if (words.size >= 2) words.joinToString("") { it.take(1) }.take(6) else packId.take(3)
        return prefix.ifEmpty { "q" }
    }

    fun letter(difficulty: Difficulty): Char = when (difficulty) {
        Difficulty.EASY -> 'e'
        Difficulty.MEDIUM -> 'm'
        Difficulty.HARD -> 'h'
        Difficulty.EXPERT -> 'x'
    }

    data class Assembled(val pack: Pack, val dropped: Int)

    /**
     * The check step. Drops questions that fail [PackValidator] or repeat [existing], keeps at most
     * [perDifficulty] per level, and numbers the survivors after the highest id [existing] already
     * uses. [shell] supplies the pack id, name, description and version.
     */
    fun assemble(shell: Pack, drafts: List<Question>, existing: Pack?, perDifficulty: Int): Assembled {
        // Validate before numbering so ids come out without gaps. Placeholder ids only need to be unique.
        val placeholders = drafts.mapIndexed { i, q -> q.copy(id = "~draft-$i") }
        val (clean, droppedFirst) = PackValidator.sanitize(shell.copy(questions = placeholders), existing)

        val prefix = idPrefix(shell.id, existing)
        val numbered = Difficulty.entries.flatMap { level ->
            val letter = letter(level)
            val taken = existing?.questions.orEmpty().mapNotNull { q ->
                idPattern.matchEntire(q.id)?.groupValues
                    ?.takeIf { it[1] == prefix && it[2] == letter.toString() }?.get(3)?.toIntOrNull()
            }
            val first = (taken.maxOrNull() ?: 0) + 1
            clean.questions.filter { it.difficulty == level }.take(perDifficulty).mapIndexed { i, q ->
                q.copy(id = "$prefix-$letter-${(first + i).toString().padStart(3, '0')}")
            }
        }
        // Authoritative pass over the final ids; nothing should fall out here.
        val (final, droppedSecond) = PackValidator.sanitize(shell.copy(questions = numbered), existing)
        return Assembled(final, droppedFirst + droppedSecond)
    }
}
