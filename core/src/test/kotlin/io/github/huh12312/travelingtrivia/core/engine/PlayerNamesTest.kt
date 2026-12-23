package io.github.huh12312.travelingtrivia.core.engine

import java.text.Normalizer
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlayerNamesTest {
    private fun clean(name: String) = PlayerNames.clean(name, 16)

    @Test
    fun `ordinary names in any script and with emoji are left alone`() {
        val names = listOf(
            "Sam", "Zoë", "Jürgen", "O'Neil-Smith", "Nguyễn Ánh", "Владимир", "Γιώργος", "עִבְרִית", "مُحَمَّد", "अर्जुन", "ப்ரியா", "สมชายที่รัก", "မြို့", "ශ්\u200Dරී",
            "山田太郎", "葛\uDB40\uDD00城", "한국어", "👍", "👨‍👩‍👧‍👦", "🏳️‍🌈", "👩🏽‍🚀 Ann", "❤️‍🔥", "🇳🇱🇩🇪", "1️⃣", "🐈‍⬛",
            "🏴\uDB40\uDC67\uDB40\uDC62\uDB40\uDC65\uDB40\uDC6E\uDB40\uDC67\uDB40\uDC7F",
        )
        for (name in names) assertEquals(Normalizer.normalize(name, Normalizer.Form.NFC), clean(name), name)
        assertEquals("Zoë", clean("Zoe\u0308"), "an accent typed separately")
    }

    @Test
    fun `what cannot be seen is taken out`() {
        val blank = listOf(
            "", " ", "\u00A0\u3000", "\u2028", "\u200B\u200D\uFEFF", "\u3164", "\uFFA0", "\u115F\u1160", "\u2800", "\u00AD", "\u034F", "\uFE0F", "\u0301", "\uE000", "\uD83D",
            "\uDB40\uDC41", "\uDB40\uDC01", "\u180E", "\u061C", "\uFFFE", "\uDB80\uDC00",
        )
        for (name in blank) assertEquals("", clean(name), name.map { it.code.toString(16) }.toString())
        assertEquals("ab", clean("a\u200Db\u200D"))
        assertEquals("🏴x", clean("🏴\uDB40\uDC67\uDB40\uDC62x"), "half a flag")
        assertEquals("👍", clean("👍\uFE0F\uFE0F\uFE0F").removeSuffix("\uFE0F"))
        assertEquals("a b", clean("\u2029 a \u2028\u00A0 b\u2003"))
    }

    @Test
    fun `accents do not pile up, and a cut never goes through a character`() {
        val tower = clean("q" + "\u0301\u0302".repeat(20) + "x")
        assertEquals("q\u0301\u0302\u0301x", tower)
        assertEquals("abcdefghijklmn", clean("abcdefghijklmn👨‍👩‍👧‍👦"))
        assertEquals("👨‍👩‍👧‍👦", clean("👨‍👩‍👧‍👦👨‍👩‍👧‍👦"))
        assertEquals("abcdefghijklmno", clean("abcdefghijklmnoq\u0336"))
    }

    @Test
    fun `whatever comes in, a clean name fits, stays the same when cleaned again and has no trace of the invisible`() {
        val random = Random(3)
        val pieces = listOf("a", " ", "é", "\u0301", "\u200D", "\uFE0F", "👍", "🏽", "🇳", "🏴", "\uDB40\uDC67", "\uDB40\uDC7F", "\u3164", "\u2028", "\u0000", "\uD83D", "\uDE00", "한", "्", "क", "\u202E")
        repeat(20_000) {
            val raw = List(random.nextInt(12)) { pieces.random(random) }.joinToString("")
            val name = clean(raw)
            assertTrue(name.length <= 16)
            assertEquals(name, clean(name), raw.map { it.code.toString(16) }.toString())
            assertTrue(name.none { it in "\u3164\u2028\u0000\u202E" } && name == name.trim())
        }
    }
}
