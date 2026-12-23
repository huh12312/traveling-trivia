package io.github.huh12312.travelingtrivia.core.pack

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.core.share.ThemeSharing
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** How large a pack, and what is in it, may get. */
class PackLimitsTest {
    private fun question(n: Int) = Question(
        "p-e-$n", Difficulty.EASY, "What comes after number $n?", "Answer $n",
        distractors = listOf("Wrong $n a", "Wrong $n b", "Wrong $n c"), tags = listOf("general"),
    )

    private fun pack(questions: List<Question>) = Pack("p", "P", questions = questions)

    private val bundled = File(System.getProperty("packs.dir")).listFiles { f -> f.name.endsWith(".json") }.orEmpty()
        .map { PackJson.decode(it.readText()) }

    @Test
    fun `aliases and tags are limited in length and number`() {
        val q = question(1)
        val full = q.copy(aliases = List(50) { "$it".padEnd(200, 'a') }, tags = List(50) { "$it".padEnd(200, 't') })
        assertEquals(emptyList(), PackValidator.check(full))
        for (bad in listOf(
            q.copy(aliases = listOf("a".repeat(2_000_000))),
            q.copy(aliases = listOf("a".repeat(201))),
            q.copy(aliases = List(50_000) { "alias $it" }),
            q.copy(aliases = List(51) { "alias $it" }),
            q.copy(tags = listOf("t".repeat(201))),
            q.copy(tags = List(51) { "tag $it" }),
            q.copy(id = "i".repeat(65)),
            q.copy(prompt = q.prompt + " ".repeat(200)),
            q.copy(answer = q.answer + " ".repeat(200)),
        )) {
            assertFalse(PackValidator.check(bad).isEmpty())
            assertEquals(0, PackValidator.sanitize(pack(listOf(bad))).first.questions.size)
        }
    }

    @Test
    fun `a pack takes questions until it is full`() {
        val (many, dropped) = PackValidator.sanitize(pack(List(1_200, ::question)))
        assertEquals(1_000, many.questions.size)
        assertEquals(200, dropped)
        assertEquals("p-e-999", many.questions.last().id)
        assertEquals(0, PackValidator.sanitize(pack(listOf(question(5_000))), alreadyHave = many).first.questions.size)

        // Few questions, but each as large as it can be.
        val heavy = List(200) { n -> question(n).copy(aliases = List(50) { "$n $it".padEnd(200, '\u6F22') }) }
        assertTrue(PackValidator.validate(pack(heavy)).any { "larger than" in it.message })
        val fitting = PackValidator.sanitize(pack(heavy)).first
        assertTrue(fitting.questions.size in 20..199)
        assertTrue(PackJson.encode(fitting).encodeToByteArray().size <= PackValidator.MAX_PACK_BYTES)
        assertEquals(emptyList(), PackValidator.validate(fitting))
    }

    @Test
    fun `a file is never larger than estimated`() {
        val awkward = question(1).copy(prompt = "\"\\\u0001\u001F\n tab\t 漢字 😀 é?", aliases = listOf("\"", "\\", "\u0002"), tags = emptyList())
        for (pack in bundled + pack(listOf(awkward)) + pack(emptyList())) {
            val size = PackJson.encode(pack).encodeToByteArray().size
            assertTrue(PackValidator.fileSize(pack) >= size, "${pack.id}: $size")
        }
    }

    @Test
    fun `the limits leave plenty of room for the bundled packs`() {
        assertTrue(bundled.isNotEmpty())
        for (pack in bundled) {
            assertTrue(PackValidator.fileSize(pack) < PackValidator.MAX_PACK_BYTES / 4, pack.id)
            assertNull(ThemeSharing.problem(pack), pack.id)
            assertEquals(0, PackValidator.sanitize(pack).second, pack.id)
        }
        assertTrue(ThemeSharing.MAX_THEME_BYTES <= PackValidator.MAX_PACK_BYTES)
    }

    @Test
    fun `an endless pack id is refused, not a crash`() {
        assertFalse(PackValidator.isValidPackId("a-".repeat(100_000) + "a"))
        assertTrue(PackValidator.isValidPackId("a".repeat(64)))
        assertFalse(PackValidator.isValidPackId("a".repeat(65)))
    }
}
