package io.github.huh12312.travelingtrivia.core.match

import io.github.huh12312.travelingtrivia.core.model.Question
import java.text.Normalizer
import kotlin.math.abs

/**
 * Judges typed (fill-in) answers. Multiple choice is judged by exact option equality and never comes here.
 *
 * Both sides are normalised first: case, accents, punctuation, a leading "the/a/an", extra spaces,
 * `&` vs "and", and number words up to twenty (`seven` = `7`) are all forgiven. Then the input must equal
 * the answer or one of its aliases, give or take a small typo:
 *
 * | normalised target      | edits allowed (Damerau-Levenshtein) |
 * |------------------------|-------------------------------------|
 * | 3 chars or fewer       | 0                                   |
 * | purely numeric         | 0                                   |
 * | 4 to 7 chars           | 1                                   |
 * | 8 chars or more        | 2                                   |
 *
 * Guards against rewarding a wrong answer: a blank never matches, an input equal to one of the
 * question's distractors never matches, a typo may not change a number ("Route 2" is not "Route 1"),
 * and a typo that lands at least as close to a distractor as to the answer is not accepted.
 */
object AnswerMatcher {
    private const val MAX_INPUT = 120

    private val numberWords: Map<String, String> = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen",
        "nineteen", "twenty",
    ).withIndex().associate { (value, word) -> word to value.toString() }

    private val articles = setOf("the", "a", "an")

    /** Letters that NFKD does not split into a base letter plus an accent. */
    private val foldedLetters = mapOf(
        'ø' to "o", 'ł' to "l", 'ß' to "ss", 'æ' to "ae", 'œ' to "oe", 'đ' to "d", 'ð' to "d", 'þ' to "th", 'ı' to "i",
    )

    private val marks = Regex("\\p{M}+")
    private val apostrophes = Regex("['’‘`´]")
    private val separators = Regex("[^\\p{L}\\p{N}]+")
    private val digitRuns = Regex("\\d+")

    fun matches(input: String, question: Question): Boolean {
        val typed = normalize(input.take(MAX_INPUT))
        if (typed.isEmpty()) return false

        val wrong = question.distractors.map(::normalize).filter { it.isNotEmpty() }
        if (typed in wrong) return false

        val targets = (listOf(question.answer) + question.aliases).map(::normalize).filter { it.isNotEmpty() }.distinct()
        val typedCompact = typed.replace(" ", "")
        if (targets.any { it == typed || it.replace(" ", "") == typedCompact }) return true

        val typedDigits = digitsIn(typed)
        var best = Int.MAX_VALUE
        for (target in targets) {
            val allowed = allowedEdits(target)
            if (allowed == 0 || abs(target.length - typed.length) > allowed) continue
            if (digitsIn(target) != typedDigits) continue
            val distance = editDistance(typed, target)
            if (distance <= allowed && distance < best) best = distance
        }
        if (best == Int.MAX_VALUE) return false
        return wrong.none { editDistance(typed, it) <= best }
    }

    /** The canonical form both the input and the accepted answers are reduced to before comparing. */
    fun normalize(text: String): String {
        val folded = buildString(text.length) {
            for (c in text.lowercase()) append(foldedLetters[c] ?: c)
        }
        val plain = Normalizer.normalize(folded, Normalizer.Form.NFKD)
            .replace(marks, "")
            .lowercase()
            .replace("&", " and ")
            .replace(apostrophes, "")
        val tokens = plain.split(separators).filter { it.isNotEmpty() }.map { numberWords[it] ?: it }
        val meaningful = if (tokens.size > 1 && tokens.first() in articles) tokens.drop(1) else tokens
        return meaningful.joinToString(" ")
    }

    /** Typos forgiven for a normalised target of this shape. */
    fun allowedEdits(normalizedTarget: String): Int = when {
        normalizedTarget.all { it.isDigit() || it == ' ' } -> 0
        normalizedTarget.length <= 3 -> 0
        normalizedTarget.length <= 7 -> 1
        else -> 2
    }

    /**
     * Damerau-Levenshtein distance (optimal string alignment): insertions, deletions, substitutions
     * and swaps of two neighbouring characters each cost 1.
     */
    fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var twoBack = IntArray(b.length + 1)
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var best = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    best = minOf(best, twoBack[j - 2] + 1)
                }
                current[j] = best
            }
            val recycled = twoBack
            twoBack = previous
            previous = current
            current = recycled
        }
        return previous[b.length]
    }

    private fun digitsIn(normalized: String): List<String> = digitRuns.findAll(normalized).map { it.value }.toList()
}
