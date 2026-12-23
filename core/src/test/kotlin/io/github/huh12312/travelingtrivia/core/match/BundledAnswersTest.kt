package io.github.huh12312.travelingtrivia.core.match

import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.core.pack.PackJson
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/** The matcher against every question that ships with the app. */
class BundledAnswersTest {
    private val questions: List<Question> = File(System.getProperty("packs.dir") ?: error("system property packs.dir is not set"))
        .listFiles { f -> f.name.endsWith(".json") }.orEmpty()
        .flatMap { PackJson.decode(it.readText()).questions }

    private val Question.accepted get() = listOf(answer) + aliases

    private fun report(what: String, problems: List<String>) {
        assertTrue(questions.size >= 800, "only ${questions.size} questions loaded")
        if (problems.isNotEmpty()) fail("${problems.size} $what:\n" + problems.take(60).joinToString("\n"))
    }

    @Test
    fun `every answer and alias is accepted however it is cased, spaced or punctuated`() {
        report("rejected", questions.flatMap { q ->
            q.accepted.flatMap { a ->
                val noArticle = a.replace(Regex("^(the|a|an) ", RegexOption.IGNORE_CASE), "")
                val plain = a.filter { it.isLetter() || it in '0'..'9' || it == ' ' || it.category.code[0] == 'N' }
                listOf(
                    a, a.lowercase(), a.uppercase(), " $a. ", plain, plain.replace(" ", ""),
                    a.replace('-', ' '), noArticle, "the $noArticle", a.replace("'", "\u2019"),
                ).filterNot { AnswerMatcher.matches(it, q) }.map { "${q.id}: '$it' for '$a'" }
            }
        })
    }

    @Test
    fun `no distractor is accepted`() {
        report("distractors accepted", questions.flatMap { q ->
            q.distractors.flatMap { d ->
                listOf(d, d.lowercase(), "the $d", d.filter { it.isLetterOrDigit() || it == ' ' }, d.filter { it.isLetterOrDigit() })
                    .filter { AnswerMatcher.matches(it, q) }.map { "${q.id}: '$it' for '${q.answer}'" }
            }
        })
    }

    @Test
    fun `one typo in a long answer is forgiven`() {
        val numbers = Regex("\\d|zero|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|teen|twenty", RegexOption.IGNORE_CASE)
        val shortWords = Regex("(^|[^\\p{L}])(\\p{L}|[IVX]+)(?![\\p{L}])") // initials and numerals must be right
        report("typos rejected", questions.filter { it.fillIn }.flatMap { q ->
            q.accepted.filter { AnswerMatcher.normalize(it).length >= 8 && !numbers.containsMatchIn(it) && !shortWords.containsMatchIn(it) }
                .flatMap { a ->
                    (1 until a.length - 1).filter { a[it].isLetter() }.flatMap { i ->
                        listOf(a.removeRange(i, i + 1), a.replaceRange(i, i + 1, "q"), a.replaceRange(i, i, "q"))
                    }
                        // A slip that happens to spell a number ("Seven" for "Steven", "four" for "flour") is a different
                        // answer to the matcher, which never forgives a wrong number.
                        .filterNot { numbers.containsMatchIn(it) }
                        .filterNot { AnswerMatcher.matches(it, q) }.map { "${q.id}: '$it' for '$a'" }
                }
        })
    }

    @Test
    fun `no other number is accepted for a numeric answer`() {
        report("wrong numbers accepted", questions.filter { it.fillIn && AnswerMatcher.normalize(it.answer).toIntOrNull() != null }.flatMap { q ->
            val right = AnswerMatcher.normalize(q.answer).toInt()
            (0..2_000).filter { it != right && AnswerMatcher.matches(it.toString(), q) }.map { "${q.id}: $it for ${q.answer}" }
        })
    }
}
