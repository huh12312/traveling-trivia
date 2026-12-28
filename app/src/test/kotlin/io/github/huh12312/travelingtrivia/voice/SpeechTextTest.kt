package io.github.huh12312.travelingtrivia.voice

import io.github.huh12312.travelingtrivia.core.pack.PackJson
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpeechTextTest {
    private fun check(vararg pairs: Pair<String, String>) {
        for ((written, spoken) in pairs) assertEquals(spoken, SpeechText.sentence(written), "for <$written>")
    }

    @Test
    fun `plain sentences are left alone`() = check(
        "In which city is Breaking Bad mainly set?" to "In which city is Breaking Bad mainly set?",
        "It cost $1.7 billion in 1994, or 45,000 a day." to "It cost $1.7 billion in 1994, or 45,000 a day.",
        "Who was Théoden's half-sister?" to "Who was Théoden's half-sister?",
        "Hedwig" to "Hedwig.",
    )

    @Test
    fun `symbols become words`() = check(
        "Batman & Robin" to "Batman and Robin.",
        "AT&T, M&M's and the S&P 500" to "A T and T, M and M's and the S and P 500.",
        "Rick Potion #9" to "Rick Potion number 9.",
        "The # symbol" to "The hash symbol.",
        "M*A*S*H, *NSYNC and 4*Town" to "MASH, NSYNC and 4 Town.",
        "180° longitude at 20 °C" to "180 degrees longitude at 20 degrees Celsius.",
        "π²/6" to "pi squared over 6.",
        "10^-28 m, MV = PT" to "10 to the power of minus 28 m, MV equals PT.",
        "Disney+" to "Disney plus.",
        "1 + 1/4, then 1/n²" to "1 plus 1/4, then 1 over n squared.",
        "A Ghost/Dark type, 50%" to "A Ghost Dark type, 50 percent.",
        "the first .com name" to "the first dot com name.",
    )

    @Test
    fun `gaps are heard, and other dots are a pause`() = check(
        "'Moon ___ Power': which word is missing?" to "Moon blank Power: which word is missing?",
        "Complete the line: \"I am the one who ...!\"" to "Complete the line: I am the one who blank!",
        "Well... who was it?" to "Well, who was it?",
    )

    @Test
    fun `brackets and dashes are a pause, quotation marks nothing`() = check(
        "In The Matrix (1999), what is \"it\"?" to "In The Matrix, 1999, what is it?",
        "Who sang it in “Frozen” (2013)?" to "Who sang it in Frozen, 2013?",
        "One thing — or another – and a well-known one" to "One thing, or another, and a well-known one.",
        "¡Hola! and ‘Dunkin’’" to "Hola! and Dunkin.",
        "Reindeer(s) Are Better" to "Reindeers Are Better.",
    )

    @Test
    fun `abbreviations and initials`() = check(
        "Which U.S. agency?" to "Which U S agency?",
        "It is in the U.S." to "It is in the U S.",
        "Whose portrait is on the US $1 bill?" to "Whose portrait is on the U S $1 bill?",
        "J.K. Rowling, J. R. R. Tolkien" to "J K Rowling, J R R Tolkien.",
        "Mr. White vs. Dr. No" to "Mister White versus Doctor No.",
        "Super Mario Bros. 3" to "Super Mario Brothers 3.",
        "Donkey Kong Jr." to "Donkey Kong Junior.",
        "St. Louis" to "Saint Louis.",
        "Wall St." to "Wall Street.",
        "Monsters, Inc." to "Monsters, Inc.",
        "Mark III No. 11" to "Mark 3 Number 11.",
    )

    @Test
    fun `ranges, places and numerals`() = check(
        "The 1884-85 conference" to "The 1884 to 85 conference.",
        "5-3" to "5 to 3.",
        "World 1-1" to "World 1 1.",
        "867-5309, B1-66ER, 1-2-3" to "867-5309, B1-66ER, 1-2-3.",
        "World War II and Frozen II" to "World War 2 and Frozen 2.",
        "Henry VIII and John Paul II" to "Henry the Eighth and John Paul the Second.",
        "The VIX and Malcolm X" to "The VIX and Malcolm X.",
    )

    @Test
    fun `odd input never comes out worse`() {
        check("" to "", "  \n " to "", "🎉🎉" to "", "?!" to "", "Two\nlines  here" to "Two lines here.", "Who?." to "Who?")
        val long = SpeechText.sentence("word ".repeat(500))
        assertTrue(long.length <= SpeechText.MAX_LENGTH + 1 && long.endsWith("word."))
    }

    @Test
    fun `names are said without their decoration`() {
        for ((written, spoken) in listOf(
            "Quiet Tiger" to "Quiet Tiger",
            "🦊 Sam ✨" to "Sam",
            "xX_Zoë_Xx" to "xX Zoë Xx",
            "O'Brien-2" to "O'Brien-2",
            "👨‍👩‍👧" to "",
            "(-_-)" to "",
            "Мария" to "Мария",
        )) assertEquals(spoken, SpeechText.name(written))
    }

    @Test
    fun `everything in the bundled themes comes out speakable`() {
        val odd = Regex("""[^\p{L}\p{M}\p{N}\p{Sc} ,.?!:;'%/-]| [,.?!:;]|[,:;][,.?!:;]|\.\.|  """)
        val texts = listOf("packs", "more/packs").flatMap { File("../content/$it").listFiles().orEmpty().toList() }.filter { it.extension == "json" }.flatMap { file ->
            PackJson.decode(file.readText()).questions.flatMap { q -> listOf(q.prompt, q.explanation, q.answer) + q.distractors }
        }
        assertTrue(texts.size > 80_000)
        for (text in texts.filter { it.isNotBlank() }) {
            val spoken = SpeechText.sentence(text)
            assertTrue(spoken.isNotEmpty() && spoken.last() in ".?!", "<$text> became <$spoken>")
            assertEquals(null, odd.find(spoken)?.value, "<$text> became <$spoken>")
        }
    }
}
