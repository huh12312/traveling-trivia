package io.github.huh12312.travelingtrivia.voicepack

/**
 * Between espeak-ng, which knows how English is pronounced, and Kokoro, which can say it. Kokoro was trained on the phonemes of
 * Misaki, its authors' own library, which write diphthongs as one letter and a few sounds differently.
 */
object Phonemes {
    /** From Misaki's `EspeakFallback` (Apache-2.0, github.com/hexgrad/misaki), longest first. */
    private val COMMON = listOf(
        "ʔˌn\u0329" to "ʔn", "ʔn\u0329" to "ʔn", "c\u0327" to "k",
        "aɪ" to "I", "aʊ" to "W", "dʒ" to "ʤ", "eɪ" to "A", "tʃ" to "ʧ", "ɔɪ" to "Y", "əl" to "ᵊl",
        "ʲo" to "jo", "ʲə" to "jə", "ʲ" to "", "ɚ" to "əɹ", "r" to "ɹ", "x" to "k", "ç" to "k", "ɐ" to "ə", "ɬ" to "l", "\u0303" to "",
    )
    private val BRITISH = listOf("eə" to "ɛː", "iə" to "ɪə", "əʊ" to "Q", "æ" to "a")
    private val AMERICAN = listOf("oʊ" to "O", "ɜːɹ" to "ɜɹ", "ɜː" to "ɜɹ", "ɪə" to "iə", "ː" to "")
    private val LAST = listOf("e" to "A", "o" to "ɔ", "ɾ" to "T", "ʔ" to "t", "\u0327" to "")

    private val SYLLABIC = Regex("(\\S)\u0329")

    /** The "s" of "1990s", which espeak-ng leaves standing on its own. */
    private val LONE_S = Regex(" z(?=[ ,.;:!?]|$)")

    /** espeak-ng's British accent is an old-fashioned one, that ends "happy" on the vowel of "hip". */
    private val FINAL_Y = Regex("ɪ(?=[ ,.;:!?]|$)")

    fun toKokoro(ipa: String, british: Boolean): String {
        var s = ipa
        for ((from, to) in COMMON) s = s.replace(from, to)
        s = s.replace(SYLLABIC, "ᵊ$1").replace("\u0329", "")
        for ((from, to) in if (british) BRITISH else AMERICAN) s = s.replace(from, to)
        for ((from, to) in LAST) s = s.replace(from, to)
        s = s.replace(LONE_S, "z")
        if (british) s = s.replace(FINAL_Y, "i")
        return s.trim()
    }

    private val YEAR = Regex("""(?<![\d.,$£€])(1[1-9]|20)([1-9]\d)(?=s?\b)(?![.,]\d)""")
    private val EARLY_YEAR = Regex("""(?<![\d.,$£€])(1[1-9])0([1-9])\b(?![.,]\d)""")

    /** "1996" would be read as "nineteen hundred ninety-six". */
    fun readable(text: String): String = text.replace(EARLY_YEAR, "$1 oh $2").replace(YEAR, "$1 $2")

    /** What Kokoro is given at a time. Much less sounds clipped; more takes long to start, and to stop. */
    private const val ENOUGH = 60
    private const val MOST = 180

    /** Puts short sentences together ("A: Venus. B: Mars.") and takes very long ones apart, at a comma if there is one. */
    fun pieces(sentences: List<String>): List<String> {
        val pieces = mutableListOf<String>()
        for (sentence in sentences.flatMap(::split)) {
            val last = pieces.lastOrNull()
            if (last != null && (last.length < ENOUGH || sentence.length < ENOUGH / 3) && last.length + sentence.length < MOST) {
                pieces[pieces.size - 1] = "$last $sentence"
            } else {
                pieces += sentence
            }
        }
        return pieces
    }

    private fun split(sentence: String): List<String> {
        val parts = mutableListOf<String>()
        var rest = sentence.trim()
        while (rest.length > MOST) {
            val window = rest.substring(0, MOST)
            val pause = window.lastIndexOfAny(charArrayOf(',', ';', ':')).takeIf { it >= MOST / 3 }
            val at = pause?.plus(1) ?: window.lastIndexOf(' ').takeIf { it > 0 } ?: MOST
            parts += rest.substring(0, at).trim()
            rest = rest.substring(at).trim()
        }
        return (parts + rest).filter { it.isNotEmpty() }
    }
}
