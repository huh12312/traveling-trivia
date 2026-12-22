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
 *
 * Many wrong answers are real names that happen to be spelled almost like the right one, so edits are
 * also limited word by word: "Drogo Baggins" is not a typo of "Frodo Baggins" (two edits in a
 * five-letter word), "Arathorn I" is not "Arathorn II", and in a short answer the first letter must be
 * right or at least sound alike ("Kili" is not "Fili", but "Katerpie" is "Caterpie").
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

    /** Short tokens that name something rather than spell it; one letter makes a different answer. */
    private val romanNumerals = setOf("i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x")

    /** First letters a player spelling by ear could mix up. */
    private val soundAlikes = listOf("cksq", "gj", "eiy")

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
        val typedForms = spacelessForms(input.take(MAX_INPUT))
        if ((listOf(question.answer) + question.aliases).any { target -> spacelessForms(target).any { it in typedForms } }) return true

        val typedDigits = digitsIn(typed)
        var best = Int.MAX_VALUE
        for (target in targets) {
            val allowed = allowedEdits(target)
            if (allowed == 0 || abs(target.length - typed.length) > allowed) continue
            if (digitsIn(target) != typedDigits) continue
            val distance = editDistance(typed, target)
            if (distance <= allowed && distance < best && plausibleTypo(typed, target)) best = distance
        }
        if (best == Int.MAX_VALUE) {
            // The typo may be in the article itself ("Te Leaky Cauldron"), which then was not recognised as one.
            val whole = withArticle(input.take(MAX_INPUT))
            val articleTypo = (listOf(question.answer) + question.aliases).any { answer ->
                val target = withArticle(answer)
                startsWithArticle(whole) != startsWithArticle(target) && target.length > 7 &&
                    digitsIn(target) == typedDigits && editDistance(whole, target) == 1
            }
            if (!articleTypo) return false
            best = 1
        }
        return wrong.none { editDistance(typed, it) <= best }
    }

    /** The canonical form both the input and the accepted answers are reduced to before comparing. */
    fun normalize(text: String): String {
        val tokens = words(text).map { numberWords[it] ?: it }
        return dropArticle(tokens).joinToString(" ")
    }

    private fun withArticle(text: String) = words(text).joinToString(" ") { numberWords[it] ?: it }

    private fun startsWithArticle(words: String) = words.substringBefore(' ') in articles

    private fun dropArticle(tokens: List<String>) = if (tokens.size > 1 && tokens.first() in articles) tokens.drop(1) else tokens

    /**
     * Ways of writing [text] that count as the same however it is spaced: with number words as digits,
     * as spelled ("Thirty-six" = "thirtysix"), without "and", and with a leading article run into the next word.
     */
    private fun spacelessForms(text: String): Set<String> {
        val all = words(text)
        val spelled = dropArticle(all)
        return listOf(spelled, spelled.filter { it != "and" }).flatMapTo(HashSet()) { form ->
            listOf(joinWithDigits(form), form.joinToString(""))
        }.apply { add(all.joinToString("")) }.filterTo(HashSet()) { it.isNotEmpty() }
    }

    /** Number words become digits, but a gap stays between two numbers: "twenty two" is not 202. */
    private fun joinWithDigits(words: List<String>) = buildString {
        words.forEachIndexed { i, word ->
            val digits = numberWords[word]
            val touchesNumber = isNotEmpty() && last().isDigit() && (digits ?: word).first().isDigit()
            if (touchesNumber && (digits != null || words[i - 1] in numberWords)) append(' ')
            append(digits ?: word)
        }
    }

    /** Lowercase words without accents or punctuation. */
    private fun words(text: String): List<String> {
        val folded = buildString(text.length) {
            for (c in text.lowercase()) append(foldedLetters[c] ?: c)
        }
        val plain = Normalizer.normalize(folded, Normalizer.Form.NFKD)
            .replace(marks, "")
            .lowercase()
            .replace("&", " and ")
            .replace(apostrophes, "")
        return plain.split(separators).filter { it.isNotEmpty() }
    }

    /** False when the edits between two already-close strings fall where they make a different name. */
    private fun plausibleTypo(typed: String, target: String): Boolean {
        val typedWords = typed.split(' ')
        val targetWords = target.split(' ')
        // A missing or extra space moved the word boundaries; only the overall allowance applies.
        if (typedWords.size != targetWords.size) return true
        if (allowedEdits(target) == 1 && !startsAlike(typed, target)) return false
        return typedWords.zip(targetWords).all { (a, b) -> a == b || plausibleWordTypo(a, b) }
    }

    private fun plausibleWordTypo(typed: String, target: String): Boolean {
        if (target.length == 1 || target in romanNumerals) return false
        return target.length > 7 || editDistance(typed, target) <= 1
    }

    private fun startsAlike(typed: String, target: String): Boolean =
        typed.first() == target.first() ||
            typed.startsWith(target.take(2).reversed()) || // the first two letters swapped
            soundAlikes.any { typed.first() in it && target.first() in it }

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
