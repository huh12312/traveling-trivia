package io.github.huh12312.travelingtrivia.voicepack

import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Each of the hostile texts made espeak-ng 1.52.0.1 write out of bounds or crash when it got them as they are. */
class EspeakInputTest {
    @Test
    fun `ordinary text is left alone`() {
        for (text in listOf(
            "Which planet is known as the Red Planet?",
            "The U.S.A. won 1,234.5 points... in 19 96; isn't that O'Neill's?",
            "Pokémon, Dvořák, Łódź & fiancée – “£5 or €6”",
            "What does Ω stand for: Москва, 10 °C, ½ or √2?",
            "Llanfairpwllgwyngyllgogerychwyrndrobwllllantysiliogogogoch",
            "J.R.R. Tolkien, A.B.C.D.E.F.G.",
        )) assertEquals(listOf(text), EspeakInput.parts(text))
    }

    @Test
    fun `embedded commands do not get through`() {
        // CVE-2023-49994: 59 characters of punctuation fit, and nothing counts them.
        assertEquals(listOf("B${"!".repeat(59)} ${"!".repeat(41)} hi"), EspeakInput.parts("\u0001B${"!".repeat(100)} hi"))
        assertEquals(listOf("Say [ aI"), EspeakInput.parts("Say [\u0002aI"))
        for (c in (0..0x1F) + (0x7F..0x9F)) {
            if (c == '\n'.code) continue
            assertEquals(listOf("a b"), EspeakInput.parts("a${c.toChar()}b"), "U+%04X".format(c))
        }
        assertEquals(listOf("one\ntwo"), EspeakInput.parts("one\ntwo"))
    }

    @Test
    fun `what cannot be encoded or read is left out`() {
        assertEquals(listOf("a b"), EspeakInput.parts("a\uD83Db"))
        assertEquals(listOf("a b"), EspeakInput.parts("a\uFFFDb"))
        assertEquals(listOf("a b 😀"), EspeakInput.parts("a\u0C50b 😀"))
        assertEquals(emptyList(), EspeakInput.parts("\u0C50\u0001 \n"))
        assertEquals(emptyList(), EspeakInput.parts(""))
    }

    @Test
    fun `endless words and abbreviations are broken up`() {
        for (text in listOf("s'".repeat(220), "é".repeat(2_000), "漢a".repeat(900), "x".repeat(3_999))) {
            assertTrue(words(text).all { it.encodeToByteArray().size <= 60 }, text.take(10))
        }
        for (text in listOf("a.".repeat(200), "a. ".repeat(200), "a .".repeat(200), " .a".repeat(200), "é\u00AD.".repeat(200), "I" + " .é".repeat(200))) {
            val runs = EspeakInput.parts(text).flatMap { it.split(',') }
            assertTrue(runs.all { run -> run.count { it == '.' } <= 12 }, text.take(10))
        }
    }

    @Test
    fun `a text is cut into parts that fit, at the end of a sentence if possible`() {
        val sentence = "x".repeat(50) + " " + "y".repeat(48) + "."
        assertEquals(listOf("$sentence $sentence", sentence), EspeakInput.parts("$sentence $sentence $sentence"))
        val words = List(200) { "word" }.joinToString(" ")
        assertEquals(words, EspeakInput.parts(words).joinToString(" "))
        assertEquals(4_000, EspeakInput.parts("a".repeat(100_000)).sumOf { part -> part.count { it == 'a' } })
    }

    @Test
    fun `whatever comes in, what goes out keeps to the limits`() {
        val random = Random(1)
        val bits = listOf("s'", "a.", ".", " ", "\n", "\u0001B", "\u0002", "[", "é", "😀", "漢", "\uD800", "\u00AD", "\u200D", "1", "word", ",", "U.S.A.")
        repeat(3_000) {
            val few = List(1 + random.nextInt(4)) { bits[random.nextInt(bits.size)] }
            val text = buildString { repeat(random.nextInt(900)) { append((if (random.nextInt(5) == 0) bits else few).let { it[random.nextInt(it.size)] }) } }
            for (part in EspeakInput.parts(text)) {
                assertTrue(part.isNotBlank())
                assertTrue(part.encodeToByteArray().size <= 250)
                assertTrue(part.none { it != '\n' && it.isISOControl() })
                assertTrue(part.split(' ', '\n').all { it.encodeToByteArray().size <= 60 })
            }
        }
    }

    private fun words(text: String) = EspeakInput.parts(text).flatMap { it.split(' ') }
}
