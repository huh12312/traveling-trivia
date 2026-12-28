package io.github.huh12312.travelingtrivia.data

import java.net.URLDecoder
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FlagReportTest {
    private val report = FlagReport(
        FlagReport.Labels(
            title = "Question report", questionId = "Question", reason = "Reason", typed = "Typed", unknownReason = "No reason",
            stats = { seen, correct -> "Seen $seen, right $correct" }, allStats = "All stats:", more = { "...and $it more" }, reasonName = { it.name },
        ),
    )

    private fun flag(id: String, prompt: String = "Who is $id?", typed: String? = null) =
        FlaggedQuestion("alpha/$id", "alpha", id, "Alpha", prompt, FlagReason.MINE_COUNTS, typed, QuestionStats(3, 1))

    private fun link(flagged: List<FlaggedQuestion>) = report.link("mailto:someone@example.com", "subject", flagged)

    private fun body(url: String) = URLDecoder.decode(url.substringAfter("&body="), "UTF-8")

    @Test
    fun `the report lists each flag and every question's numbers`() {
        val text = report.text(listOf(flag("a-1", typed = "Bob")), mapOf("beta/b-1" to QuestionStats(2, 2), "alpha/a-1" to QuestionStats(3, 1)))
        assertEquals(
            """
            Question report

            Alpha: Who is a-1?
              Question: alpha/a-1
              Reason: MINE_COUNTS
              Typed: Bob
              Seen 3, right 1

            All stats:
            alpha/a-1: 3, 1
            beta/b-1: 2, 2
            """.trimIndent(),
            text,
        )
    }

    @Test
    fun `the link carries the title and body, encoded`() {
        val url = link(listOf(flag("a-1", prompt = "50% & more? Pokémon #1 + \"x\""), flag("a-2")))
        assertTrue(url.startsWith("mailto:someone@example.com?subject=Question%20report&body="))
        val query = url.substringAfter('?')
        assertEquals(1, query.count { it == '&' })
        assertFalse(query.any { it in " #+\"\n" })
        assertContains(body(url), "Alpha: 50% & more? Pokémon #1 + \"x\"")
        assertContains(body(url), "alpha/a-2")
    }

    @Test
    fun `a long list is cut at a whole question and says how many are missing`() {
        val url = link((1..200).map { flag("a-%03d".format(it)) })
        assertTrue(url.length <= FlagReport.MAX_URL, "was ${url.length}")
        val body = body(url)
        val listed = Regex("Question: alpha/").findAll(body).count()
        assertTrue(listed in 5..199)
        assertTrue(body.endsWith("...and ${200 - listed} more"))
        assertEquals(listed, Regex("Seen 3, right 1").findAll(body).count())
    }

    @Test
    fun `one enormous flag is cut without breaking a character`() {
        for (extra in 0..11) {
            val url = link(listOf(flag("a-1", prompt = "x".repeat(extra) + "\uD83D\uDE00é".repeat(2_000)), flag("a-2")))
            assertTrue(url.length <= FlagReport.MAX_URL, "was ${url.length}")
            assertFalse(body(url).contains('\uFFFD'))
            assertFalse(body(url).contains('?'), "half an emoji encodes as a question mark")
            assertTrue(body(url).endsWith("...and 1 more"))
        }
    }

    @Test
    fun `flags are matched up with what is known about them`() {
        val state = QuestionProgress.State(
            flagged = setOf("alpha/a-1", "gone/~who was it", "friends/f-1", "gone/g-9"),
            notes = mapOf("friends/f-1" to FlagNote(FlagReason.UNCLEAR, "Which one?", "Friend's theme")),
            stats = mapOf("alpha/a-1" to QuestionStats(4, 2)),
        )
        val flags = FlagReport.collect(state, listOf(pack("alpha", question("a-1", prompt = "What is one?"), name = "Alpha"))).associateBy { it.key }
        with(flags.getValue("alpha/a-1")) {
            assertEquals("What is one?", prompt)
            assertEquals(null, reason)
            assertEquals(QuestionStats(4, 2), stats)
        }
        with(flags.getValue("friends/f-1")) {
            assertEquals("Friend's theme", packName)
            assertEquals("Which one?", prompt)
        }
        assertEquals("who was it", flags.getValue("gone/~who was it").prompt)
        assertEquals(null, flags.getValue("gone/~who was it").questionId)
        assertEquals("gone", flags.getValue("gone/g-9").packName)
    }
}
