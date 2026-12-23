package io.github.huh12312.travelingtrivia.voice

/**
 * Rewrites text meant for the eye into text that sounds right when read out: symbols and abbreviations as words, brackets as
 * pauses, and nothing an engine might spell out or stumble over. Whole numbers, years and prices are left to the engine.
 */
object SpeechText {
    /** Longer than any bundled question or explanation; what an AI wrote is cut at a word. */
    const val MAX_LENGTH = 600

    private val abbreviations = mapOf(
        "Mr" to "Mister", "Mrs" to "Missus", "Ms" to "Miz", "Dr" to "Doctor", "Prof" to "Professor", "St" to "Saint", "Mt" to "Mount",
        "Jr" to "Junior", "Sr" to "Senior", "Lt" to "Lieutenant", "Sgt" to "Sergeant", "Capt" to "Captain", "Gen" to "General",
        "Bros" to "Brothers", "Inc" to "Inc", "Ltd" to "Limited", "Co" to "Company", "Vol" to "Volume", "vs" to "versus",
        "etc" to "et cetera",
    )
    private val abbreviation = Regex("""\b(${abbreviations.keys.joinToString("|")})\.(?=\W|$)""")

    /** Kings, popes and the like, whose numeral is "the Eighth" rather than "eight". */
    private const val RULERS = "Henry|Elizabeth|Charles|George|Louis|Philip|Richard|Edward|James|William|Ramesses|Ramses|Napoleon|Pius|" +
        "Paul|John|Benedict|Leo|Gregory|Francis|Alexander|Frederick|Friedrich|Wilhelm|Nicholas|Peter|Catherine|Ivan|Ferdinand|Alfonso|" +
        "Umberto|Leopold|Christian|Gustav|Otto|Mehmed|Murad|Selim|Suleiman|Darius|Xerxes|Cyrus|Ptolemy|Thutmose|Amenhotep|Ecthelion"
    private val ordinals = listOf(
        "Second", "Third", "Fourth", "Fifth", "Sixth", "Seventh", "Eighth", "Ninth", "Tenth", "Eleventh", "Twelfth", "Thirteenth",
        "Fourteenth", "Fifteenth", "Sixteenth", "Seventeenth", "Eighteenth", "Nineteenth", "Twentieth",
    )
    private val numerals = listOf("II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII", "XIII", "XIV", "XV", "XVI", "XVII", "XVIII", "XIX", "XX")
    private val numeral = Regex("""\b(\p{Lu}[\p{L}'-]*) (${numerals.filter { it.length > 1 }.sortedByDescending { it.length }.joinToString("|")})\b(?![-/&*])""")

    /** A question with a gap in it, which has to be heard. */
    private val asksForGap = Regex("""\b(complet|finish|fill|missing|which word)""", RegexOption.IGNORE_CASE)

    /** Emoji, pictographs, control and formatting characters. */
    private val unspeakable = Regex("""[\p{So}\p{Cn}\p{Co}\p{Cs}\p{Cc}\p{Cf}\x{FE00}-\x{FE0F}\x{1F3FB}-\x{1F3FF}]""")

    /** A question, answer or explanation, as a complete sentence. Empty if there is nothing to say. */
    fun sentence(text: String): String {
        var s = text.replace('’', '\'').replace('‘', '\'').replace(Regex("""\s+"""), " ")
        // Before the symbols go: these are symbols with a meaning.
        s = s.replace("°C", " degrees Celsius").replace("°F", " degrees Fahrenheit").replace("°", " degrees")
        s = s.replace("©", "").replace("®", "").replace("™", "")
        s = unspeakable.replace(s, " ")

        s = Regex("""_{2,}""").replace(s, "blank")
        s = Regex("""…|\.{3,}""").replace(s, if (asksForGap.containsMatchIn(s)) " blank " else ", ")

        s = letters(s)
        s = symbols(s)
        s = numbers(s)
        s = Regex("""(?<!\S)\.(?=\p{L})""").replace(s, "dot ")
        s = abbreviation.replace(s) { m ->
            val word = abbreviations.getValue(m.groupValues[1])
            // The full stop may have been the end of the sentence as well.
            if (m.range.last == s.trimEnd().lastIndex) "$word." else word
        }
        s = Regex("""\bNo\. ?(?=\d)""").replace(s, "Number ")
        s = Regex("""\bSaint(?=[.?!]|$)""").replace(s, "Street").takeIf { "St." in text } ?: s

        // Quotation marks say nothing aloud; an apostrophe inside a word does.
        s = s.replace(Regex("""["“”„«»]"""), "").replace(Regex("""(?<![\p{L}\d])'|'(?![\p{L}\d])"""), "")
        // Brackets are an aside: a pause on either side.
        s = s.replace("(s)", "s").replace(Regex("""\s*[(\[{]\s*"""), ", ").replace(Regex("""\s*[)\]}]"""), ", ")
        s = s.replace(Regex("""\s+[-–—]+\s+|—"""), ", ").replace("¿", "").replace("¡", "").replace("ʻ", "")
        return tidy(s)
    }

    /** A player's name: without emoji and decoration. Empty if nothing is left that can be said. */
    fun name(text: String): String =
        unspeakable.replace(text, " ").replace(Regex("""[^\p{L}\p{M}\p{N}' -]"""), " ").replace(Regex("""\s+"""), " ").trim(' ', '-', '\'')
            .takeIf { name -> name.any { it.isLetterOrDigit() } }.orEmpty()

    /** "U.S.", "AT&T" and "J. K.": letters, one by one. */
    private fun letters(text: String): String {
        var s = Regex("""\b(?:\p{Lu}\.){2,}""").replace(text) { m -> m.value.replace(".", " ").trim().let { if (m.range.last == text.trimEnd().lastIndex) "$it." else it } }
        s = Regex("""\bUS\b""").replace(s, "U S")
        s = Regex("""\b(\p{Lu})\.(?= ?\p{Lu})""").replace(s, "$1")
        return Regex("""\b(\p{Lu}{1,3})&(\p{Lu})\b""").replace(s) { m -> m.groupValues[1].toList().joinToString(" ") + " and " + m.groupValues[2] }
    }

    private fun symbols(text: String): String = text
        .replace(Regex("""\s*&\s*"""), " and ")
        .replace(Regex("""#(?=\d)"""), "number ")
        .replace("#", " hash ")
        .replace(Regex("""(?<=\d)\*"""), " ").replace("*", "")
        .replace("²", " squared").replace("³", " cubed").replace("π", "pi")
        .replace(Regex("""\^\s*[-−–](?=\d)"""), " to the power of minus ").replace("^", " to the power of ")
        .replace(Regex("""(?<=\d)/(?=\p{Ll})|(?<=\p{Ll})/(?=\d)"""), " over ")
        .replace(Regex("""(?<!\d)/|/(?!\d)"""), " ")
        .replace("+", " plus ").replace("=", " equals ").replace("×", " times ").replace("÷", " divided by ")
        .replace("%", " percent").replace("<", " less than ").replace(">", " greater than ").replace("~", " about ")
        .replace(Regex("""\s@\s|@"""), " at ").replace(Regex("""[_|\\`]"""), " ")

    private fun numbers(text: String): String {
        // "World 1-1" is a place; "1914-18" and "73-0" are "to".
        var s = Regex("""\b(World|Level|Stage) (\d+)-(\d+)\b""").replace(text, "$1 $2 $3")
        s = Regex("""(?<![\d\p{L}-])(\d{1,4})[-–](\d{1,4})(?![\d\p{L}-])""").replace(s) { m ->
            val (from, to) = m.destructured
            if (to.length > from.length && from.length == 3) m.value else "$from to $to" // not a telephone number
        }
        return numeral.replace(s) { m ->
            val (before, roman) = m.destructured
            val n = numerals.indexOf(roman) + 2
            if (Regex(RULERS).matches(before)) "$before the ${ordinals[n - 2]}" else "$before $n"
        }
    }

    /** The same for part of a sentence: without the full stop. */
    fun phrase(text: String): String = sentence(text).removeSuffix(".")

    /** Puts right what comes of fitting a [phrase] into a sentence, such as "Who?." */
    fun assembled(text: String): String = tidy(text)

    /** One space, one mark at a time, and a mark at the end, which is what makes an engine's voice fall. */
    private fun tidy(text: String): String {
        var s = text.replace(Regex("""\s+"""), " ").replace(Regex(""" (?=[,.?!;:])"""), "")
        s = s.replace(Regex("""[,;:](?:\s*,)+"""), ",").replace(Regex(""",\s*(?=[.?!:;])"""), "")
        s = s.replace(Regex("""([?!])[.,]+"""), "$1").replace(Regex("""\.{2,}"""), ".").trim(' ', ',', ';', ':')
        s = s.replace(Regex(""",(?=\p{L})"""), ", ")
        if (s.none { it.isLetterOrDigit() }) return ""
        if (s.length > MAX_LENGTH) s = s.take(MAX_LENGTH).substringBeforeLast(' ').trimEnd(',', ';', ':')
        return if (s.last() in ".?!") s else "$s."
    }
}
